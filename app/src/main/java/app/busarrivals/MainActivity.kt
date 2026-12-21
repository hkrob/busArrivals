package app.busarrivals

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.location.LocationManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LifecycleEventEffect
import app.busarrivals.data.ArrivalSort
import app.busarrivals.data.Company
import app.busarrivals.data.FavRoute
import app.busarrivals.data.FavStop
import app.busarrivals.data.Geo
import app.busarrivals.data.IndexState
import app.busarrivals.data.Lang
import app.busarrivals.data.LatLon
import app.busarrivals.data.RouteArrivals
import app.busarrivals.data.Stop
import app.busarrivals.data.ThemeMode
import app.busarrivals.ui.AboutActions
import app.busarrivals.ui.greeting
import app.busarrivals.ui.Refreshable
import app.busarrivals.ui.LiveLevel
import app.busarrivals.ui.liveStatus
import app.busarrivals.ui.stopsUpdatedLabel
import app.busarrivals.ui.AboutContent
import app.busarrivals.ui.AboutUi
import app.busarrivals.ui.BusMap
import app.busarrivals.ui.FavouritesActions
import app.busarrivals.ui.FavouritesContent
import app.busarrivals.ui.FavouritesUi
import app.busarrivals.ui.HkMap
import app.busarrivals.ui.HomeActions
import app.busarrivals.ui.HomeContent
import app.busarrivals.ui.HomeUi
import app.busarrivals.ui.StopActions
import app.busarrivals.ui.StopContent
import app.busarrivals.ui.StopUi
import app.busarrivals.ui.TopBar
import app.busarrivals.ui.theme.BusTheme
import app.busarrivals.ui.theme.Pal
import app.busarrivals.ui.theme.resolveDark
import app.busarrivals.update.UpdateInfo
import app.busarrivals.update.UpdateState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.text.NumberFormat

private fun plural(n: Int, one: String, many: String = one + "s", zh: String) = "$n " + tr(if (n == 1) one else many, zh)

class MainActivity : ComponentActivity() {
    companion object {
        const val EXTRA_UPDATE = "open_update"
    }

