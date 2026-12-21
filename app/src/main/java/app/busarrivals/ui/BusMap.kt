package app.busarrivals.ui

import app.busarrivals.tr
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.view.MotionEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import app.busarrivals.data.Company
import app.busarrivals.data.Geo
import app.busarrivals.data.LatLon
import app.busarrivals.data.Lang
import app.busarrivals.data.Stop
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.MapTileProviderBasic
import org.osmdroid.tileprovider.tilesource.XYTileSource
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.CopyrightOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.TilesOverlay

/**
 * The light map for dark themes: light and dark swapped but the same hues (parks stay green), the web app's
 * invert(1) hue-rotate(180deg).
 */
private val DARK_MAP = android.graphics.ColorMatrixColorFilter(
    floatArrayOf(
        0.574f, -1.43f, -0.144f, 0f, 255f,
        -0.426f, -0.43f, -0.144f, 0f, 255f,
        -0.426f, -1.43f, 0.856f, 0f, 255f,
        0f, 0f, 0f, 1f, 0f,
    ),
)

/**
 * The Lands Department's map tiles (geodata.gov.hk), the government's own base map. No key needed.
 * The base map has no text; names come from a separate label layer in English or Chinese.
 */
object HkMap {
    private const val API = "https://mapapi.geodata.gov.hk/gs/api/v1.0.0/xyz"
    val ATTRIBUTION get() = tr("© Map from Lands Department", "© 地圖由地政總署提供")

    // A getter: the copyright notice is in the app's current language.
    val base get() = object : XYTileSource("HKBasemap", 10, 20, 256, ".png", arrayOf("$API/basemap/WGS84/"), ATTRIBUTION) {}
    /** Chinese map labels for Chinese stop names, or for "both" when the app itself is in Chinese. */
    fun labels(lang: Lang) = (lang == Lang.Tc || (lang == Lang.Both && app.busarrivals.Tr.zh)).let { zh -> XYTileSource(
        if (zh) "HKLabelTc" else "HKLabelEn", 10, 20, 256, ".png",
        arrayOf(if (zh) "$API/label/hk/tc/WGS84/" else "$API/label/hk/en/WGS84/"), ATTRIBUTION,
    ) }

    /** Below this zoom there are too many stops to draw, and too small to tap. */
    const val MIN_STOP_ZOOM = 15.5
    const val MAX_MARKERS = 160
    const val DEFAULT_ZOOM = 17.0

    fun configure(context: Context, version: String) {
        val c = Configuration.getInstance()
        c.userAgentValue = "BusArrivals/$version (Android)"
        c.osmdroidBasePath = java.io.File(context.cacheDir, "osmdroid")
        c.osmdroidTileCache = java.io.File(context.cacheDir, "osmdroid/tiles")
    }
}

/** A stop marker that also answers a long press, which osmdroid's own Marker doesn't. */
private class StopMarker(map: MapView, val stop: Stop, private val onLong: (Stop) -> Unit) : Marker(map) {
    override fun onLongPress(event: MotionEvent, mapView: MapView): Boolean {
        if (hitTest(event, mapView)) {
            onLong(stop)
            return true
        }
        return false
    }
}

/** A round marker; with [fill2], half of each colour (a stand both companies share). */
private fun dot(context: Context, fill: Int, ring: Int, sizeDp: Float, ringDp: Float, fill2: Int? = null): BitmapDrawable {
    val d = context.resources.displayMetrics.density
    val px = (sizeDp * d).toInt()
    val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    p.color = ring
    c.drawCircle(px / 2f, px / 2f, px / 2f, p)
    p.color = fill
    val r = px / 2f - ringDp * d
    if (fill2 == null) c.drawCircle(px / 2f, px / 2f, r, p) else {
        val oval = android.graphics.RectF(px / 2f - r, px / 2f - r, px / 2f + r, px / 2f + r)
        c.drawArc(oval, 90f, 180f, true, p)
        p.color = fill2
        c.drawArc(oval, 270f, 180f, true, p)
    }
    return BitmapDrawable(context.resources, bmp)
}

/** One marker per company mix a stop can have: either company alone, or a shared stand (shown company first). */
private fun dots(context: Context, ring: Int, sizeDp: Float, ringDp: Float): Map<List<Company>, BitmapDrawable> =
    listOf(listOf(Company.KMB), listOf(Company.CTB), listOf(Company.CTB, Company.KMB), listOf(Company.KMB, Company.CTB)).associateWith { cos ->
        dot(context, companyColor(cos[0]).toArgb(), ring, sizeDp, ringDp, cos.getOrNull(1)?.let { companyColor(it).toArgb() })
    }

data class MapCamera(val center: LatLon, val zoom: Double)

/**
 * Recentre requests: a new [id] moves the map, so asking twice for the same spot (after panning away) still works.
 */
data class MapMove(val id: Int, val to: LatLon, val zoom: Double? = null)

