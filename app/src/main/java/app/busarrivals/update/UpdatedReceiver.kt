package app.busarrivals.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.busarrivals.work.Notifier

/**
 * Runs in the new version once an update has replaced this app. An update installed in the background closes the app
 * without a word, so this is where the user hears about it - but only for those: one they tapped Install on themselves
 * needs no notification. Plain SharedPreferences, since the flag has to be written just before the process is killed.
 */
class UpdatedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val version = prefs.getString(KEY, null) ?: return
        prefs.edit().remove(KEY).apply()
        Notifier.updated(context, version)
    }

    companion object {
        private const val PREFS = "update"
        private const val KEY = "background_install"

        fun markBackground(context: Context, version: String?) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply {
                if (version == null) remove(KEY) else putString(KEY, version)
            }.commit()
        }
    }
}