    private val vm: MainViewModel by viewModels {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                // One synchronous DataStore read so the first frame has the right theme, not a flash of defaults.
                val initial = runBlocking { container.settings.settings.first() }
                return MainViewModel(application, initial) as T
            }
        }
    }

    /** Set once the permission launcher exists (inside setContent). */
    private var setAlertAction: (Int) -> Unit = {}

    private fun openRequestedUpdate(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_UPDATE, false) != true) return
        intent.removeExtra(EXTRA_UPDATE)
        if (vm.updateState.value !is UpdateState.Available) vm.checkForUpdate()
        vm.selectTab(Tab.About)
    }

    /** A tap on the widget: busarrivals://bus/<favourite key>, or busarrivals://favourites. */
    private fun openFromWidget(intent: Intent?) {
        val uri = intent?.data ?: return
        // A shared stop's link: https://bus.robcloud.org/stop/KMB/<id> (the manifest lets no other address through).
        if (uri.scheme == "https") { intent.data = null; vm.openLink(app.busarrivals.data.StopLink.key(uri.path)); return }
        if (uri.scheme != "busarrivals") return
        intent.data = null
        when (uri.host) {
            "bus" -> uri.lastPathSegment?.let { vm.openFavouriteBus(it) }
            "favourites" -> vm.selectTab(Tab.Favourites)
            "alert" -> {
                val stop = uri.getQueryParameter("stop") ?: return
                val route = uri.getQueryParameter("route") ?: return
                vm.openAlertBus(stop, route, uri.getQueryParameter("dir") ?: "O", uri.getQueryParameter("st")?.toIntOrNull() ?: 1,
                    uri.getQueryParameter("co")?.let { c -> app.busarrivals.data.Company.entries.firstOrNull { it.name == c } })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openRequestedUpdate(intent)
        openFromWidget(intent)
    }

    /** Whether location is allowed, as state: Home offers it until it is. */
    private var locationGranted by androidx.compose.runtime.mutableStateOf(false)

    private fun hasLocationPermission() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** A quick last-known fix first, then a fresh one. No Google Play services needed. */
    @SuppressLint("MissingPermission")
    private fun fetchLocation(recentre: Boolean) {
        if (!hasLocationPermission()) return
        val lm = getSystemService(LOCATION_SERVICE) as LocationManager
        val providers = lm.getProviders(true)
        if (providers.isEmpty()) {
            if (recentre) vm.say(tr("Location is turned off", "定位服務已關閉"))
            return
        }
        providers.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }?.let {
            vm.setLocation(LatLon(it.latitude, it.longitude), recentre)
        }
        val provider = when {
            android.os.Build.VERSION.SDK_INT >= 31 && LocationManager.FUSED_PROVIDER in providers -> LocationManager.FUSED_PROVIDER
            LocationManager.NETWORK_PROVIDER in providers -> LocationManager.NETWORK_PROVIDER
            else -> providers.first()
        }
        runCatching {
            LocationManagerCompat.getCurrentLocation(lm, provider, null as android.os.CancellationSignal?, ContextCompat.getMainExecutor(this), androidx.core.util.Consumer<android.location.Location?> { loc ->
                if (loc != null) vm.setLocation(LatLon(loc.latitude, loc.longitude), recentre)
                else if (recentre && vm.location.value == null) vm.say(tr("Couldn't find your location", "找不到你的位置"))
            })
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        HkMap.configure(applicationContext, vm.currentVersion)
        openRequestedUpdate(intent)
        if (savedInstanceState == null) openFromWidget(intent)
        setContent {
            val settings by vm.settings.collectAsState()
            val dark = resolveDark(settings.theme)
            DisposableEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
                    navigationBarStyle = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
                )
                onDispose {}
            }
            val recentreAfterGrant = remember { booleanArrayOf(false) }
            val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
                locationGranted = hasLocationPermission()
                if (granted.values.any { it }) fetchLocation(recentre = true)
                else if (recentreAfterGrant[0]) vm.say(tr("Without location, the map starts in Central", "沒有定位，地圖會從中環開始"))
            }
            // Alerts need notifications: asked for when the bell is first used, then the alert is set.
            val pendingAlert = remember { intArrayOf(0) }
            val notifyPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
                if (ok) vm.setAlert(pendingAlert[0])
                else vm.say(tr("Allow notifications to get arrival alerts", "請允許通知以接收到站提醒"))
            }
            setAlertAction = { minutes ->
                if (app.busarrivals.alert.AlertService.canPost(this)) vm.setAlert(minutes)
                else { pendingAlert[0] = minutes; notifyPermission.launch(Manifest.permission.POST_NOTIFICATIONS) }
            }
            val askLocation = {
                locationPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            }
            // Location is offered on Home (and by the locate button) rather than asked for at launch.
            LaunchedEffect(Unit) { if (hasLocationPermission()) fetchLocation(recentre = false) }
            LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { container.updater.recheckPermission(); locationGranted = hasLocationPermission() }
            LifecycleEventEffect(Lifecycle.Event.ON_START) { container.updater.visible = true; vm.setForeground(true) }
            LifecycleEventEffect(Lifecycle.Event.ON_STOP) { container.updater.visible = false; vm.setForeground(false) }

            // Messages appear as a snackbar above the bottom bar, with Undo where there's something to undo.
            val message by vm.message.collectAsState()
            val snackbar = remember { androidx.compose.material3.SnackbarHostState() }
            LaunchedEffect(message) {
                val note = message ?: return@LaunchedEffect
                // Cleared only once shown: clearing first would change this effect's key and cancel the snackbar.
                // A newer message does cancel it, which is right: the newest one shows.
                snackbar.currentSnackbarData?.dismiss()
                val result = snackbar.showSnackbar(
                    note.text, actionLabel = if (note.undo != null) tr("Undo", "復原") else null,
                    duration = androidx.compose.material3.SnackbarDuration.Short,
                )
                if (result == androidx.compose.material3.SnackbarResult.ActionPerformed) note.undo?.invoke()
                vm.messageShown()
            }

            // The app's language: everything below is rebuilt when it changes.
            app.busarrivals.Tr.apply(settings.uiLang)
            androidx.compose.runtime.key(app.busarrivals.Tr.zh) {
            BusTheme(settings.theme, settings.dynamicColor) {
                val tab by vm.tab.collectAsState()
                val bus by vm.bus.collectAsState()
                // Back closes the bus page, then steps towards Home before it leaves the app.
                val routeView by vm.routeView.collectAsState()
                BackHandler(enabled = tab != Tab.Home || bus != null) {
                    when {
                        bus != null -> vm.closeBus()
                        tab == Tab.Routes && routeView != null -> vm.closeRoute()
                        else -> vm.selectTab(Tab.Home)
                    }
                }
                androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize().background(Pal.current.bg), contentAlignment = Alignment.TopCenter) {
                    val landscape = maxWidth > maxHeight
                    androidx.compose.foundation.layout.Row(Modifier.fillMaxHeight().widthIn(max = if (landscape) 1100.dp else 640.dp).fillMaxWidth().statusBarsPadding().navigationBarsPadding()) {
                    if (landscape) app.busarrivals.ui.SideNav(tab, vm::selectTab)
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                    val saved = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
                    val lastBus = remember { androidx.compose.runtime.mutableStateOf(bus) }
                    if (bus != null) lastBus.value = bus
                    Box(Modifier.weight(1f)) {
                    // Opening a bus slides its page in over the tab; changing tabs cross-fades.
                    androidx.compose.animation.AnimatedContent(
                        targetState = bus?.let { "bus" } ?: tab.name,
                        transitionSpec = {
                            val fade = androidx.compose.animation.core.tween<Float>(180)
                            if (targetState == "bus") {
                                (androidx.compose.animation.slideInHorizontally(androidx.compose.animation.core.tween(240)) { it / 5 } + androidx.compose.animation.fadeIn(fade)) togetherWith androidx.compose.animation.fadeOut(fade)
                            } else if (initialState == "bus") {
                                androidx.compose.animation.fadeIn(fade) togetherWith (androidx.compose.animation.slideOutHorizontally(androidx.compose.animation.core.tween(240)) { it / 5 } + androidx.compose.animation.fadeOut(fade))
                            } else {
                                androidx.compose.animation.fadeIn(fade) togetherWith androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(120))
                            }
                        },
                        label = "screen",
                    ) { screen ->
                        // While the bus page slides out, keep drawing the bus it showed.
                        val openBus = if (screen == "bus") (bus ?: lastBus.value) else null
                        if (openBus != null) {
                            val favRoutes by vm.favRoutes.collectAsState()
                            val favStopsNow by vm.favStops.collectAsState()
                            val alertNow by vm.alert.collectAsState()
                            val allStops by vm.stops.collectAsState()
                            // Every id of each favourite stop: the route list names stops by whichever id the route uses.
                            val favStopKeys = remember(favStopsNow, allStops) {
                                favStopsNow.flatMap { f -> vm.findStop(f.key)?.keys ?: listOf(f.key) }.toSet()
                            }
                            val settings by vm.settings.collectAsState()
                            val now by vm.now.collectAsState()
                            Refreshable({ vm.refresh() }) {
                            app.busarrivals.ui.BusContent(
                                app.busarrivals.ui.BusUi(
                                    openBus, settings.lang, now, vm.savedRoutes(openBus.stop, openBus.row, favRoutes).isNotEmpty(), favStopKeys,
                                    alert = alertNow?.takeIf { (vm.findStop(it.stop.key)?.let { s -> it.copy(stop = s) } ?: it).sameBus(vm.findStop(openBus.stop.key)?.key ?: openBus.stop.key, openBus.row.co, openBus.row.route, openBus.row.dir, openBus.row.serviceType) },
                                ),
                                object : app.busarrivals.ui.BusActions {
                                    override fun back() = vm.closeBus()
                                    override fun refresh() { vm.refresh() }
                                    override fun toggleFavourite() { vm.toggleFavRoute(openBus.stop, openBus.row) }
                                    override fun toggleStop(s: app.busarrivals.data.RouteStop) { vm.toggleFavStop(openBus.row.co, s.id) }
                                    override fun setAlert(minutes: Int) = setAlertAction(minutes)
                                    override fun cancelAlert() = vm.cancelAlert()
                                    override fun showOnMap() {
                                        val s = vm.findStop(openBus.stop.key) ?: openBus.stop
                                        vm.closeBus()
                                        vm.showOnMap(s)
                                    }
                                    override fun openInGoogleMaps() { openGoogleMaps(vm.findStop(openBus.stop.key) ?: openBus.stop) }
                                    override fun openStopInGoogleMaps(s: app.busarrivals.data.RouteStop) {
                                        vm.findStop("${openBus.row.co.name}:${s.id}")?.let { openGoogleMaps(it) }
                                    }
                                    override fun showStopOnMap(s: app.busarrivals.data.RouteStop) {
                                        val st = vm.findStop("${openBus.row.co.name}:${s.id}") ?: return
                                        vm.closeBus()
                                        vm.showOnMap(st)
                                    }
                                },
                                map = { mod -> app.busarrivals.ui.StopMap(openBus.stop, vm.location.collectAsState().value, dark, settings.lang, Pal.current.accent, mod) },
                                stopMap = { rs ->
                                    vm.findStop("${openBus.row.co.name}:${rs.id}")?.let { st ->
                                        { mod -> app.busarrivals.ui.StopMap(st, vm.location.collectAsState().value, dark, settings.lang, Pal.current.accent, mod) }
                                    }
                                },
                            )
                            }
                        } else {
                            // Coming back from a bus or another tab, a list is where it was left; another stop starts at its top.
                            saved.SaveableStateProvider(screen) {
                                androidx.compose.runtime.key(if (screen == Tab.Stop.name) vm.stop.collectAsState().value?.key else null) {
                                    Screens(Tab.valueOf(screen.takeIf { it != "bus" } ?: tab.name), dark, askLocation = { recentreAfterGrant[0] = true; askLocation() })
                                }
                            }
                        }
                    }
                    androidx.compose.material3.SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
                    }
                    // Always there, the bus page included: a tab closes the bus page and goes to that tab.
                    if (!landscape) app.busarrivals.ui.BottomNav(tab, vm::selectTab)
                    }
                    }
                }
            }
            }
        }
    }

    @Composable
    private fun Screens(tab: Tab, dark: Boolean, askLocation: () -> Unit) {
        val settings by vm.settings.collectAsState()
        val favStops by vm.favStops.collectAsState()
        val favRoutes by vm.favRoutes.collectAsState()
        val stopList by vm.stops.collectAsState()
        // Every key of each favourite's stop as now shown: a favourite saved under a KMB id marks the shared stand too.
        val favKeys = remember(favStops, stopList) { favStops.flatMap { vm.findStop(it.key)?.keys.orEmpty() + it.key }.toSet() }
        val now by vm.now.collectAsState()
        val lang = settings.lang
        val index by vm.indexState.collectAsState()
        val kmbError by vm.kmbError.collectAsState()
        val stops by vm.stops.collectAsState()
        val stopsUpdatedAt by vm.stopsUpdatedAt.collectAsState()
        val live by vm.live.collectAsState()
        val online by vm.online.collectAsState()
        val (liveText, liveLevel) = liveStatus(live, now)
        val arrivals by vm.arrivals.collectAsState()
        val update by vm.updateState.collectAsState()
        val pal = Pal.current
        val openStop by vm.stop.collectAsState()
        val favTimes by vm.favArrivals.collectAsState()

        val (status, color) = when (tab) {
            Tab.Home -> when {
                kmbError != null && stops.isEmpty() && !online -> tr("Offline · bus stops will load once you're online", "離線 · 連線後會載入巴士站") to pal.negative
                kmbError != null -> kmbError!! + tr(" · trying again", " · 正在重試") to pal.negative
                index is IndexState.Building -> (index as IndexState.Building).let { b ->
                    (if (b.total > 0) tr("Loading Citybus stops ", "正在載入城巴巴士站 ") + "${b.done * 100 / b.total}%" else tr("Loading Citybus stops…", "正在載入城巴巴士站…")) to pal.warning
                }
                index is IndexState.Failed -> (index as IndexState.Failed).message to pal.warning
                stops.isEmpty() -> tr("Loading bus stops…", "正在載入巴士站…") to pal.warning
                else -> greeting(now) to when (liveLevel) {
                    LiveLevel.Live -> pal.positive
                    LiveLevel.Down -> pal.negative
                    else -> pal.warning
                }
            }
            Tab.Stop -> when {
                openStop == null -> tr("Choose a stop to see its buses", "選擇巴士站以查看班次") to pal.accent
                else -> app.busarrivals.ui.stopStatus(arrivals.error, arrivals.updatedAt, online, now).let { (text, level) ->
                    text to when (level) { LiveLevel.Live -> pal.positive; LiveLevel.Down -> pal.negative; else -> pal.warning }
                }
            }
            Tab.Routes -> {
                val rs by vm.routes.collectAsState()
                when {
                    rs.loading && rs.all.isEmpty() -> tr("Loading routes…", "正在載入路線…") to pal.warning
                    rs.error != null -> (if (rs.all.isEmpty()) rs.error!! else tr("Offline · saved route list", "離線 · 已儲存的路線列表")) to pal.negative
                    else -> NumberFormat.getIntegerInstance().format(rs.all.map { it.co to it.route }.distinct().size) + tr(" routes · KMB + Citybus", " 條路線 · 九巴 + 城巴") to pal.positive
                }
            }
            Tab.Favourites -> app.busarrivals.ui.favouritesProblem(favTimes.values, online, now)?.let { it to pal.negative } ?: "${plural(favStops.size, "stop", zh = "個巴士站")} · ${plural(favRoutes.size, "bus", "buses", zh = "條路線")}" to pal.accent
            Tab.About -> tr("Version ", "版本 ") + vm.currentVersion to (if (update is UpdateState.Available) pal.warning else pal.positive)
        }
        val header: @Composable () -> Unit = {
            Column {
                // Home, once the stops are in: a greeting over whether the live arrival times are current.
                val homeReady = tab == Tab.Home && kmbError == null && index !is IndexState.Building && index !is IndexState.Failed && stops.isNotEmpty()
                val detail = if (homeReady) liveText else null
                // Amber means a problem here (some feeds down, times not current, Citybus stops failed), not just loading: show "!".
                val mark = when {
                    homeReady && liveLevel == LiveLevel.Down -> app.busarrivals.ui.StatusMark.Error
                    homeReady && (liveLevel == LiveLevel.Partial || liveLevel == LiveLevel.Stale) -> app.busarrivals.ui.StatusMark.Warning
                    tab == Tab.Home && kmbError == null && index is IndexState.Failed -> app.busarrivals.ui.StatusMark.Warning
                    else -> null
                }
                TopBar(status, color, onRefresh = if (tab == Tab.Stop || tab == Tab.Favourites || tab == Tab.Routes) ({ vm.refresh() }) else null, detail = detail, mark = mark)
                // A stop's own name is the title of its page.
                if (tab != Tab.Stop || openStop == null) app.busarrivals.ui.TabTitle(tab)
            }
        }

        when (tab) {
            Tab.Home -> {
                val me by vm.location.collectAsState()
                val camera by vm.camera.collectAsState()
                val move by vm.move.collectAsState()
                val from = me ?: camera.center
                val nearby = remember(stops, from.lat, from.lon) { Geo.nearest(stops, from, 8) }
                HomeContent(
                    HomeUi(nearby, me != null, favKeys, lang, camera.zoom < HkMap.MIN_STOP_ZOOM, me != null, stops.isEmpty(), offline = !online, offerLocation = !locationGranted),
                    object : HomeActions {
                        override fun open(s: Stop) = vm.openStop(s)
                        override fun toggleFavourite(s: Stop) { vm.toggleFavStop(s) }
                        override fun locate() {
                            if (hasLocationPermission()) fetchLocation(recentre = true) else askLocation()
                        }
                    },
                    header,
                ) { mod ->
                    BusMap(
                        stops, favKeys, me, camera, move, dark, lang, pal.accent,
                        onCamera = vm::setCamera, onTap = vm::openStop, onLongPress = { vm.toggleFavStop(it) }, modifier = mod,
                        highlight = vm.mapPin.collectAsState().value,
                    )
                }
            }
            Tab.Stop -> {
                val stop by vm.stop.collectAsState()
                val destQuery by vm.destQuery.collectAsState()
                val destLines by vm.destLines.collectAsState()
                val destPending by vm.destPending.collectAsState()
                val me by vm.location.collectAsState()
                val s = stop
                Refreshable({ vm.refresh() }) {
                StopContent(
                    StopUi(
                        stop = s, lang = lang, arrivals = arrivals, sort = settings.sort, now = now,
                        isFavourite = s != null && s.key in favKeys,
                        favRouteKeys = favRoutes.map { it.key }.toSet(),
                        isFavRoute = { r -> s != null && vm.savedRoutes(s, r, favRoutes).isNotEmpty() },
                        distance = if (s != null && me != null) Geo.metres(me!!, s) else null,
                        waitingForIndex = s?.co == Company.CTB && index !is IndexState.Ready,
                        destQuery = destQuery, destLines = destLines, destLoading = arrivals.rows.any { app.busarrivals.data.Destination.routeOf(it).key in destPending },
                    ),
                    object : StopActions {
                        override fun setSort(s: ArrivalSort) { vm.setSort(s) }
                        override fun retry() { vm.refresh() }
                        override fun setDestQuery(q: String) { vm.setDestQuery(q) }
                        override fun toggleFavStop() { stop?.let { vm.toggleFavStop(it) } }
                        override fun toggleFavRoute(r: RouteArrivals) { stop?.let { vm.toggleFavRoute(it, r) } }
                        override fun openBus(r: RouteArrivals) { stop?.let { vm.openBus(it, r) } }
                        override fun goHome() = vm.selectTab(Tab.Home)
                        override fun showOnMap() { stop?.let { vm.showOnMap(it) } }
                        override fun openInGoogleMaps() { stop?.let { openGoogleMaps(it) } }
                        override fun share() { stop?.let { shareStop(it, it.name.of(lang)) } }
                    },
                    header,
                    map = s?.let { st -> { mod -> app.busarrivals.ui.StopMap(st, me, dark, lang, pal.accent, mod) } },
                )
                }
            }
            Tab.Routes -> {
                val rs by vm.routes.collectAsState()
                val query by vm.routeQuery.collectAsState()
                val co by vm.routeCo.collectAsState()
                val open by vm.routeView.collectAsState()
                app.busarrivals.ui.RoutesContent(
                    app.busarrivals.ui.RoutesUi(rs, query, co, lang, open, favKeys, vm.stops.collectAsState().value, vm.location.collectAsState().value),
                    object : app.busarrivals.ui.RoutesActions {
                        override fun setQuery(q: String) = vm.setRouteQuery(q)
                        override fun setCompany(co: Company?) = vm.setRouteCo(co)
                        override fun openRoute(r: app.busarrivals.data.RouteInfo) = vm.openRoute(r)
                        override fun closeRoute() = vm.closeRoute()
                        override fun openBus(r: app.busarrivals.data.RouteInfo, s: Stop) = vm.openRouteBus(r, s)
                        override fun toggleFavStop(s: Stop) { vm.toggleFavStop(s) }
                        override fun openStop(s: Stop) = vm.openStop(s)
                        override fun retry() = vm.loadRoutes(force = true)
                    },
                    header,
                )
            }
            Tab.Favourites -> {
                val favArrivals by vm.favArrivals.collectAsState()
                Refreshable({ vm.refresh() }) {
                FavouritesContent(
                    FavouritesUi(vm.favStopRows(favStops), favRoutes, favArrivals, lang, now, shown = { vm.findStop(it.key) ?: it.toStop() }, editing = vm.favEditing.collectAsState().value),
                    object : FavouritesActions {
                        override fun openStop(s: FavStop) = vm.openStop(s.toStop())
                        override fun openBus(f: FavRoute, r: RouteArrivals) = vm.openBus(f.stop.toStop(), r)
                        override fun removeStop(s: FavStop) { vm.toggleFavStop(s.toStop()) }
                        override fun removeRoute(r: FavRoute) { vm.removeFavRoute(r) }
                        override fun setEditing(v: Boolean) = vm.setFavEditing(v)
                        override fun moveStop(s: FavStop, by: Int) = vm.moveFavStop(s, by)
                        override fun renameStop(s: FavStop, label: String) = vm.renameFavStop(s, label)
                        override fun renameRoute(r: FavRoute, label: String) = vm.renameFavRoute(r, label)
                        override fun goHome() = vm.selectTab(Tab.Home)
                    },
                    header,
                )
                }
            }
            Tab.About -> {
                val releases = remember { app.busarrivals.about.Changelog.load(this) }
                val feedback = app.busarrivals.ui.FeedbackDetails.current(vm.currentVersion, "${settings.uiLang.name} (${if (app.busarrivals.Tr.zh) "Chinese" else "English"}), stop names ${settings.lang.name}")
                AboutContent(
                    AboutUi(vm.currentVersion, releases, settings, update,
                        stopList = if (stops.isEmpty()) null else NumberFormat.getIntegerInstance().format(stops.size) + tr(" stops · ", " 個巴士站 · ") +
                            (stopsUpdatedAt?.let { stopsUpdatedLabel(java.time.Instant.ofEpochMilli(it), now) } ?: tr("saved on this phone", "已儲存在此手機")),
                        feedback = feedback),
                    object : AboutActions {
                        override fun setTheme(t: ThemeMode) { vm.setTheme(t) }
                        override fun setDynamic(v: Boolean) { vm.setDynamic(v) }
                        override fun setLang(l: Lang) { vm.setLang(l) }
                        override fun setUiLang(l: app.busarrivals.UiLang) { vm.setUiLang(l) }
                        override fun setAutoUpdate(v: Boolean) { vm.setAutoUpdate(v) }
                        override fun checkForUpdate() = vm.checkForUpdate()
                        override fun install(info: UpdateInfo) = vm.installUpdate(info)
                        override fun allowInstalls() {
                            runCatching {
                                startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, android.net.Uri.parse("package:$packageName")))
                            }
                        }
                        override fun open(url: String) {
                            runCatching { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))) }
                        }
                        override fun sendFeedback(message: String) {
                            val to = app.busarrivals.ui.FEEDBACK_EMAIL
                            val mail = app.busarrivals.ui.feedbackIntent(message, feedback)
                            try {
                                startActivity(mail)
                            } catch (_: android.content.ActivityNotFoundException) {
                                // No email app: keep the text so it isn't lost, and say where to send it.
                                getSystemService(android.content.ClipboardManager::class.java)
                                    ?.setPrimaryClip(android.content.ClipData.newPlainText("Feedback", mail.getStringExtra(Intent.EXTRA_TEXT)))
                                vm.say(tr("No email app found. Your feedback is copied; send it to $to", "找不到電郵應用程式。你的意見已複製，請寄到 $to"))
                            }
                        }
                    },
                    header,
                )
            }
        }
    }

    /** The stop in Google Maps: its app if installed (it opens google.com/maps links), otherwise the browser. */
    private fun shareStop(s: Stop, name: String) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, name)
            .putExtra(Intent.EXTRA_TEXT, name + "\n" + app.busarrivals.data.StopLink.of(s))
        runCatching { startActivity(Intent.createChooser(send, null)) }
    }

    private fun openGoogleMaps(s: Stop) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(app.busarrivals.data.Geo.googleMapsUrl(s.lat, s.lon)))) }
    }
}
