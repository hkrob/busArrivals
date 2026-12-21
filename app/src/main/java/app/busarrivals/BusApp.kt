package app.busarrivals

import android.app.Application
import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import app.busarrivals.data.EtaRepository
import app.busarrivals.data.SettingsStore
import app.busarrivals.data.StopRepository
import app.busarrivals.data.source.Http
import app.busarrivals.update.Updater
import app.busarrivals.work.Notifier
import app.busarrivals.work.UpdateWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/** Hand-rolled DI, as in robFX: a few singletons don't justify a framework. */
class AppContainer(context: Context) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val http = Http()
    val settings = SettingsStore(context)
    val stops = StopRepository(java.io.File(context.filesDir, "stops"), http, scope)
    val joint = app.busarrivals.data.JointRepository(java.io.File(context.filesDir, "joint"), http, scope)
    val etas = EtaRepository(http, stops, joint)
    val routes = app.busarrivals.data.RouteRepository(http, stops)
    val catalog = app.busarrivals.data.RouteCatalog(http, stops, java.io.File(context.filesDir, "routes"))
    val arrivals = app.busarrivals.data.ArrivalsStore(java.io.File(context.filesDir, "arrivals"))
    val updater = Updater(context.applicationContext, settings)
}

open class BusApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Shared stands (one stop for KMB's and Citybus's poles at the same spot) come with the joint-route table.
        container.scope.launch { container.joint.current.collect { t -> container.stops.setStands(t?.stands.orEmpty()) } }
        container.scope.launch { container.joint.table() }
        // Notifications and the widget speak the app's language too, so keep it current outside the activity.
        container.scope.launch { container.settings.settings.collect { Tr.apply(it.uiLang) } }
        Notifier.ensureChannel(this)
        scheduleBackgroundWork()
    }

    /** Overridable so tests can start the real activity without a WorkManager. */
    protected open fun scheduleBackgroundWork() {
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "update",
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<UpdateWorker>(6, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build(),
        )
    }
}

val Context.container: AppContainer
    get() = (applicationContext as BusApp).container
