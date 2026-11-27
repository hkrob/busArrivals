package app.busarrivals.work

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
                NotificationChannel(UPDATES, context.getString(R.string.channel_updates), NotificationManager.IMPORTANCE_LOW),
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
            .setContentTitle("Bus Arrivals $version is available")
            .setContentText("Tap to see what's new and install")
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
            .setContentTitle("Bus Arrivals ${version ?: "update"} is ready")
            .setContentText("Tap to install")
            .setContentIntent(go)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(UPDATE_ID, n) }
    }
}
