package app.busarrivals.ui

import app.busarrivals.tr
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.busarrivals.data.Geo
import app.busarrivals.data.Lang
import app.busarrivals.data.Stop
import app.busarrivals.ui.theme.Pal

data class HomeUi(
    /** Stops nearest the user (or the map centre), with their distance in metres. */
    val nearby: List<Pair<Stop, Double>>,
    /** True when [nearby] is measured from the user, false when from the map centre. */
    val fromUser: Boolean,
    val favKeys: Set<String>,
    val lang: Lang,
    /** The map is zoomed out too far to draw stops. */
    val zoomedOut: Boolean,
    val hasLocation: Boolean,
    val loadingStops: Boolean,
    /** No network: the empty list says so instead of "Loading". */
    val offline: Boolean = false,
    /** Location isn't allowed yet: offer it in the list, rather than asking the moment the app opens. */
    val offerLocation: Boolean = false,
)

interface HomeActions {
    fun open(s: Stop)
    fun toggleFavourite(s: Stop)
    fun locate()
}

/** "See the stops nearest you": the place to ask for location, when the user can see why. */
@Composable
private fun LocationOffer(onClick: () -> Unit) {
    val pal = Pal.current
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(pal.accent.copy(alpha = 0.10f)).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.MyLocation, contentDescription = null, tint = pal.accent)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(tr("See the stops nearest you", "查看你附近的巴士站"), color = pal.text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text(tr("Your location stays on this phone.", "你的位置只會留在此手機。"), color = pal.subtext, fontSize = 13.sp)
        }
        Spacer(Modifier.width(8.dp))
        Text(
            tr("Use location", "使用定位"), color = pal.onAccent, fontSize = 13.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.clip(RoundedCornerShape(50)).background(pal.accent).padding(horizontal = 14.dp, vertical = 8.dp),
        )
    }
}

@Composable
fun HomeContent(ui: HomeUi, actions: HomeActions, header: @Composable () -> Unit, map: @Composable (Modifier) -> Unit) {
    val pal = Pal.current
    // Landscape: the list (with the header) on the left and the map filling the right, rather than a strip of each.
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
    val wide = maxWidth > maxHeight
    val mapBox: @Composable (Modifier) -> Unit = { mod -> Box(mod.padding(horizontal = 12.dp, vertical = 8.dp).clip(RoundedCornerShape(20.dp)).background(pal.key)) {
            map(Modifier.fillMaxSize())
            if (ui.zoomedOut) {
                Text(
                    tr("Zoom in to see bus stops", "放大地圖以顯示巴士站"), color = pal.text, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp).clip(RoundedCornerShape(50)).background(pal.bg.copy(alpha = 0.9f)).padding(horizontal = 14.dp, vertical = 7.dp),
                )
            }
            Box(
                Modifier.align(Alignment.BottomEnd).padding(12.dp).size(48.dp).shadow(4.dp, CircleShape).clip(CircleShape).background(pal.bg)
                    .clickable(onClickLabel = tr("Show my location", "顯示我的位置"), onClick = actions::locate),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Outlined.MyLocation, contentDescription = tr("My location", "我的位置"), tint = if (ui.hasLocation) pal.accent else pal.keyText) }
        } }
    val title: @Composable () -> Unit = { Header(if (ui.fromUser) tr("Nearest stops", "最近的巴士站") else tr("Stops near the map centre", "地圖中心附近的巴士站"), Modifier.padding(top = 0.dp)) }
    val list: @Composable (Modifier) -> Unit = { mod -> LazyColumn(mod.fillMaxWidth(), contentPadding = PaddingValues(bottom = 16.dp)) {
            if (ui.offerLocation) item(key = "#locate") { LocationOffer(actions::locate) }
            if (ui.nearby.isEmpty() && ui.loadingStops && !ui.offline) item(key = "#skeleton") { SkeletonRows(4, badge = false) }
            else if (ui.nearby.isEmpty()) {
                item(key = "#none") {
                    Text(
                        when {
                            ui.loadingStops && ui.offline -> tr("No connection. Bus stops will appear once you're online.", "沒有網絡連線。連線後會顯示巴士站。")
                            ui.loadingStops -> tr("Loading bus stops…", "正在載入巴士站…")
                            else -> tr("No bus stops near here.", "附近沒有巴士站。")
                        },
                        color = pal.subtext, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                    )
                }
            }
            items(ui.nearby, key = { it.first.key }) { (s, m) -> Column(Modifier.animateItem()) {
                NearbyRow(s, m, s.key in ui.favKeys, ui.lang, { actions.open(s) }, { actions.toggleFavourite(s) })
                HorizontalDivider(Modifier.padding(horizontal = 24.dp), color = pal.key)
            } }
            item(key = "#hint") {
                Text(
                    tr("Tap a stop for its next buses. Touch and hold to add it to favourites.", "輕按巴士站查看下一班車；按住可加入收藏。"),
                    color = pal.subtext, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 10.dp),
                )
            }
        } }
    if (wide) {
        Row(Modifier.fillMaxSize()) {
            Column(Modifier.weight(0.45f).fillMaxHeight()) { header(); title(); list(Modifier.weight(1f)) }
            mapBox(Modifier.weight(0.55f).fillMaxHeight())
        }
    } else {
        Column(Modifier.fillMaxSize()) { header(); mapBox(Modifier.fillMaxWidth().weight(0.58f)); title(); list(Modifier.weight(0.42f)) }
    }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NearbyRow(s: Stop, metres: Double, favourite: Boolean, lang: Lang, onClick: () -> Unit, onLongPress: () -> Unit) {
    val pal = Pal.current
    Row(
        Modifier.fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongPress, onLongClickLabel = if (favourite) tr("Remove from favourites", "從收藏移除") else tr("Add to favourites", "加入收藏"))
            .semantics(mergeDescendants = true) { contentDescription = "${s.name.of(lang)}, ${s.co.name2}, ${Geo.distanceLabel(metres)}" + if (favourite) tr(", favourite", "，已收藏") else "" }
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(companyColor(s.co)))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(s.name.main(lang), color = pal.text, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (favourite) Icon(Icons.Filled.Star, null, tint = pal.warning, modifier = Modifier.padding(start = 6.dp).size(16.dp))
            }
            SecondName(s.name, lang, 15.sp, color = pal.text)
            Spacer(Modifier.height(2.dp))
            Text(s.co.name2, color = pal.subtext, fontSize = 13.sp)
        }
        Text(Geo.distanceLabel(metres), color = pal.subtext, fontSize = 15.sp, fontWeight = FontWeight.Light)
    }
}
