package app.busarrivals.ui

import app.busarrivals.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.clickable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import app.busarrivals.data.RouteTrack
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.busarrivals.BusDetail
import app.busarrivals.data.Arrivals
import app.busarrivals.data.Lang
import app.busarrivals.data.RouteLine
import app.busarrivals.data.RouteStop
import app.busarrivals.ui.theme.Pal
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Passed stops shown above the bus before the rest fold away. */
const val KEEP_PASSED = 2

data class BusUi(
    val detail: BusDetail,
    val lang: Lang,
    val now: Instant,
    val favourite: Boolean,
    val favStopKeys: Set<String> = emptySet(),
    /** The arrival alert on this bus, if one is set. */
    val alert: app.busarrivals.alert.AlertRequest? = null,
)

interface BusActions {
    fun back()
    fun refresh()
    fun toggleFavourite()
    /** Touch and hold a stop on the route: add it to (or remove it from) favourite stops. */
    fun toggleStop(s: RouteStop)
    /** Alert when the bus is [minutes] away. */
    fun setAlert(minutes: Int)
    fun cancelAlert()
    /** Opens the full map on the Home tab at your stop. */
    fun showOnMap() {}
    /** Opens the full map on the Home tab at a stop on the route. */
    fun showStopOnMap(s: RouteStop) {}
    /** Opens your stop, or a stop on the route, in Google Maps. */
    fun openInGoogleMaps() {}
    fun openStopInGoogleMaps(s: RouteStop) {}
}

private val hhmm = DateTimeFormatter.ofPattern("HH:mm")
private fun clockOf(t: Instant) = hhmm.format(t.atZone(ZoneId.of("Asia/Hong_Kong")))

/** Where a stop sits relative to the bus that's coming to your stop. */
enum class StopState { Passed, Ahead, Mine, Beyond }

fun stateOf(line: RouteLine, i: Int): StopState = when {
    i == line.mine -> StopState.Mine
    line.busBefore != null && i < line.busBefore -> StopState.Passed
    i > line.mine -> StopState.Beyond
    else -> StopState.Ahead
}

