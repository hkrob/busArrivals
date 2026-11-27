package app.busarrivals.data

import app.busarrivals.data.source.Net
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.time.Duration
import java.time.Instant

/** One stop along a route, with when the next bus is due there. */
data class RouteStop(
    val seq: Int,
    val id: String,
    val name: Names,
    /** The next bus at this stop, if the operator gave a time. */
    val next: Instant?,
    /** Every upcoming time at this stop, soonest first. */
    val times: List<Instant> = listOfNotNull(next),
)

/**
 * A route in one direction, and where the bus that's coming to *your* stop is now.
 * Stops before [busBefore] are behind that bus (it has passed them); from [busBefore] on, it still has to reach them.
 */
data class RouteLine(
    val stops: List<RouteStop>,
    /** Index in [stops] of your stop. */
    val mine: Int,
    /** Index of the first stop the bus hasn't reached yet; null when there's no bus to place. */
    val busBefore: Int?,
    /** The bus is at (or just leaving) the stop at [busBefore], rather than between stops. */
    val busAtStop: Boolean,
)

object RouteTrack {
    /** Within this of a stop's time, the bus counts as there. */
    private val AT_STOP = Duration.ofSeconds(60)

    /**
     * Finds the bus coming to stop [mine]. Each stop's "next bus" time falls stop by stop as you walk back from your stop
     * towards the bus; one stop further back, the next bus there is the *following* bus, so the time jumps up again. The
     * bus is between those two stops.
     */
    fun locate(stops: List<RouteStop>, mine: Int, now: Instant): Pair<Int?, Boolean> {
        val target = stops.getOrNull(mine)?.next ?: return null to false
        var p = mine
        while (p > 0) {
            val prev = stops[p - 1].next ?: break
            val cur = stops[p].next ?: break
            if (prev.isAfter(cur)) break
            p--
        }
        // A bus still at the first stop hasn't set off: it's "at" stop 0.
        val at = stops[p].next?.let { Duration.between(now, it) <= AT_STOP } ?: false
        if (p == 0 && !at && target.isAfter(now)) return 0 to false
        return p to at
    }

    fun build(ids: List<String>, names: (String) -> Names, times: Map<Int, List<Instant>>, mineId: String, now: Instant): RouteLine {
        val stops = ids.mapIndexed { i, id -> times[i + 1].orEmpty().sorted().let { t -> RouteStop(i + 1, id, names(id), t.firstOrNull(), t) } }
        val mine = ids.indexOf(mineId).coerceAtLeast(0)
        val (before, at) = locate(stops, mine, now)
        return RouteLine(stops, mine, before, at)
    }

    /**
     * The time *your* bus reaches stop [i]. Up to your stop that's the stop's next bus. After it, the next bus there may
     * be one already ahead of yours, so it's the first time no earlier than your bus at your stop.
     */
    fun ourTime(line: RouteLine, i: Int): Instant? {
        val s = line.stops[i]
        if (i <= line.mine) return s.next
        val mineAt = line.stops[line.mine].next ?: return null
        return s.times.firstOrNull { !it.isBefore(mineAt) }
    }
}

/** Loads a route's stops and the next times along it, for the bus detail page. */
class RouteRepository(private val http: Net, private val stops: StopRepository) {
    private val gone = Duration.ofMinutes(1)

    private fun upcoming(etas: List<Eta>, now: Instant): Map<Int, List<Instant>> =
        etas.filter { it.eta != null && it.eta.isAfter(now.minus(gone)) }.groupBy { it.stopSeq }
            .mapValues { (_, l) -> l.map { it.eta!! }.distinct().sorted() }

    private fun names(co: Company): (String) -> Names = { id -> stops.find("${co.name}:$id")?.name ?: Names(id, id) }

    suspend fun line(co: Company, route: String, dir: String, serviceType: Int, stopId: String): RouteLine {
        val inbound = dir == "I"
        val now = Instant.now()
        return when (co) {
            Company.KMB -> coroutineScope {
                val ids = async { Feeds.parseKmbRouteStops(http.get(Feeds.kmbRouteStops(route, inbound, serviceType))) }
                val etas = async { Feeds.parseKmbRouteEta(http.get(Feeds.kmbRouteEta(route, serviceType))).filter { it.dir == dir } }
                RouteTrack.build(ids.await(), names(co), upcoming(etas.await(), now), stopId, now)
            }
            Company.CTB -> {
                val ids = Feeds.parseCtbRouteStops(http.get(Feeds.ctbRouteStops(route, inbound)))
                // Citybus has no route-wide ETA: ask each stop up to yours (enough to place the bus), plus a few after.
                val mine = ids.indexOf(stopId).coerceAtLeast(0)
                val wanted = ids.withIndex().filter { it.index <= mine + 3 }.takeLast(MAX_CTB_CALLS)
                val gate = Semaphore(6)
                val next = coroutineScope {
                    wanted.map { (i, id) ->
                        async {
                            gate.withPermit {
                                val t = runCatching { Feeds.parseCtbEta(http.get(Feeds.ctbEta(id, route)), id) }.getOrDefault(emptyList())
                                    .filter { it.dir == dir && it.eta != null && it.eta.isAfter(now.minus(gone)) }.map { it.eta!! }.sorted()
                                if (t.isEmpty()) null else (i + 1) to t
                            }
                        }
                    }.awaitAll().filterNotNull().toMap()
                }
                RouteTrack.build(ids, names(co), next, stopId, now)
            }
        }
    }

    companion object {
        const val MAX_CTB_CALLS = 40
    }
}
