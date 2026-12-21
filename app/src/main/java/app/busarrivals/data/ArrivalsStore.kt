package app.busarrivals.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant

@Serializable
private data class SavedPartner(val co: Company, val remark: Names, val dir: String, val local: Boolean)

@Serializable
private data class SavedRow(
    val co: Company, val route: String, val dir: String, val serviceType: Int, val dest: Names,
    val times: List<Long>, val remark: Names, val cos: List<Company>? = null, val partner: SavedPartner? = null,
)

@Serializable
private data class SavedArrivals(val at: Long, val rows: List<SavedRow>)

/**
 * The last times fetched for each stop, for when there's no connection: one small file per stop, so a refresh rewrites
 * only its own. Not backed up (see backup_rules.xml).
 */
class ArrivalsStore(private val dir: File, private val keep: Int = 200) {
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Mutex()

    private fun file(key: String) = File(dir, key.replace(Regex("[^A-Za-z0-9]"), "_") + ".json")

    private fun read(f: File) = runCatching { json.decodeFromString(SavedArrivals.serializer(), f.readText()) }.getOrNull()

    /** Saves [rows] as fetched at [at], unless something newer is there already. A full or broken disk is not an error. */
    suspend fun save(key: String, rows: List<RouteArrivals>, at: Instant) = withContext(Dispatchers.IO) {
        lock.withLock {
            runCatching {
                val f = file(key)
                if ((read(f)?.at ?: Long.MIN_VALUE) > at.toEpochMilli()) return@runCatching
                dir.mkdirs()
                val saved = SavedArrivals(at.toEpochMilli(), rows.map { r ->
                    SavedRow(r.co, r.route, r.dir, r.serviceType, r.dest, r.times.map { it.toEpochMilli() }, r.remark, r.cos,
                        r.partner?.let { SavedPartner(it.co, it.remark, it.dir, it.local) })
                })
                val tmp = File(dir, f.name + ".tmp")
                tmp.writeText(json.encodeToString(SavedArrivals.serializer(), saved))
                if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
                // Browsing many stops shouldn't fill the phone: only the most recent ones are kept.
                val all = dir.listFiles().orEmpty()
                if (all.size > keep) all.sortedBy { it.lastModified() }.filter { it != f }.take(all.size - keep).forEach { it.delete() }
            }
            Unit
        }
    }

    /** The times saved for [key] and when they were fetched, or null. */
    suspend fun load(key: String): Pair<List<RouteArrivals>, Instant>? = withContext(Dispatchers.IO) {
        read(file(key))?.let { s ->
            s.rows.map { r ->
                RouteArrivals(r.co, r.route, r.dir, r.serviceType, r.dest, r.times.map(Instant::ofEpochMilli), r.remark, r.cos,
                    r.partner?.let { JointInfo(it.co, it.remark, it.dir, it.local) })
            } to Instant.ofEpochMilli(s.at)
        }
    }
}
