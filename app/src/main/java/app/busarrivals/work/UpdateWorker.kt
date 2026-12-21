package app.busarrivals.work

import android.content.Context
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import app.busarrivals.container
import kotlinx.coroutines.flow.first

/** Looks for a new release every few hours; downloads it right away if automatic updates are on. */
class UpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val c = applicationContext.container
        val info = c.updater.check() ?: return Result.success()
        val s = c.settings.settings.first()
        val canInstall = Build.VERSION.SDK_INT < 26 || applicationContext.packageManager.canRequestPackageInstalls()
        if (s.autoUpdate && canInstall) {
            // Skipped while the app is in use; the next run tries again.
            c.updater.downloadAndInstall(info, background = true)
        } else if (c.settings.lastNotifiedVersion() != info.version) {
            Notifier.updateAvailable(applicationContext, info.version)
            c.settings.setLastNotifiedVersion(info.version)
        }
        return Result.success()
    }
}
