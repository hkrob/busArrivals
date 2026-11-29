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
     * Every bus at [stop], from all of its ids (a merged stop has several) and, at a shared stand, both companies'.
     * Throws only when every call fails, so the caller can say "couldn't refresh" and keep the last good times.
     */
    suspend fun arrivals(stop: Stop): List<Eta> {
        val s = ready(stop)
        return calls(s.cos.flatMap { co ->
            val ids = s.idsFor(co)
            when (co) {
                Company.KMB -> ids.map { id -> suspend { Feeds.parseKmbEta(http.get(Feeds.kmbStopEta(id))) } }
                Company.CTB -> ids.flatMap { id -> stops.ctbRoutesAt(id).map { r -> suspend { Feeds.parseCtbEta(http.get(Feeds.ctbEta(id, r)), id) } } }
            }
        })
    }

    /** Times for one route at one stop: what a favourite bus, the bus page and an arrival alert need. */
    suspend fun arrivals(stop: Stop, route: String): List<Eta> {
        val s = ready(stop)
        return calls(s.cos.flatMap { co ->
            val all = s.idsFor(co)
            when (co) {
                Company.KMB -> all.map { id -> suspend { Feeds.parseKmbEta(http.get(Feeds.kmbStopEta(id))).filter { it.route == route } } }
                Company.CTB -> {
                    // Ask only the ids the route is known to call at. At a shared stand, Citybus may not run the route
                    // at all; alone, if the index doesn't say, ask them all.
                    val ids = all.filter { route in stops.ctbRoutesAt(it) }.ifEmpty { if (s.co == Company.CTB && s.other == null) all else emptyList() }
                    ids.map { id -> suspend { Feeds.parseCtbEta(http.get(Feeds.ctbEta(id, route)), id) } }
                }
            }
        })
    }

    /**
     * [stop] with all its ids. A merged stop's other ids come from the stop list: on a cold start, wait for the saved
     * copy (no network). Shared stands come with the joint-route table: apply it first, or the widget or an alert
     * starting cold would ask only one company.
     */
    private suspend fun ready(stop: Stop): Stop {
        stops.loadCached()
        joint?.table()?.let { stops.setStands(it.stands) }
        return stops.resolve(stop)
    }

    /** The rows for [stop] (see [Arrivals.group]), with the other company's buses on routes both run. */
    suspend fun rows(stop: Stop, now: Instant): List<RouteArrivals> = arrivals(stop).let { withPartners(stop, Arrivals.group(it, now), now, it) }

    /** The rows for one route at [stop], with the other company's buses if both run it. */
    suspend fun rows(stop: Stop, route: String, now: Instant): List<RouteArrivals> = arrivals(stop, route).let { withPartners(stop, Arrivals.group(it, now), now, it) }

    /**
     * [rows] with the other company's buses added on routes both run (619 and about 90 more). Partner times are extra:
     * a partner that doesn't answer leaves the row as it was, and never counts as the stop failing.
     *
     * At a shared stand both companies' rows for a joint route are already here, from [etas]: they become one row
     * (the shown stop's company's), which then answers for the other's too (see [RouteArrivals.answersFor]).
     */
    suspend fun withPartners(stop: Stop, rows: List<RouteArrivals>, now: Instant, etas: List<Eta> = emptyList()): List<RouteArrivals> {
        if (joint == null || rows.isEmpty()) return rows
        val table = joint.table() ?: return rows
        val s = stops.resolve(stop)
        val main = JointRoutes.mainRows(rows)
        fun mainRow(co: Company, route: String, dir: String) = main.firstOrNull { rows[it].co == co && rows[it].route == route && rows[it].dir == dir }
        val partners = main.mapNotNull { i ->
            val r = rows[i]
            JointRoutes.partnerOf(table, r.co, r.route, r.dir, s.idsFor(r.co))?.let { i to it }
        }.toMap()
        if (partners.isEmpty()) return rows
        // Shared stand: the partner's row is here. Keep the shown stop's company's row, with the other's buses in it.
        val local = partners.filter { (i, p) -> mainRow(p.co, rows[i].route, p.dir) != null }
        val folded = HashMap<Int, RouteArrivals>()
        val dropped = HashSet<Int>()
        for ((i, p) in local) {
            val r = rows[i]
            val j = mainRow(p.co, r.route, p.dir) ?: continue
            if (i in dropped || i in folded || j in folded) continue
            val (host, guest) = if (r.co == s.co) i to j else j to i
            val hostPartner = if (host == i) p else Partner(r.co, r.dir, "")
            val merged = JointRoutes.merge(rows[host], hostPartner, etas, now, local = true)
            // Nothing to add (the other company has no times): both rows stay, as they would at two stops.
            if (merged === rows[host]) continue
            folded[host] = merged
            dropped += guest
        }
        val remote = partners.filterKeys { it !in local }
        // KMB answers for every route at a stop in one call; Citybus needs one call per stop and route.
        fun key(r: RouteArrivals, p: Partner) = if (p.co == Company.KMB) "KMB:${p.id}" else "CTB:${p.id}:${r.route}"
        val jobs = remote.entries.associate { (i, p) ->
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
        return rows.mapIndexedNotNull { i, r ->
            when {
                i in dropped -> null
                i in folded -> folded[i]
                else -> remote[i]?.let { p -> JointRoutes.merge(r, p, results[key(r, p)].orEmpty(), now) } ?: r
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
