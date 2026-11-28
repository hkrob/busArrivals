package app.busarrivals.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.DirectionsBus
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.busarrivals.Tab
import app.busarrivals.ui.theme.Pal

private fun Tab.icons(): Pair<ImageVector, ImageVector> = when (this) {
    Tab.Home -> Icons.Filled.Home to Icons.Outlined.Home
    Tab.Stop -> Icons.Filled.DirectionsBus to Icons.Outlined.DirectionsBus
    Tab.Routes -> Icons.Filled.Route to Icons.Outlined.Route
    Tab.Favourites -> Icons.Filled.Star to Icons.Outlined.StarOutline
    Tab.About -> Icons.Filled.Info to Icons.Outlined.Info
}

@Composable
fun BottomNav(selected: Tab, onSelect: (Tab) -> Unit) {
    val pal = Pal.current
    NavigationBar(containerColor = pal.bg, tonalElevation = 0.dp) {
        Tab.entries.forEach { t ->
            val (on, off) = t.icons()
            NavigationBarItem(
                selected = t == selected,
                onClick = { onSelect(t) },
                icon = { Icon(if (t == selected) on else off, contentDescription = null) },
                label = { Text(t.title, fontSize = 12.sp, maxLines = 1) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = pal.accent, selectedTextColor = pal.text, indicatorColor = pal.accent.copy(alpha = 0.16f),
                    unselectedIconColor = pal.subtext, unselectedTextColor = pal.subtext,
                ),
            )
        }
    }
}

/** With the bottom bar, the screen's name stays big at the top, in the robFX style. */
@Composable
fun TabTitle(t: Tab) {
    Text(t.title, color = Pal.current.text, fontSize = 30.sp, fontWeight = FontWeight.Light, modifier = Modifier.padding(start = 24.dp, bottom = 4.dp))
}

/** Landscape: the same five places down the left edge, so the screen keeps its height for the map and lists. */
@Composable
fun SideNav(selected: Tab, onSelect: (Tab) -> Unit) {
    val pal = Pal.current
    androidx.compose.material3.NavigationRail(containerColor = pal.bg) {
        androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
        Tab.entries.forEach { t ->
            val (on, off) = t.icons()
            androidx.compose.material3.NavigationRailItem(
                selected = t == selected,
                onClick = { onSelect(t) },
                icon = { Icon(if (t == selected) on else off, contentDescription = null) },
                label = { Text(t.title, fontSize = 12.sp, maxLines = 1) },
                colors = androidx.compose.material3.NavigationRailItemDefaults.colors(
                    selectedIconColor = pal.accent, selectedTextColor = pal.text, indicatorColor = pal.accent.copy(alpha = 0.16f),
                    unselectedIconColor = pal.subtext, unselectedTextColor = pal.subtext,
                ),
            )
        }
        androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
    }
}
