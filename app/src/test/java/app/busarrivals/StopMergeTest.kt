package app.busarrivals

import app.busarrivals.data.Company
import app.busarrivals.data.EtaRepository
import app.busarrivals.data.FavRoute
import app.busarrivals.data.FavStop
import app.busarrivals.data.Feeds
import app.busarrivals.data.Names
import app.busarrivals.data.RouteTrack
import app.busarrivals.data.Stop
import app.busarrivals.data.StopMerge
import app.busarrivals.data.StopRepository
import app.busarrivals.data.source.Net
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.time.Instant

class StopMergeTest {
    @get:Rule val tmp = TemporaryFolder()

    private val peking = Names("PEKING ROAD, CANTON ROAD", "廣東道,北京道")
    private fun kmb(id: String, lat: Double, lon: Double = 114.169362, name: Names = peking) = Stop(Company.KMB, id, name, lat, lon)
    // 0.00001 deg latitude is about 1.1 m.
    private val list = listOf(
        kmb("F57E", 22.295621),
        kmb("ZZZ1", 22.300000, name = Names("STAR FERRY", "尖沙咀碼頭")),
        kmb("8CDF", 22.295621),            // same spot as F57E
        kmb("9AAA", 22.295650),            // 3 m away: another pole at the same stand
        kmb("7OPP", 22.295850),            // 25 m: across the road, stays separate
        kmb("6TC", 22.295621, name = Names(peking.en, "北京道")), // different Chinese name: separate
    )

    @Test fun sameNamesWithinFiveMetresBecomeOneStopUnderTheLowestId() {
        val m = StopMerge.merge(list)
        assertEquals(listOf("8CDF", "ZZZ1", "7OPP", "6TC"), m.map { it.id })
        assertEquals(listOf("8CDF", "9AAA", "F57E"), m[0].ids)
        // Where the group's first member was: F57E came first in the feed.
        assertEquals(peking, m[0].name)
    }

    @Test fun everyIdFindsTheMergedStop() {
        val m = StopMerge.merge(list)
        val idx = StopMerge.index(m)
        assertSame(m[0], idx["KMB:F57E"])
        assertSame(m[0], idx["KMB:9AAA"])
        assertSame(m[0], idx["KMB:8CDF"])
        assertEquals("7OPP", idx["KMB:7OPP"]!!.id)
    }

    @Test fun favouritesSavedUnderAMergedIdMoveToTheMergedStop() {
        val idx = StopMerge.index(StopMerge.merge(list))
        val a = FavStop.of(kmb("F57E", 22.295621))
        val b = FavStop.of(kmb("9AAA", 22.295650))
        val other = FavStop.of(kmb("7OPP", 22.295850))
        val route = FavRoute(Company.KMB, "1", "O", 1, Names("X", "X"), a)
        val (stops, routes) = StopMerge.migrate(listOf(a, b, other), listOf(route), idx::get)!!
        // Both ids of one stop were saved: one favourite remains, under the merged id.
        assertEquals(listOf("KMB:8CDF", "KMB:7OPP"), stops.map { it.key })
        assertEquals("KMB:1:O:1@KMB:8CDF", routes.single().key)
        // Nothing to do the second time.
        assertNull(StopMerge.migrate(stops, routes, idx::get))
    }

    @Test fun yourStopOnARouteMatchesAnyOfItsIds() {
        val now = Instant.parse("2026-11-27T08:00:00Z")
        val line = RouteTrack.build(listOf("A", "9AAA", "C"), { Names(it, it) }, emptyMap(), setOf("8CDF", "9AAA", "F57E"), now)
        assertEquals(1, line.mine)
    }

    @Test fun aMergedStopsArrivalsComeFromAllItsIdsEvenIfOneFails() = runBlocking {
        fun eta(route: String) = """{"data":[{"co":"KMB","route":"$route","dir":"O","service_type":1,"eta":"2026-11-27T15:00:00+08:00","eta_seq":1,"dest_en":"X"}]}"""
        val pages = mapOf(
            Feeds.kmbStopEta("8CDF") to eta("1"),
            Feeds.kmbStopEta("F57E") to eta("2"),
            // 9AAA is down.
        )
        val net = Net { url -> pages[url] ?: throw IOException("404") }
        val repo = StopRepository(tmp.root, net, CoroutineScope(Dispatchers.Default))
        val merged = StopMerge.merge(list)[0]
        // A favourite saved before the merge only knows one id; the repository fills in the rest once it has the list.
        val etas = EtaRepository(net, repo).arrivals(merged)
        assertEquals(setOf("1", "2"), etas.map { it.route }.toSet())
    }
}
