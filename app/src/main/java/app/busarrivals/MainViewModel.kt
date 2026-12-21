package app.busarrivals

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.busarrivals.data.ArrivalSort
import app.busarrivals.data.Arrivals
import app.busarrivals.data.Company
import app.busarrivals.ui.LiveCheck
import app.busarrivals.data.Names
import app.busarrivals.data.FavRoute
import app.busarrivals.data.Favourites
import app.busarrivals.data.Geo
import app.busarrivals.ui.HkMap
import app.busarrivals.ui.MapCamera
import app.busarrivals.ui.MapMove
import app.busarrivals.data.FavStop
import app.busarrivals.data.Lang
import app.busarrivals.data.LatLon
import app.busarrivals.data.RouteArrivals
import app.busarrivals.data.Settings
import app.busarrivals.data.Stop
import app.busarrivals.data.ThemeMode
import app.busarrivals.update.UpdateInfo
import kotlinx.coroutines.Job
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import app.busarrivals.widget.WidgetData
import app.busarrivals.alert.AlertService
import app.busarrivals.alert.AlertLogic
import app.busarrivals.alert.AlertRequest
import app.busarrivals.widget.FavouritesWidget
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.Instant

enum class Tab(private val en: String, private val zh: String) {
    Home("Home", "主頁"), Stop("Bus stop", "巴士站"), Routes("Routes", "路線"), Favourites("Favourites", "收藏"), About("About", "關於");
    val title get() = tr(en, zh)
}

/** A short message at the bottom of the screen, with Undo when there's something to undo. */
class Note(val text: String, val undo: (() -> Unit)? = null)

/** Arrivals for one stop, as the Stop tab (and each favourite) shows them. */
data class StopArrivals(
    val rows: List<RouteArrivals> = emptyList(),
    /** When these times were fetched; null before the first answer. */
    val updatedAt: Instant? = null,
    val loading: Boolean = false,
    val error: String? = null,
)

/** The Routes tab's list of every route. */
data class RoutesState(
    val all: List<app.busarrivals.data.RouteInfo> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
)

/** One route opened from the Routes tab, with its stops in order. */
data class RouteView(
    val info: app.busarrivals.data.RouteInfo,
    val stops: List<Stop> = emptyList(),
    val loading: Boolean = true,
    val error: String? = null,
)

/** The bus detail page: one route at one stop, its next times, and where the bus is along the route. */
data class BusDetail(
    val stop: Stop,
    val row: RouteArrivals,
    val line: app.busarrivals.data.RouteLine? = null,
    val loading: Boolean = true,
    val error: String? = null,
    val updatedAt: Instant? = null,
)

class MainViewModel(app: Application, initial: Settings) : AndroidViewModel(app) {
    private val c = app.container