@Composable
fun BusMap(
    stops: List<Stop>,
    favKeys: Set<String>,
    me: LatLon?,
    camera: MapCamera,
    move: MapMove?,
    dark: Boolean,
    lang: Lang,
    accent: androidx.compose.ui.graphics.Color,
    onCamera: (MapCamera) -> Unit,
    onTap: (Stop) -> Unit,
    onLongPress: (Stop) -> Unit,
    modifier: Modifier = Modifier,
    /** A stop to mark with a large pin ("Open map" from a stop's page). */
    highlight: String? = null,
) {
    val context = LocalContext.current
    val tap by rememberUpdatedState(onTap)
    val long by rememberUpdatedState(onLongPress)
    val cam by rememberUpdatedState(onCamera)
    val icons = remember(accent) { dots(context, android.graphics.Color.WHITE, 18f, 2.5f) }
    val meDot = remember(accent) { dot(context, accent.toArgb(), android.graphics.Color.WHITE, 26f, 4f) }
    val favIcons = remember(accent) { dots(context, accent.toArgb(), 24f, 4f) }
    val pins = remember(accent) { dots(context, accent.toArgb(), 30f, 5f) }

    val map = remember {
        MapView(context).apply {
            setTileSource(HkMap.base)
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            minZoomLevel = 11.0
            maxZoomLevel = 20.0
            isTilesScaledToDpi = true
            // Keep the map on Hong Kong.
            setScrollableAreaLimitLatitude(22.62, 22.13, 0)
            setScrollableAreaLimitLongitude(113.80, 114.45, 0)
            controller.setZoom(camera.zoom)
            controller.setCenter(GeoPoint(camera.center.lat, camera.center.lon))
            overlays.add(CopyrightOverlay(context).apply { setCopyrightNotice(HkMap.ATTRIBUTION) })
        }
    }

    // Labels sit above the base map; swapped when the language changes.
    val labels = remember(lang) {
        TilesOverlay(MapTileProviderBasic(context, HkMap.labels(lang)), context).apply {
            loadingBackgroundColor = android.graphics.Color.TRANSPARENT
            loadingLineColor = android.graphics.Color.TRANSPARENT
        }
    }
    DisposableEffect(labels) {
        map.overlays.add(0, labels)
        map.invalidate()
        onDispose { map.overlays.remove(labels); labels.onDetach(map) }
    }

    // The map's listeners outlive a composition; they read the latest inputs through this.
    val latest = remember { arrayOfNulls<Any>(5) }
    latest[0] = stops; latest[1] = favKeys; latest[2] = me; latest[3] = lang; latest[4] = highlight

    val markers = remember { HashMap<String, Marker>() }
    val meMarker = remember { Marker(map).apply { setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER); setInfoWindow(null); title = tr("You are here", "你的位置") } }

    @Suppress("UNCHECKED_CAST")
    fun redraw() {
        val stops = latest[0] as List<Stop>
        val favKeys = latest[1] as Set<String>
        val me = latest[2] as LatLon?
        val lang = latest[3] as Lang
        val highlight = latest[4] as String?
        val box = map.boundingBox
        val visible = if (map.zoomLevelDouble < HkMap.MIN_STOP_ZOOM) emptyList() else {
            val c = map.mapCenter
            stops.asSequence()
                .filter { box.contains(it.lat, it.lon) }
                .sortedBy { (it.lat - c.latitude).let { d -> d * d } + (it.lon - c.longitude).let { d -> d * d } }
                .take(HkMap.MAX_MARKERS)
                .toList()
        }.let { v -> v + stops.filter { it.key == highlight && it !in v } }
        val want = visible.associateBy { it.key }
        markers.keys.filter { it !in want }.forEach { k -> markers.remove(k)?.let { map.overlays.remove(it) } }
        visible.forEach { s ->
            val fav = s.key in favKeys
            val existing = markers[s.key]
            // The same stop: a stop that became a shared stand keeps its key but needs its two-colour dot.
            if (existing != null && existing.relatedObject == (fav to s)) return@forEach
            existing?.let { map.overlays.remove(it) }
            val m = StopMarker(map, s) { long(it) }.apply {
                position = GeoPoint(s.lat, s.lon)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                icon = if (s.key == highlight) pins[s.cos] else if (fav) favIcons[s.cos] else icons[s.cos]
                title = s.name.of(lang)
                relatedObject = fav to s
                setInfoWindow(null)
                setOnMarkerClickListener { _, _ -> tap(s); true }
            }
            markers[s.key] = m
            map.overlays.add(m)
        }
        // The marked stop above its neighbours, and the user's dot last so it stays on top.
        highlight?.let { k -> markers[k]?.let { map.overlays.remove(it); map.overlays.add(it) } }
        map.overlays.remove(meMarker)
        if (me != null) {
            meMarker.position = GeoPoint(me.lat, me.lon)
            meMarker.icon = meDot
            map.overlays.add(meMarker)
        }
        map.invalidate()
    }

    // Tint the light map for dark themes.
    LaunchedEffect(dark, labels) {
        val filter = if (dark) DARK_MAP else null
        map.overlayManager.tilesOverlay.setColorFilter(filter)
        labels.setColorFilter(filter)
        // The credit is drawn over the map, not filtered with it.
        map.overlays.filterIsInstance<org.osmdroid.views.overlay.CopyrightOverlay>().forEach { it.setTextColor(if (dark) 0xFFC6C6C8.toInt() else 0xFF34363B.toInt()) }
        map.invalidate()
    }
    LaunchedEffect(stops, favKeys, me, lang, highlight) {
        // A rebuilt set (language, favourites) replaces every marker.
        markers.values.forEach { map.overlays.remove(it) }
        markers.clear()
        redraw()
    }
    LaunchedEffect(move) {
        move ?: return@LaunchedEffect
        move.zoom?.let { map.controller.setZoom(it) }
        map.controller.animateTo(GeoPoint(move.to.lat, move.to.lon))
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val listener = object : MapListener {
            override fun onScroll(event: ScrollEvent?): Boolean { changed(); return false }
            override fun onZoom(event: ZoomEvent?): Boolean { changed(); return false }
            fun changed() {
                redraw()
                cam(MapCamera(LatLon(map.mapCenter.latitude, map.mapCenter.longitude), map.zoomLevelDouble))
            }
        }
        map.addMapListener(listener)
        val observer = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_RESUME -> map.onResume()
                Lifecycle.Event.ON_PAUSE -> map.onPause()
                else -> {}
            }
        }
        lifecycle.addObserver(observer)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) map.onResume()
        onDispose {
            lifecycle.removeObserver(observer)
            map.removeMapListener(listener)
            map.onPause()
            map.onDetach()
        }
    }

    AndroidView(factory = { map }, modifier = modifier)
}

