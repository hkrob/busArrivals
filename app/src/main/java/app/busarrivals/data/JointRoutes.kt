package app.busarrivals.data

import app.busarrivals.data.source.Net
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import java.io.File
import java.time.Duration
import java.time.Instant
import java.util.zip.GZIPInputStream

/**
 * Routes KMB and Citybus run together, such as 619. Each company's feed has only its own buses, so at a stop on a
 * joint route the other company's buses are missing; this table says which of the other company's stops to ask.
 *
 * Built twice a day by the stop-list job (tools/build_stops.py) and served next to the stop list. The job pairs a stop
 * only with a stop on one direction of the other company's route that is near it and whose neighbours line up in the
 * same order, so route numbers that merely clash (KMB's 1 and Citybus's 1) and the stop across the road never pair.
 * Without the table (offline on first use, or the job has stopped) nothing is merged.
 */
@Serializable
data class JointTable(
    val version: Int,
    val builtAt: Long,
    /** route -> company -> direction ("O"/"I") -> stop id -> [the other company's direction, its stop id]. */
    val routes: Map<String, Map<String, Map<String, Map<String, List<String>>>>>,
    /** Shared stands: [KMB stop id, Citybus stop id], closest first (see [StandMerge]). */
    val stands: List<List<String>> = emptyList(),
) {
    companion object {
        const val URL = "https://hkbus.robcloud.org/joint-v1.json.gz"
        const val VERSION = 1

        /** Same as the stop list: older than this and the job has stopped, so its stop ids may be out of date. */
        const val MAX_AGE_MS = 3L * 24 * 3600_000

        /** Today about 90 routes; far fewer means a broken build. */
        const val MIN_ROUTES = 40

        fun valid(t: JointTable?, now: Long): JointTable? =
            t?.takeIf { it.version == VERSION && now - it.builtAt in -3600_000L..MAX_AGE_MS && it.routes.size >= MIN_ROUTES }

        /** Null for anything that isn't a plausible, current table. */
        fun parse(gz: ByteArray, now: Long): JointTable? = valid(runCatching {
            val text = GZIPInputStream(gz.inputStream()).bufferedReader().use { it.readText() }
            json.decodeFromString(serializer(), text)
        }.getOrNull(), now)
    }
}

/** The other company's stop and direction for a route at a stop. */
data class Partner(val co: Company, val dir: String, val id: String)

/**
 * On a merged row: the other company, its direction and its note for its own buses. [local] when its buses were
 * those of the same shared stand, so its own row was folded into this one.
 */
data class JointInfo(val co: Company, val remark: Names, val dir: String = "", val local: Boolean = false)

object JointRoutes {
    private val GONE = Duration.ofMinutes(1)

    private fun other(co: Company) = if (co == Company.KMB) Company.CTB else Company.KMB

    fun partnerOf(t: JointTable, co: Company, route: String, dir: String, ids: List<String>): Partner? {
        val byStop = t.routes[route]?.get(co.name)?.get(dir) ?: return null
        for (id in ids) {
            val p = byStop[id] ?: continue
            if (p.size == 2) return Partner(other(co), p[0], p[1])
        }
        return null
    }

    /** Among rows for the same company, route and direction, the main service (lowest type) is the one merged. */
    fun mainRows(rows: List<RouteArrivals>): Set<Int> =
        rows.withIndex().groupBy { Triple(it.value.co, it.value.route, it.value.dir) }
            .values.map { g -> g.minBy { it.value.serviceType }.index }.toSet()

    private fun Names.blank() = en.isBlank() && tc.isBlank()

