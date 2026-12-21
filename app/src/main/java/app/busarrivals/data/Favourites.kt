package app.busarrivals.data

/** Editing favourites: order and names. Pure, and the same rules as the web app's favourites.ts. */
object Favourites {
    const val MAX_LABEL = 40

    /** A name as saved: one line, trimmed, at most [MAX_LABEL] characters. Null when empty: back to the real name. */
    fun cleanLabel(s: String): String? {
        val t = s.replace(Regex("\\s+"), " ").trim()
        val end = if (t.codePointCount(0, t.length) > MAX_LABEL) t.offsetByCodePoints(0, MAX_LABEL) else t.length
        return t.substring(0, end).trim().ifEmpty { null }
    }

    /** Favourites shown as one row (a shared stand saved as KMB's stop and as Citybus's) move and are named together. */
    private fun groups(stops: List<FavStop>, shown: (FavStop) -> String) = stops.groupBy(shown).values.toList()

    /** The rows of the Favourites page: each group's first stop, with the group's name. */
    fun stopRows(stops: List<FavStop>, shown: (FavStop) -> String): List<FavStop> =
        groups(stops, shown).map { g -> g.first().copy(label = g.firstNotNullOfOrNull { it.label }) }

    /** Moves the row holding [key] by [by] places; unchanged at either end. */
    fun moveStop(stops: List<FavStop>, key: String, by: Int, shown: (FavStop) -> String): List<FavStop> {
        val g = groups(stops, shown).toMutableList()
        val i = g.indexOfFirst { row -> row.any { it.key == key } }
        if (i < 0 || i + by !in g.indices) return stops
        g.add(i + by, g.removeAt(i))
        return g.flatten()
    }

    fun labelStop(stops: List<FavStop>, key: String, label: String, shown: (FavStop) -> String): List<FavStop> {
        val row = groups(stops, shown).firstOrNull { g -> g.any { it.key == key } }.orEmpty().map { it.key }
        return stops.map { if (it.key in row) it.copy(label = cleanLabel(label)) else it }
    }

    fun labelRoute(routes: List<FavRoute>, key: String, label: String): List<FavRoute> =
        routes.map { if (it.key == key) it.copy(label = cleanLabel(label)) else it }

    /** Undoing a removal: [before] again, in its order and with its names, plus anything added since. */
    fun <T> restored(before: List<T>, now: List<T>, key: (T) -> String): List<T> {
        val had = before.map(key).toSet()
        return before + now.filter { key(it) !in had }
    }
}
