package app.busarrivals.widget

import app.busarrivals.tr
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import app.busarrivals.MainActivity
import app.busarrivals.R
import app.busarrivals.StopArrivals
import app.busarrivals.container
import app.busarrivals.data.Arrivals
import app.busarrivals.data.Company
import app.busarrivals.data.FavRoute
import app.busarrivals.data.Lang
import app.busarrivals.data.RouteArrivals
import app.busarrivals.data.json
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/** One favourite bus as the widget shows it. Times are epoch millis. */
@Serializable
data class WidgetRow(
    val key: String,
    val co: Company,
    val route: String,
    val dest: String,
    val stop: String,
    val times: List<Long>,
    val remark: String,
)

@Serializable
data class WidgetModel(
    val rows: List<WidgetRow>,
    /** When the times were fetched; null if they never were. */
    val updatedAt: Long?,
    /** The last refresh failed: these are older times. */
    val stale: Boolean = false,
)

/**
 * The home-screen widget's data. Built from the same arrivals the Favourites tab shows, saved to a small file so the
 * widget can redraw without the network, and so the app can hand over times it has just fetched.
 */
object WidgetData {
    /** Times the app handed over this recently are used as they are, rather than fetched again. */
    const val FRESH_MS = 60_000L

    private fun file(context: Context) = File(context.filesDir, "widget.json")

    fun read(context: Context): WidgetModel? =
        runCatching { json.decodeFromString(WidgetModel.serializer(), file(context).readText()) }.getOrNull()

    fun write(context: Context, m: WidgetModel) {
        runCatching {
            val tmp = File(context.filesDir, "widget.json.tmp")
            tmp.writeText(json.encodeToString(WidgetModel.serializer(), m))
            tmp.renameTo(file(context))
        }
    }

    /**
     * Rows for [favs], soonest bus first, from each stop's grouped arrivals ([byStop], keyed by stop key). A favourite
     * whose stop has no answer keeps the times from [previous] that haven't gone yet.
     */
    fun build(favs: List<FavRoute>, byStop: Map<String, List<RouteArrivals>?>, lang: Lang, now: Instant, previous: WidgetModel?): WidgetModel {
        val nowMs = now.toEpochMilli()
        var anyFresh = false
        val rows = favs.map { f ->
            val live = byStop[f.stop.key]
            if (live != null) anyFresh = true
            val r = live?.firstOrNull { it.answersFor(f.co, f.route, f.dir, f.serviceType) }?.seenAs(f.co, f.dir, f.serviceType)
            val old = previous?.rows?.firstOrNull { it.key == f.key }
            WidgetRow(
                key = f.key, co = f.co, route = f.route,
                dest = (r?.dest ?: f.dest).of(lang),
                stop = f.stop.name.of(lang),
                times = r?.times?.map { it.toEpochMilli() } ?: old?.times?.filter { it > nowMs - 60_000 }.orEmpty(),
                remark = r?.remark?.of(lang) ?: old?.remark.orEmpty(),
            )
        }.sortedWith(compareBy({ it.times.isEmpty() }, { it.times.firstOrNull() ?: Long.MAX_VALUE }))
        val stale = favs.isNotEmpty() && !anyFresh
        return WidgetModel(rows, if (anyFresh) nowMs else previous?.updatedAt, stale)
    }

    /** Fetches every favourite bus's stop (each stop once, all at the same time) and saves the result. */
    suspend fun refresh(context: Context): WidgetModel {
        val c = context.container
        c.stops.loadCached()
        val favs = c.settings.favRoutes.first()
        val lang = c.settings.settings.first().lang
        val previous = read(context)
        val now = Instant.now()
        val byStop: Map<String, List<RouteArrivals>?> = withTimeoutOrNull(10_000) {
            coroutineScope {
                favs.distinctBy { it.stop.key }.map { f ->
                    async { f.stop.key to runCatching { c.etas.rows(f.stop.toStop(), now) }.getOrNull() }
                }.awaitAll().toMap()
            }
        } ?: emptyMap()
        return build(favs, byStop, lang, now, previous).also { write(context, it) }
    }

    /** What the app just showed on the Favourites tab, for the widget; then redraws it. */
    suspend fun handOver(context: Context, favs: List<FavRoute>, arrivals: Map<String, StopArrivals>, lang: Lang) {
        if (!hasWidgets(context)) return
        val now = Instant.now()
        val byStop = favs.associate { f -> f.stop.key to arrivals[f.stop.key]?.takeIf { it.error == null && it.updatedAt != null }?.rows }
        write(context, build(favs, byStop, lang, now, read(context)))
        runCatching { FavouritesWidget().updateAll(context) }
    }

    /** True when at least one widget is on the home screen: otherwise there's nothing to keep up to date. */
    suspend fun hasWidgets(context: Context): Boolean =
        runCatching { androidx.glance.appwidget.GlanceAppWidgetManager(context).getGlanceIds(FavouritesWidget::class.java).isNotEmpty() }.getOrDefault(false)

    /** A refresh every 15 minutes (Android's shortest) while any widget is on the home screen. */
    fun schedule(context: Context) {
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<WidgetWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build(),
        )
    }

    fun unschedule(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK)
    }

    private const val WORK = "widget"
}

class WidgetWorker(context: Context, params: androidx.work.WorkerParameters) : androidx.work.CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        WidgetData.refresh(applicationContext)
        FavouritesWidget().updateAll(applicationContext)
        return Result.success()
    }
}

class RefreshAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        WidgetData.refresh(context)
        FavouritesWidget().updateAll(context)
    }
}

private val hhmm = DateTimeFormatter.ofPattern("HH:mm")
internal fun clock(ms: Long): String = hhmm.format(Instant.ofEpochMilli(ms).atZone(ZoneId.of("Asia/Hong_Kong")))

