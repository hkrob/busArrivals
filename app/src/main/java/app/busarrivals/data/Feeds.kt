package app.busarrivals.data

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import java.time.Instant
import java.time.OffsetDateTime

/**
 * Parsers for the Hong Kong government's bus ETA feeds (DATA.GOV.HK):
 * - KMB/LWB: https://data.etabus.gov.hk/v1/transport/kmb/
 * - Citybus: https://rt.data.gov.hk/v2/transport/citybus/
 * Pure functions, so they're tested against captured responses.
 */
object Feeds {
    const val KMB = "https://data.etabus.gov.hk/v1/transport/kmb"
    const val CTB = "https://rt.data.gov.hk/v2/transport/citybus"

    fun kmbStops() = "$KMB/stop"
    fun kmbStopEta(stopId: String) = "$KMB/stop-eta/$stopId"
    fun kmbRoutes() = "$KMB/route/"
    fun kmbRouteStops(route: String, inbound: Boolean, serviceType: Int) = "$KMB/route-stop/$route/${if (inbound) "inbound" else "outbound"}/$serviceType"
    fun kmbRouteEta(route: String, serviceType: Int) = "$KMB/route-eta/$route/$serviceType"
    fun ctbRoutes() = "$CTB/route/CTB"
    fun ctbRouteStops(route: String, inbound: Boolean) = "$CTB/route-stop/CTB/$route/${if (inbound) "inbound" else "outbound"}"
    fun ctbStop(stopId: String) = "$CTB/stop/$stopId"
    fun ctbEta(stopId: String, route: String) = "$CTB/eta/CTB/$stopId/$route"

    private fun JsonObject.str(k: String): String = (this[k] as? JsonPrimitive)?.contentOrNull.orEmpty()
    private fun JsonObject.int(k: String): Int? = (this[k] as? JsonPrimitive)?.let { it.intOrNull ?: it.contentOrNull?.toIntOrNull() }

    private fun data(body: String): JsonElement? = json.parseToJsonElement(body).jsonObject["data"]
    private fun dataArray(body: String): List<JsonObject> = (data(body) as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()

    private fun stopOf(co: Company, o: JsonObject): Stop? {
        val id = o.str("stop").ifBlank { return null }
        val lat = o.str("lat").toDoubleOrNull() ?: return null
        val lon = o.str("long").toDoubleOrNull() ?: return null
        // A few records come with 0,0 or similar placeholders; Hong Kong sits around 22.1-22.6 N, 113.8-114.5 E.
        if (lat !in 22.0..22.7 || lon !in 113.7..114.6) return null
        return Stop(co, id, Names(o.str("name_en").trim(), o.str("name_tc").trim()), lat, lon)
    }

    fun parseKmbStops(body: String): List<Stop> = dataArray(body).mapNotNull { stopOf(Company.KMB, it) }

    fun parseCtbStop(body: String): Stop? = (data(body) as? JsonObject)?.let { stopOf(Company.CTB, it) }

    fun parseCtbRoutes(body: String): List<String> = dataArray(body).map { it.str("route") }.filter { it.isNotBlank() }.distinct()

    /** Every KMB route, direction and service type. */
    fun parseKmbRoutes(body: String): List<RouteInfo> = dataArray(body).mapNotNull { o ->
        val route = o.str("route").ifBlank { return@mapNotNull null }
        RouteInfo(
            Company.KMB, route, o.str("bound").ifBlank { "O" }, o.int("service_type") ?: 1,
            Names(o.str("orig_en").trim(), o.str("orig_tc").trim()), Names(o.str("dest_en").trim(), o.str("dest_tc").trim()),
        )
    }

    /** Citybus lists each route once (outbound); the inbound direction runs the other way. Circular routes may have no inbound stops. */
    fun parseCtbRouteInfos(body: String): List<RouteInfo> = dataArray(body).flatMap { o ->
        val route = o.str("route").ifBlank { return@flatMap emptyList() }
        val orig = Names(o.str("orig_en").trim(), o.str("orig_tc").trim())
        val dest = Names(o.str("dest_en").trim(), o.str("dest_tc").trim())
        listOf(RouteInfo(Company.CTB, route, "O", 1, orig, dest), RouteInfo(Company.CTB, route, "I", 1, dest, orig))
    }.distinctBy { it.key }

    /** Stop ids along one direction of a Citybus route, in order. */
    fun parseCtbRouteStops(body: String): List<String> =
        dataArray(body).sortedBy { it.int("seq") ?: 0 }.map { it.str("stop") }.filter { it.isNotBlank() }

    private fun time(s: String): Instant? = if (s.isBlank()) null else runCatching { OffsetDateTime.parse(s).toInstant() }.getOrNull()

    private fun etaOf(co: Company, o: JsonObject) = Eta(
        co = co,
        route = o.str("route"),
        dir = o.str("dir"),
        // Citybus has no service types; everything is the normal service.
        serviceType = o.int("service_type") ?: 1,
        dest = Names(o.str("dest_en").trim(), o.str("dest_tc").trim()),
        eta = time(o.str("eta")),
        remark = Names(o.str("rmk_en").trim(), o.str("rmk_tc").trim()),
        seq = o.int("eta_seq") ?: 0,
        stopSeq = o.int("seq") ?: 0,
    )

    /** Stop ids along a KMB route variant, in order. Same shape as Citybus's route-stop. */
    fun parseKmbRouteStops(body: String): List<String> = parseCtbRouteStops(body)

    /** Every stop's upcoming times for a whole KMB route (both directions); [Eta.stopSeq] says which stop. */
    fun parseKmbRouteEta(body: String): List<Eta> = parseKmbEta(body)

    fun parseKmbEta(body: String): List<Eta> = dataArray(body).map { etaOf(Company.KMB, it) }.filter { it.route.isNotBlank() }

    /** Citybus answers for the route; keep only the rows for [stopId]. */
    fun parseCtbEta(body: String, stopId: String): List<Eta> =
        dataArray(body).filter { it.str("stop").let { s -> s.isBlank() || s == stopId } }.map { etaOf(Company.CTB, it) }.filter { it.route.isNotBlank() }
}
