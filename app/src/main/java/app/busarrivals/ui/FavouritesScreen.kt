package app.busarrivals.ui

import app.busarrivals.tr
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.busarrivals.StopArrivals
import app.busarrivals.data.ArrivalSort
import app.busarrivals.data.Arrivals
import app.busarrivals.data.FavRoute
import app.busarrivals.data.FavStop
import app.busarrivals.data.Lang
import app.busarrivals.data.Names
import app.busarrivals.data.RouteArrivals
import app.busarrivals.data.Stop
import app.busarrivals.ui.theme.Pal
import java.time.Instant

data class FavouritesUi(
    val stops: List<FavStop>,
    val routes: List<FavRoute>,
    val arrivals: Map<String, StopArrivals>,
    val lang: Lang,
    val now: Instant,
    /** The stop as now shown: one company's, or a shared stand with both. */
    val shown: (FavStop) -> Stop = { it.toStop() },
)

interface FavouritesActions {
    fun openStop(s: FavStop)
    fun openBus(f: FavRoute, r: RouteArrivals)
    fun removeStop(s: FavStop)
    fun removeRoute(r: FavRoute)
    fun goHome()
}

/** The live row for a favourite bus, or an empty one (no times yet) so it still shows. */
fun FavouritesUi.rowFor(f: FavRoute): RouteArrivals =
    arrivals[f.stop.key]?.rows?.firstOrNull { it.answersFor(f.co, f.route, f.dir, f.serviceType) }?.let { Arrivals.current(it, now) }?.seenAs(f.co, f.dir, f.serviceType)
        ?: RouteArrivals(f.co, f.route, f.dir, f.serviceType, f.dest, emptyList(), Names("", ""))

@Composable
fun FavouritesContent(ui: FavouritesUi, actions: FavouritesActions, header: @Composable () -> Unit) {
    val pal = Pal.current
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
        item(key = "#header") { header() }
        if (ui.stops.isEmpty() && ui.routes.isEmpty()) {
            item(key = "#empty") {
                EmptyState(
                    tr("No favourites yet", "未有收藏"),
                    tr("Touch and hold a stop on the map to save it here. On a stop's arrivals, touch and hold a bus to save that route.", "在地圖上按住巴士站即可收藏。在巴士站的到站時間上按住路線，即可收藏該路線。"),
                    tr("Open the map", "打開地圖"), actions::goHome,
                )
            }
            return@LazyColumn
        }
        if (ui.routes.isNotEmpty()) {
            item(key = "#buses") { Header(tr("Buses", "路線")) }
            // Soonest first, like the Stop tab.
            val rows = ui.routes.map { it to ui.rowFor(it) }.sortedWith(compareBy<Pair<FavRoute, RouteArrivals>>({ it.second.next == null }, { it.second.next }))
            items(rows, key = { "r" + it.first.key }) { (f, r) -> Column(Modifier.animateItem()) {
                ArrivalRow(
                    r, ui.lang, ui.now, favourite = false,
                    onClick = { actions.openBus(f, r) },
                    onLongPress = { actions.removeRoute(f) },
                    subtitle = tr("at ", "於 ") + f.stop.name.of(ui.lang),
                    // Its stop hasn't answered even once: a placeholder, not "no time".
                    loading = ui.arrivals[f.stop.key].let { it == null || (it.loading && it.updatedAt == null) },
                )
                HorizontalDivider(Modifier.padding(horizontal = 24.dp), color = pal.key)
            } }
        }
        if (ui.stops.isNotEmpty()) {
            item(key = "#stops") { Header(tr("Bus stops", "巴士站")) }
            items(ui.stops, key = { "s" + it.key }) { s -> Column(Modifier.animateItem()) {
                FavStopRow(ui.shown(s), ui.arrivals[s.key], ui.lang, ui.now, { actions.openStop(s) }, { actions.removeStop(s) })
                HorizontalDivider(Modifier.padding(horizontal = 24.dp), color = pal.key)
            } }
        }
        item(key = "#hint") {
            Text(tr("Touch and hold a favourite to remove it.", "按住收藏項目即可移除。"), color = pal.subtext, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FavStopRow(s: Stop, arrivals: StopArrivals?, lang: Lang, now: Instant, onClick: () -> Unit, onLongPress: () -> Unit) {
    val pal = Pal.current
    val soonest = Arrivals.sort(arrivals?.rows.orEmpty().map { Arrivals.current(it, now) }, ArrivalSort.Next).filter { it.next != null }.take(3)
    Column(
        Modifier.fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongPress, onLongClickLabel = tr("Remove from favourites", "從收藏移除"))
            .semantics(mergeDescendants = true) { contentDescription = tr("Stop ", "巴士站 ") + s.name.of(lang) }
            .padding(horizontal = 24.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(s.name.main(lang), color = pal.text, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            s.cos.forEach { CompanyTag(it) }
        }
        SecondName(s.name, lang, 15.sp, color = pal.text)
        Spacer(Modifier.height(4.dp))
        if (soonest.isEmpty() && (arrivals == null || arrivals.loading)) {
            SkeletonBar(140.dp, 14.dp, Modifier.padding(vertical = 3.dp))
            return@Column
        }
        val line = when {
            soonest.isNotEmpty() -> soonest.joinToString("   ") { "${it.route} · ${Arrivals.label(it.next!!, now)}" }
            arrivals == null || arrivals.loading -> tr("Loading…", "載入中…")
            arrivals.error != null -> arrivals.error
            else -> tr("No buses due", "暫時沒有班次")
        }
        Text(line, color = if (soonest.isNotEmpty()) pal.accent else pal.subtext, fontSize = 14.sp, fontWeight = if (soonest.isNotEmpty()) FontWeight.Bold else FontWeight.Normal)
    }
}