    /**
     * [row] with the partner's buses added: one list of times, soonest first, and which company each one is (cos).
     * The row keeps its own company, direction and service type, so favourites, the bus page and alerts find it as
     * before. Only [partner]'s route and direction count (at a terminus Citybus answers for both directions).
     */
    fun merge(row: RouteArrivals, partner: Partner, etas: List<Eta>, now: Instant, local: Boolean = false): RouteArrivals {
        val theirs = etas.filter { it.co == partner.co && it.route == row.route && it.dir == partner.dir }.sortedBy { it.seq }
        val pt = theirs.mapNotNull { it.eta }.filter { it.isAfter(now.minus(GONE)) }.distinct()
        if (pt.isEmpty()) return row
        // A row merged before keeps only its own company's times.
        val own = row.cos?.let { cos -> row.times.filterIndexed { i, _ -> cos.getOrNull(i) == row.co } } ?: row.times
        val both = (own.map { it to row.co } + pt.map { it to partner.co })
            .sortedWith(compareBy<Pair<Instant, Company>>({ it.first }, { if (it.second == row.co) 0 else 1 }))
        return row.copy(
            times = both.map { it.first },
            cos = both.map { it.second },
            // The note of a bus with a time. Citybus lists KMB's departures as rows with no time and "KMB Cycle".
            partner = JointInfo(partner.co, theirs.firstOrNull { it.eta != null && !it.remark.blank() }?.remark ?: Names("", ""), partner.dir, local),
        )
    }
}

/** Keeps the table: in memory, else the copy on the phone, refreshed from R2 twice a day. Never throws. */
class JointRepository(
    private val dir: File,
    private val http: Net,
    /** Where a refresh runs while the saved copy is used; without one (tests) a refresh is waited for. */
    private val scope: CoroutineScope? = null,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val file get() = File(dir, "joint-v1.json.gz")
    private val lock = Mutex()
    @Volatile private var memory: JointTable? = null
    @Volatile private var savedAt = 0L
    private var loaded = false
    @Volatile private var failedAt = Long.MIN_VALUE / 2
    private var refreshing: Job? = null
    private val _current = kotlinx.coroutines.flow.MutableStateFlow<JointTable?>(null)
    /** The table in use, as it loads and refreshes: the stop list follows it for shared stands. */
    val current: kotlinx.coroutines.flow.StateFlow<JointTable?> = _current

    /**
     * The table to use now, or null. A saved copy is used straight away and refreshed in the background when it's over
     * [REFRESH_MS] old; with nothing saved the download is waited for. After a failure it waits [RETRY_MS] to try again.
     */
    suspend fun table(): JointTable? {
        val due = lock.withLock {
            if (!loaded) {
                loaded = true
                runCatching {
                    if (file.exists()) {
                        memory = json.decodeFromString(JointTable.serializer(), GZIPInputStream(file.inputStream()).bufferedReader().use { it.readText() })
                        savedAt = file.lastModified()
                    }
                }
            }
            val t = now()
            t - savedAt >= REFRESH_MS && t - failedAt >= RETRY_MS
        }
        val usable = JointTable.valid(memory, now())
        _current.value = usable
        if (!due) return usable
        if (usable != null && scope != null) {
            synchronized(this) { if (refreshing?.isActive != true) refreshing = scope.launch { download() } }
            return usable
        }
        return download() ?: usable
    }

    private suspend fun download(): JointTable? = lock.withLock {
        val t = now()
        // Another caller got here first (favourites load several stops at once): use its result, success or failure.
        if (t - savedAt < REFRESH_MS || t - failedAt < RETRY_MS) return@withLock JointTable.valid(memory, t)
        val fresh = try {
            http.bytes(JointTable.URL).let { bytes -> JointTable.parse(bytes, t)?.also { save(bytes) } }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            null
        }
        if (fresh == null) { failedAt = t; return@withLock null }
        memory = fresh
        savedAt = t
        _current.value = fresh
        fresh
    }

    private fun save(bytes: ByteArray) {
        runCatching {
            dir.mkdirs()
            val tmp = File(dir, file.name + ".tmp")
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
            file.setLastModified(now())
        }
    }

    companion object {
        /** The job runs twice a day. */
        const val REFRESH_MS = 12L * 3600_000

        /** After a failed download, wait this long before trying again. */
        const val RETRY_MS = 10L * 60_000
    }
}
