package app.busarrivals

import app.busarrivals.data.ArrivalsStore
import app.busarrivals.data.Company
import app.busarrivals.data.JointInfo
import app.busarrivals.data.Names
import app.busarrivals.data.RouteArrivals
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Instant

class ArrivalsStoreTest {
    @get:Rule val tmp = TemporaryFolder()
    private val t = Instant.parse("2026-12-21T06:00:00Z")
    private fun row(route: String) = RouteArrivals(
        Company.KMB, route, "O", 1, Names("Central", "中環"), listOf(t.plusSeconds(60), t.plusSeconds(600)), Names("Scheduled Bus", "原定班次"),
        cos = listOf(Company.KMB, Company.CTB), partner = JointInfo(Company.CTB, Names("Theirs", ""), "I", local = true),
    )

    @Test fun timesComeBackAsTheyWereSaved() = runBlocking {
        val s = ArrivalsStore(tmp.root)
        assertNull(s.load("KMB:A"))
        s.save("KMB:A", listOf(row("619")), t)
        assertEquals(listOf(row("619")) to t, ArrivalsStore(tmp.root).load("KMB:A"))
        assertNull(s.load("CTB:A"))
    }

    @Test fun anOlderAnswerNeverReplacesANewerOne() = runBlocking {
        val s = ArrivalsStore(tmp.root)
        s.save("KMB:A", listOf(row("2")), t)
        s.save("KMB:A", listOf(row("1")), t.minusSeconds(30))
        assertEquals("2", s.load("KMB:A")!!.first.single().route)
    }

    @Test fun aDamagedFileIsNoSavedTimesAndIsReplaced() = runBlocking {
        val s = ArrivalsStore(tmp.root)
        s.save("KMB:A", listOf(row("1")), t)
        tmp.root.listFiles()!!.single().writeText("{\"at\":1,\"ro")
        assertNull(s.load("KMB:A"))
        s.save("KMB:A", listOf(row("1")), t)
        assertNotNull(s.load("KMB:A"))
    }

    @Test fun onlyTheMostRecentStopsAreKept() = runBlocking {
        val s = ArrivalsStore(tmp.root, keep = 2)
        for ((i, k) in listOf("KMB:A", "KMB:B", "KMB:C").withIndex()) {
            s.save(k, listOf(row("1")), t)
            File(tmp.root, k.replace(':', '_') + ".json").setLastModified(1_000_000L + i * 10_000)
        }
        s.save("KMB:D", listOf(row("1")), t)
        assertEquals(listOf(false, false, true, true), listOf("A", "B", "C", "D").map { s.load("KMB:$it") != null })
    }
}