@Composable
fun BusContent(
    ui: BusUi,
    actions: BusActions,
    map: (@Composable (Modifier) -> Unit)? = null,
    /** The small map for a stop on the route, or null when its place isn't known. */
    stopMap: (RouteStop) -> (@Composable (Modifier) -> Unit)? = { null },
) {
    val pal = Pal.current
    val d = ui.detail
    val r = Arrivals.current(d.row, ui.now)
    val line = d.line
    val list = rememberLazyListState()
    // Passed stops beyond the last couple fold into one row, so the bus and your stop sit right under the arrivals.
    var showPassed by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    // The stop on the route whose small map is open under it (tap a stop to open, tap again to close).
    var mapAt by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf<String?>(null) }
    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = 32.dp)) {
        item(key = "#bar") {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                IconBtn(Icons.AutoMirrored.Outlined.ArrowBack, tr("Back", "返回"), actions::back, pal.keyText)
                Spacer(Modifier.weight(1f))
                Text(
                    d.error ?: d.updatedAt?.let { updatedLabel(it) } ?: tr("Loading…", "載入中…"),
                    color = if (d.error != null) pal.negative else pal.subtext, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                )
                IconBtn(Icons.Outlined.Refresh, tr("Refresh", "重新整理"), actions::refresh, pal.keyText)
                AlertButton(ui, actions)
                IconBtn(
                    if (ui.favourite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                    if (ui.favourite) tr("Remove bus from favourites", "從收藏移除此路線") else tr("Add bus to favourites", "收藏此路線"),
                    actions::toggleFavourite, if (ui.favourite) pal.warning else pal.keyText,
                )
            }
        }
        item(key = "#title") {
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                RouteBadge(r.route, r.co)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "→ " + r.dest.main(ui.lang), color = pal.text, fontSize = 22.sp, fontWeight = FontWeight.Light, lineHeight = 28.sp,
                        modifier = Modifier.semantics { heading() },
                    )
                    SecondName(r.dest, ui.lang, 17.sp, color = pal.text, maxLines = 2, modifier = Modifier.padding(start = 24.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CompanyTag(r.co)
                        r.partner?.let { CompanyTag(it.co) }
                        Text(tr("at ", "於 ") + d.stop.name.of(ui.lang), color = pal.subtext, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        item(key = "#next") { NextArrivals(ui) }
        ui.alert?.let { a ->
            item(key = "#alert") {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 8.dp).clip(RoundedCornerShape(12.dp))
                        .background(pal.accent.copy(alpha = 0.12f)).padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.NotificationsActive, null, tint = pal.accent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        tr("Alert at ${a.minutes} min before the ${clockOf(Instant.ofEpochMilli(a.target))} bus. Works with the app closed.", "${clockOf(Instant.ofEpochMilli(a.target))} 班次到站前 ${a.minutes} 分鐘提醒你。關閉應用程式後仍然有效。"),
                        color = pal.text, fontSize = 13.sp, modifier = Modifier.weight(1f),
                    )
                    Text(tr("Cancel", "取消"), color = pal.accent, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable(onClick = actions::cancelAlert).padding(start = 10.dp))
                }
            }
        }
        if (map != null) item(key = "#map") { StopMapCard(map, actions::openInGoogleMaps, actions::showOnMap) }
        item(key = "#routeHeader") {
            Header(tr("Route", "路線"))
            val summary = when {
                line == null && d.loading -> tr("Loading the route…", "正在載入路線…")
                line == null -> tr("Route not available right now", "暫時無法取得路線")
                line.busBefore == null -> line.stops.size.toString() + tr(" stops · no bus on its way to your stop yet", " 個站 · 暫時沒有巴士駛向你的車站")
                else -> line.stops.size.toString() + tr(" stops · ", " 個站 · ") + busWhere(line, ui.lang)
            }
            Text(summary, color = pal.subtext, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 24.dp).padding(bottom = 8.dp))
            // The line follows this company's buses only; the times above include both.
            r.partner?.let { p ->
                Text(tr("Shows ${r.co.name2} buses. ${p.co.name2} also runs this route; its buses are in the times above.",
                    "只顯示${r.co.name2}巴士。${p.co.name2}亦行走此路線，其班次已包括在上面的時間。"),
                    color = pal.subtext, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 24.dp).padding(bottom = 8.dp))
            }
        }
        if (line != null) {
            val passed = line.busBefore ?: 0
            val hidden = if (showPassed) 0 else (passed - KEEP_PASSED).coerceAtLeast(0)
            if (hidden > 0) item(key = "#earlier") {
                Text(
                    tr("Show $hidden earlier stop${if (hidden == 1) "" else "s"} the bus has passed", "顯示巴士已經過的 $hidden 個站"),
                    color = pal.accent, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.fillMaxWidth().clickable { showPassed = true }.padding(start = 72.dp, end = 24.dp, top = 6.dp, bottom = 10.dp),
                )
            }
            val shown = line.stops.withIndex().drop(hidden)
            items(shown.toList(), key = { (i, s) -> "s$i:${s.id}" }) { (i, s) ->
                val busHere = line.busBefore == i
                val key = "$i:${s.id}"
                val stopMapHere = stopMap(s)
                StopLineRow(
                    s, RouteTrack.ourTime(line, i)?.takeIf { !Arrivals.gone(it, ui.now) }, stateOf(line, i), ui.lang, ui.now,
                    favourite = "${d.row.co.name}:${s.id}" in ui.favStopKeys, onLongPress = { actions.toggleStop(s) },
                    first = i == 0, last = i == line.stops.lastIndex,
                    busArriving = busHere && !line.busAtStop,
                    busAtStop = busHere && line.busAtStop,
                    mapOpen = mapAt == key,
                    onTap = stopMapHere?.let { { mapAt = if (mapAt == key) null else key } },
                )
                if (mapAt == key && stopMapHere != null) {
                    // The route line carries on beside the map, in the colour of the segment after this stop.
                    val after = if (i == line.stops.lastIndex) Color.Transparent
                        else if (stateOf(line, i) == StopState.Passed) pal.subtext.copy(alpha = 0.3f) else pal.accent
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                        Box(Modifier.padding(start = 40.dp).width(4.dp).fillMaxHeight().background(after))
                        Box(Modifier.weight(1f)) { StopMapCard(stopMapHere, { actions.openStopInGoogleMaps(s) }) { actions.showStopOnMap(s) } }
                    }
                }
            }
            item(key = "#hint") {
                Text(tr("Tap a stop to see where it is. Touch and hold to add it to favourites.", "輕按巴士站查看位置；按住可加入收藏。"), color = pal.subtext, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp))
            }
        }
    }
}

@Composable
private fun AlertButton(ui: BusUi, actions: BusActions) {
    val pal = Pal.current
    var open by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    Box {
        IconBtn(
            if (ui.alert != null) Icons.Filled.NotificationsActive else Icons.Outlined.NotificationsNone,
            if (ui.alert != null) tr("Arrival alert set", "已設定到站提醒") else tr("Set an arrival alert", "設定到站提醒"),
            { open = true }, if (ui.alert != null) pal.accent else pal.keyText,
        )
        androidx.compose.material3.DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Text(tr("Alert me when it's…", "提醒我當巴士…"), color = pal.subtext, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            app.busarrivals.alert.AlertService.CHOICES.forEach { m ->
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(tr("$m min away", "還有 $m 分鐘"), fontWeight = if (ui.alert?.minutes == m) FontWeight.Bold else FontWeight.Normal) },
                    onClick = { open = false; actions.setAlert(m) },
                )
            }
            if (ui.alert != null) {
                androidx.compose.material3.DropdownMenuItem(text = { Text(tr("Cancel alert", "取消提醒"), color = pal.negative) }, onClick = { open = false; actions.cancelAlert() })
            }
        }
    }
}

