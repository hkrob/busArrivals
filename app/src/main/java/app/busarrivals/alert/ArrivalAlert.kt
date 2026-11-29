package app.busarrivals.alert

import app.busarrivals.tr
import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.busarrivals.MainActivity
import app.busarrivals.R
import app.busarrivals.container
import app.busarrivals.data.Arrivals
import app.busarrivals.data.Company
import app.busarrivals.data.Names
import app.busarrivals.data.Stop
import app.busarrivals.data.json
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** "Tell me when this bus is [minutes] away": one bus (route, direction, service type) at one stop. */
@Serializable
data class AlertRequest(
    val stop: Stop,
    val co: Company,
    val route: String,
    val dir: String,
    val serviceType: Int,
    val dest: Names,
    val minutes: Int,
    /** The bus being watched: its expected time when the alert was set, then as the operator updates it. */
    val target: Long,
) {
    /** Same bus at the same stop, whatever the threshold. */
    fun sameBus(stopKey: String, co: Company, route: String, dir: String, serviceType: Int) =
        stop.key == stopKey && this.co == co && this.route == route && this.dir == dir && this.serviceType == serviceType
}

/** The decisions, kept apart from Android so they can be tested. */
object AlertLogic {
    /** A bus's time can move this much between polls and still count as the same bus. */
    val SAME_BUS: Duration = Duration.ofMinutes(10)

    /** The bus to watch: the first one still more than [minutes] away. Null when every listed bus is closer than that. */
    fun pickTarget(times: List<Instant>, now: Instant, minutes: Int): Instant? =
        times.sorted().firstOrNull { Duration.between(now, it) > Duration.ofMinutes(minutes.toLong()) }

    /** Where the watched bus is now among fresh [times]: the closest, if it's close enough to be the same bus. */
    fun follow(target: Instant, times: List<Instant>): Instant? =
        times.minByOrNull { Duration.between(target, it).abs() }?.takeIf { Duration.between(target, it).abs() <= SAME_BUS }

    sealed interface Step {
        /** It's within the threshold: notify and stop. */
        data class Alert(val at: Instant) : Step
        /** Still further away: keep watching, now expecting it at [at]. */
        data class Wait(val at: Instant) : Step
        /** No longer listed (cancelled, or the operator stopped giving times): stop and say so. */
        data object Lost : Step
    }

    /**
     * Polls in a row without the bus before giving up. On a route both companies run, one company's times can be
     * missing from a poll (its request failed), and the bus being watched may be that company's.
     */
    const val LOST_POLLS = 2

    fun step(target: Instant, times: List<Instant>, now: Instant, minutes: Int): Step {
        val at = follow(target, times) ?: return Step.Lost
        return if (Duration.between(now, at) <= Duration.ofMinutes(minutes.toLong())) Step.Alert(at) else Step.Wait(at)
    }
}

/**
 * Watches one bus while the phone is in a pocket: asks the operator every 30 s, and when the bus is within the chosen
 * minutes, alerts and stops. A foreground service, because WorkManager can't run every 30 s and exact alarms need a
 * permission that's off by default. It's started from the bus page while the app is on screen, and gives up after
 * [MAX_MS], so it stays far inside Android's 6-hour daily allowance for this service type.
 */
