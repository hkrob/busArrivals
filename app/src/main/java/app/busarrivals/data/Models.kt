package app.busarrivals.data

import app.busarrivals.tr
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant

internal val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

enum class ThemeMode(private val en: String, private val zh: String) {
    System("Auto", "自動"), Light("Light", "淺色"), Dark("Dark", "深色"), Amoled("AMOLED", "純黑");
    val label get() = tr(en, zh)
}

/** How stop names and destinations are shown. [Both] puts the Chinese under the English. */
enum class Lang(val label: String) { En("English"), Tc("繁體中文"), Both("Both 兩者") }

/** The operators whose ETA feeds the app reads. KMB's feed also carries Long Win (LWB) routes. */
enum class Company(val label: String, val short: String) {
    KMB("KMB / LWB", "KMB"),
    CTB("Citybus", "CTB"),
    ;
    /** The operator's name in the app's language. */
    val name2 get() = when (this) { KMB -> tr("KMB / LWB", "九巴／龍運"); CTB -> tr("Citybus", "城巴") }
}

/** Text the government feeds give in both languages. The English as given is [raw]; [en] is it in mixed case (see [NameCase]). */
@Serializable
data class Names(@kotlinx.serialization.SerialName("en") val raw: String, val tc: String) {
    /** Tidied here, not where a feed is read, so saved favourites and cached stops from older versions read the same way. */
    @kotlinx.serialization.Transient val en: String = NameCase.tidy(raw)

    /** The text on one line: with [Lang.Both], English then Chinese. */
    fun of(lang: Lang) = when (lang) {
        Lang.Tc -> tc.ifBlank { en }
        Lang.En -> en.ifBlank { tc }
        Lang.Both -> extra(lang)?.let { "${en.ifBlank { tc }} $it" } ?: en.ifBlank { tc }
    }
    /** The main line where there is room for two: English with [Lang.Both]. */
    fun main(lang: Lang) = if (lang == Lang.Both) en.ifBlank { tc } else of(lang)
    /** The second line with [Lang.Both]: the Chinese, when there is one and it differs. */
    fun extra(lang: Lang) = tc.takeIf { lang == Lang.Both && en.isNotBlank() && it.isNotBlank() && it != en }
}

@Serializable
data class Stop(
    val co: Company,
    val id: String,
    val name: Names,
    val lat: Double,
    val lon: Double,
    /** Other ids for the same spot: the operator lists some stands more than once (see [StopMerge]). */
    val alt: List<String> = emptyList(),
) {
    /** Unique across operators: KMB and Citybus number their stops independently. */
    val key get() = "${co.name}:$id"
    /** Every id this stop answers to; arrivals are fetched for all of them. */
    val ids get() = listOf(id) + alt
}

/**
 * One expected departure from the stop. [eta] is null when the operator has no time to give, for instance after the last
 * bus; [remark] then says why.
 */
data class Eta(
    val co: Company,
    val route: String,
    /** "O" outbound, "I" inbound, as both feeds spell it. */
    val dir: String,
    val serviceType: Int,
    val dest: Names,
    val eta: Instant?,
    val remark: Names,
    val seq: Int,
    /** The stop's position along the route (1 = first stop). Only the route-wide feeds give it. */
    val stopSeq: Int = 0,
)

/** A route at a stop, with its upcoming times. What the Stop tab shows as a row. */
data class RouteArrivals(
    val co: Company,
    val route: String,
    val dir: String,
    val serviceType: Int,
    val dest: Names,
    /** Upcoming times, soonest first. Empty when the operator only had a remark. */
    val times: List<Instant>,
    val remark: Names,
    /** On a route both companies run (see JointRoutes): which company each of [times] is. Null on other routes. */
    val cos: List<Company>? = null,
    /** On a route both companies run: the other company, with its note. */
    val partner: JointInfo? = null,
) {
    val next: Instant? get() = times.firstOrNull()

    /** Which company runs the bus at [i] in [times]. */
    fun coAt(i: Int): Company = cos?.getOrNull(i) ?: co
    fun favKey(stopKey: String) = FavRoute.key(co, route, dir, serviceType, stopKey)
}

@Serializable
data class FavStop(val co: Company, val id: String, val name: Names, val lat: Double, val lon: Double) {
    val key get() = "${co.name}:$id"
    fun toStop() = Stop(co, id, name, lat, lon)

    companion object {
        fun of(s: Stop) = FavStop(s.co, s.id, s.name, s.lat, s.lon)
    }
}

/** A favourite bus: one route, in one direction, at one stop. */
@Serializable
data class FavRoute(
    val co: Company,
    val route: String,
    val dir: String,
    val serviceType: Int,
    val dest: Names,
    val stop: FavStop,
) {
    val key get() = key(co, route, dir, serviceType, stop.key)

    companion object {
        fun key(co: Company, route: String, dir: String, serviceType: Int, stopKey: String) = "${co.name}:$route:$dir:$serviceType@$stopKey"
    }
}

/** One direction of a route (and, for KMB, one service type), as the Routes tab lists it. */
@kotlinx.serialization.Serializable
data class RouteInfo(
    val co: Company,
    val route: String,
    /** "O" outbound, "I" inbound. */
    val dir: String,
    val serviceType: Int,
    val orig: Names,
    val dest: Names,
) {
    val key get() = "${co.name}:$route:$dir:$serviceType"
    /** KMB's service type 1 is the normal service; others are special departures or variants. */
    val special get() = serviceType != 1
}
