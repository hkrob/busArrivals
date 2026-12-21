package app.busarrivals

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.material3.Text
import app.busarrivals.about.Release
import app.busarrivals.data.ArrivalSort
import app.busarrivals.BusDetail
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import app.busarrivals.data.Company
import app.busarrivals.data.FavRoute
import app.busarrivals.data.FavStop
import app.busarrivals.data.Lang
import app.busarrivals.data.Names
import app.busarrivals.data.RouteArrivals
import app.busarrivals.data.Settings
import app.busarrivals.data.Stop
import app.busarrivals.data.ThemeMode
import app.busarrivals.ui.AboutActions
import app.busarrivals.ui.AboutContent
import app.busarrivals.ui.AboutUi
import app.busarrivals.ui.FavouritesActions
import app.busarrivals.ui.FavouritesContent
import app.busarrivals.ui.FavouritesUi
import app.busarrivals.ui.HomeActions
import app.busarrivals.ui.HomeContent
import app.busarrivals.ui.HomeUi
import app.busarrivals.ui.StopActions
import app.busarrivals.ui.StopContent
import app.busarrivals.ui.StopUi
import app.busarrivals.ui.TabTitle
import app.busarrivals.ui.TopBar
import app.busarrivals.ui.theme.BusTheme
import app.busarrivals.ui.theme.Pal
import app.busarrivals.update.UpdateInfo
import app.busarrivals.update.UpdateState
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Instant
import java.time.OffsetDateTime