/**
 * A small, still map of one stop for the stop page: the stop as a large pin in the middle, and the user's dot if
 * they're nearby. It takes no touches itself; the page puts a tap target over it.
 */
@Composable
fun StopMap(stop: Stop, me: LatLon?, dark: Boolean, lang: Lang, accent: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val map = remember {
        MapView(context).apply {
            setTileSource(HkMap.base)
            setMultiTouchControls(false)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            isTilesScaledToDpi = true
            isClickable = false
            setOnTouchListener { _, _ -> true }
        }
    }
    val labels = remember(lang) {
        TilesOverlay(MapTileProviderBasic(context, HkMap.labels(lang)), context).apply {
            loadingBackgroundColor = android.graphics.Color.TRANSPARENT
            loadingLineColor = android.graphics.Color.TRANSPARENT
        }
    }
    DisposableEffect(labels) {
        map.overlays.add(0, labels)
        map.invalidate()
        onDispose { map.overlays.remove(labels); labels.onDetach(map) }
    }
    val pin = remember(stop.cos, accent) { dot(context, companyColor(stop.co).toArgb(), accent.toArgb(), 30f, 5f, stop.other?.let { companyColor(it.co).toArgb() }) }
    val meIcon = remember(accent) { dot(context, accent.toArgb(), android.graphics.Color.WHITE, 22f, 3.5f) }
    LaunchedEffect(stop.key, me, pin) {
        map.overlays.removeAll { it is Marker }
        if (me != null && Geo.metres(me, stop) < 400) {
            map.overlays.add(Marker(map).apply {
                position = GeoPoint(me.lat, me.lon); setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                icon = meIcon; setInfoWindow(null)
            })
        }
        map.overlays.add(Marker(map).apply {
            position = GeoPoint(stop.lat, stop.lon); setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            icon = pin; setInfoWindow(null)
        })
        map.controller.setZoom(STOP_MAP_ZOOM)
        map.controller.setCenter(GeoPoint(stop.lat, stop.lon))
        map.invalidate()
    }
    LaunchedEffect(dark, labels) {
        val filter = if (dark) DARK_MAP else null
        map.overlayManager.tilesOverlay.setColorFilter(filter)
        labels.setColorFilter(filter)
        // The credit is drawn over the map, not filtered with it.
        map.overlays.filterIsInstance<org.osmdroid.views.overlay.CopyrightOverlay>().forEach { it.setTextColor(if (dark) 0xFFC6C6C8.toInt() else 0xFF34363B.toInt()) }
        map.invalidate()
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_RESUME -> map.onResume()
                Lifecycle.Event.ON_PAUSE -> map.onPause()
                else -> {}
            }
        }
        lifecycle.addObserver(observer)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) map.onResume()
        onDispose { lifecycle.removeObserver(observer); map.onPause(); map.onDetach() }
    }
    AndroidView(factory = { map }, modifier = modifier)
}

private const val STOP_MAP_ZOOM = 17.5
