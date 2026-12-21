package app.busarrivals.data

/**
 * KMB lists many stands more than once: same name, same spot (often the same coordinates), each id serving different
 * routes. Shown as is, the map and the nearest list repeat the stop and each copy shows only some of its buses.
 * Merging them gives one stop whose arrivals come from all its ids.
 *
 * Only stops with the same English *and* Chinese name within [WITHIN_M] are merged. Stops across the road share names
 * but are 15 to 30 m apart, so they stay separate (they serve the other direction).
 */
object StopMerge {
    const val WITHIN_M = 5.0

    /**
     * The lowest id in each group becomes the stop's id (stable from day to day, whatever order the feed lists them in);
     * the others go in [Stop.alt]. Output keeps the input order of each group's first member.
     */
    fun merge(stops: List<Stop>): List<Stop> {
        val position = HashMap<String, Int>(stops.size * 2).also { m -> stops.forEachIndexed { i, s -> m.putIfAbsent(s.key, i) } }
        val groups = stops.groupBy { Triple(it.co, it.name.en, it.name.tc) }
        val mergedByFirst = HashMap<String, Stop>()
        val absorbed = HashSet<String>()
        for (same in groups.values) {
            if (same.size == 1) continue
            val left = same.sortedBy { it.id }.toMutableList()
            while (left.isNotEmpty()) {
                val head = left.removeAt(0)
                val near = left.filter { Geo.metres(LatLon(head.lat, head.lon), it) <= WITHIN_M }
                if (near.isEmpty()) continue
                left.removeAll(near)
                val all = listOf(head) + near
                val merged = head.copy(alt = (head.alt + near.flatMap { it.ids }).distinct().filter { it != head.id })
                // Placed where the group's first member appears in the input.
                val first = all.minBy { position.getValue(it.key) }
                mergedByFirst[first.key] = merged
                absorbed += all.map { it.key }
            }
        }
        if (absorbed.isEmpty()) return stops
        return stops.mapNotNull { s -> mergedByFirst[s.key] ?: s.takeIf { it.key !in absorbed } }
    }

    /** "CO:id" for every id (main, alt and a shared stand's) -> the stop it belongs to. */
    fun index(stops: List<Stop>): Map<String, Stop> {
        val m = HashMap<String, Stop>(stops.size * 2)
        for (s in stops) for (k in s.keys) m.putIfAbsent(k, s)
        return m
    }

    /**
     * Favourites saved under an id that's now merged into another stop, re-saved under that stop's id. Returns null
     * when nothing needs changing. Duplicates (two ids of one stop both saved) collapse to one.
     */
    fun migrate(stops: List<FavStop>, routes: List<FavRoute>, find: (String) -> Stop?): Pair<List<FavStop>, List<FavRoute>>? {
        // Only within a company. A stop shown under the other company's stop (StandMerge) keeps its own key: the pairs
        // come from a table that can go away, and the favourite must still find its stop when it does.
        fun fix(f: FavStop): FavStop = find(f.key)?.takeIf { it.key != f.key && it.co == f.co }?.let { FavStop.of(it).copy(label = f.label) } ?: f
        // One of each, the first, with the first name anyone gave it.
        val newStops = stops.map(::fix).groupBy { it.key }.values.map { g -> g.first().copy(label = g.firstNotNullOfOrNull { it.label }) }
        val newRoutes = routes.map { r -> fix(r.stop).let { if (it === r.stop) r else r.copy(stop = it) } }
            .groupBy { it.key }.values.map { g -> g.first().copy(label = g.firstNotNullOfOrNull { it.label }) }
        return if (newStops == stops && newRoutes == routes) null else newStops to newRoutes
    }
}

/**
 * A KMB stop and a Citybus stop at the same stand (Aberdeen Street: KMB's pole and Citybus's are 9 m apart) shown as one
 * stop with both companies' buses. The pairs come with the joint-route table (tools/build_stops.py): the same name,
 * within 30 m, and buses at both heading the same way, so the stop across the road never pairs. The Citybus stop is
 * the one shown (its name has the road too); the KMB stop's ids go in [Stop.other]. Without the table nothing changes.
 */
object StandMerge {
    /** [stops] after [StopMerge.merge], with each pair in [stands] ([KMB id, Citybus id], closest first) made one. */
    fun merge(stops: List<Stop>, stands: List<List<String>>): List<Stop> {
        if (stands.isEmpty()) return stops
        val index = StopMerge.index(stops)
        val shown = HashMap<String, Stop>()
        val absorbed = HashSet<String>()
        for (p in stands) {
            if (p.size != 2) continue
            // Through the index: KMB lists some stands twice, and the pair may name the id StopMerge folded away.
            val k = index["KMB:${p[0]}"]?.takeIf { it.co == Company.KMB && it.other == null } ?: continue
            val c = index["CTB:${p[1]}"]?.takeIf { it.co == Company.CTB && it.other == null } ?: continue
            if (k.key in absorbed || c.key in shown) continue
            absorbed += k.key
            shown[c.key] = c.copy(other = Stand(Company.KMB, k.ids, k.name))
        }
        if (shown.isEmpty()) return stops
        return stops.mapNotNull { s -> shown[s.key] ?: s.takeIf { it.key !in absorbed } }
    }
}