/** Headless renders of each tab with sample data (not live times). Written to app/build/screens/. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w412dp-h915dp-port-xxhdpi")
class ScreensTest {
    @get:Rule val rule = createComposeRule()

    private val now: Instant = OffsetDateTime.parse("2026-11-27T14:45:00+08:00").toInstant()
    private fun at(min: Long) = now.plusSeconds(min * 60 + 20)

    private val starFerry = Stop(Company.KMB, "AB12", Names("STAR FERRY BUS TERMINUS", "尖沙咀碼頭巴士總站"), 22.2939, 114.1686)
    private val exchange = Stop(Company.CTB, "001027", Names("Exchange Square Bus Terminus", "交易廣場巴士總站"), 22.2840, 114.1585)
    private val nearby = listOf(
        starFerry to 85.0,
        Stop(Company.KMB, "AB13", Names("Salisbury Road", "梳士巴利道"), 22.2950, 114.1700) to 160.0,
        Stop(Company.CTB, "002001", Names("Tsim Sha Tsui East (Mody Road)", "尖東(麼地道)"), 22.2970, 114.1750) to 340.0,
        Stop(Company.KMB, "AB14", Names("CANTON ROAD", "廣東道"), 22.2960, 114.1690) to 410.0,
    )
    private fun row(route: String, dest: String, vararg mins: Long, co: Company = Company.KMB, dir: String = "O", rmk: String = "") =
        RouteArrivals(co, route, dir, 1, Names(dest, dest), mins.map { at(it) }, Names(rmk, rmk))
    private val rows = listOf(
        row("1", "Chuk Yuen Estate", 3, 14, 27),
        row("2", "Cheung Sha Wan", 0, 9),
        row("5C", "Tsz Wan Shan (Central)", 7, 19, 31),
        row("6", "Lai Chi Kok", 12),
        row("8", "Kowloon Station", 22, 41),
        row("N216", "Yau Tong", rmk = "Night service from 00:30"),
    )

    @Composable
    private fun Header(tab: Tab, status: String, detail: String? = null) = Column {
        TopBar(status, Pal.current.positive, onRefresh = if (tab == Tab.Stop || tab == Tab.Favourites) ({}) else null, detail = detail)
        TabTitle(tab)
    }

    private fun shot(name: String) {
        File("build/screens").mkdirs()
        rule.onRoot().captureRoboImage("build/screens/$name.png")
    }

    private val noStop = object : StopActions {
        val log = mutableListOf<String>()
        override fun setSort(s: ArrivalSort) { log += "sort $s" }
        override fun toggleFavStop() { log += "fav stop" }
        override fun toggleFavRoute(r: RouteArrivals) { log += "fav ${r.route}" }
        override fun openBus(r: RouteArrivals) { log += "bus ${r.route}" }
        override fun goHome() { log += "home" }
        override fun showOnMap() { log += "map" }
    }

    @Test fun stopTabListsNextBusFirstAndLongPressFavouritesARoute() {
        rule.setContent {
            BusTheme(ThemeMode.Light, false) {
                Box(Modifier.fillMaxSize().background(Pal.current.bg)) {
                    StopContent(
                        StopUi(starFerry, Lang.En, StopArrivals(rows, now), ArrivalSort.Next, now, isFavourite = true,
                            favRouteKeys = setOf(rows[2].favKey(starFerry.key)), distance = 85.0),
                        noStop,
                        { Header(Tab.Stop, "Live · updated 14:45:00") },
                    ) { mod -> Box(mod.background(Color(0xFFDDE5EC)), contentAlignment = Alignment.Center) { Text("map", color = Color.Gray) } }
                }
            }
        }
        rule.onNodeWithText("Star Ferry Bus Terminus").assertExists()
        shot("stop")
        rule.onNodeWithText("→ Lai Chi Kok").performTouchInput { longClick() }
        rule.onNodeWithText("Route").performClick()
        rule.onNodeWithText("\u2192 Chuk Yuen Estate").performClick()
        rule.onNodeWithContentDescription("Map showing where this stop is").performClick()
        assertEquals(listOf("fav 6", "sort Route", "bus 1", "map"), noStop.log)
    }

    @Test fun stopTabWhileLoadingShowsPlaceholderRows() {
        rule.setContent {
            BusTheme(ThemeMode.Light, false) {
                Box(Modifier.fillMaxSize().background(Pal.current.bg)) {
                    StopContent(
                        StopUi(starFerry, Lang.En, StopArrivals(loading = true), ArrivalSort.Next, now, false, emptySet(), null),
                        noStop,
                        { Header(Tab.Stop, "Updating…") },
                    ) { mod -> Box(mod.background(Color(0xFFDDE5EC))) }
                }
            }
        }
        rule.onNodeWithContentDescription("Loading").assertExists()
        shot("stop-loading")
    }

    @Test fun stopTabThatCouldNotLoadOffersTryAgain() {
        val log = mutableListOf<String>()
        rule.setContent {
            BusTheme(ThemeMode.Light, false) {
                Box(Modifier.fillMaxSize().background(Pal.current.bg)) {
                    StopContent(
                        StopUi(starFerry, Lang.En, StopArrivals(error = "x"), ArrivalSort.Next, now, false, emptySet(), null),
                        object : StopActions by noStop { override fun retry() { log += "retry" } },
                        { Header(Tab.Stop, "Couldn't load the times") },
                    )
                }
            }
        }
        rule.onNodeWithText("Try again").performClick()
        assertEquals(listOf("retry"), log)
        shot("stop-error")
    }

    @Test fun stopTabDoesNotCallABusThatHasGoneDue() {
        rule.setContent {
            BusTheme(ThemeMode.Light, false) {
                StopContent(
                    StopUi(starFerry, Lang.En, StopArrivals(rows, now, error = "x"), ArrivalSort.Next, now.plusSeconds(3 * 3600), false, emptySet(), null),
                    noStop, { Header(Tab.Stop, "") },
                )
            }
        }
        rule.onNodeWithText("Due").assertDoesNotExist()
        rule.onNodeWithText("→ Lai Chi Kok").assertExists()
    }

    @Test fun stopTabDark() {
        rule.setContent {
            BusTheme(ThemeMode.Amoled, false) {
                Box(Modifier.fillMaxSize().background(Pal.current.bg)) {
                    StopContent(
                        StopUi(exchange, Lang.Tc, StopArrivals(listOf(row("1", "跑馬地 (上)", 2, 18, co = Company.CTB), row("10", "北角碼頭", 6, co = Company.CTB)), now),
                            ArrivalSort.Next, now, false, emptySet(), null),
                        noStop,
                        header = { Header(Tab.Stop, "Live · updated 14:45:00") },
                    )
                }
            }
        }
        rule.onNodeWithText("交易廣場巴士總站").assertExists()
        shot("stop_dark_tc")
    }

    @Test fun stopTabWithNoStopPointsToTheMap() {
        rule.setContent {
            BusTheme(ThemeMode.Light, false) {
                StopContent(StopUi(null, Lang.En, StopArrivals(), ArrivalSort.Next, now, false, emptySet(), null), noStop, header = { Header(Tab.Stop, "") })
            }
        }
        rule.onNodeWithText("Open the map").performClick()
        assertEquals(listOf("home"), noStop.log)
    }

    @Test fun homeTabWithNearbyStops() {
        val log = mutableListOf<String>()
        rule.setContent {
            BusTheme(ThemeMode.Light, false) {
                Box(Modifier.fillMaxSize().background(Pal.current.bg)) {
                    HomeContent(
                        HomeUi(nearby, fromUser = true, favKeys = setOf(starFerry.key), lang = Lang.En, zoomedOut = false, hasLocation = true, loadingStops = false),
                        object : HomeActions {
                            override fun open(s: Stop) { log += "open ${s.id}" }
                            override fun toggleFavourite(s: Stop) { log += "fav ${s.id}" }
                            override fun locate() { log += "locate" }
                        },
                        { Header(Tab.Home, "Good morning", "Live arrivals up to date · checked 10:22") },
                    ) { mod ->
                        // The real map needs network tiles; a placeholder stands in headlessly.
                        Box(mod.background(Color(0xFFDDE5EC)), contentAlignment = Alignment.Center) { Text("map", color = Color.Gray) }
                    }
                }
            }
        }
        shot("home")
        rule.onNodeWithText("Salisbury Road").performClick()
        rule.onNodeWithText("Canton Road").performTouchInput { longClick() }
        assertEquals(listOf("open AB13", "fav AB14"), log)
    }

    @Test fun favouritesTab() {
        val fs = FavStop.of(starFerry)
        val fx = FavStop.of(exchange)
        val favRoute = FavRoute(Company.KMB, "5C", "O", 1, Names("Tsz Wan Shan (Central)", ""), fs)
        val log = mutableListOf<String>()
        rule.setContent {
            BusTheme(ThemeMode.Light, false) {
                Box(Modifier.fillMaxSize().background(Pal.current.bg)) {
                    FavouritesContent(
                        FavouritesUi(listOf(fs, fx), listOf(favRoute), mapOf(fs.key to StopArrivals(rows, now)), Lang.En, now),
                        object : FavouritesActions {
                            override fun openStop(s: FavStop) { log += "open ${s.id}" }
                            override fun openBus(f: FavRoute, r: RouteArrivals) { log += "bus ${f.route}" }
                            override fun removeStop(s: FavStop) { log += "remove ${s.id}" }
                            override fun removeRoute(r: FavRoute) { log += "remove ${r.route}" }
                            override fun goHome() {}
                        },
                    ) { Header(Tab.Favourites, "2 stops · 1 buses") }
                }
            }
        }
        shot("favourites")
        rule.onNodeWithText("at Star Ferry Bus Terminus", substring = true).assertExists()
        rule.onNodeWithText("Exchange Square Bus Terminus").performClick()
        rule.onNodeWithText("→ Tsz Wan Shan (Central)").performTouchInput { longClick() }
        assertEquals(listOf("open 001027", "remove 5C"), log)
    }

    @Test fun favouritesCanBeMovedRenamedAndRemoved() {
        val log = mutableListOf<String>()
        val home = FavStop.of(starFerry).copy(label = "Home")
        val other = FavStop.of(exchange)
        val bus = FavRoute(Company.KMB, "5C", "O", 1, Names("Tsz Wan Shan (Central)", ""), FavStop.of(starFerry))
        rule.setContent {
            BusTheme(ThemeMode.Light, false) {
                Box(Modifier.fillMaxSize().background(Pal.current.bg)) {
                    FavouritesContent(FavouritesUi(listOf(home, other), listOf(bus), emptyMap(), Lang.En, now, editing = true), object : FavouritesActions {
                        override fun openStop(s: FavStop) { log += "open" }
                        override fun openBus(f: FavRoute, r: RouteArrivals) { log += "open" }
                        override fun removeStop(s: FavStop) { log += "remove ${s.id}" }
                        override fun removeRoute(r: FavRoute) { log += "remove ${r.route}" }
                        override fun goHome() {}
                        override fun setEditing(v: Boolean) { log += "editing $v" }
                        override fun moveStop(s: FavStop, by: Int) { log += "move ${s.id} $by" }
                        override fun renameStop(s: FavStop, label: String) { log += "name ${s.id} $label" }
                        override fun renameRoute(r: FavRoute, label: String) { log += "name ${r.route} $label" }
                    }) { Header(Tab.Favourites, "2 stops · 1 buses") }
                }
            }
        }
        shot("favourites-edit")
        // The real name stays under the owner's own.
        rule.onNodeWithText("Star Ferry Bus Terminus").assertExists()
        rule.onNodeWithContentDescription("Move Home up").assertIsNotEnabled()
        rule.onNodeWithContentDescription("Move Home down").performClick()
        rule.onNodeWithContentDescription("Remove Exchange Square Bus Terminus").performClick()
        rule.onNodeWithText("Done").performClick()
        assertEquals(listOf("move ${home.id} 1", "remove ${other.id}", "editing false"), log)
    }

    @Test fun renamingAFavouriteStartsFromItsNameNow() {
        val log = mutableListOf<String>()
        rule.setContent {
            BusTheme(ThemeMode.Light, false) {
                app.busarrivals.ui.RenameForm("Star Ferry Bus Terminus", "Home", { log += "save $it" }, { log += "cancel" })
            }
        }
        shot("favourites-rename")
        rule.onNodeWithText("Save").performClick()
        // The name is selected: typing replaces it.
        rule.onNode(hasSetTextAction()).performTextInput("Work")
        rule.onNodeWithText("Save").performClick()
        rule.onNodeWithText("Cancel").performClick()
        assertEquals(listOf("save Home", "save Work", "cancel"), log)
    }

    @Test fun favouritesEmpty() {
        rule.setContent {
            BusTheme(ThemeMode.Dark, false) {
                Box(Modifier.fillMaxSize().background(Pal.current.bg)) {
                    FavouritesContent(FavouritesUi(emptyList(), emptyList(), emptyMap(), Lang.En, now), object : FavouritesActions {
                        override fun openStop(s: FavStop) {}
                        override fun openBus(f: FavRoute, r: RouteArrivals) {}
                        override fun removeStop(s: FavStop) {}
                        override fun removeRoute(r: FavRoute) {}
                        override fun goHome() {}
                    }) { Header(Tab.Favourites, "0 stops · 0 buses") }
                }
            }
        }
        rule.onNodeWithText("No favourites yet").assertExists()
        shot("favourites_empty_dark")
    }

    @Test fun topBarShowsASymbolWhenSomethingIsWrong() {
        rule.setContent {
            BusTheme(ThemeMode.Dark, false) {
                Column(Modifier.background(Pal.current.bg)) {
                    TopBar("Good evening", Pal.current.positive, null, detail = "Live arrivals up to date · checked 20:09")
                    TopBar("Good evening", Pal.current.warning, null, detail = "CTB arrivals not responding · KMB up to date", mark = app.busarrivals.ui.StatusMark.Warning)
                    TopBar("Good evening", Pal.current.negative, null, detail = "Can't reach live arrivals · times may be out of date")
                    TopBar("Loading bus stops…", Pal.current.warning, null)
                }
            }
        }
        rule.onAllNodesWithContentDescription("Problem").assertCountEquals(1)
        rule.onAllNodesWithContentDescription("Warning").assertCountEquals(1)
        shot("status-marks")
    }

    @Test fun feedbackFormNeedsAMessageAndShowsWhatItSends() {
        val sent = mutableListOf<String>()
        rule.setContent {
            BusTheme(ThemeMode.Light, false) {
                Box(Modifier.fillMaxSize().background(Pal.current.bg)) {
                    app.busarrivals.ui.FeedbackForm(app.busarrivals.ui.FeedbackDetails("2.0.3", "Samsung SM-S948B", "16 (API 36)", "Auto (English), stop names En"), { sent += it }, { sent += "cancel" })
                }
            }
        }
        rule.onNodeWithText("Send").assertIsNotEnabled()
        rule.onNode(hasSetTextAction()).performTextInput("Route 1A is missing")
        rule.onNodeWithText("Phone: Samsung SM-S948B").assertExists()
        shot("feedback")
        rule.onNodeWithText("Send").performClick()
        rule.onNodeWithText("Cancel").performClick()
        assertEquals(listOf("Route 1A is missing", "cancel"), sent)
    }

    @Test fun aboutTabHasUpdatesSettingsAndChanges() {
        val log = mutableListOf<String>()
        val info = UpdateInfo("1.0.1", "https://github.com/hkrob/busArrivals/releases/download/v1.0.1/busArrivals-1.0.1.apk", 1, null, "- Faster map")
        rule.setContent {
            BusTheme(ThemeMode.Light, false) {
                Box(Modifier.fillMaxSize().background(Pal.current.bg)) {
                    AboutContent(
                        AboutUi("1.0.0", listOf(Release("1.0.0", listOf("First release"))), Settings(), UpdateState.Available(info), stopList = "6,712 stops · updated today 04:17"),
                        object : AboutActions {
                            override fun setTheme(t: ThemeMode) { log += "theme $t" }
                            override fun setDynamic(v: Boolean) {}
                            override fun setLang(l: Lang) { log += "lang $l" }
                            override fun setUiLang(l: app.busarrivals.UiLang) {}
                            override fun setAutoUpdate(v: Boolean) { log += "auto $v" }
                            override fun checkForUpdate() { log += "check" }
                            override fun install(info: UpdateInfo) { log += "install ${info.version}" }
                            override fun allowInstalls() {}
                            override fun open(url: String) { log += url }
                            override fun sendFeedback(message: String) { log += "feedback $message" }
                        },
                    ) { Header(Tab.About, "Version 1.0.0") }
                }
            }
        }
        shot("about")
        rule.onNodeWithText("Send feedback").assertExists()
        rule.onNodeWithText("Update to 1.0.1").performClick()
        rule.onNodeWithText("Update automatically").performClick()
        rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("繁體中文"))
        rule.onNodeWithText("繁體中文").performClick()
        rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("INSTALLED"))
        shot("about_more")
        assertEquals(listOf("install 1.0.1", "auto false", "lang Tc"), log)
    }

    @Test fun busDetailShowsNextArrivalsThenTheRouteWithTheBusOnIt() {
        val names = listOf("Chuk Yuen Estate Bus Terminus", "Wing Yuen House", "Lion Rock Road", "Wang Tau Hom", "Lok Fu Place", "Junction Road",
            "Kowloon City Plaza", "Ma Tau Chung Road", "To Kwa Wan Market", "Hung Hom Station", "Salisbury Road", "Star Ferry")
        val ids = names.indices.map { "K$it" }
        val mins = listOf(15L, 17L, 19L, 21L, 1L, 3L, 5L, 6L, 8L, 11L, 14L, 16L)
        val line = app.busarrivals.data.RouteTrack.build(ids, { Names(names[ids.indexOf(it)], "") }, mins.withIndex().associate { (i, m) -> i + 1 to listOf(at(m)) }, "K9", now)
        val log = mutableListOf<String>()
        rule.setContent {
            BusTheme(ThemeMode.Light, false) {
                Box(Modifier.fillMaxSize().background(Pal.current.bg)) {
                    app.busarrivals.ui.BusContent(
                        app.busarrivals.ui.BusUi(BusDetail(starFerry.copy(id = "K9", name = Names("HUNG HOM STATION", "")), row("1", "Star Ferry", 11, 26, 41), line, loading = false, updatedAt = now), Lang.En, now, favourite = false),
                        object : app.busarrivals.ui.BusActions {
                            override fun back() { log += "back" }
                            override fun refresh() {}
                            override fun toggleFavourite() { log += "fav" }
                            override fun toggleStop(s: app.busarrivals.data.RouteStop) { log += "stop ${s.id}" }
                            override fun setAlert(minutes: Int) { log += "alert $minutes" }
                            override fun cancelAlert() { log += "cancel" }
                            override fun showOnMap() { log += "map" }
                            override fun showStopOnMap(s: app.busarrivals.data.RouteStop) { log += "map ${s.id}" }
                        },
                        map = { mod -> Box(mod.background(Color(0xFFDDE5EC))) },
                        stopMap = { { mod -> Box(mod.background(Color(0xFFDDE5EC))) } },
                    )
                }
            }
        }
        shot("bus")
        rule.onNodeWithText("bus approaching Lok Fu Place", substring = true).assertExists()
        rule.onNodeWithText("YOUR STOP").assertExists()
        assertEquals(4, line.busBefore)
        // Two passed stops stay; the other two fold into a row that opens them.
        rule.onNodeWithText("Chuk Yuen Estate Bus Terminus").assertDoesNotExist()
        rule.onNodeWithText("Show 2 earlier stops the bus has passed").performClick()
        rule.onNodeWithText("Chuk Yuen Estate Bus Terminus").assertExists()
        // Touch and hold a stop on the route to favourite it.
        rule.onNodeWithText("Kowloon City Plaza").performTouchInput { longClick() }
        // The bell offers the alert times.
        rule.onNodeWithContentDescription("Set an arrival alert").performClick()
        rule.onNodeWithText("5 min away").performClick()
        rule.onNodeWithContentDescription("Map showing where this stop is").performScrollTo().performClick()
        // Tap a stop on the route: its own small map opens under it, and that map opens the full one.
        rule.onNodeWithText("Kowloon City Plaza").performScrollTo().performClick()
        rule.onAllNodesWithContentDescription("Map showing where this stop is").assertCountEquals(2)
        rule.onAllNodesWithContentDescription("Map showing where this stop is")[1].performScrollTo().performClick()
        assertEquals(listOf("stop K6", "alert 5", "map", "map K6"), log)
    }

    @Test fun routesTabSearchesByNumberAndCompanyThenListsStops() {
        val all = app.busarrivals.data.Feeds.parseKmbRoutes(Fixtures.read("kmb_routes_trimmed.json")) +
            app.busarrivals.data.Feeds.parseCtbRouteInfos(Fixtures.read("ctb_routes_trimmed.json"))
        val log = mutableListOf<String>()
        var query by androidx.compose.runtime.mutableStateOf("1")
        var co by androidx.compose.runtime.mutableStateOf<Company?>(null)
        var open by androidx.compose.runtime.mutableStateOf<RouteView?>(null)
        val routeStops = listOf("STAR FERRY", "MIDDLE ROAD", "CHATHAM ROAD SOUTH", "TSIM SHA TSUI POLICE STATION", "CHUK YUEN ESTATE")
            .mapIndexed { i, n -> Stop(Company.KMB, "R$i", Names(n, ""), 22.3, 114.17) }
        rule.setContent {
            BusTheme(ThemeMode.Light, false) {
                Box(Modifier.fillMaxSize().background(Pal.current.bg)) {
                    app.busarrivals.ui.RoutesContent(
                        app.busarrivals.ui.RoutesUi(RoutesState(all), query, co, Lang.En, open, setOf("KMB:R2")),
                        object : app.busarrivals.ui.RoutesActions {
                            override fun setQuery(q: String) { query = q; log += "q $q" }
                            override fun setCompany(c: Company?) { co = c }
                            override fun openRoute(r: app.busarrivals.data.RouteInfo) { open = RouteView(r, routeStops, loading = false); log += "open ${r.co.short} ${r.route} ${r.dir}" }
                            override fun closeRoute() { open = null; log += "close" }
                            override fun openBus(r: app.busarrivals.data.RouteInfo, s: Stop) { log += "bus ${r.route} ${s.id}" }
                            override fun toggleFavStop(s: Stop) { log += "fav ${s.id}" }
                            override fun openStop(s: Stop) { log += "stop ${s.id}" }
                            override fun retry() {}
                        },
                    ) { Header(Tab.Routes, "780 routes · KMB + Citybus") }
                }
            }
        }
        shot("routes")
        rule.onNodeWithText("Citybus").performClick()
        rule.onNodeWithText("\u2192 Happy Valley (Upper)").assertExists()
        rule.onAllNodesWithText("\u2192 Star Ferry").assertCountEquals(0)
        rule.onNodeWithText("All").performClick()
        rule.onAllNodesWithText("\u2192 Star Ferry")[0].performClick()
        shot("route_stops")
        rule.onNodeWithText("Middle Road").performClick()
        rule.onNodeWithText("Chatham Road South").performTouchInput { longClick() }
        rule.onNodeWithText("Other direction").performClick()
        assertEquals(listOf("open KMB 1 O", "bus 1 R1", "fav R2", "open KMB 1 I"), log)
    }

    @Test fun routesTabSearchFindsStopsByName() {
        val stops = listOf(
            Stop(Company.KMB, "K1", Names("PEKING ROAD, CANTON ROAD", "廣東道,北京道"), 22.2960, 114.1690),
            Stop(Company.CTB, "C1", Names("Peking Road, Canton Road", "北京道, 廣東道"), 22.2961, 114.1692),
            Stop(Company.KMB, "K2", Names("STAR FERRY", "尖沙咀碼頭"), 22.2940, 114.1680),
        )
        val log = mutableListOf<String>()
        var query by androidx.compose.runtime.mutableStateOf("peking rd")
        rule.setContent {
            BusTheme(ThemeMode.Light, false) {
                Box(Modifier.fillMaxSize().background(Pal.current.bg)) {
                    app.busarrivals.ui.RoutesContent(
                        app.busarrivals.ui.RoutesUi(RoutesState(listOf()), query, null, Lang.En, null, setOf(), stops, app.busarrivals.data.LatLon(22.2955, 114.1694)),
                        object : app.busarrivals.ui.RoutesActions {
                            override fun setQuery(q: String) { query = q }
                            override fun setCompany(c: Company?) {}
                            override fun openRoute(r: app.busarrivals.data.RouteInfo) {}
                            override fun closeRoute() {}
                            override fun openBus(r: app.busarrivals.data.RouteInfo, s: Stop) {}
                            override fun toggleFavStop(s: Stop) { log += "fav ${s.id}" }
                            override fun openStop(s: Stop) { log += "stop ${s.id}" }
                            override fun retry() {}
                        },
                    ) { Header(Tab.Routes, "") }
                }
            }
        }
        // "Rd" finds "Road", and stops show even while the route list is still loading.
        rule.onNodeWithText("STOPS · 2").assertExists()
        shot("routes_stop_search")
        rule.onAllNodesWithText("Peking Road, Canton Road")[1].performClick()  // KMB and Citybus now read the same: KMB first, then Citybus
        query = "碼頭"
        rule.onNodeWithText("Star Ferry").performTouchInput { longClick() }
        assertEquals(listOf("stop C1", "fav K2"), log)
    }
}
