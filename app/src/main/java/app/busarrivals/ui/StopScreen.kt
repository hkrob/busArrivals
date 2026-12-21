package app.busarrivals.ui

import androidx.compose.ui.text.withStyle
import androidx.compose.animation.togetherWith
import app.busarrivals.tr
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.busarrivals.StopArrivals
import app.busarrivals.data.ArrivalSort
import app.busarrivals.data.Destination
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Close
import app.busarrivals.data.Arrivals
import app.busarrivals.data.Geo
import app.busarrivals.data.Lang
import app.busarrivals.data.RouteArrivals
import app.busarrivals.data.Stop
import app.busarrivals.ui.theme.Pal
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class StopUi(
    val stop: Stop?,
    val lang: Lang,
    val arrivals: StopArrivals,
    val sort: ArrivalSort,
    val now: Instant,
    val isFavourite: Boolean,
    val favRouteKeys: Set<String>,
    /** Metres from the user, when their location is known. */
    val distance: Double?,
    /** Citybus stops can't list routes until the stop index has been built. */
    val waitingForIndex: Boolean = false,
    /** Whether a row is a favourite bus here; by default by its key (see MainViewModel.isFavRoute). */
    val isFavRoute: ((RouteArrivals) -> Boolean)? = null,
    /** The "Going to" filter, and each route's stops as loaded for it (null: couldn't be loaded). */
    val destQuery: String = "",
    val destLines: Map<String, List<Stop>?> = emptyMap(),
    val destLoading: Boolean = false,
)

interface StopActions {
    fun setSort(s: ArrivalSort)
    /** "Try again", when the times couldn't be loaded. */
    fun retry() {}
    fun setDestQuery(q: String) {}
    fun toggleFavStop()
    fun toggleFavRoute(r: RouteArrivals)
    fun openBus(r: RouteArrivals)
    fun goHome()
    /** Opens the full map on the Home tab, centred on this stop. */
    fun showOnMap() {}
    /** Opens this stop in Google Maps. */
    fun openInGoogleMaps() {}
    /** Sends someone a link to this stop. */
    fun share() {}
}

private val clock = DateTimeFormatter.ofPattern("HH:mm:ss")

/** "Updated 14:41:05" in the phone's own time zone. */
fun updatedLabel(t: Instant, zone: ZoneId = ZoneId.systemDefault()): String = tr("Updated ", "更新於 ") + clock.format(t.atZone(zone))

