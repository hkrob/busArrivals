package app.busarrivals.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
)

interface HomeActions {
    fun open(s: Stop)
    fun toggleFavourite(s: Stop)
    fun locate()
}

@Composable
fun HomeContent(ui: HomeUi, actions: HomeActions, header: @Composable () -> Unit, map: @Composable (Modifier) -> Unit) {
    val pal = Pal.current
    Column(Modifier.fillMaxSize()) {
        header()
        Box(Modifier.fillMaxWidth().weight(0.58f).padding(horizontal = 12.dp, vertical = 8.dp).clip(RoundedCornerShape(20.dp)).background(pal.key)) {
            map(Modifier.fillMaxSize())
            if (ui.zoomedOut) {
                Text(
                    "Zoom in to see bus stops", color = pal.text, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp).clip(RoundedCornerShape(50)).background(pal.bg.copy(alpha = 0.9f)).padding(horizontal = 14.dp, vertical = 7.dp),
                )
            }
            Box(
                Modifier.align(Alignment.BottomEnd).padding(12.dp).size(48.dp).shadow(4.dp, CircleShape).clip(CircleShape).background(pal.bg)
                    .clickable(onClickLabel = "Show my location", onClick = actions::locate),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Outlined.MyLocation, contentDescription = "My location", tint = if (ui.hasLocation) pal.accent else pal.keyText) }
        }
        Header(if (ui.fromUser) "Nearest stops" else "Stops near the map centre", Modifier.padding(top = 0.dp))
        LazyColumn(Modifier.fillMaxWidth().weight(0.42f), contentPadding = PaddingValues(bottom = 16.dp)) {
            if (ui.nearby.isEmpty()) {
                item(key = "#none") {
                    Text(
                        if (ui.loadingStops) "Loading bus stops…" else "No bus stops near here.",
                        color = pal.subtext, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                    )
                }
            }
            items(ui.nearby, key = { it.first.key }) { (s, m) ->
                NearbyRow(s, m, s.key in ui.favKeys, ui.lang, { actions.open(s) }, { actions.toggleFavourite(s) })
                HorizontalDivider(Modifier.padding(horizontal = 24.dp), color = pal.key)
            }
            item(key = "#hint") {
                Text(
                    "Tap a stop for its next buses. Touch and hold to add it to favourites.",
                    color = pal.subtext, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 10.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NearbyRow(s: Stop, metres: Double, favourite: Boolean, lang: Lang, onClick: () -> Unit, onLongPress: () -> Unit) {
    val pal = Pal.current
    Row(
        Modifier.fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongPress, onLongClickLabel = if (favourite) "Remove from favourites" else "Add to favourites")
            .semantics(mergeDescendants = true) { contentDescription = "${s.name.of(lang)}, ${s.co.label}, ${Geo.distanceLabel(metres)}" + if (favourite) ", favourite" else "" }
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
            Text(s.co.label, color = pal.subtext, fontSize = 13.sp)
        }
        Text(Geo.distanceLabel(metres), color = pal.subtext, fontSize = 15.sp, fontWeight = FontWeight.Light)
    }
}
