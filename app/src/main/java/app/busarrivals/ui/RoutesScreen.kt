package app.busarrivals.ui

import app.busarrivals.tr
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.busarrivals.RouteView
import app.busarrivals.RoutesState
import app.busarrivals.data.Arrivals
import app.busarrivals.data.Company
import app.busarrivals.data.Lang
import app.busarrivals.data.Geo
import app.busarrivals.data.LatLon
import app.busarrivals.data.RouteInfo
import app.busarrivals.data.Stop
import app.busarrivals.ui.theme.Pal

data class RoutesUi(
    val state: RoutesState,
    val query: String,
    val co: Company?,
    val lang: Lang,
    /** The route opened from the list, or null for the search list. */
    val open: RouteView?,
    val favStopKeys: Set<String>,
    /** Every stop, for matching the search against stop names. */
    val stops: List<Stop> = emptyList(),
    /** Where the user is, to show how far each matching stop is. */
    val here: LatLon? = null,
)

interface RoutesActions {
    fun setQuery(q: String)
    fun setCompany(co: Company?)
    fun openRoute(r: RouteInfo)
    fun closeRoute()
    fun openBus(r: RouteInfo, s: Stop)
    fun toggleFavStop(s: Stop)
    fun openStop(s: Stop)
    fun retry()
}

private val companyFilters = listOf(null, Company.KMB, Company.CTB)

/** Routes matching the search: route number starting with [query], then by number, company, direction. */
fun filterRoutes(all: List<RouteInfo>, query: String, co: Company?): List<RouteInfo> {
    val q = query.trim()
    if (q.any { !it.isLetterOrDigit() } || q.length > 6) return emptyList()
    return filterRouteList(all, q, co)
}

private fun filterRouteList(all: List<RouteInfo>, query: String, co: Company?): List<RouteInfo> {
    val keys = HashMap<String, Arrivals.RouteKey>()
    fun key(r: RouteInfo) = keys.getOrPut(r.route) { Arrivals.RouteKey.of(r.route) }
    return all.asSequence()
        .filter { co == null || it.co == co }
        .filter { query.isBlank() || it.route.startsWith(query, ignoreCase = true) }
        .sortedWith { a, b ->
            // An exact match first, so "1" puts route 1 above 1A, 10, 101...
            val exact = compareValues(!a.route.equals(query, true), !b.route.equals(query, true))
            if (exact != 0) exact else key(a).compareTo(key(b)).takeIf { it != 0 }
                ?: compareValuesBy(a, b, { it.co }, { it.serviceType }, { it.dir != "O" })
        }
        .toList()
}

/** At most this many stops are listed: past that, the search is too vague to scroll through. */
const val MAX_STOP_RESULTS = 60

/**
 * Stops whose English or Chinese name contains [query] (case and spacing ignored), names starting with it
 * first, then nearest to [here] if known. Needs two characters, or one Chinese character, to start.
 */
fun filterStops(stops: List<Stop>, query: String, co: Company?, here: LatLon? = null): List<Stop> {
    val q = squash(query.split(' ').joinToString(" ") { ABBREVIATIONS[it.lowercase()] ?: it })
    if (q.isEmpty() || (q.length < 2 && q.all { it.code < 0x2E80 })) return emptyList()
    return stops.asSequence()
        // A shared stand is both companies' stop.
        .filter { co == null || co in it.cos }
        .mapNotNull { s ->
            // A shared stand also answers to the other company's name for it.
            val names = listOfNotNull(s.name, s.other?.name).flatMap { listOf(squash(it.en), squash(it.tc)) }
            when {
                names.any { it.startsWith(q) } -> s to 0
                names.any { it.contains(q) } -> s to 1
                else -> null
            }
        }
        .sortedWith(compareBy<Pair<Stop, Int>> { it.second }.thenBy { p -> here?.let { Geo.metres(it, p.first) } ?: 0.0 }.thenBy { it.first.name.en })
        .take(MAX_STOP_RESULTS)
        .map { it.first }
        .toList()
}

/** Short forms people type, as whole words, for what the operators spell out. */
private val ABBREVIATIONS = mapOf(
    "rd" to "road", "st" to "street", "stn" to "station", "ave" to "avenue", "hwy" to "highway",
    "est" to "estate", "ctr" to "centre", "sq" to "square", "bt" to "bus terminus",
)

