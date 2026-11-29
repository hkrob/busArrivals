package app.busarrivals.data

import app.busarrivals.data.source.Net
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.time.Instant

/** Live arrival times for one stop, from whichever operator runs it. */
class EtaRepository(private val http: Net, private val stops: StopRepository, private val joint: JointRepository? = null) {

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

    /** The rows for [stop] (see [Arrivals.group]), with the other company's buses on routes both run. */
    suspend fun rows(stop: Stop, now: Instant): List<RouteArrivals> = withPartners(stop, Arrivals.group(arrivals(stop), now), now)

    /** The rows for one route at [stop], with the other company's buses if both run it. */
    suspend fun rows(stop: Stop, route: String, now: Instant): List<RouteArrivals> = withPartners(stop, Arrivals.group(arrivals(stop, route), now), now)

    /**
     * [rows] with the other company's buses added on routes both run (619 and about 90 more). Partner times are extra:
     * a partner that doesn't answer leaves the row as it was, and never counts as the stop failing.
     */
    suspend fun withPartners(stop: Stop, rows: List<RouteArrivals>, now: Instant): List<RouteArrivals> {
        if (joint == null || rows.isEmpty()) return rows
        val table = joint.table() ?: return rows
        val s = stops.resolve(stop)
        val wanted = JointRoutes.mainRows(rows).mapNotNull { i ->
            val r = rows[i]
            if (r.co != s.co) null else JointRoutes.partnerOf(table, s.co, r.route, r.dir, s.ids)?.let { i to it }
        }.toMap()
        if (wanted.isEmpty()) return rows
        // KMB answers for every route at a stop in one call; Citybus needs one call per stop and route.
        fun key(r: RouteArrivals, p: Partner) = if (p.co == Company.KMB) "KMB:${p.id}" else "CTB:${p.id}:${r.route}"
        val jobs = wanted.entries.associate { (i, p) ->
            val r = rows[i]
            key(r, p) to suspend {
                if (p.co == Company.KMB) Feeds.parseKmbEta(http.get(Feeds.kmbStopEta(p.id))) else Feeds.parseCtbEta(http.get(Feeds.ctbEta(p.id, r.route)), p.id)
            }
        }
        val gate = Semaphore(6)
        val results = coroutineScope {
            jobs.map { (k, job) ->
                async {
                    k to gate.withPermit {
                        try { job() } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; emptyList() }
                    }
                }
            }.awaitAll().toMap()
        }
        return rows.mapIndexed { i, r -> wanted[i]?.let { p -> JointRoutes.merge(r, p, results[key(r, p)].orEmpty(), now) } ?: r }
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
