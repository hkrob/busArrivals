package app.busarrivals.ui

import app.busarrivals.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Error
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.fillMaxSize
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import app.busarrivals.data.Lang
import app.busarrivals.data.Names
import app.busarrivals.Tab
import app.busarrivals.data.Company
import app.busarrivals.ui.theme.Pal

/** Operator colours, as on the buses: KMB red, Citybus yellow. */
fun companyColor(co: Company): Color = when (co) {
    Company.KMB -> Color(0xFFE3242B)
    Company.CTB -> Color(0xFFF2B705)
}

/** robFX's big light titles: the selected tab large, the others smaller and faded. Scrolls on a narrow phone. */
/** How the status shows beside its text: a plain dot when all is well (or still loading), a symbol when something is wrong. */
enum class StatusMark { Dot, Warning, Error }

/** The row above the tabs: a status mark and text on the left, actions on the right. Red means an error unless [mark] says otherwise. */
@Composable
fun TopBar(status: String, statusColor: Color, onRefresh: (() -> Unit)?, detail: String? = null, mark: StatusMark? = null) {
    val pal = Pal.current
    val m = mark ?: if (statusColor == pal.negative) StatusMark.Error else StatusMark.Dot
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 24.dp, end = 12.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) {
            when (m) {
                StatusMark.Dot -> Box(Modifier.size(8.dp).clip(CircleShape).background(statusColor))
                StatusMark.Warning -> Icon(Icons.Filled.Error, tr("Warning", "警告"), tint = statusColor, modifier = Modifier.size(20.dp))
                StatusMark.Error -> Icon(Icons.Filled.Cancel, tr("Problem", "問題"), tint = statusColor, modifier = Modifier.size(20.dp))
            }
        }
        Spacer(Modifier.size(8.dp))
        if (detail == null) {
            Text(status, color = pal.subtext, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        } else {
            Column(Modifier.weight(1f)) {
                Text(status, color = pal.text, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(detail, color = pal.subtext, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (onRefresh != null) IconBtn(Icons.Outlined.Refresh, tr("Refresh", "重新整理"), onRefresh, pal.keyText)
    }
}

@Composable
fun IconBtn(icon: ImageVector, desc: String, onClick: () -> Unit, tint: Color) {
    Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = desc, tint = tint)
    }
}

@Composable
fun SecondName(n: Names, lang: Lang, fontSize: TextUnit, color: Color = Pal.current.subtext, maxLines: Int = 1, modifier: Modifier = Modifier) {
    n.extra(lang)?.let { Text(it, color = color, fontSize = fontSize, maxLines = maxLines, overflow = TextOverflow.Ellipsis, modifier = modifier) }
}

@Composable
fun Header(text: String, modifier: Modifier = Modifier) {
    Text(text.uppercase(), color = Pal.current.subtext, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, modifier = modifier.padding(start = 24.dp, top = 16.dp, bottom = 4.dp))
}

@Composable
fun SortBar(options: List<String>, selected: Int, onTap: (Int) -> Unit) {
    val pal = Pal.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(tr("SORT", "排序"), color = pal.subtext, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, modifier = Modifier.padding(start = 8.dp, end = 4.dp))
        options.forEachIndexed { i, label ->
            val sel = i == selected
            Box(
                Modifier.clip(RoundedCornerShape(50)).background(if (sel) pal.key else Color.Transparent)
                    .semantics { this.selected = sel }
                    .clickable { onTap(i) }.padding(horizontal = 12.dp, vertical = 7.dp),
            ) { Text(label, color = if (sel) pal.accent else pal.subtext, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
        }
    }
}

/** Segmented control, as robFX's theme picker. */
@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val pal = Pal.current
    Row(Modifier.padding(horizontal = 24.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(pal.key).padding(4.dp)) {
        options.forEachIndexed { i, label ->
            val sel = i == selected
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(if (sel) pal.accent else Color.Transparent)
                    .semantics { this.selected = sel }
                    .clickable { onSelect(i) }.padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) { Text(label, color = if (sel) pal.onAccent else pal.text, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
        }
    }
}

@Composable
fun ToggleRow(title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val pal = Pal.current
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 24.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = pal.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text(sub, color = pal.subtext, fontSize = 13.sp)
        }
        Switch(
            checked = checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = pal.accent, checkedThumbColor = pal.onAccent, uncheckedTrackColor = pal.key, uncheckedBorderColor = pal.subtext, uncheckedThumbColor = pal.subtext),
        )
    }
}