private fun squash(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

@Composable
fun RoutesContent(ui: RoutesUi, actions: RoutesActions, header: @Composable () -> Unit) {
    if (ui.open != null) RouteStops(ui, ui.open, actions) else RouteSearch(ui, actions, header)
}

@Composable
private fun RouteSearch(ui: RoutesUi, actions: RoutesActions, header: @Composable () -> Unit) {
    val pal = Pal.current
    val results = remember(ui.state.all, ui.query, ui.co) { filterRoutes(ui.state.all, ui.query, ui.co) }
    val stops = remember(ui.stops, ui.query, ui.co, ui.here) { filterStops(ui.stops, ui.query, ui.co, ui.here) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
        item(key = "#header") { header() }
        item(key = "#search") {
            OutlinedTextField(
                value = ui.query, onValueChange = actions::setQuery,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
                singleLine = true,
                placeholder = { Text(tr("Route or stop, e.g. 1A, Peking Rd", "路線或巴士站，例如 1A、北京道"), color = pal.subtext, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = { Icon(Icons.Outlined.Search, null, tint = pal.subtext) },
                trailingIcon = if (ui.query.isEmpty()) null else ({ IconBtn(Icons.Outlined.Close, tr("Clear", "清除"), { actions.setQuery("") }, pal.subtext) }),
                textStyle = androidx.compose.ui.text.TextStyle(fontSize = 20.sp, color = pal.text, fontWeight = FontWeight.Bold),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, keyboardType = KeyboardType.Text, imeAction = ImeAction.Search, autoCorrectEnabled = false),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = pal.accent, unfocusedBorderColor = pal.key, cursorColor = pal.accent),
            )
        }
        item(key = "#company") {
            Segmented(listOf(tr("All", "全部"), Company.KMB.name2, Company.CTB.name2), companyFilters.indexOf(ui.co)) { actions.setCompany(companyFilters[it]) }
        }
        when {
            ui.state.all.isEmpty() && stops.isEmpty() && ui.state.error != null -> item(key = "#error") {
                EmptyState(tr("Route list unavailable", "無法取得路線列表"), ui.state.error, tr("Try again", "再試一次"), actions::retry)
            }
            ui.state.all.isEmpty() && stops.isEmpty() -> item(key = "#loading") {
                SkeletonRows(6)
            }
            results.isEmpty() && stops.isEmpty() -> item(key = "#none") {
                val who = ui.co?.let { it.name2 + " " } ?: ""
                EmptyState(tr("Nothing found", "找不到結果"), tr("No ${who}route or stop matches “${ui.query.trim()}”.", "沒有${who}路線或巴士站符合「${ui.query.trim()}」。"))
            }
            else -> {
                if (results.isNotEmpty()) {
                    item(key = "#count") {
                        Header(if (ui.query.isBlank()) tr("All routes · ", "所有路線 · ") + results.size else tr("Routes · ", "路線 · ") + results.size)
                    }
                    items(results, key = { it.key }) { r ->
                        RouteRow(r, ui.lang) { actions.openRoute(r) }
                        HorizontalDivider(Modifier.padding(horizontal = 24.dp), color = pal.key)
                    }
                }
                if (stops.isNotEmpty()) {
                    item(key = "#stopCount") {
                        Header(if (stops.size >= MAX_STOP_RESULTS) tr("Stops · first $MAX_STOP_RESULTS", "巴士站 · 首 $MAX_STOP_RESULTS 個") else tr("Stops · ", "巴士站 · ") + stops.size)
                    }
                    items(stops, key = { "stop:" + it.key }) { s ->
                        StopResultRow(s, ui.lang, ui.here, s.key in ui.favStopKeys, { actions.openStop(s) }, { actions.toggleFavStop(s) })
                        HorizontalDivider(Modifier.padding(horizontal = 24.dp), color = pal.key)
                    }
                }
            }
        }
    }
}

@Composable
private fun StopResultRow(s: Stop, lang: Lang, here: LatLon?, favourite: Boolean, onClick: () -> Unit, onLongPress: () -> Unit) {
    val pal = Pal.current
    val far = here?.let { Geo.distanceLabel(Geo.metres(it, s)) }
    Row(
        Modifier.fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongPress, onLongClickLabel = if (favourite) tr("Remove from favourites", "從收藏移除") else tr("Add to favourites", "加入收藏"))
            .semantics(mergeDescendants = true) { contentDescription = tr("Stop ", "巴士站 ") + "${s.name.of(lang)}, ${companiesLabel(s)}" + (far?.let { ", $it" } ?: "") + if (favourite) tr(", favourite", "，已收藏") else "" }
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        StopDot(s)
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(s.name.main(lang), color = pal.text, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (favourite) Icon(Icons.Filled.Star, null, tint = pal.warning, modifier = Modifier.padding(start = 6.dp).size(16.dp))
            }
            SecondName(s.name, lang, 15.sp, color = pal.text)
            Text(companiesLabel(s), color = pal.subtext, fontSize = 13.sp)
        }
        far?.let { Text(it, color = pal.subtext, fontSize = 15.sp, fontWeight = FontWeight.Light) }
    }
}