    val settings: StateFlow<Settings> = c.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, initial)
    val stops = c.stops.stops
    val indexState = c.stops.indexState
    val kmbError = c.stops.kmbError
    val stopsUpdatedAt = c.stops.updatedAt

    private val _live = MutableStateFlow(LiveCheck())
    /** Home's check that the operators' live arrival feeds are answering. */
    val live: StateFlow<LiveCheck> = _live.asStateFlow()

    /**
     * Asks each operator for one nearby stop's arrivals (one or two small requests each), so Home can say whether
     * live times are current. An answer with no buses still counts: the feed is up.
     */
    private suspend fun checkLive() {
        val list = c.stops.stops.first { it.isNotEmpty() }
        val near = Geo.nearest(list, _location.value ?: _camera.value.center, 40).map { it.first }
        val results = kotlinx.coroutines.coroutineScope {
            Company.entries.map { co ->
                async {
                    val ok = try {
                        when (co) {
                            // A stop of this company alone tests just its feed; a shared stand only if there's none.
                            Company.KMB -> (near.firstOrNull { it.co == co && it.other == null } ?: near.firstOrNull { co in it.cos })?.let { c.etas.arrivals(it) }
                            Company.CTB -> near.filter { it.co == co }.sortedBy { it.other != null }.firstNotNullOfOrNull { s -> c.stops.ctbRoutesAt(s.id).firstOrNull()?.let { s to it } }
                                ?.let { (s, r) -> c.etas.arrivals(s, r) }
                        } ?: return@async null
                        true
                    } catch (e: Exception) {
                        if (e is kotlinx.coroutines.CancellationException) throw e
                        false
                    }
                    co to ok
                }
            }.map { it.await() }
        }
        val at = Instant.now()
        _now.value = at
        _live.update { prev ->
            val done = results.filterNotNull()
            LiveCheck(
                okAt = prev.okAt + done.filter { it.second }.associate { it.first to at },
                failing = done.filter { !it.second }.map { it.first }.toSet(),
            )
        }
    }
    val favStops: StateFlow<List<FavStop>> = c.settings.favStops.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val favRoutes: StateFlow<List<FavRoute>> = c.settings.favRoutes.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val updateState = c.updater.state
    val currentVersion: String = c.updater.currentVersion

    private val _tab = MutableStateFlow(Tab.Home)
    val tab: StateFlow<Tab> = _tab.asStateFlow()

    private val _stop = MutableStateFlow<Stop?>(null)
    val stop: StateFlow<Stop?> = _stop.asStateFlow()

    /** The stop page's "Going to" filter; cleared when another stop opens. */
    private val _destQuery = MutableStateFlow("")
    val destQuery: StateFlow<String> = _destQuery.asStateFlow()
    /** Each route's stops as shown, by RouteInfo.key; null when they couldn't be loaded. */
    private val _destLines = MutableStateFlow<Map<String, List<Stop>?>>(emptyMap())
    val destLines: StateFlow<Map<String, List<Stop>?>> = _destLines.asStateFlow()
    /** Routes whose stops are still being looked up for the filter. */
    private val _destPending = MutableStateFlow<Set<String>>(emptySet())
    val destPending: StateFlow<Set<String>> = _destPending.asStateFlow()
    private val destFailedAt = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val destGate = kotlinx.coroutines.sync.Semaphore(6)

    private val _arrivals = MutableStateFlow(StopArrivals())
    val arrivals: StateFlow<StopArrivals> = _arrivals.asStateFlow()

    /** Live times for each favourite stop, keyed by [FavStop.key]. Favourite buses read from the same answers. */
    private val _favArrivals = MutableStateFlow<Map<String, StopArrivals>>(emptyMap())
    val favArrivals: StateFlow<Map<String, StopArrivals>> = _favArrivals.asStateFlow()

    /** Where the map is, kept across tab switches (the map view itself is rebuilt). */
    private val _camera = MutableStateFlow(MapCamera(Geo.DEFAULT, HkMap.DEFAULT_ZOOM))
    val camera: StateFlow<MapCamera> = _camera.asStateFlow()
    private val _move = MutableStateFlow<MapMove?>(null)
    val move: StateFlow<MapMove?> = _move.asStateFlow()
    private var moves = 0
    /** Until the user pans, the first location fix recentres the map on them. */
    private var centredOnUser = false

    fun setCamera(c: MapCamera) { _camera.value = c }

    fun moveTo(p: LatLon, zoom: Double? = null) {
        _camera.value = MapCamera(p, zoom ?: _camera.value.zoom)
        _move.value = MapMove(++moves, p, zoom)
    }

    /** The stop marked on the Home map after "Open map", until another stop is opened. */
    private val _mapPin = MutableStateFlow<String?>(null)
    val mapPin: StateFlow<String?> = _mapPin.asStateFlow()

    private val _location = MutableStateFlow<LatLon?>(null)
    val location: StateFlow<LatLon?> = _location.asStateFlow()

    /** Ticks so "3 min" counts down between refreshes. */
    private val _now = MutableStateFlow(Instant.now())
    val now: StateFlow<Instant> = _now.asStateFlow()

    /** A short confirmation ("Added to favourites"), shown once. */
    private val _message = MutableStateFlow<Note?>(null)
    val message: StateFlow<Note?> = _message.asStateFlow()
    fun say(text: String, undo: (() -> Unit)? = null) { _message.value = Note(text, undo) }

    private val _bus = MutableStateFlow<BusDetail?>(null)
    val bus: StateFlow<BusDetail?> = _bus.asStateFlow()

    fun openBus(s: Stop, r: RouteArrivals) {
        _bus.value = BusDetail(s, r)
        restartPolling()
    }

    fun closeBus() {
        _bus.value = null
        restartPolling()
    }

    private suspend fun refreshBus() {
        val d = _bus.value ?: return
        _bus.update { it?.copy(loading = true) }
        val result = try {
            kotlinx.coroutines.coroutineScope {
                val times = async { c.etas.arrivals(d.stop, d.row.route) }
                val line = async { runCatching { c.routes.line(d.row.co, d.row.route, d.row.dir, d.row.serviceType, d.stop) }.getOrNull() }
                val now = Instant.now()
                _now.value = now
                // Joint routes: the other company's buses too. Every row goes in so only the main service gets them.
                val etas = times.await()
                val rows = c.etas.withPartners(d.stop, Arrivals.group(etas, now), now, etas)
                // At a shared stand the bus may now be in the other company's row (see RouteArrivals.answersFor).
                // Seen from the company the page was opened for: its route line, direction and note stay put.
                val row = rows.firstOrNull { it.answersFor(d.row.co, d.row.route, d.row.dir, d.row.serviceType) }?.seenAs(d.row.co, d.row.dir, d.row.serviceType)
                    ?: d.row.copy(times = emptyList(), cos = null, partner = null)
                val l = line.await()
                d.copy(row = row, line = l ?: d.line, loading = false, updatedAt = now,
                    error = if (l == null && d.line == null) tr("Couldn't load the route", "無法載入路線") else null)
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            d.copy(loading = false, error = tr("Couldn't refresh. Check your connection.", "無法更新，請檢查網絡連線。"))
        }
        // Only if the same bus is still open.
        _bus.update { cur -> if (cur != null && cur.stop.key == d.stop.key && cur.row.favKey(cur.stop.key) == d.row.favKey(d.stop.key)) result else cur }
    }

    private var foreground = false
    private var poll: Job? = null

    init {
        // A favourite bus added or removed: redraw the widget (if there is one) with fresh times.
        viewModelScope.launch {
            c.settings.favRoutes.map { l -> l.map { it.key } }.distinctUntilChanged().drop(1).collect {
                val ctx: Application = getApplication()
                if (WidgetData.hasWidgets(ctx)) {
                    WidgetData.refresh(ctx)
                    runCatching { FavouritesWidget().updateAll(ctx) }
                }
            }
        }
        // When the stop list arrives (or changes), move favourites saved under a merged-away id onto the merged stop.
        viewModelScope.launch {
            c.stops.stops.collect { list ->
                if (list.isNotEmpty()) c.settings.migrateStops(c.stops::find)
                _stop.value?.let { open ->
                    c.stops.find(open.key)?.let {
                        if (it != open) {
                            _stop.value = it
                            // Now a shared stand (or no longer one): its buses are a different set.
                            if (it.key != open.key || it.other != open.other) launch { refreshStop() }
                        }
                    }
                }
                // The filter compares stops as shown, which may just have changed. The ids are kept, so this asks for nothing new.
                _destLines.value = emptyMap()
                loadDestLines()
            }
        }
    }

    private val _online = MutableStateFlow(true)
    /** Whether the phone has a network at all: says "offline" rather than "couldn't load", and retries on return. */
    val online: StateFlow<Boolean> = _online.asStateFlow()
    private val connectivity = app.getSystemService(android.net.ConnectivityManager::class.java)
    private val networkCallback = object : android.net.ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: android.net.Network) {
            viewModelScope.launch {
                _online.value = true
                // Back online: anything that failed for want of a network tries again now, not at the next poll.
                if (c.stops.stops.value.isEmpty() || c.stops.kmbError.value != null || c.stops.indexState.value is app.busarrivals.data.IndexState.Failed) c.stops.start()
                restartPolling()
            }
        }
        override fun onLost(network: android.net.Network) {
            viewModelScope.launch { _online.value = connectivity?.activeNetwork != null }
        }
    }

    override fun onCleared() {
        runCatching { connectivity?.unregisterNetworkCallback(networkCallback) }
        super.onCleared()
    }

    init {
        _online.value = connectivity?.activeNetwork != null
        runCatching { connectivity?.registerDefaultNetworkCallback(networkCallback) }
        c.stops.start()
        viewModelScope.launch { c.settings.stop.first()?.let { if (_stop.value == null) _stop.value = it } }
        viewModelScope.launch { if (System.currentTimeMillis() - c.settings.lastUpdateCheck() > 3 * 3_600_000L) autoCheck() }
        viewModelScope.launch {
            // Includes the first load from storage: opening straight onto Favourites (from the widget) polls before
            // the saved favourites have arrived, and would otherwise show "Loading" until the next 30 s poll.
            kotlinx.coroutines.flow.combine(c.settings.favStops, c.settings.favRoutes) { a, b -> a.map { it.key } to b.map { it.key } }
                .distinctUntilChanged()
                .collect { if (_tab.value == Tab.Favourites) refreshFavourites() }
        }
        viewModelScope.launch {
            while (isActive) {
                _now.value = Instant.now()
                delay(10_000)
            }
        }
    }

    /** Only looks: installing here would close the app moments after it was opened. UpdateWorker installs once it's idle. */
    private suspend fun autoCheck() {
        c.updater.check()
    }

    private val _favEditing = MutableStateFlow(false)
    /** The Favourites page's edit mode; leaving the page ends it. */
    val favEditing: StateFlow<Boolean> = _favEditing.asStateFlow()
    fun setFavEditing(v: Boolean) { _favEditing.value = v }

    private var linkRun = 0

    fun selectTab(t: Tab) {
        linkRun++ // whoever goes elsewhere no longer wants the link's stop
        _favEditing.value = false
        _bus.value = null
        _tab.value = t
        if (t == Tab.Routes) loadRoutes()
        restartPolling()
    }

    private val _routes = MutableStateFlow(RoutesState())
    val routes: StateFlow<RoutesState> = _routes.asStateFlow()

    init {
        // Read the saved route list in the background at start, so the Routes tab has it the moment it opens.
        viewModelScope.launch {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { c.catalog.cached() }.getOrNull() }
                ?.let { saved -> if (_routes.value.all.isEmpty()) _routes.update { it.copy(all = saved) } }
        }
    }
    private val _routeQuery = MutableStateFlow("")
    val routeQuery: StateFlow<String> = _routeQuery.asStateFlow()
    /** Company filter on the Routes tab; null shows both. */
    private val _routeCo = MutableStateFlow<Company?>(null)
    val routeCo: StateFlow<Company?> = _routeCo.asStateFlow()
    private val _routeView = MutableStateFlow<RouteView?>(null)
    val routeView: StateFlow<RouteView?> = _routeView.asStateFlow()
    private var routeJob: Job? = null

    fun setRouteQuery(q: String) { _routeQuery.value = q.replace('\n', ' ').take(40) }
    fun setRouteCo(co: Company?) { _routeCo.value = co }

    fun loadRoutes(force: Boolean = false) {
        if (_routes.value.loading) return
        if (!force && _routes.value.all.isNotEmpty() && _routes.value.error == null) return
        _routes.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            // The saved list is read off the UI thread, so opening the tab never waits on storage.
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { c.catalog.cached() }
                ?.let { saved -> if (_routes.value.all.isEmpty()) _routes.update { it.copy(all = saved) } }
            _routes.value = try {
                RoutesState(c.catalog.load(force))
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _routes.value.copy(loading = false, error = tr("Couldn't load the route list. Check your connection.", "無法載入路線列表，請檢查網絡連線。"))
            }
        }
    }

    fun openRoute(r: app.busarrivals.data.RouteInfo) {
        _routeView.value = RouteView(r)
        routeJob?.cancel()
        routeJob = viewModelScope.launch {
            val v = try {
                val stops = c.catalog.stopsOf(r)
                RouteView(r, stops, loading = false, error = if (stops.isEmpty()) tr("No stops listed for this direction", "此方向沒有巴士站資料") else null)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                RouteView(r, loading = false, error = tr("Couldn't load this route's stops. Check your connection.", "無法載入此路線的巴士站，請檢查網絡連線。"))
            }
            if (_routeView.value?.info?.key == r.key) _routeView.value = v
        }
    }

    fun closeRoute() {
        routeJob?.cancel()
        _routeView.value = null
    }

    /** Opens the bus page for a route chosen on the Routes tab, at one of its stops. */
    fun openRouteBus(r: app.busarrivals.data.RouteInfo, s: Stop) =
        openBus(s, RouteArrivals(r.co, r.route, r.dir, r.serviceType, r.dest, emptyList(), app.busarrivals.data.Names("", "")))

    /** Favourite a stop by its id along a route (the bus page's route list). */
    fun toggleFavStop(co: Company, id: String) {
        c.stops.find("${co.name}:$id")?.let { toggleFavStop(it) }
    }

    fun setForeground(v: Boolean) {
        // Back on screen: pick up the daily stop list if this process has outlived the last one.
        if (v && !foreground) c.stops.start()
        foreground = v
        // Count from now, not from when the app was left.
        if (v) _now.value = Instant.now()
        restartPolling()
    }

    /** A fix outside Hong Kong is ignored: nearby stops would be meaningless. */
    fun setLocation(p: LatLon?, recentre: Boolean = false) {
        if (p == null || !Geo.inHongKong(p)) {
            if (recentre) say(tr("You seem to be outside Hong Kong, so the map stays on Central", "你似乎不在香港，地圖會停留在中環"))
            return
        }
        _location.value = p
        if (recentre || !centredOnUser) {
            centredOnUser = true
            moveTo(p, if (recentre) HkMap.DEFAULT_ZOOM else null)
        }
    }

    /** The Home tab's map, centred close in on [s]. */
    fun showOnMap(s: Stop) {
        _mapPin.value = s.key
        moveTo(LatLon(s.lat, s.lon), 18.0)
        selectTab(Tab.Home)
    }

    fun setDestQuery(q: String) {
        _destQuery.value = q.replace('\n', ' ').take(40)
        loadDestLines()
    }

    /** Loads the stops of each route at this stop not loaded yet, six at a time; one that failed is retried after a minute. */
    private fun loadDestLines() {
        if (app.busarrivals.data.Destination.searchKey(_destQuery.value).isEmpty() || _stop.value == null) return
        val now = System.currentTimeMillis()
        val todo = _arrivals.value.rows.map { app.busarrivals.data.Destination.routeOf(it) }.distinctBy { it.key }.filter { r ->
            val lines = _destLines.value
            val failed = r.key in lines && lines[r.key] == null && now - (destFailedAt[r.key] ?: 0L) > 60_000
            (r.key !in lines || failed) && r.key !in _destPending.value
        }
        if (todo.isEmpty()) return
        _destPending.update { it + todo.map { r -> r.key } }
        todo.forEach { r ->
            viewModelScope.launch {
                val line = destGate.withPermit {
                    try { c.catalog.stopsOf(r).takeIf { it.isNotEmpty() } } catch (e: Exception) {
                        if (e is kotlinx.coroutines.CancellationException) throw e
                        null // matched on its destination
                    }
                }
                if (line == null) destFailedAt[r.key] = System.currentTimeMillis()
                _destLines.update { it + (r.key to line) }
                _destPending.update { it - r.key }
            }
        }
    }

    fun openStop(which: Stop) {
        // As now known: a favourite is saved as one company's stop, and may be shown as a stand both share.
        val s = c.stops.resolve(which)
        if (_mapPin.value != s.key) _mapPin.value = null
        if (_stop.value?.key != s.key) { _arrivals.value = StopArrivals(loading = true); _destQuery.value = "" }
        _stop.value = s
        viewModelScope.launch { c.settings.setStop(s) }
        selectTab(Tab.Stop)
    }

    /**
     * Opens a shared link's stop ("KMB:id"; null: a damaged link). The stop list may still be on its way, on a first
     * start all of it, so this waits for the stop to turn up.
     */
    fun openLink(key: String?) = viewModelScope.launch {
        val run = ++linkRun
        fun open(): Boolean {
            if (run != linkRun) return true
            openStop(key?.let(c.stops::find) ?: return false)
            return true
        }
        if (key != null) {
            c.stops.loadCached()
            if (open()) return@launch
            val watch = launch { c.stops.stops.collect { open() } }
            c.stops.start().join()
            watch.cancel()
            if (open()) return@launch
        }
        selectTab(Tab.Home)
        say(if (key != null && c.stops.stops.value.isEmpty()) tr("Couldn't open the stop. Check your connection.", "無法打開巴士站，請檢查網絡連線。")
            else tr("That link's stop couldn't be found", "找不到連結中的巴士站"))
    }

    /** Refreshes whatever the current tab shows, every 30 s, only while the app is on screen. */
    private fun restartPolling() {
        poll?.cancel()
        if (!foreground) return
        poll = viewModelScope.launch {
            while (isActive) {
                if (_bus.value != null) { refreshBus(); delay(REFRESH_MS); continue }
                when (_tab.value) {
                    Tab.Stop -> refreshStop()
                    Tab.Favourites -> refreshFavourites()
                    // No stops yet (a first start offline, say): keep trying; start() skips while one is running.
                    Tab.Home -> if (c.stops.stops.value.isEmpty()) c.stops.start() else checkLive()
                    else -> return@launch
                }
                delay(REFRESH_MS)
            }
        }
    }

    fun refresh() = viewModelScope.launch {
        if (_bus.value != null) { refreshBus(); return@launch }
        if (_tab.value == Tab.Routes) { _routeView.value?.let { openRoute(it.info) } ?: loadRoutes(force = true); return@launch }
        when (_tab.value) {
            Tab.Stop -> refreshStop()
            Tab.Favourites -> refreshFavourites()
            else -> { c.stops.refreshKmb(force = true) }
        }
    }

    private suspend fun load(s: Stop, previous: StopArrivals): StopArrivals = try {
        val etas = c.etas.arrivals(s)
        val now = Instant.now()
        _now.value = now
        StopArrivals(c.etas.withPartners(s, Arrivals.group(etas, now), now, etas), now, loading = false, error = null)
            .also { r -> c.scope.launch { c.arrivals.save(s.key, r.rows, now) } }
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        // Keep the last good times on screen; just say they couldn't be refreshed.
        previous.copy(loading = false, error = tr("Couldn't refresh. Check your connection.", "無法更新，請檢查網絡連線。"))
    }

    private var stopRun = 0

    private suspend fun refreshStop() {
        val s = _stop.value ?: return
        val run = ++stopRun
        // A later refresh, or another stop opened since, replaces this one: its answer is dropped.
        fun mine() = run == stopRun && _stop.value?.key == s.key
        _arrivals.update { it.copy(loading = true) }
        if (_arrivals.value.updatedAt == null) {
            // The last times saved for this stop show at once (marked as old) while fresh ones load, and stay if that fails.
            val saved = c.arrivals.load(s.key)
            if (!mine()) return
            saved?.let { (rows, at) -> _arrivals.value = StopArrivals(rows, at, loading = true) }
        }
        val result = load(s, _arrivals.value)
        if (mine()) { _arrivals.value = result; loadDestLines() }
    }

    private suspend fun refreshFavourites() {
        // A favourite bus needs its stop's times too, so fetch each stop once.
        // From storage, not the StateFlows: on a cold start those can still be empty when the first poll runs.
        val stopsNow = c.settings.favStops.first()
        val routesNow = c.settings.favRoutes.first()
        val wanted = (stopsNow + routesNow.map { it.stop }).distinctBy { it.key }
        _favArrivals.update { m -> m.filterKeys { k -> wanted.any { it.key == k } }.mapValues { it.value.copy(loading = true) } }
        kotlinx.coroutines.coroutineScope {
            wanted.forEach { f ->
                launch {
                    if (_favArrivals.value[f.key]?.updatedAt == null) c.arrivals.load(f.key)?.let { (rows, at) ->
                        // Only while there's nothing newer.
                        _favArrivals.update { if (it[f.key]?.updatedAt == null) it + (f.key to StopArrivals(rows, at, loading = true)) else it }
                    }
                    val r = load(f.toStop(), _favArrivals.value[f.key] ?: StopArrivals())
                    _favArrivals.update { it + (f.key to r) }
                }
            }
        }
        // The widget shows the same buses: give it these times rather than have it fetch them again.
        WidgetData.handOver(getApplication(), routesNow, _favArrivals.value, settings.value.lang)
    }

    fun setSort(s: ArrivalSort) = viewModelScope.launch { c.settings.setSort(s) }

    /**
     * Saved as a favourite under any of its keys: a stop merged from two (StopMerge), or a shared stand (StandMerge)
     * saved before the two companies' stops were shown as one.
     */
    private fun savedAs(s: Stop, saved: List<FavStop>): List<FavStop> {
        val shown = c.stops.find(s.key) ?: s
        return saved.filter { f -> f.key == s.key || (c.stops.find(f.key)?.key ?: f.key) == shown.key }
    }

    fun toggleFavStop(s: Stop) = viewModelScope.launch {
        val before = c.settings.favStops.first()
        val mine = savedAs(s, before)
        val added = mine.isEmpty()
        val changed = if (added) listOf(FavStop.of(s)) else mine
        changed.forEach { c.settings.toggleFavStop(it) }
        val undo = {
            viewModelScope.launch {
                if (added) changed.forEach { c.settings.toggleFavStop(it) }
                else c.settings.editFavStops { now -> Favourites.restored(before, now) { it.key } }
            }
            Unit
        }
        say(if (added) tr("Added ${s.name.of(settings.value.lang)} to favourites", "已收藏 ${s.name.of(settings.value.lang)}") else tr("Removed ${s.name.of(settings.value.lang)} from favourites", "已從收藏移除 ${s.name.of(settings.value.lang)}"), undo)
    }

    /**
     * The favourite buses saved for row [r] at [s]: its own, or at a shared stand one saved for the other company's
     * stop and direction before the two were shown as one (see RouteArrivals.answersFor).
     */
    fun savedRoutes(s: Stop, r: RouteArrivals, saved: List<FavRoute>): List<FavRoute> {
        val shown = (c.stops.find(s.key) ?: s).key
        return saved.filter { f -> (c.stops.find(f.stop.key)?.key ?: f.stop.key) == shown && r.answersFor(f.co, f.route, f.dir, f.serviceType) }
    }

    fun toggleFavRoute(s: Stop, r: RouteArrivals) = viewModelScope.launch {
        val before = c.settings.favRoutes.first()
        val mine = savedRoutes(s, r, before)
        val added = mine.isEmpty()
        val changed = if (added) listOf(FavRoute(r.co, r.route, r.dir, r.serviceType, r.dest, FavStop.of(c.stops.resolve(s).standOf(r.co)))) else mine
        changed.forEach { c.settings.toggleFavRoute(it) }
        val undo = {
            viewModelScope.launch {
                if (added) changed.forEach { c.settings.toggleFavRoute(it) }
                else c.settings.editFavRoutes { now -> Favourites.restored(before, now) { it.key } }
            }
            Unit
        }
        say(if (added) tr("Added route ${r.route} to favourites", "已收藏路線 ${r.route}") else tr("Removed route ${r.route} from favourites", "已從收藏移除路線 ${r.route}"), undo)
    }

    fun removeFavRoute(f: FavRoute) = viewModelScope.launch {
        val before = c.settings.favRoutes.first()
        c.settings.toggleFavRoute(f)
        say(tr("Removed route ${f.route} from favourites", "已從收藏移除路線 ${f.route}")) { viewModelScope.launch { c.settings.editFavRoutes { now -> Favourites.restored(before, now) { it.key } } } }
    }

    private fun shownKey(f: FavStop) = c.stops.find(f.key)?.key ?: f.key
    /** The favourite stops as listed: a shared stand saved under both companies is one row. */
    fun favStopRows(saved: List<FavStop>): List<FavStop> = Favourites.stopRows(saved, ::shownKey)
    fun moveFavStop(f: FavStop, by: Int) { viewModelScope.launch { c.settings.editFavStops { Favourites.moveStop(it, f.key, by, ::shownKey) } } }
    fun renameFavStop(f: FavStop, label: String) { viewModelScope.launch { c.settings.editFavStops { Favourites.labelStop(it, f.key, label, ::shownKey) } } }
    fun renameFavRoute(f: FavRoute, label: String) { viewModelScope.launch { c.settings.editFavRoutes { Favourites.labelRoute(it, f.key, label) } } }

    /** The stop for "CO:id", including merged-away ids. */
    fun findStop(key: String): Stop? = c.stops.find(key)

    /** Opens a favourite bus's page by its key: a tap on the widget. */
    fun openFavouriteBus(key: String) = viewModelScope.launch {
        val f = c.settings.favRoutes.first().firstOrNull { it.key == key } ?: return@launch selectTab(Tab.Favourites)
        selectTab(Tab.Favourites)
        openBus(c.stops.resolve(f.stop.toStop()), RouteArrivals(f.co, f.route, f.dir, f.serviceType, f.dest, emptyList(), Names("", "")))
    }

    /** The arrival alert being watched, if any (one at a time). */
    val alert: kotlinx.coroutines.flow.StateFlow<AlertRequest?> = AlertService.active

    /** Alert when the open bus is [minutes] away. Watches the first bus that's still further away than that. */
    fun setAlert(minutes: Int) {
        val d = _bus.value ?: return
        val now = Instant.now()
        val target = AlertLogic.pickTarget(d.row.times, now, minutes)
        if (target == null) {
            say(if (d.row.times.isEmpty()) tr("No times for this bus yet, so there's nothing to watch", "此路線暫時沒有到站時間，無法設定提醒")
            else tr("Every listed bus is already within $minutes min", "所有班次已在 $minutes 分鐘內到站"))
            return
        }
        AlertService.start(
            getApplication(),
            AlertRequest(c.stops.resolve(d.stop).standOf(d.row.co), d.row.co, d.row.route, d.row.dir, d.row.serviceType, d.row.dest, minutes, target.toEpochMilli()),
        )
        say(tr("We'll alert you when the ${AlertService.clock(target)} bus is $minutes min away", "${AlertService.clock(target)} 班次還有 $minutes 分鐘到站時會提醒你"))
    }

    fun cancelAlert() {
        AlertService.cancel(getApplication())
        say(tr("Alert cancelled", "已取消提醒"))
    }

    /** Opens a bus page from an alert notification. */
    fun openAlertBus(stopKey: String, route: String, dir: String, serviceType: Int, co: Company? = null) = viewModelScope.launch {
        c.stops.loadCached()
        val s = c.stops.find(stopKey) ?: return@launch
        if (_bus.value == null) selectTab(Tab.Stop)
        // A shared stand has both companies' buses: the alert says whose (older alerts didn't, and were the stop's).
        openBus(s, RouteArrivals(co ?: s.co, route, dir, serviceType, Names("", ""), emptyList(), Names("", "")))
    }

    fun messageShown() { _message.value = null }

    fun retryStops() = viewModelScope.launch {
        launch { c.stops.refreshKmb(force = true) }
        launch { c.stops.buildCtbIndex(force = false) }
    }

    fun setTheme(v: ThemeMode) = viewModelScope.launch { c.settings.setTheme(v) }
    fun setDynamic(v: Boolean) = viewModelScope.launch { c.settings.setDynamic(v) }
    fun setLang(v: Lang) = viewModelScope.launch { c.settings.setLang(v) }
    fun setUiLang(v: app.busarrivals.UiLang) = viewModelScope.launch { c.settings.setUiLang(v) }
    fun setAutoUpdate(v: Boolean) = viewModelScope.launch { c.settings.setAutoUpdate(v) }
    fun checkForUpdate() { viewModelScope.launch { c.updater.check() } }
    fun installUpdate(info: UpdateInfo) { viewModelScope.launch { c.updater.downloadAndInstall(info) } }

    companion object {
        const val REFRESH_MS = 30_000L
    }
}
