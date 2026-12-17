package app.busarrivals.ui

import app.busarrivals.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.busarrivals.about.Release
import app.busarrivals.data.Lang
import app.busarrivals.data.Settings
import app.busarrivals.data.ThemeMode
import app.busarrivals.update.UpdateInfo
import app.busarrivals.update.UpdateState
import app.busarrivals.ui.theme.Pal

const val SOURCE_URL = "https://github.com/hkrob/busArrivals"
const val DATA_URL = "https://data.gov.hk/en-data/dataset/hk-td-tis_21-etakmb"

data class AboutUi(
    val version: String,
    val releases: List<Release>,
    val settings: Settings,
    val update: UpdateState,
    /** "8,288 stops · updated today 04:17", or null while the list loads. */
    val stopList: String? = null,
    /** What a feedback email says about the app and phone. */
    val feedback: FeedbackDetails = FeedbackDetails(version, "", "", ""),
)

interface AboutActions {
    fun setTheme(t: ThemeMode)
    fun setDynamic(v: Boolean)
    fun setLang(l: Lang)
    fun setUiLang(l: app.busarrivals.UiLang)
    fun setAutoUpdate(v: Boolean)
    fun checkForUpdate()
    fun install(info: UpdateInfo)
    fun allowInstalls()
    fun open(url: String)
    /** Hands [message] plus [AboutUi.feedback] to the phone's email app. */
    fun sendFeedback(message: String)
}

private val features get() = listOf(
    tr("A map of the bus stops around you, on the Lands Department's own map", "以地政總署地圖顯示你附近的巴士站"),
    tr("Live arrival times for every route at a stop, soonest first", "巴士站每條路線的實時到站時間，最快的排先"),
    tr("KMB, Long Win and Citybus, straight from the government's open data", "九巴、龍運及城巴，資料直接來自政府開放數據"),
    tr("Favourite stops and buses, with their next times at a glance", "收藏巴士站及路線，一眼看到下一班車"),
)

@Composable
fun AboutContent(ui: AboutUi, actions: AboutActions, header: @Composable () -> Unit) {
    val pal = Pal.current
    var writing by rememberSaveable { mutableStateOf(false) }
    if (writing) FeedbackDialog(ui.feedback, onSend = { writing = false; actions.sendFeedback(it) }, onDismiss = { writing = false })
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
        item(key = "#header") { header() }
        item(key = "#intro") {
            Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
                Text(tr("Bus Arrivals ", "巴士到站 ") + ui.version, color = pal.subtext, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                Text(
                    tr("When's the next bus? Hong Kong's bus stops on a map, and live arrival times from the operators.", "下一班車幾時到？在地圖上找香港的巴士站，查看巴士公司提供的實時到站時間。"),
                    color = pal.text, fontSize = 19.sp, fontWeight = FontWeight.Light, lineHeight = 26.sp,
                )
                Spacer(Modifier.height(12.dp))
                features.forEach { f ->
                    Row(Modifier.padding(vertical = 4.dp)) {
                        Text("•", color = pal.accent, fontSize = 15.sp, modifier = Modifier.width(18.dp))
                        Text(f, color = pal.subtext, fontSize = 15.sp, lineHeight = 21.sp)
                    }
                }
            }
        }

        item(key = "#feedback") {
            LinkRow(Icons.Outlined.MailOutline, tr("Send feedback", "提供意見"), tr("Report a problem or suggest an idea", "報告問題或提出建議")) { writing = true }
        }

        item(key = "#updates") {
            Header(tr("Updates", "更新"))
            UpdateRow(ui.version, ui.update, actions)
            ToggleRow(
                tr("Update automatically", "自動更新"),
                tr("Check every few hours and install new versions in the background. Android may ask you to confirm the first one.", "每隔幾小時檢查並在背景安裝新版本。第一次更新時 Android 可能會請你確認。"),
                ui.settings.autoUpdate, actions::setAutoUpdate,
            )
        }

        item(key = "#settings") {
            Header(tr("App language", "應用程式語言"))
            Segmented(app.busarrivals.UiLang.entries.map { it.label }, ui.settings.uiLang.ordinal) { actions.setUiLang(app.busarrivals.UiLang.entries[it]) }
            Header(tr("Stop names", "巴士站名稱"))
            Segmented(Lang.entries.map { it.label }, ui.settings.lang.ordinal) { actions.setLang(Lang.entries[it]) }
            Header(tr("Theme", "主題"))
            Segmented(ThemeMode.entries.map { it.label }, ui.settings.theme.ordinal) { actions.setTheme(ThemeMode.entries[it]) }
            ToggleRow(tr("Material You colours", "Material You 配色"), tr("Take the accent from your wallpaper", "按桌布選取主色"), ui.settings.dynamicColor, actions::setDynamic)
        }

        item(key = "#data") {
            Header(tr("Data", "資料"))
            ui.stopList?.let {
                Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
                    Text(tr("Bus stop list", "巴士站列表"), color = pal.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text(it, color = pal.subtext, fontSize = 13.sp)
                }
            }
            Text(
                tr("Arrival times and stops: KMB/LWB and Citybus real-time ETA data from DATA.GOV.HK. Map: © Lands Department, HKSAR Government. " +
                    "Times are the operators' estimates and can change.", "到站時間及巴士站：九巴／龍運及城巴實時到站數據，來自資料一線通 DATA.GOV.HK。地圖：© 香港特別行政區政府地政總署。時間為巴士公司的估計，可能會有變動。"),
                color = pal.subtext, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
            )
            LinkRow(Icons.AutoMirrored.Outlined.OpenInNew, "DATA.GOV.HK", tr("The open data behind the arrival times", "到站時間背後的開放數據")) { actions.open(DATA_URL) }
            LinkRow(Icons.AutoMirrored.Outlined.OpenInNew, tr("Privacy", "私隱政策"), tr("No accounts, ads or tracking. Location stays on the phone.", "沒有帳戶、廣告或追蹤，位置只留在手機。")) { actions.open("$SOURCE_URL/blob/main/PRIVACY.md") }
            LinkRow(Icons.AutoMirrored.Outlined.OpenInNew, "github.com/hkrob/busArrivals", tr("Source code and every release", "原始碼及所有版本")) { actions.open(SOURCE_URL) }
        }

        item(key = "#new") { Header(tr("What's new", "新功能")) }
        if (ui.releases.isEmpty()) {
            item(key = "#none") { Text(tr("No release notes available.", "沒有版本說明。"), color = pal.subtext, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) }
        }
        // The latest release in full, then the three before it by their one-line summaries.
        itemsIndexed(ui.releases.take(4), key = { _, r -> r.version }) { n, r ->
            val full = n == 0
            Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(r.version, color = pal.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    if (r.version == ui.version) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            tr("INSTALLED", "已安裝"), color = pal.accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(pal.accent.copy(alpha = 0.16f)).padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
                if (full || r.summary == null) r.items.forEach { i ->
                    Row(Modifier.padding(top = 4.dp)) {
                        Text("•", color = pal.subtext, fontSize = 14.sp, modifier = Modifier.width(16.dp))
                        Text(i, color = pal.subtext, fontSize = 14.sp, lineHeight = 20.sp)
                    }
                } else {
                    Text(r.summary, color = pal.subtext, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(top = 2.dp))
                }
            }
        }
        if (ui.releases.size > 4) item(key = "#all") {
            LinkRow(Icons.AutoMirrored.Outlined.OpenInNew, tr("All release notes", "所有版本說明"), tr("Every version on GitHub", "GitHub 上的所有版本")) { actions.open("$SOURCE_URL/releases") }
        }
    }
}

