package app.busarrivals.data

import app.busarrivals.tr

/** Where a bus from here reaches the place asked for. */
data class DestHit(
    /** The first stop after this one whose name matches; null when only the destination's name matched. */
    val via: Stop?,
    /** How many stops on from here that is. */
    val stops: Int?,
)

/**
 * Matching stop names to what someone typed, shared by stop search and the stop page's "Going to" filter
 * (destination.ts in the web app). Case, spaces and punctuation are ignored; common short forms ("Rd", "Stn") are
 * spelled out.
 */
object Destination {
    /** Short forms people type, as whole words, for what the operators spell out. */
    private val ABBREVIATIONS = mapOf(
        "rd" to "road", "st" to "street", "stn" to "station", "ave" to "avenue", "hwy" to "highway",
        "est" to "estate", "ctr" to "centre", "sq" to "square", "bt" to "bus terminus",
    )

    fun squash(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    /** [query] ready to match, or "" if it's too short to mean anything: two characters, or one Chinese character. */
    fun searchKey(query: String): String {
        val q = squash(query.split(' ').joinToString(" ") { ABBREVIATIONS[it.lowercase()] ?: it })
        return if (q.isEmpty() || (q.length < 2 && q.all { it.code < 0x2E80 })) "" else q
    }

    /** A stop's names, and at a stand both companies share, the other company's name for it too. */
    fun namesOf(s: Stop): List<Names> = listOfNotNull(s.name, s.other?.name)

    /** 0 if a name starts with [q] (from searchKey), 1 if one contains it, -1 if none does. */
    fun nameRank(names: List<Names>, q: String): Int {
        val all = names.flatMap { listOf(squash(it.en), squash(it.tc)) }
        return when {
            all.any { it.startsWith(q) } -> 0
            all.any { it.contains(q) } -> 1
            else -> -1
        }
    }

    /**
     * Whether a bus leaving [here] goes to [q] (from searchKey): a stop after [here] on [line] has a matching name, or
     * its destination does. [line] is the route's stops as shown (RouteCatalog.stopsOf); null when they couldn't be
     * loaded, and then only the destination is checked. Stops before [here] don't count: the bus has been there.
     */
    fun hit(here: Stop, line: List<Stop>?, dest: Names, q: String): DestHit? {
        if (!line.isNullOrEmpty()) {
            // The first time the route reaches this stop: a circular route lists its first stop again at the end.
            val i = line.indexOfFirst { it.key == here.key }
            if (i >= 0) {
                for (j in i + 1 until line.size) {
                    val s = line[j]
                    if (s.key != here.key && nameRank(namesOf(s), q) >= 0) return DestHit(s, j - i)
                }
            }
        }
        return if (nameRank(listOf(dest), q) >= 0) DestHit(null, null) else null
    }

    /** The route a row at a stop runs, for loading its stops. */
    fun routeOf(r: RouteArrivals) = RouteInfo(r.co, r.route, r.dir, r.serviceType, Names("", ""), r.dest)

    /** "Reaches Central (Exchange Square) in 8 stops", for a bus the filter kept. */
    fun reachesLabel(hit: DestHit, lang: Lang): String? {
        val via = hit.via ?: return null
        val n = hit.stops ?: return null
        val name = via.name.main(lang)
        return tr("Reaches $name in $n stop${if (n == 1) "" else "s"}", "$n 個站後到達 $name")
    }
}
