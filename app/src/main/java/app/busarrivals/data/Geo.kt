package app.busarrivals.data

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class LatLon(val lat: Double, val lon: Double)

object Geo {
    /** Central, by the Star Ferry: where the map opens when there's no location to go on. */
    val DEFAULT = LatLon(22.2819, 114.1582)

    fun metres(a: LatLon, b: LatLon): Double {
        val r = 6_371_000.0
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val h = sin(dLat / 2).let { it * it } + cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLon / 2).let { it * it }
        return 2 * r * atan2(sqrt(h), sqrt(1 - h))
    }

    fun metres(a: LatLon, s: Stop) = metres(a, LatLon(s.lat, s.lon))

    /** Is this point plausibly in Hong Kong? A location elsewhere (an emulator in California) is no use for nearby stops. */
    /** Google Maps with a pin at [lat],[lon]: the app if it's installed, otherwise the website (googleMapsUrl in the web app). */
    fun googleMapsUrl(lat: Double, lon: Double) = "https://www.google.com/maps/search/?api=1&query=%.6f%%2C%.6f".format(java.util.Locale.ROOT, lat, lon)

    fun inHongKong(p: LatLon) = p.lat in 22.1..22.6 && p.lon in 113.8..114.5

    fun nearest(stops: List<Stop>, from: LatLon, n: Int): List<Pair<Stop, Double>> {
        // Cheap box filter before the trig: ~0.02 degrees is about 2 km here.
        var box = 0.01
        var candidates: List<Stop>
        do {
            candidates = stops.filter { kotlin.math.abs(it.lat - from.lat) < box && kotlin.math.abs(it.lon - from.lon) < box }
            box *= 2
        } while (candidates.size < n && box < 0.5)
        return candidates.map { it to metres(from, it) }.sortedBy { it.second }.take(n)
    }

    fun distanceLabel(m: Double): String = when {
        m < 1000 -> "${(m / 10).toInt() * 10} m"
        else -> "%.1f km".format(m / 1000)
    }
}