/** Opens the app on that favourite bus's page. Each row needs its own data URI, or Android reuses one PendingIntent. */
fun busIntent(context: Context, key: String?): Intent =
    Intent(context, MainActivity::class.java)
        .setAction(Intent.ACTION_VIEW)
        .setData(Uri.parse("busarrivals://" + if (key == null) "favourites" else "bus/" + Uri.encode(key)))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

private class WColors(val bg: ColorProvider, val text: ColorProvider, val sub: ColorProvider, val accent: ColorProvider)

private fun colors() = WColors(
    androidx.glance.color.ColorProvider(Color(0xFFF6F7FA), Color(0xFF16171B)),
    androidx.glance.color.ColorProvider(Color(0xFF0E0F12), Color(0xFFF2F2F4)),
    androidx.glance.color.ColorProvider(Color(0xFF62666E), Color(0xFF9A9AA0)),
    androidx.glance.color.ColorProvider(Color(0xFF2F63E0), Color(0xFF6B93F5)),
)

private fun badge(co: Company) = when (co) {
    Company.KMB -> androidx.glance.color.ColorProvider(Color(0x29E3242B), Color(0x52E3242B))
    Company.CTB -> androidx.glance.color.ColorProvider(Color(0x29F2B705), Color(0x52F2B705))
}

/** Rows that fit: plain rows rather than a scrolling list, so a taller widget shows more. */
internal fun rowsThatFit(heightDp: Float, max: Int): Int = ((heightDp - 44) / 46).toInt().coerceIn(1, max)

@Composable
fun WidgetContent(context: Context, m: WidgetModel, size: DpSize) {
    val c = colors()
    Box(
        GlanceModifier.fillMaxSize().background(c.bg).cornerRadius(24.dp)
            .clickable(actionStartActivity(busIntent(context, null))).padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Column(GlanceModifier.fillMaxSize()) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Favourite buses", "收藏的路線"), style = TextStyle(color = c.sub, fontSize = 12.sp, fontWeight = FontWeight.Bold), modifier = GlanceModifier.defaultWeight())
                Text(
                    when {
                        m.updatedAt == null -> ""
                        m.stale -> tr("Offline · ", "離線 · ") + clock(m.updatedAt)
                        else -> tr("Updated ", "更新於 ") + clock(m.updatedAt)
                    },
                    style = TextStyle(color = c.sub, fontSize = 11.sp), maxLines = 1,
                )
                Spacer(GlanceModifier.width(4.dp))
                Image(
                    ImageProvider(R.drawable.ic_refresh), tr("Refresh", "重新整理"),
                    colorFilter = ColorFilter.tint(c.sub),
                    modifier = GlanceModifier.size(32.dp).padding(6.dp).clickable(actionRunCallback<RefreshAction>()),
                )
            }
            if (m.rows.isEmpty()) {
                Text(
                    tr("No favourite buses yet. In the app, touch and hold a bus on a stop's arrivals to add it.", "未有收藏的路線。在應用程式的巴士站到站時間中，按住路線即可加入。"),
                    style = TextStyle(color = c.sub, fontSize = 13.sp), modifier = GlanceModifier.padding(top = 6.dp),
                )
            } else {
                val nowMs = System.currentTimeMillis()
                m.rows.take(rowsThatFit(size.height.value, 8)).forEach { r -> WidgetRowView(context, r, c, nowMs) }
            }
        }
    }
}

@Composable
private fun WidgetRowView(context: Context, r: WidgetRow, c: WColors, nowMs: Long) {
    // Times that haven't gone yet (with a minute's grace, as the app does).
    val times = r.times.filter { it > nowMs - 60_000 }
    Row(
        GlanceModifier.fillMaxWidth().padding(vertical = 5.dp).clickable(actionStartActivity(busIntent(context, r.key))),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(GlanceModifier.width(54.dp).background(badge(r.co)).cornerRadius(8.dp).padding(vertical = 5.dp), contentAlignment = Alignment.Center) {
            Text(r.route, style = TextStyle(color = c.text, fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center), maxLines = 1)
        }
        Spacer(GlanceModifier.width(10.dp))
        Column(GlanceModifier.defaultWeight()) {
            Text("→ " + r.dest, style = TextStyle(color = c.text, fontSize = 13.sp, fontWeight = FontWeight.Bold), maxLines = 1)
            Text(r.stop, style = TextStyle(color = c.sub, fontSize = 11.sp), maxLines = 1)
        }
        Spacer(GlanceModifier.width(8.dp))
        // Clock times, not minutes: a widget redraws every 15 minutes at best, and "6 min" would go stale.
        Column(horizontalAlignment = Alignment.End) {
            Text(
                times.firstOrNull()?.let(::clock) ?: r.remark.ifBlank { "—" }.take(14),
                style = TextStyle(color = if (times.isEmpty()) c.sub else c.accent, fontSize = if (times.isEmpty()) 12.sp else 17.sp, fontWeight = FontWeight.Bold), maxLines = 1,
            )
            if (times.size > 1) Text(tr("then ", "其後 ") + clock(times[1]), style = TextStyle(color = c.sub, fontSize = 11.sp), maxLines = 1)
        }
    }
}

class FavouritesWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val saved = WidgetData.read(context)
        // Fresh times from the app are used as they are; otherwise fetch (the widget being added, or the worker).
        val model = if (saved != null && saved.updatedAt != null && System.currentTimeMillis() - saved.updatedAt < WidgetData.FRESH_MS) saved
        else WidgetData.refresh(context)
        provideContent { WidgetContent(context, model, LocalSize.current) }
    }
}

class FavouritesWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = FavouritesWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetData.schedule(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        WidgetData.unschedule(context)
    }
}