private data class Quad(val status: String, val label: String, val enabled: Boolean, val action: () -> Unit)

@Composable
private fun UpdateRow(version: String, state: UpdateState, actions: AboutActions) {
    val pal = Pal.current
    val (status, label, enabled, action) = when (state) {
        UpdateState.Idle -> Quad(tr("Not checked yet", "尚未檢查"), tr("Check for updates", "檢查更新"), true) { actions.checkForUpdate() }
        UpdateState.Checking -> Quad(tr("Checking…", "檢查中…"), tr("Checking…", "檢查中…"), false) {}
        UpdateState.UpToDate -> Quad(tr("You're on the latest version", "你正在使用最新版本"), tr("Check again", "再次檢查"), true) { actions.checkForUpdate() }
        is UpdateState.Available -> Quad(tr("Version ${state.info.version} is available", "有新版本 ${state.info.version}"), tr("Update to ${state.info.version}", "更新至 ${state.info.version}"), true) { actions.install(state.info) }
        is UpdateState.NeedsPermission -> Quad(tr("Allow Bus Arrivals to install updates, then come back", "請允許「巴士到站」安裝更新，然後返回"), tr("Allow installs", "允許安裝"), true) { actions.allowInstalls() }
        is UpdateState.Downloading -> Quad(tr("Downloading ", "下載中 ") + "${(state.progress * 100).toInt()}%", tr("Downloading…", "下載中…"), false) {}
        is UpdateState.Installing -> Quad(tr("Installing ${state.info.version}…", "正在安裝 ${state.info.version}…"), tr("Installing…", "安裝中…"), false) {}
        is UpdateState.Failed -> Quad(state.message, if (state.info != null) tr("Try again", "再試一次") else tr("Check again", "再次檢查"), true) {
            state.info?.let { actions.install(it) } ?: actions.checkForUpdate()
        }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp)) {
        Text(tr("Bus Arrivals ", "巴士到站 ") + version, color = pal.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Text(status, color = if (state is UpdateState.Failed) pal.negative else pal.subtext, fontSize = 13.sp)
        (state as? UpdateState.Available)?.info?.notes?.takeIf { it.isNotBlank() }?.let {
            Text(it.lines().take(6).joinToString("\n") { l -> l.removePrefix("> ") }, color = pal.subtext, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
        }
        (state as? UpdateState.Downloading)?.let {
            Box(Modifier.padding(top = 10.dp).fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(pal.key)) {
                Box(Modifier.fillMaxWidth(it.progress.coerceIn(0f, 1f)).height(4.dp).background(pal.accent))
            }
        }
        val primary = state is UpdateState.Available || state is UpdateState.NeedsPermission || (state as? UpdateState.Failed)?.info != null
        Box(
            Modifier.padding(top = 12.dp).clip(RoundedCornerShape(50)).background(if (primary) pal.accent else pal.key)
                .clickable(enabled = enabled, onClick = action).padding(horizontal = 20.dp, vertical = 12.dp),
        ) { Text(label, color = if (primary) pal.onAccent else if (enabled) pal.accent else pal.subtext, fontWeight = FontWeight.Bold, fontSize = 14.sp) }
    }
}

@Composable
private fun LinkRow(icon: ImageVector, title: String, sub: String, onClick: () -> Unit) {
    val pal = Pal.current
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = pal.accent, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = pal.accent, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text(sub, color = pal.subtext, fontSize = 13.sp)
        }
    }
}
