package app.busarrivals.work

import app.busarrivals.tr
import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.busarrivals.MainActivity
import app.busarrivals.R

/** Only update notifications: the app has nothing else to say while closed. */
object Notifier {
    private const val UPDATES = "updates"
    private const val UPDATE_ID = 7001

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(UPDATES, tr("App updates", "應用程式更新"), NotificationManager.IMPORTANCE_LOW),
            )
        }
    }

    fun canPost(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    @android.annotation.SuppressLint("MissingPermission")
    fun updateAvailable(context: Context, version: String) {
        if (!canPost(context)) return
        val open = PendingIntent.getActivity(
            context, UPDATE_ID,
            Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_UPDATE, true).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, UPDATES)
            .setSmallIcon(R.drawable.ic_stat_bus)
            .setContentTitle(tr("Bus Arrivals $version is available", "巴士到站 $version 已推出"))
            .setContentText(tr("Tap to see what's new and install", "輕按查看新功能並安裝"))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(UPDATE_ID, n) }
    }

    /** After an update installed in the background: nothing else tells the user the app changed. */
    @android.annotation.SuppressLint("MissingPermission")
    fun updated(context: Context, version: String) {
        if (!canPost(context)) return
        val open = PendingIntent.getActivity(
            context, UPDATE_ID + 2, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, UPDATES)
            .setSmallIcon(R.drawable.ic_stat_bus)
            .setContentTitle(tr("Bus Arrivals updated to $version", "巴士到站已更新至 $version"))
            .setContentText(tr("Installed in the background.", "已在背景安裝。"))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(UPDATE_ID, n) }
    }

    /** The system's own install dialog, reached from a notification when we aren't on screen to show it. */
    @android.annotation.SuppressLint("MissingPermission")
    fun confirmInstall(context: Context, confirm: Intent, version: String?) {
        if (!canPost(context)) return
        val go = PendingIntent.getActivity(context, UPDATE_ID + 1, confirm, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(context, UPDATES)
            .setSmallIcon(R.drawable.ic_stat_bus)
            .setContentTitle(tr("Bus Arrivals ${version ?: "update"} is ready", "巴士到站 ${version ?: "更新"} 已準備好"))
            .setContentText(tr("Tap to install", "輕按安裝"))
            .setContentIntent(go)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(UPDATE_ID, n) }
    }
}