private fun busWhere(line: RouteLine, lang: Lang): String {
    val i = line.busBefore ?: return ""
    val s = line.stops[i].name.of(lang)
    val away = line.mine - i
    val stopsAway = when (away) { 0 -> ""; 1 -> tr(", 1 stop away", "，相距 1 個站"); else -> tr(", $away stops away", "，相距 $away 個站") }
    return when {
        line.busAtStop -> tr("bus at $s", "巴士在 $s") + stopsAway
        i == 0 -> tr("bus not yet left $s", "巴士未從 $s 開出")
        else -> tr("bus approaching $s", "巴士即將到達 $s") + stopsAway
    }
}

@Composable
private fun NextArrivals(ui: BusUi) {
    val pal = Pal.current
    val d = ui.detail
    val r = Arrivals.current(d.row, ui.now)
    Header(tr("Next arrivals", "下一班車"))
    Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 12.dp)) {
        if (r.times.isEmpty()) {
            Text(
                r.remark.of(ui.lang).ifBlank { if (d.loading) tr("Loading…", "載入中…") else if ((d.error != null && d.updatedAt == null) || d.row.times.isNotEmpty()) tr("No current times", "沒有最新的到站時間") else tr("No buses due", "暫時沒有班次") },
                color = pal.subtext, fontSize = 16.sp, modifier = Modifier.padding(top = 6.dp),
            )
            return
        }
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.Bottom) {
            r.times.take(3).forEachIndexed { i, t ->
                val m = Arrivals.minutes(t, ui.now)
                Column(Modifier.semantics(mergeDescendants = true) { contentDescription = (if (m == 0L) tr("Due", "即將到站") else tr("$m minutes", "$m 分鐘")) + tr(", at ", "，") + clockOf(t) + (if (r.partner != null) ", " + r.coAt(i).name2 else "") }) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        if (m == 0L) {
                            Text(tr("Due", "即將到站"), color = pal.positive, fontSize = if (i == 0) 40.sp else 26.sp, fontWeight = FontWeight.Bold)
                        } else {
                            Text("$m", color = if (i == 0) pal.text else pal.subtext, fontSize = if (i == 0) 52.sp else 30.sp, fontWeight = FontWeight.Light)
                            Text(tr(" min", " 分鐘"), color = pal.subtext, fontSize = 14.sp, modifier = Modifier.padding(bottom = if (i == 0) 10.dp else 5.dp))
                        }
                    }
                    Text(clockOf(t), color = pal.subtext, fontSize = 13.sp)
                    if (r.partner != null) Box(Modifier.padding(top = 4.dp)) { CompanyTag(r.coAt(i)) }
                }
            }
        }
        val p = r.partner
        if (p == null) {
            r.remark.of(ui.lang).takeIf { it.isNotBlank() }?.let { Text(it, color = pal.subtext, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp)) }
        } else {
            // Each company's own note ("Scheduled Bus"), for the companies among the times shown.
            val shown = r.times.take(3).indices.map { r.coAt(it) }.toSet()
            listOf(r.co to r.remark, p.co to p.remark).forEach { (co, rm) ->
                val text = rm.of(ui.lang)
                if (co in shown && text.isNotBlank()) Text(co.name2 + tr(": ", "：") + text, color = pal.subtext, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}

/**
 * One stop on the route's timeline. Passed stops are faded with a grey line; stops the bus still has to reach are drawn
 * in the accent colour; your stop is a large ring with a tag; the bus itself sits on the line where it is now.
 */
@Composable
private fun StopLineRow(
    s: RouteStop, time: Instant?, state: StopState, lang: Lang, now: Instant,
    favourite: Boolean, onLongPress: () -> Unit,
    first: Boolean, last: Boolean, busArriving: Boolean, busAtStop: Boolean,
    mapOpen: Boolean = false, onTap: (() -> Unit)? = null,
) {
    val pal = Pal.current
    val passed = state == StopState.Passed
    val lineColor = if (passed) pal.subtext.copy(alpha = 0.3f) else pal.accent
    // The segment above a stop leads into it: grey once the bus has travelled it (passed stops, or the bus is at this stop).
    val aboveColor = if (passed || busAtStop) pal.subtext.copy(alpha = 0.3f) else pal.accent
    val spoken = s.name.of(lang) + when (state) {
        StopState.Passed -> tr(", passed", "，已經過")
        StopState.Mine -> tr(", your stop", "，你的車站")
        else -> ""
    } + (if (busAtStop) tr(", bus is here", "，巴士在此") else "") + (if (busArriving) tr(", bus arriving next", "，巴士下一站到達") else "") +
        (if (!passed && time != null) ", ${Arrivals.label(time, now)}" else "") + (if (favourite) tr(", favourite", "，已收藏") else "")
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val longLabel = if (favourite) tr("Remove stop from favourites", "從收藏移除此站") else tr("Add stop to favourites", "收藏此站")

    // Tap shows the stop's small map; touch and hold favourites it. The same two actions for TalkBack.
    Column(
        Modifier.fillMaxWidth()
            .pointerInput(onLongPress, onTap) {
                detectTapGestures(
                    onTap = onTap?.let { t -> { _ -> t() } },
                    onLongPress = { haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress); onLongPress() },
                )
            }
            .semantics(mergeDescendants = true) {
                contentDescription = spoken
                onLongClick(longLabel) { onLongPress(); true }
                if (onTap != null) onClick(if (mapOpen) tr("Hide map", "隱藏地圖") else tr("Show where this stop is", "顯示巴士站位置")) { onTap(); true }
            },
    ) {
        if (busArriving) BusMarkerRow(pal.subtext.copy(alpha = 0.3f), pal.accent)
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            // The track: a line through a dot.
            Box(Modifier.width(36.dp).fillMaxHeight(), contentAlignment = Alignment.Center) {
                Column(Modifier.fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.width(4.dp).weight(1f).background(if (first) Color.Transparent else aboveColor))
                    Box(Modifier.width(4.dp).weight(1f).background(if (last) Color.Transparent else lineColor))
                }
                when {
                    busAtStop -> Box(Modifier.size(30.dp).clip(CircleShape).background(pal.accent), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.DirectionsBus, null, tint = pal.onAccent, modifier = Modifier.size(18.dp))
                    }
                    state == StopState.Mine -> Box(Modifier.size(22.dp).clip(CircleShape).background(pal.bg).border(5.dp, pal.accent, CircleShape))
                    passed -> Box(Modifier.size(10.dp).clip(CircleShape).background(pal.subtext.copy(alpha = 0.4f)))
                    else -> Box(Modifier.size(14.dp).clip(CircleShape).background(pal.bg).border(3.dp, pal.accent, CircleShape))
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f).padding(vertical = if (state == StopState.Mine) 14.dp else 10.dp).alpha(if (passed) 0.45f else 1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        s.name.main(lang), color = if (state == StopState.Mine) pal.accent else pal.text,
                        fontSize = if (state == StopState.Mine) 17.sp else 15.sp,
                        fontWeight = if (state == StopState.Mine) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                    )
                    if (favourite) Icon(Icons.Filled.Star, tr("Favourite stop", "已收藏的巴士站"), tint = pal.warning, modifier = Modifier.padding(start = 6.dp).size(16.dp))
                }
                SecondName(s.name, lang, 14.sp, color = if (state == StopState.Mine) pal.accent else pal.subtext)
                if (state == StopState.Mine) {
                    Text(
                        tr("YOUR STOP", "你的車站"), color = pal.accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp,
                        modifier = Modifier.padding(top = 3.dp).clip(RoundedCornerShape(50)).background(pal.accent.copy(alpha = 0.16f)).padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                if (busAtStop) Text(tr("Bus is here", "巴士在此"), color = pal.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            // Times only where the bus still has to go: at a passed stop the "next bus" would be the one after.
            if (!passed && time != null) {
                Text(
                    Arrivals.label(time, now), color = if (state == StopState.Mine) pal.accent else pal.subtext,
                    fontSize = if (state == StopState.Mine) 16.sp else 14.sp, fontWeight = if (state == StopState.Mine) FontWeight.Bold else FontWeight.Normal,
                )
            }
        }
    }
}

/** The bus between two stops: a bus icon on the line, with the line grey above it (travelled) and coloured below. */
@Composable
private fun BusMarkerRow(above: Color, below: Color) {
    val pal = Pal.current
    Row(Modifier.fillMaxWidth().height(40.dp).padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(36.dp).fillMaxHeight(), contentAlignment = Alignment.Center) {
            Column(Modifier.fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.width(4.dp).weight(1f).background(above))
                Box(Modifier.width(4.dp).weight(1f).background(below))
            }
            Box(Modifier.size(30.dp).clip(CircleShape).background(pal.accent), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.DirectionsBus, null, tint = pal.onAccent, modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(tr("Your bus", "你的巴士"), color = pal.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}
