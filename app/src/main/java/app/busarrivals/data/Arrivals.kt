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

    fun gone(t: Instant, now: Instant): Boolean = !t.isAfter(now.minus(GONE))

    /**
     * [r] without the buses that have gone since it was fetched. Unrefreshed times would otherwise stay on screen as
     * "Due" for as long as the network is away. With none left, the note goes too: it was about those buses.
     */
    fun current(r: RouteArrivals, now: Instant): RouteArrivals {
        if (r.times.none { gone(it, now) }) return r
        val here = r.times.indices.filter { !gone(r.times[it], now) }
        val none = Names("", "")
        return r.copy(
            times = here.map { r.times[it] },
            // Each time's company sits at the same place in its own list.
            cos = r.cos?.let { cos -> here.map { cos[it] } },
            remark = if (here.isEmpty()) none else r.remark,
            partner = if (here.isEmpty()) r.partner?.copy(remark = none) else r.partner,
        )
    }

    fun group(etas: List<Eta>, now: Instant): List<RouteArrivals> =
        etas.groupBy { listOf(it.co.name, it.route, it.dir, it.serviceType.toString()) }.map { (_, list) ->
            val sorted = list.sortedBy { it.seq }
            val first = sorted.first()
            val times = sorted.mapNotNull { it.eta }.filter { it.isAfter(now.minus(GONE)) }.distinct().sorted()
            fun noted(e: Eta) = e.remark.en.isNotBlank() || e.remark.tc.isNotBlank()
            RouteArrivals(
                co = first.co,
                route = first.route,
                dir = first.dir,
                serviceType = first.serviceType,
                dest = sorted.firstOrNull { it.dest.en.isNotBlank() || it.dest.tc.isNotBlank() }?.dest ?: first.dest,
                times = times,
                // With times, a note from a row that has one: Citybus also lists KMB's departures on a joint route, as
                // rows with no time and "KMB Cycle", which isn't about any bus shown.
                remark = (if (times.isNotEmpty()) sorted.firstOrNull { it.eta != null && noted(it) } else sorted.firstOrNull { noted(it) })?.remark ?: Names("", ""),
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

    fun compareRoutes(a: String, b: String): Int = RouteKey.of(a).compareTo(RouteKey.of(b))

    /**
     * A route number split for sorting: letters before the number ("N", "NA"), the number, then the rest ("A", "X").
     * Parsed by hand: this runs thousands of times when the Routes tab sorts every route, and building a Regex
     * per comparison there cost about half a second on the UI thread.
     */
    class RouteKey private constructor(val prefix: String, val number: Int, val suffix: String) : Comparable<RouteKey> {
        override fun compareTo(other: RouteKey): Int {
            if (prefix != other.prefix) return when { prefix.isEmpty() -> -1; other.prefix.isEmpty() -> 1; else -> prefix.compareTo(other.prefix) }
            val c = number.compareTo(other.number)
            return if (c != 0) c else suffix.compareTo(other.suffix)
        }
        companion object {
            fun of(route: String): RouteKey {
                val s = route.uppercase()
                var i = 0
                while (i < s.length && s[i] in 'A'..'Z') i++
                var j = i
                while (j < s.length && s[j].isDigit()) j++
                val n = if (j > i) s.substring(i, j).toIntOrNull() ?: Int.MAX_VALUE else Int.MAX_VALUE
                return RouteKey(s.substring(0, i), n, s.substring(j))
            }
        }
    }

    /** Whole minutes until [t], never negative: a bus due now (or just past) reads 0. */
    fun minutes(t: Instant, now: Instant): Long = Duration.between(now, t).toMinutes().coerceAtLeast(0)

    /** "Due", "1 min", "12 min". */
    fun label(t: Instant, now: Instant): String = minutes(t, now).let { if (it == 0L) app.busarrivals.tr("Due", "即將到站") else "$it" + app.busarrivals.tr(" min", " 分鐘") }
}
