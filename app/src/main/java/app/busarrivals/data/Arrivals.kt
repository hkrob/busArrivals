package app.busarrivals.data

import java.time.Duration
import java.time.Instant

enum class ArrivalSort(private val en: String, private val zh: String) {
    Next("Next bus", "最快到站"), Route("Route", "路線");
    val label get() = app.busarrivals.tr(en, zh)
}

/** Turns raw ETA records into one row per route and direction, and orders them. Pure, so it's unit-tested. */
object Arrivals {
    /** A time this far in the past is a bus that has gone, not a late one. */
    private val GONE = Duration.ofMinutes(1)

    fun group(etas: List<Eta>, now: Instant): List<RouteArrivals> =
        etas.groupBy { listOf(it.co.name, it.route, it.dir, it.serviceType.toString()) }.map { (_, list) ->
            val sorted = list.sortedBy { it.seq }
            val first = sorted.first()
            RouteArrivals(
                co = first.co,
                route = first.route,
                dir = first.dir,
                serviceType = first.serviceType,
                dest = sorted.firstOrNull { it.dest.en.isNotBlank() || it.dest.tc.isNotBlank() }?.dest ?: first.dest,
                times = sorted.mapNotNull { it.eta }.filter { it.isAfter(now.minus(GONE)) }.distinct().sorted(),
                remark = sorted.firstOrNull { it.remark.en.isNotBlank() || it.remark.tc.isNotBlank() }?.remark ?: Names("", ""),
            )
        }
            // KMB repeats the same buses under every service-type variant of a route (route 110 comes back four times with
            // identical times). One row per route and direction is what people expect; the main variant (lowest type) stays.
            .sortedBy { it.serviceType }
            .distinctBy { listOf(it.co, it.route, it.dir, it.times, if (it.times.isEmpty()) it.remark else null) }

    fun sort(rows: List<RouteArrivals>, by: ArrivalSort): List<RouteArrivals> = when (by) {
        // Soonest first; routes with no time to give go last, in route order.
        ArrivalSort.Next -> rows.sortedWith(compareBy<RouteArrivals>({ it.next == null }, { it.next }).then(routeOrder))
        ArrivalSort.Route -> rows.sortedWith(routeOrder.then(compareBy { it.next }))
    }

    /** "1" < "2" < "10" < "10A" < "N10" — numbers numerically, prefixes after plain numbers. */
    val routeOrder: Comparator<RouteArrivals> = Comparator { a, b -> compareRoutes(a.route, b.route) }

    fun compareRoutes(a: String, b: String): Int {
        val ra = Regex("^([A-Z]*)(\\d*)(.*)$").find(a.uppercase())!!.destructured
        val rb = Regex("^([A-Z]*)(\\d*)(.*)$").find(b.uppercase())!!.destructured
        val (pa, na, sa) = ra
        val (pb, nb, sb) = rb
        if (pa != pb) return when { pa.isEmpty() -> -1; pb.isEmpty() -> 1; else -> pa.compareTo(pb) }
        val c = (na.toIntOrNull() ?: Int.MAX_VALUE).compareTo(nb.toIntOrNull() ?: Int.MAX_VALUE)
        return if (c != 0) c else sa.compareTo(sb)
    }

    /** Whole minutes until [t], never negative: a bus due now (or just past) reads 0. */
    fun minutes(t: Instant, now: Instant): Long = Duration.between(now, t).toMinutes().coerceAtLeast(0)

    /** "Due", "1 min", "12 min". */
    fun label(t: Instant, now: Instant): String = minutes(t, now).let { if (it == 0L) app.busarrivals.tr("Due", "即將到站") else "$it" + app.busarrivals.tr(" min", " 分鐘") }
}