/** The route number in a pill tinted with the operator's colour. */
@Composable
fun RouteBadge(route: String, co: Company, modifier: Modifier = Modifier) {
    val c = companyColor(co)
    Box(
        modifier.widthIn(min = 72.dp).clip(RoundedCornerShape(10.dp)).background(c.copy(alpha = 0.16f)).padding(horizontal = 8.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(route, color = Pal.current.text, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, textAlign = TextAlign.Center)
    }
}

/** A stop's operator dot: red for KMB, yellow for Citybus, half of each at a stand both share. */
@Composable
fun StopDot(s: app.busarrivals.data.Stop, size: androidx.compose.ui.unit.Dp = 10.dp) {
    val cos = s.cos
    androidx.compose.foundation.Canvas(Modifier.size(size)) {
        if (cos.size == 1) drawCircle(companyColor(cos[0]))
        else {
            drawArc(companyColor(cos[0]), 90f, 180f, useCenter = true)
            drawArc(companyColor(cos[1]), 270f, 180f, useCenter = true)
        }
    }
}

/** "KMB / LWB", "Citybus", or both at a shared stand. */
fun companiesLabel(s: app.busarrivals.data.Stop): String = s.cos.joinToString(" · ") { it.name2 }

/** A small operator tag: "KMB" in red, "CTB" in yellow. */
@Composable
fun CompanyTag(co: Company) {
    val c = companyColor(co)
    Text(
        // Text needs more contrast than the badge colour gives: darker on light, lighter on dark.
        co.short, color = when {
            co == Company.CTB -> if (Pal.current.isDark) c else Color(0xFF8A6A00)
            else -> if (Pal.current.isDark) Color(0xFFFF7B80) else Color(0xFFC4161D)
        },
        fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(c.copy(alpha = 0.16f)).padding(horizontal = 7.dp, vertical = 2.dp),
    )
}

@Composable
fun EmptyState(title: String, body: String, action: String? = null, onAction: () -> Unit = {}) {
    val pal = Pal.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, color = pal.text, fontSize = 22.sp, fontWeight = FontWeight.Light, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(body, color = pal.subtext, fontSize = 15.sp, textAlign = TextAlign.Center, lineHeight = 21.sp)
        if (action != null) {
            Spacer(Modifier.height(20.dp))
            Box(Modifier.clip(RoundedCornerShape(50)).background(pal.accent).clickable(onClick = onAction).padding(horizontal = 22.dp, vertical = 12.dp)) {
                Text(action, color = pal.onAccent, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/**
 * Pull down to refresh. The spinner shows for the user's own pull only, not for the 30-second background refresh,
 * and stays until [onRefresh]'s job is done.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun Refreshable(onRefresh: () -> kotlinx.coroutines.Job, content: @Composable () -> Unit) {
    var refreshing by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    androidx.compose.material3.pulltorefresh.PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = {
            refreshing = true
            scope.launch {
                onRefresh().join()
                refreshing = false
            }
        },
        modifier = Modifier.fillMaxSize(),
    ) { content() }
}

/** A gentle pulse shared by every placeholder on screen, so they breathe together. */
@Composable
private fun skeletonAlpha(): Float {
    val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "skeleton")
    val a by t.animateFloat(
        initialValue = 0.45f, targetValue = 1f, label = "skeletonAlpha",
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            androidx.compose.animation.core.tween(800), androidx.compose.animation.core.RepeatMode.Reverse,
        ),
    )
    return a
}

/** One placeholder bar, standing in for a line of text that is still loading. */
@Composable
fun SkeletonBar(width: androidx.compose.ui.unit.Dp, height: androidx.compose.ui.unit.Dp = 14.dp, modifier: Modifier = Modifier) {
    val pal = Pal.current
    val a = skeletonAlpha()
    Box(modifier.size(width, height).clip(RoundedCornerShape(50)).background(pal.subtext.copy(alpha = 0.25f * a)))
}

/** Rows shaped like the list that's on its way (a badge or dot, two lines, a figure on the right), instead of "Loading…". */
@Composable
fun SkeletonRows(count: Int = 4, badge: Boolean = true) {
    val pal = Pal.current
    val a = skeletonAlpha()
    val loading = tr("Loading", "載入中")
    Column(Modifier.fillMaxWidth().semantics { contentDescription = loading }) {
        repeat(count) { i ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                val shade = pal.subtext.copy(alpha = 0.25f * a)
                if (badge) Box(Modifier.size(52.dp, 36.dp).clip(RoundedCornerShape(10.dp)).background(shade))
                else Box(Modifier.size(10.dp).clip(CircleShape).background(shade))
                Spacer(Modifier.size(16.dp))
                Column(Modifier.weight(1f)) {
                    // Varied widths so it reads as text, not as a grid.
                    Box(Modifier.fillMaxWidth(listOf(0.7f, 0.55f, 0.8f, 0.6f)[i % 4]).height(16.dp).clip(RoundedCornerShape(50)).background(shade))
                    Spacer(Modifier.height(8.dp))
                    Box(Modifier.fillMaxWidth(listOf(0.4f, 0.5f, 0.35f, 0.45f)[i % 4]).height(12.dp).clip(RoundedCornerShape(50)).background(shade))
                }
                Spacer(Modifier.size(16.dp))
                Box(Modifier.size(40.dp, 24.dp).clip(RoundedCornerShape(50)).background(shade))
            }
        }
    }
}
