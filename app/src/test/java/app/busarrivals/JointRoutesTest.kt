package app.busarrivals

import app.busarrivals.alert.AlertLogic
import app.busarrivals.alert.AlertLogic.Step
import app.busarrivals.data.Arrivals
import app.busarrivals.data.Company
import app.busarrivals.data.EtaRepository
import app.busarrivals.data.Feeds
import app.busarrivals.data.JointRepository
import app.busarrivals.data.JointRoutes
import app.busarrivals.data.JointTable
import app.busarrivals.data.Names
import app.busarrivals.data.Partner
import app.busarrivals.data.RouteArrivals
import app.busarrivals.data.Stop
import app.busarrivals.data.StopRepository
import app.busarrivals.data.source.Net
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.time.Instant

/**
 * The joint-route table as tools/build_stops.py builds it, and both companies at Kwun Tong Station on 619 towards
 * Central. KMB's stop 114381B039350CBB pairs with Citybus's 001510 (inbound: the companies number 619's directions the
 * opposite way). The "_times" Citybus file is the real response edited to look as it does when Citybus has buses: its
 * "KMB Cycle" row with no time, then timed rows with no note (as seen live on 116), and one outbound row added, as a
 * terminus would answer. The same files are in the web app's tests.
 */
class JointRoutesTest {
    @get:Rule val tmp = TemporaryFolder()

    private val kmbKt = "114381B039350CBB"
    private val ctbKt = "001510"
    private val builtAt = 1795934364252L
    private val now = Instant.parse("2026-11-29T06:20:00Z") // 14:20 in Hong Kong
    private val kmbStop = Stop(Company.KMB, kmbKt, Names("KWUN TONG STATION", "觀塘站"), 22.3122, 114.2264)
    private val partner = Partner(Company.CTB, "I", ctbKt)

    private fun fixtureBytes(name: String) = requireNotNull(javaClass.classLoader!!.getResourceAsStream("feeds/$name")).readBytes()
    private fun table() = requireNotNull(JointTable.parse(fixtureBytes("joint.json.gz"), builtAt))
    private fun kmbRows(at: Instant = now) = Arrivals.group(Feeds.parseKmbEta(Fixtures.read("kmb_eta_kwun_tong_stn.json")), at)
    private fun row619(rows: List<RouteArrivals>) = rows.first { it.route == "619" && it.dir == "O" }
    private fun ctb(name: String) = Feeds.parseCtbEta(Fixtures.read(name), ctbKt)

    @Test fun parsesACurrentTableAndRefusesOldFutureOrBrokenOnes() {
        assertNotNull(JointTable.parse(fixtureBytes("joint.json.gz"), builtAt + 3600_000))
        assertNull(JointTable.parse(fixtureBytes("joint.json.gz"), builtAt + JointTable.MAX_AGE_MS + 1))
        assertNull(JointTable.parse(fixtureBytes("joint.json.gz"), builtAt - 2 * 3600_000))
        assertNull(JointTable.parse("not gzip".toByteArray(), builtAt))
    }

    @Test fun pairs619AcrossTheFlippedDirectionsAndLeavesClashingNumbersAlone() {
        val t = table()
        assertEquals(partner, JointRoutes.partnerOf(t, Company.KMB, "619", "O", listOf(kmbKt)))
        assertEquals("O", JointRoutes.partnerOf(t, Company.CTB, "619", "I", listOf(ctbKt))?.dir)
        // KMB's 1 and Citybus's 1 are different routes; 110 is circular for KMB but two directions for Citybus.
        assertNull(t.routes["1"])
        assertEquals(setOf("O"), t.routes["110"]!!["KMB"]!!.keys)
        assertEquals(setOf("O", "I"), t.routes["110"]!!["KMB"]!!["O"]!!.values.map { it[0] }.toSet())
    }

    @Test fun findsThePartnerUnderAnyOfAMergedStopsIds() {
        val t = table()
        assertEquals(ctbKt, JointRoutes.partnerOf(t, Company.KMB, "619", "O", listOf("NOT-AN-ID", kmbKt))?.id)
        assertNull(JointRoutes.partnerOf(t, Company.KMB, "619", "O", listOf("NOT-AN-ID")))
        assertNull(JointRoutes.partnerOf(t, Company.KMB, "271", "O", listOf(kmbKt)))
    }

    @Test fun mergesIntoOneListWithEachTimesCompany() {
        val merged = JointRoutes.merge(row619(kmbRows()), partner, ctb("ctb_eta_619_kwun_tong_stn_times.json"), now)
        assertEquals(
            listOf("06:23:00Z", "06:31:00Z", "06:50:25Z", "06:58:00Z", "07:06:17Z", "07:22:17Z").map { Instant.parse("2026-11-29T$it") },
            merged.times,
        )
        // The outbound Citybus row (14:25) is the other direction and is left out.
        assertEquals(listOf(Company.CTB, Company.CTB, Company.KMB, Company.CTB, Company.KMB, Company.KMB), merged.cos)
        // Still KMB's row: favourites, the bus page and alerts find it by company, route, direction and service type.
        assertEquals(listOf(Company.KMB, "619", "O", 1), listOf(merged.co, merged.route, merged.dir, merged.serviceType))
        assertEquals(Company.CTB, merged.partner?.co)
        // Citybus's "KMB Cycle" rows have no time: that note isn't about a Citybus bus.
        assertNotEquals("KMB Cycle", merged.partner?.remark?.en)
        assertEquals(Company.CTB, merged.coAt(0))
    }

    @Test fun leavesTheRowAsItWasWhenThePartnerHasNoTimes() {
        val r = row619(kmbRows())
        // Citybus lists KMB's departures as "KMB Cycle" with no time: nothing to add.
        assertSame(r, JointRoutes.merge(r, partner, ctb("ctb_eta_619_kwun_tong_stn.json"), now))
    }

