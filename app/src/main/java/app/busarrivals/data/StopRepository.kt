package app.busarrivals.data

import app.busarrivals.data.source.Net
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

@Serializable
data class CtbIndex(
    val builtAt: Long,
    val stops: List<Stop>,
    /** Stop id -> the Citybus routes that call there. Citybus ETAs are asked for per stop *and* route. */
    val routes: Map<String, List<String>>,
)

@Serializable
private data class KmbCache(val savedAt: Long, val stops: List<Stop>)

sealed interface IndexState {
    data object Idle : IndexState
    data class Building(val done: Int, val total: Int) : IndexState
    data class Failed(val message: String) : IndexState
    data object Ready : IndexState
}

/**
 * Every bus stop the app knows, from both operators.
 * - KMB/LWB publish all their stops in one 1 MB response: refreshed daily.
 * - Citybus has no such list. The index is built from route -> route-stop -> stop calls (a few thousand small requests),
 *   in the background, and kept for a week. KMB stops are usable while it builds.
 */
class StopRepository(
    private val dir: File,
    private val http: Net,
    private val scope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val _stops = MutableStateFlow<List<Stop>>(emptyList())
    val stops: StateFlow<List<Stop>> = _stops.asStateFlow()

    private val _index = MutableStateFlow<IndexState>(IndexState.Idle)
    val indexState: StateFlow<IndexState> = _index.asStateFlow()

    private val _updatedAt = MutableStateFlow<Long?>(null)
    /** When the stop list in use was built: the older of its two halves, so a stale Citybus index isn't hidden. */
    val updatedAt: StateFlow<Long?> = _updatedAt.asStateFlow()

    private val _kmbError = MutableStateFlow<String?>(null)
    val kmbError: StateFlow<String?> = _kmbError.asStateFlow()

    @Volatile private var kmb: List<Stop> = emptyList()
    @Volatile private var ctb: CtbIndex? = null
    /** When the KMB list on disk was saved, kept here so checking its age doesn't mean decoding a 1 MB file. */
    @Volatile private var kmbSavedAt: Long? = null
    private val loadLock = Mutex()
    private val buildLock = Mutex()
    /** The snapshot and a manual KMB refresh can both write the KMB file; they take turns. Order: buildLock first. */
    private val kmbWriteLock = Mutex()

    private val kmbFile get() = File(dir, "stops_kmb.json")
    private val ctbFile get() = File(dir, "stops_ctb.json")

    fun ctbRoutesAt(stopId: String): List<String> = ctb?.routes?.get(stopId).orEmpty()

    @Volatile private var byKey: Map<String, Stop> = emptyMap()

    /** The stop for "CO:id", including ids that were merged into another stop (see [StopMerge]). */
    fun find(key: String): Stop? = byKey[key]

    /** [s] as the app now knows it (merged, with all its ids), or [s] itself if it isn't in the list yet. */
    fun resolve(s: Stop): Stop = find(s.key) ?: s

    /** Shared stands from the joint-route table (see [StandMerge]); empty without one. */
    @Volatile private var stands: List<List<String>> = emptyList()

    /** New shared stands (the joint-route table loaded or changed): the stop list is rebuilt with them. */
    @Synchronized
    fun setStands(list: List<List<String>>) {
        if (list == stands) return
        stands = list
        if (kmb.isNotEmpty() || ctb != null) publish()
    }

    @Synchronized
    private fun publish() {
        val all = StandMerge.merge(StopMerge.merge(kmb + ctb?.stops.orEmpty()), stands)
        byKey = StopMerge.index(all)
        _stops.value = all
        noteAge()
    }

    private fun noteAge() {
        _updatedAt.value = listOfNotNull(kmbSavedAt?.takeIf { kmb.isNotEmpty() }, ctb?.builtAt).minOrNull()
    }

    private var running: Job? = null

    /**
     * Loads what's cached straight away, then refreshes whatever is stale. Called at launch and each time the app
     * comes back on screen, so a process kept alive for days still picks up the daily list. Safe to call
     * repeatedly: a call while one is running returns that one, and fresh data costs no download or file read.
     */
    @Synchronized
    fun start(): Job = running?.takeIf { it.isActive } ?: scope.launch { loadCached(); refresh() }.also { running = it }

    /** Just what's saved on the phone, no network: enough for the widget and alerts to know every stop's ids. */
    suspend fun loadCached() {
        if (byKey.isNotEmpty()) return
        loadLock.withLock {
            withContext(Dispatchers.IO) {
                if (kmb.isEmpty()) runCatching { json.decodeFromString(KmbCache.serializer(), kmbFile.readText()) }.getOrNull()?.let {
                    kmb = it.stops
                    kmbSavedAt = it.savedAt
                }
                if (ctb == null) runCatching { json.decodeFromString(CtbIndex.serializer(), ctbFile.readText()) }.getOrNull()?.let {
                    ctb = it
                    _index.value = IndexState.Ready
                }
            }
            if (byKey.isEmpty()) publish()
        }
    }

    /**
     * Once a day: the prebuilt snapshot first (one download for everything). If it can't be had, fall back to the
     * government feeds directly: KMB's stop list, and building the Citybus index on the phone.
     */
    private suspend fun refresh() {
        val savedAt = kmbSavedAt
        val stale = kmb.isEmpty() || ctb == null || savedAt == null || now() - savedAt >= KMB_MAX_AGE
        if (stale && applySnapshot()) return
        coroutineScope {
            launch { refreshKmb(force = false) }
            launch { buildCtbIndex(force = false) }
        }
    }

    /** True when a fresh snapshot was downloaded and is now in use. */
    suspend fun applySnapshot(): Boolean = buildLock.withLock {
        val snap = try {
            StopSnapshot.parse(http.bytes(StopSnapshot.URL), now())
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            null
        } ?: return@withLock false
        kmb = snap.kmb
        val index = CtbIndex(snap.builtAt, snap.ctb.stops, snap.ctb.routes)
        ctb = index
        _kmbError.value = null
        _index.value = IndexState.Ready
        publish()
        withContext(Dispatchers.IO) {
            saveKmb(snap.kmb)
            writeAtomically(ctbFile, json.encodeToString(CtbIndex.serializer(), index))
        }
        true
    }

    suspend fun refreshKmb(force: Boolean) {
        val age = kmbSavedAt
        if (!force && kmb.isNotEmpty() && age != null && now() - age < KMB_MAX_AGE) return
        try {
            val list = Feeds.parseKmbStops(http.get(Feeds.kmbStops()))
            if (list.size < 100) throw IllegalStateException("only ${list.size} stops")
            kmb = list
            _kmbError.value = null
            publish()
            withContext(Dispatchers.IO) { saveKmb(list) }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            // Stale stops still work for arrivals; only say something if there's nothing at all.
            if (kmb.isEmpty()) _kmbError.value = app.busarrivals.tr("Couldn't load KMB stops", "無法載入九巴巴士站")
        }
    }

    suspend fun buildCtbIndex(force: Boolean) = buildLock.withLock {
        val current = ctb
        if (!force && current != null && now() - current.builtAt < CTB_MAX_AGE) return@withLock
        _index.value = IndexState.Building(0, 0)
        try {
            val routes = Feeds.parseCtbRoutes(http.get(Feeds.ctbRoutes()))
            if (routes.isEmpty()) throw IllegalStateException("no routes")
            val gate = Semaphore(PARALLEL)
            val done = AtomicInteger()
            // Phase 1: which stops each route calls at, both ways.
            val calls = routes.flatMap { r -> listOf(r to false, r to true) }
            var total = calls.size
            _index.value = IndexState.Building(0, total)
            val routeStops: List<Pair<String, List<String>>> = coroutineScope {
                calls.map { (route, inbound) ->
                    async {
                        gate.withPermit {
                            val ids = retrying { Feeds.parseCtbRouteStops(http.get(Feeds.ctbRouteStops(route, inbound))) }.orEmpty()
                            _index.value = IndexState.Building(done.incrementAndGet(), total)
                            route to ids
                        }
                    }
                }.awaitAll()
            }
            val byStop = HashMap<String, MutableSet<String>>()
            routeStops.forEach { (route, ids) -> ids.forEach { byStop.getOrPut(it) { linkedSetOf() } += route } }
            if (byStop.isEmpty()) throw IllegalStateException("no stops")

            // Phase 2: where each stop is. Reuse what the last index knew; stops rarely move.
            val known = current?.stops?.associateBy { it.id }.orEmpty()
            val missing = byStop.keys.filter { it !in known }
            total = calls.size + missing.size
            val fetched: List<Stop> = coroutineScope {
                missing.map { id ->
                    async {
                        gate.withPermit {
                            val s = retrying { Feeds.parseCtbStop(http.get(Feeds.ctbStop(id))) }
                            _index.value = IndexState.Building(done.incrementAndGet(), total)
                            s
                        }
                    }
                }.awaitAll().filterNotNull()
            }
            val stops = (byStop.keys.mapNotNull { known[it] } + fetched).distinctBy { it.id }
            val index = CtbIndex(now(), stops, byStop.mapValues { (_, v) -> v.sortedWith { a, b -> Arrivals.compareRoutes(a, b) } })
            ctb = index
            publish()
            withContext(Dispatchers.IO) { writeAtomically(ctbFile, json.encodeToString(CtbIndex.serializer(), index)) }
            _index.value = IndexState.Ready
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            // An older index keeps working; say so only when there's none.
            _index.value = if (ctb != null) IndexState.Ready else IndexState.Failed(app.busarrivals.tr("Couldn't load Citybus stops", "無法載入城巴巴士站"))
        }
    }

    private suspend fun <T> retrying(block: suspend () -> T): T? {
        repeat(3) { attempt ->
            try {
                return block()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                kotlinx.coroutines.delay(400L * (attempt + 1))
            }
        }
        return null
    }

    private suspend fun saveKmb(list: List<Stop>) = kmbWriteLock.withLock {
        val at = now()
        writeAtomically(kmbFile, json.encodeToString(KmbCache.serializer(), KmbCache(at, list)))
        kmbSavedAt = at
        noteAge()
    }

    private fun writeAtomically(f: File, text: String) {
        f.parentFile?.mkdirs()
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
    }

    /** For tests and screenshots: a fixed set of stops, no network. */
    fun seed(stops: List<Stop>) {
        kmb = stops.filter { it.co == Company.KMB }
        val c = stops.filter { it.co == Company.CTB }
        ctb = CtbIndex(now(), c, emptyMap())
        publish()
    }

    companion object {
        const val KMB_MAX_AGE = 24L * 3600_000
        const val CTB_MAX_AGE = 7L * 24 * 3600_000
        const val PARALLEL = 8
    }
}