@Composable
private fun RouteRow(r: RouteInfo, lang: Lang, onClick: () -> Unit) {
    val pal = Pal.current
    Row(
        Modifier.fillMaxWidth().clickable(onClickLabel = tr("Show stops", "顯示巴士站"), onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = tr("Route ${r.route} to ${r.dest.of(lang)}, from ${r.orig.of(lang)}, ", "路線 ${r.route} 往 ${r.dest.of(lang)}，由 ${r.orig.of(lang)} 開出，") + r.co.name2 + if (r.special) tr(", special service", "，特別班次") else "" }
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RouteBadge(r.route, r.co)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text("→ " + r.dest.main(lang), color = pal.text, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            SecondName(r.dest, lang, 14.sp, color = pal.text, modifier = Modifier.padding(start = 18.dp))
            Text(
                tr("from ", "由 ") + r.orig.of(lang) + tr("", " 開出") + if (r.special) tr(" · special", " · 特別班次") else "",
                color = pal.subtext, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        CompanyTag(r.co)
    }
}

/** A chosen route: its stops in order. Tap a stop for that bus's page there; touch and hold to favourite the stop. */
@Composable
private fun RouteStops(ui: RoutesUi, v: RouteView, actions: RoutesActions) {
    val pal = Pal.current
    val r = v.info
    // The same route the other way, if the list has it.
    val reverse = remember(ui.state.all, r) {
        ui.state.all.firstOrNull { it.co == r.co && it.route == r.route && it.dir != r.dir && it.serviceType == r.serviceType }
            ?: ui.state.all.firstOrNull { it.co == r.co && it.route == r.route && it.dir != r.dir }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
        item(key = "#bar") {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                IconBtn(Icons.AutoMirrored.Outlined.ArrowBack, tr("Back to routes", "返回路線"), actions::closeRoute, pal.keyText)
                Spacer(Modifier.weight(1f))
                if (reverse != null) {
                    Row(
                        Modifier.clip(RoundedCornerShape(50)).clickable(onClickLabel = tr("Show the other direction", "顯示相反方向")) { actions.openRoute(reverse) }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Outlined.SwapVert, null, tint = pal.accent, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(tr("Other direction", "相反方向"), color = pal.accent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        item(key = "#title") {
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                RouteBadge(r.route, r.co)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("→ " + r.dest.main(ui.lang), color = pal.text, fontSize = 22.sp, fontWeight = FontWeight.Light, lineHeight = 28.sp, modifier = Modifier.semantics { heading() })
                    SecondName(r.dest, ui.lang, 17.sp, color = pal.text, maxLines = 2, modifier = Modifier.padding(start = 24.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CompanyTag(r.co)
                        Text(tr("from ", "由 ") + r.orig.of(ui.lang) + tr("", " 開出") + if (r.special) tr(" · special", " · 特別班次") else "", color = pal.subtext, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        item(key = "#stopsHeader") {
            Header(if (v.stops.isEmpty()) tr("Stops", "巴士站") else v.stops.size.toString() + tr(" stops", " 個巴士站"))
            Text(
                when {
                    v.loading -> tr("Loading stops…", "正在載入巴士站…")
                    v.error != null -> v.error
                    else -> tr("Tap a stop for this bus's arrivals there. Touch and hold to add the stop to favourites.", "輕按巴士站查看此路線在該站的到站時間；按住可收藏該站。")
                },
                color = if (v.error != null) pal.negative else pal.subtext, fontSize = 14.sp,
                modifier = Modifier.padding(horizontal = 24.dp).padding(bottom = 8.dp),
            )
        }
        if (v.loading && v.stops.isEmpty()) item(key = "#skeleton") { SkeletonRows(6, badge = false) }
        itemsIndexed(v.stops, key = { i, s -> "s$i:${s.id}" }) { i, s ->
            RouteStopRow(
                s, i + 1, ui.lang, s.key in ui.favStopKeys, first = i == 0, last = i == v.stops.lastIndex,
                onClick = { actions.openBus(r, s) }, onLongPress = { actions.toggleFavStop(s) },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RouteStopRow(s: Stop, n: Int, lang: Lang, favourite: Boolean, first: Boolean, last: Boolean, onClick: () -> Unit, onLongPress: () -> Unit) {
    val pal = Pal.current
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min)
            .combinedClickable(
                onClick = onClick, onClickLabel = tr("Show arrivals", "顯示到站時間"),
                onLongClick = onLongPress, onLongClickLabel = if (favourite) tr("Remove stop from favourites", "從收藏移除此站") else tr("Add stop to favourites", "收藏此站"),
            )
            .semantics(mergeDescendants = true) { contentDescription = tr("Stop $n, ", "第 $n 站，") + s.name.of(lang) + if (favourite) tr(", favourite", "，已收藏") else "" }
            .padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(36.dp).fillMaxHeight(), contentAlignment = Alignment.Center) {
            Column(Modifier.fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.width(4.dp).weight(1f).background(if (first) Color.Transparent else pal.accent))
                Box(Modifier.width(4.dp).weight(1f).background(if (last) Color.Transparent else pal.accent))
            }
            Box(Modifier.size(14.dp).clip(CircleShape).background(pal.bg).border(3.dp, pal.accent, CircleShape))
        }
        Spacer(Modifier.width(12.dp))
        Text("$n", color = pal.subtext, fontSize = 13.sp, modifier = Modifier.width(28.dp))
        Column(Modifier.weight(1f, fill = false).padding(vertical = 12.dp)) {
            Text(s.name.main(lang), color = pal.text, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            SecondName(s.name, lang, 14.sp)
        }
        if (favourite) {
            Spacer(Modifier.width(6.dp))
            Icon(Icons.Filled.Star, null, tint = pal.warning, modifier = Modifier.size(16.dp))
        }
    }
}