/** The small map of a stop, with a tap target over it that opens the full map. */
@Composable
fun StopMapCard(map: @Composable (Modifier) -> Unit, onGoogle: (() -> Unit)? = null, onOpen: () -> Unit) {
    val pal = Pal.current
    Box(
        Modifier.padding(horizontal = 24.dp, vertical = 8.dp).fillMaxWidth().height(132.dp)
            .clip(RoundedCornerShape(18.dp)).background(pal.key),
    ) {
        map(Modifier.fillMaxSize())
        // Over the map: the map itself ignores touches, so the page still scrolls through it.
        Box(
            Modifier.fillMaxSize()
                .clickable(onClickLabel = tr("Open the full map", "打開完整地圖")) { onOpen() }
                .semantics { contentDescription = tr("Map showing where this stop is", "顯示巴士站位置的地圖") },
        )
        Row(Modifier.align(Alignment.BottomEnd).padding(end = 10.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            // Its own button over the map: the stop in Google Maps (the app, or the website).
            // The target is finger-sized, larger than the pill: a near miss would open the other map.
            if (onGoogle != null) Box(
                Modifier.clickable(onClickLabel = tr("Open this stop in Google Maps", "在 Google 地圖打開此站")) { onGoogle() }
                    .padding(start = 12.dp, end = 4.dp, top = 14.dp, bottom = 10.dp),
            ) {
                Text(
                    tr("Google Maps", "Google 地圖"), color = pal.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(pal.bg).padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
            Text(
                tr("Open map", "打開地圖"), color = pal.onAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 14.dp, bottom = 10.dp).clip(RoundedCornerShape(50)).background(pal.accent).padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
fun StopContent(ui: StopUi, actions: StopActions, header: @Composable () -> Unit, map: (@Composable (Modifier) -> Unit)? = null) {
    val pal = Pal.current
    val stop = ui.stop
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
        item(key = "#header") { header() }
        if (stop == null) {
            item(key = "#none") {
                EmptyState(tr("No stop chosen", "未選擇巴士站"), tr("Pick a bus stop on the map, or from your favourites, to see the next buses.", "在地圖或收藏中選擇巴士站，查看下一班車。"), tr("Open the map", "打開地圖"), actions::goHome)
            }
            return@LazyColumn
        }
        item(key = "#stop") {
            Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, bottom = 4.dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f).padding(top = 4.dp)) {
                        Text(stop.name.main(ui.lang), color = pal.text, fontSize = 28.sp, fontWeight = FontWeight.Light, lineHeight = 34.sp, modifier = Modifier.semantics { heading() })
                        SecondName(stop.name, ui.lang, 20.sp, color = pal.text, maxLines = 2)
                    }
                    IconBtn(androidx.compose.material.icons.Icons.Outlined.Share, tr("Share this stop", "分享此站"), actions::share, pal.keyText)
                    IconBtn(
                        if (ui.isFavourite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                        if (ui.isFavourite) tr("Remove stop from favourites", "從收藏移除此站") else tr("Add stop to favourites", "收藏此站"),
                        actions::toggleFavStop,
                        if (ui.isFavourite) pal.warning else pal.keyText,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    stop.cos.forEach { CompanyTag(it) }
                    // When the times are from is in the bar at the top.
                    ui.distance?.let { Text(tr("", "距離 ") + Geo.distanceLabel(it) + tr(" away", ""), color = pal.subtext, fontSize = 14.sp) }
                }
            }
        }
        if (map != null) item(key = "#map") { StopMapCard(map, actions::openInGoogleMaps, actions::showOnMap) }
        val all = Arrivals.sort(ui.arrivals.rows.map { Arrivals.current(it, ui.now) }, ui.sort)
        if (all.size > 1) item(key = "#sort") { SortBar(ArrivalSort.entries.map { it.label }, ui.sort.ordinal) { actions.setSort(ArrivalSort.entries[it]) } }
        if (all.size > 1 || ui.destQuery.isNotEmpty()) item(key = "#dest") { DestField(ui.destQuery, actions::setDestQuery) }
        // The "Going to" filter: the rows it keeps, each with where it reaches the place; null when it's off. A route
        // whose stops couldn't be loaded (or haven't yet) is matched on its destination alone.
        val q = Destination.searchKey(ui.destQuery)
        val kept = if (q.isEmpty()) null else all.mapNotNull { r -> Destination.hit(stop, ui.destLines[Destination.routeOf(r).key], r.dest, q)?.let { r to it } }
        val rows = kept?.map { it.first } ?: all
        val hits = kept?.toMap().orEmpty()
        if (kept != null) {
            val note = when {
                ui.destLoading -> tr("Checking where each bus goes…", "正在查看各路線途經的車站…")
                all.any { Destination.routeOf(it).key in ui.destLines && ui.destLines[Destination.routeOf(it).key] == null } ->
                    tr("Some routes' stops couldn't be loaded; for those, only the destination was checked.", "部分路線的車站未能載入，這些路線只按終點站篩選。")
                else -> null
            }
            if (note != null) item(key = "#destNote") { Text(note, color = pal.subtext, fontSize = 13.sp, modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 8.dp)) }
            if (kept.isEmpty() && all.isNotEmpty() && !ui.destLoading) item(key = "#destNone") {
                EmptyState(
                    tr("No bus from here goes there", "此站沒有巴士前往該處"),
                    tr("No bus at this stop passes a stop called “${ui.destQuery.trim()}”.", "此站沒有巴士途經名稱包含「${ui.destQuery.trim()}」的車站。"),
                    tr("Show all buses", "顯示所有巴士"),
                ) { actions.setDestQuery("") }
            }
        }
        if (all.isEmpty()) {
            item(key = "#empty") {
                when {
                    ui.arrivals.loading || (ui.arrivals.updatedAt == null && ui.arrivals.error == null) ->
                        SkeletonRows(4)
                    ui.arrivals.error != null ->
                        EmptyState(tr("Couldn't load the times", "無法載入到站時間"), tr("Check your connection, then try again.", "請檢查網絡連線，然後再試一次。"), tr("Try again", "再試一次"), actions::retry)
                    ui.waitingForIndex ->
                        EmptyState(tr("Still loading Citybus stops", "仍在載入城巴巴士站"), tr("Citybus routes for this stop will show once the stop list has finished loading.", "巴士站列表載入完成後，會顯示此站的城巴路線。"))
                    else ->
                        EmptyState(tr("No buses due", "暫時沒有班次"), tr("No route at this stop has an arrival time right now. Late at night, services may have finished.", "此站暫時沒有路線提供到站時間。深夜時段，服務可能已經結束。"))
                }
            }
        }
        items(rows, key = { "${it.co}:${it.route}:${it.dir}:${it.serviceType}" }) { r -> Column(Modifier.animateItem()) {
            ArrivalRow(r, ui.lang, ui.now, favourite = ui.isFavRoute?.invoke(r) ?: (r.favKey(stop.key) in ui.favRouteKeys), onClick = { actions.openBus(r) }, onLongPress = { actions.toggleFavRoute(r) },
                subtitle = hits[r]?.let { Destination.reachesLabel(it, ui.lang) }, speakSubtitle = true)
            HorizontalDivider(Modifier.padding(horizontal = 24.dp), color = pal.key)
        } }
        if (rows.isNotEmpty()) item(key = "#hint") {
            Text(tr("Tap a bus for its route. Touch and hold to add it to favourites.", "輕按路線查看詳情；按住可加入收藏。"), color = pal.subtext, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp))
        }
    }
}

/** The stop page's "Going to" box: shows only the buses that pass a stop with that name. */
@Composable
private fun DestField(query: String, onChange: (String) -> Unit) {
    val pal = Pal.current
    val label = tr("Show only buses going to a place", "只顯示前往某地的巴士")
    androidx.compose.material3.OutlinedTextField(
        value = query, onValueChange = onChange,
        modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 8.dp).semantics { contentDescription = label },
        singleLine = true,
        placeholder = { Text(tr("Going to… e.g. Central", "目的地，例如 中環"), color = pal.subtext, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(androidx.compose.material.icons.Icons.Outlined.Search, null, tint = pal.subtext) },
        trailingIcon = if (query.isEmpty()) null else ({ IconBtn(androidx.compose.material.icons.Icons.Outlined.Close, tr("Clear", "清除"), { onChange("") }, pal.subtext) }),
        textStyle = androidx.compose.ui.text.TextStyle(fontSize = 17.sp, color = pal.text),
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search, autoCorrectEnabled = false),
        shape = RoundedCornerShape(14.dp),
        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(focusedBorderColor = pal.accent, unfocusedBorderColor = pal.key, cursorColor = pal.accent),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ArrivalRow(r: RouteArrivals, lang: Lang, now: Instant, favourite: Boolean, onClick: () -> Unit = {}, onLongPress: () -> Unit, subtitle: String? = null, speakSubtitle: Boolean = false, loading: Boolean = false, ownName: String? = null) {
    val pal = Pal.current
    val next = r.next
    val later = r.times.drop(1).take(2).map { Arrivals.minutes(it, now) }
    // On a route both companies run (619: KMB and Citybus) each time is marked with its company's colour.
    val joint = r.cos != null && r.partner != null
    val detail = when {
        later.isNotEmpty() -> tr("then ", "其後 ") + later.joinToString(", ") + tr(" min", " 分鐘")
        else -> r.remark.of(lang)
    }
    fun whose(i: Int) = if (joint) " (" + r.coAt(i).name2 + ")" else ""
    val spoken = (ownName?.let { "$it, " } ?: "") + tr("Route ", "路線 ") + r.route + tr(" to ", " 往 ") + r.dest.of(lang) + ", " +
        (next?.let { Arrivals.label(it, now) + whose(0) } ?: if (loading) tr("loading", "載入中") else tr("no time given", "沒有時間")) +
        (if (later.isNotEmpty()) ", " + tr("then ", "其後 ") + later.mapIndexed { i, m -> "$m" + tr(" min", " 分鐘") + whose(i + 1) }.joinToString(", ") else "") +
        (if (speakSubtitle && subtitle != null) ", $subtitle" else "") +
        if (favourite) tr(", favourite", "，已收藏") else ""
    Row(
        Modifier.fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongPress, onLongClickLabel = if (favourite) tr("Remove from favourites", "從收藏移除") else tr("Add to favourites", "加入收藏"))
            .semantics(mergeDescendants = true) { contentDescription = spoken }
            .padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RouteBadge(r.route, r.co)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(ownName ?: ("→ " + r.dest.main(lang)), color = pal.text, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (favourite) Icon(Icons.Filled.Star, null, tint = pal.warning, modifier = Modifier.padding(start = 6.dp).size(16.dp))
            }
            if (ownName != null) Text("→ " + r.dest.of(lang), color = pal.subtext, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            else SecondName(r.dest, lang, 14.sp, color = pal.text, modifier = Modifier.padding(start = 18.dp))
            if (joint && later.isNotEmpty()) {
                val text = androidx.compose.ui.text.buildAnnotatedString {
                    subtitle?.let { append("$it · ") }
                    append(tr("then ", "其後 "))
                    later.forEachIndexed { i, m ->
                        if (i > 0) append(", ")
                        withStyle(androidx.compose.ui.text.SpanStyle(color = companyColor(r.coAt(i + 1)))) { append("● ") }
                        append("$m")
                    }
                    append(tr(" min", " 分鐘"))
                }
                Text(text, color = pal.subtext, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            } else {
                val sub = listOfNotNull(subtitle, detail.takeIf { it.isNotBlank() }).joinToString(" · ")
                if (sub.isNotBlank()) Text(sub, color = pal.subtext, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.width(8.dp))
        if (joint && next != null) Box(Modifier.padding(end = 6.dp).size(8.dp).clip(androidx.compose.foundation.shape.CircleShape).background(companyColor(r.coAt(0))))
        // The minutes roll down as they count down, so a change catches the eye without a jump.
        androidx.compose.animation.AnimatedContent(
            targetState = next?.let { Arrivals.minutes(it, now) },
            transitionSpec = {
                (androidx.compose.animation.slideInVertically { -it / 2 } + androidx.compose.animation.fadeIn()) togetherWith
                    (androidx.compose.animation.slideOutVertically { it / 2 } + androidx.compose.animation.fadeOut())
            },
            contentAlignment = Alignment.CenterEnd,
            label = "minutes",
        ) { m ->
            when (m) {
                null -> if (loading) SkeletonBar(40.dp, 24.dp) else Text("—", color = pal.subtext, fontSize = 24.sp, fontWeight = FontWeight.Light)
                0L -> Text(tr("Due", "即將到站"), color = pal.positive, fontSize = if (app.busarrivals.Tr.zh) 17.sp else 24.sp /* 即將到站 is four full-width characters */, fontWeight = FontWeight.Bold)
                else -> Row(verticalAlignment = Alignment.Bottom) {
                    Text("$m", color = pal.text, fontSize = 32.sp, fontWeight = FontWeight.Light)
                    Text(tr(" min", " 分鐘"), color = pal.subtext, fontSize = 13.sp, modifier = Modifier.padding(bottom = 6.dp))
                }
            }
        }
    }
}
