package app.busarrivals.data

import app.busarrivals.data.source.Net
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** Live arrival times for one stop, from whichever operator runs it. */
class EtaRepository(private val http: Net, private val stops: StopRepository) {

    /**
     * Every bus at [stop], from all of its ids (a merged stop has several). Throws only when every call fails, so the
     * caller can say "couldn't refresh" and keep the last good times.
     */
    suspend fun arrivals(stop: Stop): List<Eta> {
        // A merged stop's other ids come from the stop list: on a cold start, wait for the saved copy (no network).
        stops.loadCached()
        val s = stops.resolve(stop)
        return when (s.co) {
            Company.KMB -> calls(s.ids.map { id -> { Feeds.parseKmbEta(http.get(Feeds.kmbStopEta(id))) } })
            Company.CTB -> calls(s.ids.flatMap { id -> stops.ctbRoutesAt(id).map { r -> { Feeds.parseCtbEta(http.get(Feeds.ctbEta(id, r)), id) } } })
        }
    }

    /** Times for one route at one stop: what a favourite bus, the bus page and an arrival alert need. */
    suspend fun arrivals(stop: Stop, route: String): List<Eta> {
        stops.loadCached()
        val s = stops.resolve(stop)
        return when (s.co) {
            Company.KMB -> calls(s.ids.map { id -> { Feeds.parseKmbEta(http.get(Feeds.kmbStopEta(id))) } }).filter { it.route == route }
            Company.CTB -> {
                // Ask only the ids the route is known to call at; if the index doesn't say, ask them all.
                val ids = s.ids.filter { route in stops.ctbRoutesAt(it) }.ifEmpty { s.ids }
                calls(ids.map { id -> { Feeds.parseCtbEta(http.get(Feeds.ctbEta(id, route)), id) } })
            }
        }
    }

    /** Runs [jobs] six at a time. Some failing still gives a useful answer; all of them failing means we're offline. */
    private suspend fun calls(jobs: List<suspend () -> List<Eta>>): List<Eta> {
        if (jobs.isEmpty()) return emptyList()
        val gate = Semaphore(6)
        val failures = java.util.concurrent.atomic.AtomicInteger()
        var last: Exception? = null
        val out = coroutineScope {
            jobs.map { job ->
                async {
                    gate.withPermit {
                        try {
                            job()
                        } catch (e: Exception) {
                            if (e is kotlinx.coroutines.CancellationException) throw e
                            failures.incrementAndGet()
                            last = e
                            emptyList()
                        }
                    }
                }
            }.awaitAll().flatten()
        }
        if (failures.get() == jobs.size) throw (last as? java.io.IOException) ?: java.io.IOException("Couldn't reach the bus company", last)
        return out
    }
}
