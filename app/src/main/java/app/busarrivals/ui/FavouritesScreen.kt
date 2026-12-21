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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import app.busarrivals.data.Favourites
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
    val editing: Boolean = false,
)

interface FavouritesActions {
    fun openStop(s: FavStop)
    fun openBus(f: FavRoute, r: RouteArrivals)
    fun removeStop(s: FavStop)
    fun removeRoute(r: FavRoute)
    fun goHome()
    fun setEditing(v: Boolean) {}
    fun moveStop(s: FavStop, by: Int) {}
    fun renameStop(s: FavStop, label: String) {}
    fun renameRoute(r: FavRoute, label: String) {}
}

/** The live row for a favourite bus, or an empty one (no times yet) so it still shows. */
fun FavouritesUi.rowFor(f: FavRoute): RouteArrivals =
    arrivals[f.stop.key]?.rows?.firstOrNull { it.answersFor(f.co, f.route, f.dir, f.serviceType) }?.let { Arrivals.current(it, now) }?.seenAs(f.co, f.dir, f.serviceType)
        ?: RouteArrivals(f.co, f.route, f.dir, f.serviceType, f.dest, emptyList(), Names("", ""))

@Composable
fun FavouritesContent(ui: FavouritesUi, actions: FavouritesActions, header: @Composable () -> Unit) {
    val pal = Pal.current
    var naming by remember { mutableStateOf<Naming?>(null) }
    naming?.let { n -> RenameDialog(n) { naming = null } }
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
        if (ui.editing) { editRows(ui, actions) { naming = it }; return@LazyColumn }
        if (ui.routes.isNotEmpty()) {
            item(key = "#buses") { EditHeader(tr("Buses", "路線"), false, actions) }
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
                    ownName = f.label,
                )
                HorizontalDivider(Modifier.padding(horizontal = 24.dp), color = pal.key)
            } }
        }
        if (ui.stops.isNotEmpty()) {
            item(key = "#stops") { if (ui.routes.isEmpty()) EditHeader(tr("Bus stops", "巴士站"), false, actions) else Header(tr("Bus stops", "巴士站")) }
            items(ui.stops, key = { "s" + it.key }) { s -> Column(Modifier.animateItem()) {
                FavStopRow(ui.shown(s), ui.arrivals[s.key], ui.lang, ui.now, { actions.openStop(s) }, { actions.removeStop(s) }, s.label)
                HorizontalDivider(Modifier.padding(horizontal = 24.dp), color = pal.key)
            } }
        }
        item(key = "#hint") {
            Text(tr("Touch and hold a favourite to remove it.", "按住收藏項目即可移除。"), color = pal.subtext, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp))
        }
    }
}

