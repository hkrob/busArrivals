package app.busarrivals.update

import app.busarrivals.tr
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import androidx.core.content.IntentCompat
import androidx.core.content.pm.PackageInfoCompat
import app.busarrivals.data.SettingsStore
import app.busarrivals.data.source.Http
import app.busarrivals.data.source.HttpStatusException
import app.busarrivals.work.Notifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val info: UpdateInfo) : UpdateState
    data class NeedsPermission(val info: UpdateInfo) : UpdateState
    data class Downloading(val info: UpdateInfo, val progress: Float) : UpdateState
    data class Installing(val info: UpdateInfo) : UpdateState
    data class Failed(val message: String, val info: UpdateInfo? = null) : UpdateState
}

/**
 * Self-update from this repo's GitHub releases. Android never allows a fully silent *first* install, so the flow is:
 * check -> download -> verify -> hand to the system installer. After the first manual confirmation, Android 12+ may
 * apply later updates without a prompt; otherwise a notification takes you straight to the system's install dialog.
 */
class Updater(private val context: Context, private val settings: SettingsStore) {
    private val api = Http()
    private val download = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()
    /**
     * Downloads run here, not in the caller: WorkManager stops workers whenever it likes (Samsung often does), and the
     * activity's scope ends with the screen. Either used to cancel an update mid-way and leave "Downloading 100%"
     * on screen until the app was killed.
     */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    /**
     * Set by the activity: a confirm dialog can only be launched straight away while we are on screen. Coming back on
     * screen opens a confirm dialog that went to a notification meanwhile, rather than sitting on "Installing…".
     */
    @Volatile var visible = false
        set(v) {
            field = v
            if (v) pendingConfirm?.let { pendingConfirm = null; runCatching { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
        }
    @Volatile private var pendingConfirm: Intent? = null

    /**
     * Installing replaces the running process, so it would close the app under someone reading it, or silently end a
     * bus alert they're relying on. Background updates wait while this is true; tapping Update doesn't.
     */
    fun inUse(): Boolean = visible || app.busarrivals.alert.AlertService.active.value != null

    val currentVersion: String = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "0"

    private fun canInstall() = Build.VERSION.SDK_INT < 26 || context.packageManager.canRequestPackageInstalls()

    /** Back from the "allow installs" settings page: step out of the permission-needed state if it's now granted. */
    fun recheckPermission() {
        val s = _state.value
        if (s is UpdateState.NeedsPermission && canInstall()) _state.value = UpdateState.Available(s.info)
    }

    /**
     * GitHub's latest-release JSON, from the copy the Release workflow puts behind Cloudflare first: GitHub's API
     * allows 60 unauthenticated calls an hour per IP, and many phones can share one carrier IP. GitHub itself if the
     * copy is missing or unreadable.
     */
    private suspend fun latestRelease(): String {
        try {
            val body = api.get(MIRROR)
            if (Releases.parse(body) != null) return body
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
        }
        return api.get(LATEST)
    }

    suspend fun check(): UpdateInfo? {
        val busy = _state.value
        if (busy is UpdateState.Downloading || busy is UpdateState.Installing) return null
        _state.value = UpdateState.Checking
        return try {
            val info = Releases.parse(latestRelease())
            settings.setLastUpdateCheck(System.currentTimeMillis())
            if (info != null && Releases.isNewer(info.version, currentVersion)) {
                _state.value = UpdateState.Available(info)
                info
            } else {
                _state.value = UpdateState.UpToDate
                null
            }
        } catch (e: HttpStatusException) {
            // 404 just means "no release published yet".
            _state.value = if (e.code == 404) UpdateState.UpToDate else UpdateState.Failed(tr("GitHub answered ${e.code}", "GitHub 回應 ${e.code}"))
            null
        } catch (e: IOException) {
            _state.value = UpdateState.Failed(tr("Couldn't reach GitHub", "無法連接 GitHub"))
            null
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            _state.value = UpdateState.Failed(tr("Unexpected release format", "版本資料格式不正確"))
            null
        }
    }

    /** Starts the update (or joins the one already running) and waits for it. Cancelling the caller only stops the wait. */
    suspend fun downloadAndInstall(info: UpdateInfo, background: Boolean = false) {
        if (background && inUse()) return
        val j = synchronized(this) { job?.takeIf { it.isActive } ?: scope.launch { install(info, background) }.also { job = it } }
        j.join()
    }

    private suspend fun install(info: UpdateInfo, background: Boolean) {
        if (!canInstall()) {
            _state.value = UpdateState.NeedsPermission(info)
            return
        }
        try {
            val file = File(context.cacheDir, "update/busArrivals-${info.version}.apk")
            file.parentFile?.apply { listFiles()?.forEach { it.delete() }; mkdirs() }
            _state.value = UpdateState.Downloading(info, 0f)
            val sha = withContext(app.busarrivals.data.source.NetworkDispatcher) { fetch(info, file) }
            if (info.sha256 != null && info.sha256 != sha) throw IOException(tr("Download failed its checksum", "下載檔案的校驗碼不符"))
            verifyArchive(file)
            // The app may have been opened, or an alert set, while this was downloading: offer it instead.
            if (background && inUse()) {
                _state.value = UpdateState.Available(info)
                return
            }
            _state.value = UpdateState.Installing(info)
            // Installed while nobody was looking: say so afterwards, from the new version (see UpdatedReceiver).
            UpdatedReceiver.markBackground(context, if (visible) null else info.version)
            withContext(Dispatchers.IO) { commit(file) }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) {
                // Never leave a dead "Downloading…" behind: offer the update again.
                if (_state.value is UpdateState.Downloading) _state.value = UpdateState.Available(info)
                throw e
            }
            _state.value = UpdateState.Failed(e.message ?: tr("Update failed", "更新失敗"), info)
        }
    }

    private fun fetch(info: UpdateInfo, out: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        download.newCall(Request.Builder().url(info.apkUrl).header("User-Agent", "BusArrivals/$currentVersion").build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException(tr("Download failed (HTTP ${r.code})", "下載失敗（HTTP ${r.code}）"))
            val body = r.body ?: throw IOException(tr("Empty download", "下載內容為空"))
            val total = body.contentLength().takeIf { it > 0 } ?: info.sizeBytes
            var done = 0L
            var lastPct = -1
            out.outputStream().use { sink ->
                body.byteStream().use { src ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = src.read(buf)
                        if (n < 0) break
                        sink.write(buf, 0, n)
                        digest.update(buf, 0, n)
                        done += n
                        if (total > 0) {
                            val pct = (done * 100 / total).toInt()
                            if (pct != lastPct) { lastPct = pct; _state.value = UpdateState.Downloading(info, pct / 100f) }
                        }
                    }
                }
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /**
     * The file must really be this app, newer, and signed with the same key. Android would refuse a different key at
     * install time anyway, but only after a confirm dialog and with a vague error; checking first gives a clear reason
     * and never offers an install that can't succeed.
     */
    private fun verifyArchive(file: File) {
        val pm = context.packageManager
        val archive = pm.getPackageArchiveInfo(file.path, SIGNATURE_FLAGS) ?: throw IOException(tr("Downloaded file isn't a valid APK", "下載的檔案不是有效的 APK"))
        if (archive.packageName != context.packageName) throw IOException(tr("Downloaded APK is for a different app", "下載的 APK 屬於另一個應用程式"))
        val installed = pm.getPackageInfo(context.packageName, SIGNATURE_FLAGS)
        if (PackageInfoCompat.getLongVersionCode(archive) <= PackageInfoCompat.getLongVersionCode(installed)) throw IOException(tr("Downloaded APK isn't newer than this one", "下載的 APK 並不比現有版本新"))
        val mine = signers(installed)
        if (mine.isNotEmpty() && signers(archive).none { it in mine }) throw IOException(tr("Downloaded APK is signed with a different key", "下載的 APK 簽署金鑰不同"))
    }

    /** SHA-256 of each signing certificate, including any earlier ones a rotated key vouches for. */
    @Suppress("DEPRECATION")
    private fun signers(info: android.content.pm.PackageInfo): Set<String> {
        val certs = if (Build.VERSION.SDK_INT >= 28) {
            info.signingInfo?.let { if (it.hasMultipleSigners()) it.apkContentsSigners else it.signingCertificateHistory }
        } else {
            info.signatures
        }
        val sha = MessageDigest.getInstance("SHA-256")
        return certs.orEmpty().map { c -> sha.digest(c.toByteArray()).joinToString("") { "%02x".format(it) } }.toSet()
    }

    private fun commit(file: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("busarrivals.apk", 0, file.length()).use { out ->
                file.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            // Mutable: the installer adds the status extras to this intent.
            val pending = PendingIntent.getBroadcast(
                context, id,
                Intent(context, InstallReceiver::class.java).setPackage(context.packageName),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            session.commit(pending.intentSender)
        }
    }

    fun onInstallResult(intent: Intent) {
        val info = (_state.value as? UpdateState.Installing)?.info
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java) ?: return
                if (visible) {
                    runCatching { context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                } else {
                    pendingConfirm = confirm
                    Notifier.confirmInstall(context, confirm, info?.version)
                }
            }
            PackageInstaller.STATUS_SUCCESS -> { pendingConfirm = null; _state.value = UpdateState.Idle }
            PackageInstaller.STATUS_FAILURE_ABORTED -> { pendingConfirm = null; _state.value = info?.let { UpdateState.Available(it) } ?: UpdateState.Idle }
            else -> _state.value = UpdateState.Failed(
                intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: tr("Install failed (code $status)", "安裝失敗（代碼 $status）"), info,
            )
        }
    }

    companion object {
        @Suppress("DEPRECATION")
        private val SIGNATURE_FLAGS =
            if (Build.VERSION.SDK_INT >= 28) android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES else android.content.pm.PackageManager.GET_SIGNATURES
        const val LATEST = "https://api.github.com/repos/hkrob/busArrivals/releases/latest"
        const val MIRROR = "https://hkbus.robcloud.org/latest.json"
    }
}
