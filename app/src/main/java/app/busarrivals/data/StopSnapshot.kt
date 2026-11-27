package app.busarrivals.data

import kotlinx.serialization.Serializable
import java.util.zip.GZIPInputStream

/**
 * The whole stop list, prebuilt once a day by a GitHub Action (tools/build_stops.py) from the same government feeds and
 * served from R2. One ~320 KB download instead of the ~3,300 requests a phone would otherwise make for Citybus.
 */
@Serializable
data class StopSnapshot(
    val version: Int,
    val builtAt: Long,
    val kmb: List<Stop>,
    val ctb: CtbPart,
) {
    @Serializable
    data class CtbPart(val stops: List<Stop>, val routes: Map<String, List<String>>)

    companion object {
        const val URL = "https://hkbus.robcloud.org/stops-v1.json.gz"
        const val VERSION = 1

        /** Older than this and the daily job has stopped running: build on the phone instead. */
        const val MAX_AGE_MS = 3L * 24 * 3600_000

        /** Null for anything that isn't a plausible, current snapshot. */
        fun parse(gz: ByteArray, now: Long): StopSnapshot? = runCatching {
            val text = GZIPInputStream(gz.inputStream()).bufferedReader().use { it.readText() }
            json.decodeFromString(serializer(), text)
        }.getOrNull()?.takeIf {
            it.version == VERSION && now - it.builtAt in -3600_000L..MAX_AGE_MS && it.kmb.size >= 1000 && it.ctb.stops.size >= 500 &&
                it.kmb.all { s -> s.co == Company.KMB } && it.ctb.stops.all { s -> s.co == Company.CTB }
        }
    }
}