    @Test fun doesNotAddThePartnerTwice() {
        val etas = ctb("ctb_eta_619_kwun_tong_stn_times.json")
        val once = JointRoutes.merge(row619(kmbRows()), partner, etas, now)
        assertEquals(once.times, JointRoutes.merge(once, partner, etas, now).times)
    }

    @Test fun dropsBusesThatHaveGone() {
        val later = Instant.parse("2026-11-29T06:40:00Z")
        val merged = JointRoutes.merge(row619(kmbRows(later)), partner, ctb("ctb_eta_619_kwun_tong_stn_times.json"), later)
        assertEquals(listOf(Company.KMB, Company.CTB, Company.KMB, Company.KMB), merged.cos)
    }

    @Test fun mergesIntoTheMainServiceOnly() {
        val a = RouteArrivals(Company.KMB, "619", "O", 1, Names("", ""), emptyList(), Names("", ""))
        assertEquals(setOf(1), JointRoutes.mainRows(listOf(a.copy(serviceType = 2), a)))
    }

    private fun repos(net: Net, withTable: Boolean = true): EtaRepository {
        val stops = StopRepository(tmp.newFolder(), net, CoroutineScope(Dispatchers.Default))
        val joint = JointRepository(tmp.newFolder(), net, now = { builtAt + 60_000 })
        return EtaRepository(net, stops, if (withTable) joint else null)
    }

    @Test fun addsCitybusTo619AtAKmbStopAndLeavesOtherRoutesAlone() = runBlocking {
        val asked = mutableListOf<String>()
        val ctbUrl = Feeds.ctbEta(ctbKt, "619")
        val net = object : Net {
            override suspend fun get(url: String): String { asked += url; if (url == ctbUrl) return Fixtures.read("ctb_eta_619_kwun_tong_stn_times.json"); throw IOException(url) }
            override suspend fun bytes(url: String): ByteArray = if (url == JointTable.URL) fixtureBytes("joint.json.gz") else throw IOException(url)
        }
        val rows = kmbRows()
        val out = repos(net).withPartners(kmbStop, rows, now)
        assertTrue(ctbUrl in asked)
        assertEquals(6, row619(out).cos?.size)
        out.filter { it.route != "619" }.forEach { assertTrue(it in rows) }
    }

    @Test fun keepsTheRowsWhenThePartnerFailsOrThereIsNoTable() = runBlocking {
        val offline = object : Net {
            override suspend fun get(url: String): String = throw IOException("offline")
            override suspend fun bytes(url: String): ByteArray = if (url == JointTable.URL) fixtureBytes("joint.json.gz") else throw IOException(url)
        }
        val rows = kmbRows()
        assertEquals(rows, repos(offline).withPartners(kmbStop, rows, now))
        val noTable = Net { throw IOException("offline") }
        assertSame(rows, repos(noTable).withPartners(kmbStop, rows, now))
        assertSame(rows, repos(noTable, withTable = false).withPartners(kmbStop, rows, now))
    }

    @Test fun downloadsOnceKeepsTheCopyAndWaitsAfterAFailure() = runBlocking {
        var calls = 0
        var fail = false
        var clock = builtAt + 60_000
        val net = object : Net {
            override suspend fun get(url: String): String = throw IOException(url)
            override suspend fun bytes(url: String): ByteArray { calls++; if (fail) throw IOException("offline"); return fixtureBytes("joint.json.gz") }
        }
        val dir = tmp.newFolder()
        val repo = JointRepository(dir, net, now = { clock })
        assertNotNull(repo.table())
        assertNotNull(repo.table())
        assertEquals(1, calls)
        // A new start uses the saved copy without downloading.
        assertNotNull(JointRepository(dir, net, now = { clock }).table())
        assertEquals(1, calls)
        // Nothing saved and offline: null, and no retry for a while.
        fail = true
        val fresh = JointRepository(tmp.newFolder(), net, now = { clock })
        assertNull(fresh.table())
        assertNull(fresh.table())
        assertEquals(2, calls)
        clock += JointRepository.RETRY_MS
        assertNull(fresh.table())
        assertEquals(3, calls)
    }

    @Test fun callersAtTheSameTimeShareOneFailedDownload() = runBlocking {
        var calls = 0
        val net = object : Net {
            override suspend fun get(url: String): String = throw IOException(url)
            override suspend fun bytes(url: String): ByteArray { calls++; kotlinx.coroutines.delay(50); throw IOException("offline") }
        }
        val repo = JointRepository(tmp.newFolder(), net, now = { builtAt + 60_000 })
        // Favourites load each stop at once: five stops, one download.
        val got = kotlinx.coroutines.coroutineScope { (1..5).map { async { repo.table() } }.map { it.await() } }
        assertTrue(got.all { it == null })
        assertEquals(1, calls)
    }

    @Test fun anAlertFollowsABusOfEitherCompanyAndToleratesOneMissedPoll() {
        // The bus page's times on a joint route are both companies'; an alert set on the 14:31 Citybus follows it.
        val merged = JointRoutes.merge(row619(kmbRows()), partner, ctb("ctb_eta_619_kwun_tong_stn_times.json"), now)
        val target = AlertLogic.pickTarget(merged.times, now, 5)!!
        assertEquals(Company.CTB, merged.coAt(merged.times.indexOf(target)))
        assertEquals(Step.Wait(target), AlertLogic.step(target, merged.times, now, 5))
        // A poll where Citybus didn't answer has only KMB's times: the Citybus bus is missing for that one poll.
        assertEquals(Step.Lost, AlertLogic.step(target, row619(kmbRows()).times, now, 5))
        assertEquals(2, AlertLogic.LOST_POLLS)
    }
}