/** "Edit" or "Done", beside the page's first heading. */
@Composable
private fun EditHeader(title: String, editing: Boolean, actions: FavouritesActions) {
    Row(Modifier.fillMaxWidth().padding(end = 12.dp), verticalAlignment = Alignment.Bottom) {
        Header(title, Modifier.weight(1f))
        TextButton(onClick = { actions.setEditing(!editing) }, modifier = Modifier.height(48.dp).offset(y = 12.dp)) {
            Text(if (editing) tr("Done", "完成") else tr("Edit", "編輯"), color = Pal.current.accent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** A favourite being renamed: its real name, its own name now, and where the new one goes. */
private class Naming(val real: String, val current: String, val save: (String) -> Unit)

@Composable
private fun RenameDialog(n: Naming, close: () -> Unit) = androidx.compose.ui.window.Dialog(onDismissRequest = close) {
    RenameForm(n.real, n.current, { n.save(it); close() }, close)
}

/** The dialog's contents, apart so tests can render it (a text field in a dialog never idles under Robolectric). */
@Composable
fun RenameForm(real: String, current: String, onSave: (String) -> Unit, onCancel: () -> Unit) {
    val pal = Pal.current
    // Selected, so typing replaces it.
    var text by remember { mutableStateOf(TextFieldValue(current, TextRange(0, current.length))) }
    val focus = remember { FocusRequester() }
    Column(Modifier.fillMaxWidth().background(pal.bg, RoundedCornerShape(28.dp)).padding(24.dp)) {
        Text(tr("Rename", "重新命名"), color = pal.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(real, color = pal.subtext, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
        OutlinedTextField(
            text, { v -> if (v.text.length <= Favourites.MAX_LABEL * 2) text = v },
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp).focusRequester(focus).semantics { contentDescription = tr("Name", "名稱") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onSave(text.text) }),
            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 16.sp, color = pal.text),
            shape = RoundedCornerShape(14.dp),
            colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(focusedBorderColor = pal.accent, unfocusedBorderColor = pal.key, cursorColor = pal.accent),
        )
        Text(tr("Leave it empty to use the original name.", "留空即使用原來的名稱。"), color = pal.subtext, fontSize = 13.sp)
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onCancel) { Text(tr("Cancel", "取消"), color = pal.accent, fontSize = 14.sp) }
            TextButton(onClick = { onSave(text.text) }) { Text(tr("Save", "儲存"), color = pal.accent, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
        }
    }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
}

/** Favourites being edited: names and buttons, no times, in saved order so nothing moves under the finger. */
private fun LazyListScope.editRows(ui: FavouritesUi, actions: FavouritesActions, rename: (Naming) -> Unit) {
    val lang = ui.lang
    if (ui.routes.isNotEmpty()) item(key = "#buses") { EditHeader(tr("Buses", "路線"), true, actions) }
    items(ui.routes, key = { "r" + it.key }) { f ->
        val real = "→ " + f.dest.of(lang)
        val at = tr("at ", "於 ") + f.stop.name.of(lang)
        val said = f.label ?: "${f.route} ${f.dest.of(lang)}"
        EditRow(Modifier.animateItem(), f.label ?: real, if (f.label != null) "$real · $at" else at, lead = { RouteBadge(f.route, f.co) }) {
            EditBtn(Icons.Outlined.Edit, tr("Rename ${said}", "重新命名 ${said}")) { rename(Naming("${f.route} $real", f.label.orEmpty()) { actions.renameRoute(f, it) }) }
            EditBtn(Icons.Outlined.Close, tr("Remove ${said}", "移除 ${said}")) { actions.removeRoute(f) }
        }
    }
    if (ui.stops.isNotEmpty()) item(key = "#stops") { if (ui.routes.isEmpty()) EditHeader(tr("Bus stops", "巴士站"), true, actions) else Header(tr("Bus stops", "巴士站")) }
    itemsIndexed(ui.stops, key = { _, s -> "s" + s.key }) { i, f ->
        val real = ui.shown(f).name.of(lang)
        val said = f.label ?: real
        EditRow(Modifier.animateItem(), said, real.takeIf { f.label != null }) {
            EditBtn(Icons.Outlined.ArrowUpward, tr("Move ${said} up", "上移 ${said}"), i > 0) { actions.moveStop(f, -1) }
            EditBtn(Icons.Outlined.ArrowDownward, tr("Move ${said} down", "下移 ${said}"), i < ui.stops.lastIndex) { actions.moveStop(f, 1) }
            EditBtn(Icons.Outlined.Edit, tr("Rename ${said}", "重新命名 ${said}")) { rename(Naming(real, f.label.orEmpty()) { actions.renameStop(f, it) }) }
            EditBtn(Icons.Outlined.Close, tr("Remove ${said}", "移除 ${said}")) { actions.removeStop(f) }
        }
    }
    if (ui.routes.isNotEmpty()) item(key = "#hint") {
        Text(tr("Buses are listed with the next one first.", "路線會按到站時間排列，最快到站的在最前。"), color = Pal.current.subtext, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp))
    }
}

@Composable
private fun EditRow(modifier: Modifier, name: String, sub: String?, lead: (@Composable () -> Unit)? = null, buttons: @Composable () -> Unit) {
    val pal = Pal.current
    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            lead?.let { it(); Spacer(Modifier.width(14.dp)) }
            Column(Modifier.weight(1f)) {
                Text(name, color = pal.text, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                sub?.let { Text(it, color = pal.subtext, fontSize = 13.sp, maxLines = 3, overflow = TextOverflow.Ellipsis) }
            }
            buttons()
        }
        HorizontalDivider(Modifier.padding(horizontal = 24.dp), color = pal.key)
    }
}

@Composable
private fun EditBtn(icon: ImageVector, desc: String, enabled: Boolean = true, onClick: () -> Unit) {
    IconButton(onClick, enabled = enabled, modifier = Modifier.size(44.dp)) {
        Icon(icon, contentDescription = desc, tint = Pal.current.keyText.copy(alpha = if (enabled) 1f else 0.3f))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FavStopRow(s: Stop, arrivals: StopArrivals?, lang: Lang, now: Instant, onClick: () -> Unit, onLongPress: () -> Unit, ownName: String?) {
    val pal = Pal.current
    val soonest = Arrivals.sort(arrivals?.rows.orEmpty().map { Arrivals.current(it, now) }, ArrivalSort.Next).filter { it.next != null }.take(3)
    Column(
        Modifier.fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongPress, onLongClickLabel = tr("Remove from favourites", "從收藏移除"))
            .semantics(mergeDescendants = true) { contentDescription = (ownName?.let { "$it, " } ?: "") + tr("Stop ", "巴士站 ") + s.name.of(lang) }
            .padding(horizontal = 24.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(ownName ?: s.name.main(lang), color = pal.text, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            s.cos.forEach { CompanyTag(it) }
        }
        if (ownName != null) Text(s.name.of(lang), color = pal.subtext, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        else SecondName(s.name, lang, 15.sp, color = pal.text)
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
