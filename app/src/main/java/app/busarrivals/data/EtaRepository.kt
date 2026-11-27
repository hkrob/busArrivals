package app.busarrivals.data

import app.busarrivals.data.source.Net
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** Live arrival times for one stop, from whichever operator runs it. */
class EtaRepository(private val http: Net, private val stops: StopRepository) {

    /** Throws on a network failure, so the caller can say "couldn't refresh" and keep the last good times. */
    suspend fun arrivals(stop: Stop): List<Eta> = when (stop.co) {
        Company.KMB -> Feeds.parseKmbEta(http.get(Feeds.kmbStopEta(stop.id)))
        Company.CTB -> ctb(stop.id, stops.ctbRoutesAt(stop.id))
    }

    /** Times for one route at one stop: what a favourite bus needs. */
    suspend fun arrivals(stop: Stop, route: String): List<Eta> = when (stop.co) {
        Company.KMB -> Feeds.parseKmbEta(http.get(Feeds.kmbStopEta(stop.id))).filter { it.route == route }
        Company.CTB -> ctb(stop.id, listOf(route))
    }

    private suspend fun ctb(stopId: String, routes: List<String>): List<Eta> {
        if (routes.isEmpty()) return emptyList()
        val gate = Semaphore(6)
        val failures = java.util.concurrent.atomic.AtomicInteger()
        val out = coroutineScope {
            routes.map { r ->
                async {
                    gate.withPermit {
                        try {
                            Feeds.parseCtbEta(http.get(Feeds.ctbEta(stopId, r)), stopId)
                        } catch (e: Exception) {
                            if (e is kotlinx.coroutines.CancellationException) throw e
                            failures.incrementAndGet()
                            emptyList()
                        }
                    }
                }
            }.awaitAll().flatten()
        }
        // One route failing still leaves a useful answer; all of them failing means we're offline.
        if (failures.get() == routes.size) throw java.io.IOException("Couldn't reach Citybus")
        return out
    }
}