class AlertService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            finish(null)
            return START_NOT_STICKY
        }
        val req = intent?.getStringExtra(EXTRA_REQUEST)?.let { runCatching { json.decodeFromString(AlertRequest.serializer(), it) }.getOrNull() }
        if (req == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        ensureChannels(this)
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        try {
            ServiceCompat.startForeground(this, ONGOING_ID, ongoing(this, req, Instant.ofEpochMilli(req.target)), type)
        } catch (e: Exception) {
            // Android refused (started from the background, or over the daily limit): nothing to watch with.
            _active.value = null
            stopSelf()
            return START_NOT_STICKY
        }
        _active.value = req
        job?.cancel()
        job = scope.launch { watch(req) }
        return START_NOT_STICKY
    }

    private suspend fun watch(start: AlertRequest) {
        val c = applicationContext.container
        c.stops.loadCached()
        var target = Instant.ofEpochMilli(start.target)
        val began = System.currentTimeMillis()
        var failures = 0
        var missing = 0
        while (scope.isActive) {
            val now = Instant.now()
            val times: List<Instant>? = try {
                // With the other company's buses on a joint route: the bus being watched may be either company's.
                c.etas.rows(start.stop, start.route, now)
                    .firstOrNull { it.co == start.co && it.route == start.route && it.dir == start.dir && it.serviceType == start.serviceType }
                    ?.times.orEmpty()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                null
            }
            if (times == null) {
                if (++failures >= MAX_FAILURES) return finish(Outcome.Offline(start))
            } else {
                failures = 0
                when (val s = AlertLogic.step(target, times, now, start.minutes)) {
                    is AlertLogic.Step.Alert -> return finish(Outcome.Due(start, s.at))
                    AlertLogic.Step.Lost -> if (++missing >= AlertLogic.LOST_POLLS) return finish(Outcome.Lost(start))
                    is AlertLogic.Step.Wait -> {
                        missing = 0
                        target = s.at
                        val updated = start.copy(target = target.toEpochMilli())
                        _active.value = updated
                        notifyQuietly(ONGOING_ID, ongoing(this, updated, target))
                    }
                }
            }
            if (System.currentTimeMillis() - began > MAX_MS) return finish(Outcome.TimedOut(start))
            delay(POLL_MS)
        }
    }

    private sealed interface Outcome {
        val req: AlertRequest
        data class Due(override val req: AlertRequest, val at: Instant) : Outcome
        data class Lost(override val req: AlertRequest) : Outcome
        data class Offline(override val req: AlertRequest) : Outcome
        data class TimedOut(override val req: AlertRequest) : Outcome
    }

    private fun finish(o: Outcome?) {
        _active.value = null
        if (o != null) {
            val stop = o.req.stop.name.of(if (app.busarrivals.Tr.zh) app.busarrivals.data.Lang.Tc else app.busarrivals.data.Lang.En)
            val (title, text) = when (o) {
                is Outcome.Due -> {
                    val mins = Arrivals.minutes(o.at, Instant.now())
                    tr("${o.req.route} is ${if (mins <= 0) "arriving now" else "$mins min away"}", "${o.req.route} ${if (mins <= 0) "即將到站" else "還有 $mins 分鐘到站"}") to tr("At $stop, due ${clock(o.at)}", "於$stop，預計 ${clock(o.at)} 到達")
                }
                is Outcome.Lost -> tr("${o.req.route} alert stopped", "${o.req.route} 提醒已停止") to tr("That bus is no longer listed at $stop", "該班次已不在${stop}的到站列表中")
                is Outcome.Offline -> tr("${o.req.route} alert stopped", "${o.req.route} 提醒已停止") to tr("Couldn't reach the bus company", "無法連接巴士公司")
                is Outcome.TimedOut -> tr("${o.req.route} alert stopped", "${o.req.route} 提醒已停止") to tr("Watched for 90 minutes without the bus coming close", "已留意 90 分鐘，巴士仍未接近")
            }
            val n = NotificationCompat.Builder(this, if (o is Outcome.Due) ALERTS else ONGOING)
                .setSmallIcon(R.drawable.ic_stat_bus)
                .setContentTitle(title).setContentText(text)
                .setContentIntent(openBus(this, o.req))
                .setCategory(if (o is Outcome.Due) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_STATUS)
                .setPriority(if (o is Outcome.Due) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_LOW)
                .setAutoCancel(true)
                .build()
            notifyQuietly(DONE_ID, n)
        }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
        job?.cancel()
    }

    @android.annotation.SuppressLint("MissingPermission")
    private fun notifyQuietly(id: Int, n: android.app.Notification) {
        if (canPost(this)) runCatching { NotificationManagerCompat.from(this).notify(id, n) }
    }

    override fun onDestroy() {
        _active.value = null
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val ONGOING = "alert_watching"
        private const val ALERTS = "alert_due"
        private const val ONGOING_ID = 7101
        private const val DONE_ID = 7102
        private const val EXTRA_REQUEST = "request"
        private const val ACTION_CANCEL = "app.busarrivals.alert.CANCEL"
        const val POLL_MS = 30_000L
        const val MAX_MS = 90 * 60_000L
        const val MAX_FAILURES = 10
        val CHOICES = listOf(2, 5, 10, 15)

        private val _active = MutableStateFlow<AlertRequest?>(null)
        /** The alert being watched, if any. One at a time: a new one replaces it. */
        val active: StateFlow<AlertRequest?> = _active.asStateFlow()

        private val hhmm = DateTimeFormatter.ofPattern("HH:mm")
        fun clock(t: Instant): String = hhmm.format(t.atZone(ZoneId.of("Asia/Hong_Kong")))

        fun canPost(context: Context): Boolean =
            Build.VERSION.SDK_INT < 33 ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

        fun ensureChannels(context: Context) {
            if (Build.VERSION.SDK_INT < 26) return
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(ONGOING, tr("Watching a bus", "正在留意巴士"), NotificationManager.IMPORTANCE_LOW))
            nm.createNotificationChannel(
                NotificationChannel(ALERTS, tr("Bus arriving", "巴士即將到站"), NotificationManager.IMPORTANCE_HIGH).apply {
                    enableVibration(true)
                    description = tr("When a bus you're watching is close", "你留意的巴士接近時")
                },
            )
        }

        fun start(context: Context, req: AlertRequest) {
            val i = Intent(context, AlertService::class.java).putExtra(EXTRA_REQUEST, json.encodeToString(AlertRequest.serializer(), req))
            ContextCompat.startForegroundService(context, i)
            _active.value = req
        }

        fun cancel(context: Context) {
            if (_active.value == null) return
            context.startService(Intent(context, AlertService::class.java).setAction(ACTION_CANCEL))
            _active.value = null
        }

        /** Opens the app on this bus's page: busarrivals://alert?... */
        private fun openBus(context: Context, r: AlertRequest): PendingIntent {
            val uri = Uri.Builder().scheme("busarrivals").authority("alert")
                .appendQueryParameter("stop", r.stop.key).appendQueryParameter("route", r.route)
                .appendQueryParameter("dir", r.dir).appendQueryParameter("st", r.serviceType.toString())
                .build()
            val i = Intent(context, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setData(uri)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            return PendingIntent.getActivity(context, 7103, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }

        private fun ongoing(context: Context, r: AlertRequest, at: Instant): android.app.Notification {
            val cancel = PendingIntent.getService(
                context, 7104, Intent(context, AlertService::class.java).setAction(ACTION_CANCEL),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val mins = Arrivals.minutes(at, Instant.now())
            return NotificationCompat.Builder(context, ONGOING)
                .setSmallIcon(R.drawable.ic_stat_bus)
                .setContentTitle(tr("Watching ${r.route} at ${r.stop.name.en}", "正在留意 ${r.route}，於${r.stop.name.tc.ifBlank { r.stop.name.en }}"))
                .setContentText(tr("Due ${clock(at)} ($mins min) · alert at ${r.minutes} min", "預計 ${clock(at)}（$mins 分鐘）· 還有 ${r.minutes} 分鐘時提醒"))
                .setContentIntent(openBus(context, r))
                .addAction(0, tr("Cancel", "取消"), cancel)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .build()
        }
    }
}
