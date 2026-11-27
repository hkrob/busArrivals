package app.busarrivals

import app.busarrivals.data.Company
import app.busarrivals.data.EtaRepository
import app.busarrivals.data.Feeds
import app.busarrivals.data.IndexState
import app.busarrivals.data.StopRepository
import app.busarrivals.data.source.Net
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.util.Collections

class StopRepositoryTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun stopJson(id: String, lat: Double) =
        """{"data":{"stop":"$id","name_en":"Stop $id","name_tc":"站$id","lat":"$lat","long":"114.17"}}"""

    /** A tiny Citybus: route 1 calls at A, B; route 2 calls at B, C (outbound only). */
    private class FakeNet(val pages: Map<String, String>) : Net {
        val calls: MutableList<String> = Collections.synchronizedList(mutableListOf())
        override suspend fun get(url: String): String {
            calls += url
            return pages[url] ?: throw IOException("404 $url")
        }
    }

    private fun citybus() = mapOf(
        Feeds.ctbRoutes() to """{"data":[{"route":"1"},{"route":"2"}]}""",
        Feeds.ctbRouteStops("1", false) to """{"data":[{"seq":2,"stop":"B"},{"seq":1,"stop":"A"}]}""",
        Feeds.ctbRouteStops("1", true) to """{"data":[]}""",
        Feeds.ctbRouteStops("2", false) to """{"data":[{"seq":1,"stop":"B"},{"seq":2,"stop":"C"}]}""",
        Feeds.ctbRouteStops("2", true) to """{"data":[]}""",
        Feeds.ctbStop("A") to stopJson("A", 22.30),
        Feeds.ctbStop("B") to stopJson("B", 22.31),
        Feeds.ctbStop("C") to stopJson("C", 22.32),
        Feeds.ctbEta("B", "1") to """{"data":[{"route":"1","dir":"O","stop":"B","eta":"2026-11-27T15:00:00+08:00","eta_seq":1,"dest_en":"X"}]}""",
        Feeds.ctbEta("B", "2") to """{"data":[{"route":"2","dir":"O","stop":"B","eta":"2026-11-27T15:05:00+08:00","eta_seq":1,"dest_en":"Y"}]}""",
    )

    @Test fun buildsTheCitybusIndexAndAsksPerRouteForEtas() = runBlocking {
        val net = FakeNet(citybus())
        val repo = StopRepository(tmp.root, net, CoroutineScope(Dispatchers.Default))
        repo.buildCtbIndex(force = true)
        assertEquals(IndexState.Ready, repo.indexState.value)
        assertEquals(listOf("A", "B", "C"), repo.stops.value.filter { it.co == Company.CTB }.map { it.id }.sorted())
        assertEquals(listOf("1", "2"), repo.ctbRoutesAt("B"))
        assertEquals(listOf("2"), repo.ctbRoutesAt("C"))

        val etas = EtaRepository(net, repo).arrivals(repo.stops.value.first { it.id == "B" })
        assertEquals(setOf("1", "2"), etas.map { it.route }.toSet())
    }

    @Test fun theIndexIsCachedAndNotRebuiltWhileFresh() = runBlocking {
        val net = FakeNet(citybus())
        StopRepository(tmp.root, net, CoroutineScope(Dispatchers.Default)).buildCtbIndex(force = true)
        val first = net.calls.size

        // A new process: loads from disk, and doesn't go to the network for Citybus again.
        val again = StopRepository(tmp.root, net, CoroutineScope(Dispatchers.Default))
        again.start()
        val deadline = System.currentTimeMillis() + 5000
        while (again.stops.value.none { it.co == Company.CTB } && System.currentTimeMillis() < deadline) Thread.sleep(20)
        again.buildCtbIndex(force = false)
        assertEquals(3, again.stops.value.count { it.co == Company.CTB })
        assertTrue(net.calls.drop(first).none { it.startsWith(Feeds.CTB) })
    }

    @Test fun offlineWithNoIndexSaysSo() = runBlocking {
        val repo = StopRepository(tmp.root, FakeNet(emptyMap()), CoroutineScope(Dispatchers.Default))
        repo.buildCtbIndex(force = true)
        assertTrue(repo.indexState.value is IndexState.Failed)
    }
}
