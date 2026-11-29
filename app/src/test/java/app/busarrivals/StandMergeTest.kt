package app.busarrivals

import app.busarrivals.data.Arrivals
import app.busarrivals.data.Company
import app.busarrivals.data.EtaRepository
import app.busarrivals.data.FavRoute
import app.busarrivals.data.FavStop
import app.busarrivals.data.Feeds
import app.busarrivals.data.JointRepository
import app.busarrivals.data.JointTable
import app.busarrivals.data.Names
import app.busarrivals.data.Stand
import app.busarrivals.data.StandMerge
import app.busarrivals.data.Stop
import app.busarrivals.data.StopMerge
import app.busarrivals.data.StopRepository
import app.busarrivals.data.source.Net
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.time.Instant

/**
 * KMB's and Citybus's poles at the same stand shown as one stop. Pairs from the joint-route table the stop-list job
 * builds (the fixture is a real one): Aberdeen Street (KMB 2ECC1DBA0C28E93C, Citybus 001016, 9 m apart) and Lai Kok
 * Estate (KMB A8762A74241E8027 with Citybus 002595, 6 m; Citybus 001601 has the same name 28 m away across the road and
 * its buses go the other way, so it stays a stop of its own). The web app's tests use the same pairs.
 */
class StandMergeTest {
    @get:Rule val tmp = TemporaryFolder()

    private val builtAt = 1795934364252L
    private val now = Instant.parse("2026-11-29T06:20:00Z")
    private fun table() = requireNotNull(JointTable.parse(requireNotNull(javaClass.classLoader!!.getResourceAsStream("feeds/joint.json.gz")).readBytes(), builtAt))

    private val kmbAberdeen = Stop(Company.KMB, "2ECC1DBA0C28E93C", Names("Aberdeen Street", "鴨巴甸街"), 22.28297, 114.15161)
    private val ctbAberdeen = Stop(Company.CTB, "001016", Names("Aberdeen Street, Caine Road", "鴨巴甸街, 堅道"), 22.28304, 114.15168)
    private val kmbLaiKok = Stop(Company.KMB, "A8762A74241E8027", Names("Lai Kok Estate, Lai Tsui Court", "麗閣邨麗翠樓"), 22.33858, 114.15362)
    private val ctbLaiKok = Stop(Company.CTB, "002595", Names("Lai Kok Estate, Tonkin Street", "麗閣邨, 東京街"), 22.33855, 114.15357)
    private val ctbLaiKokAcross = Stop(Company.CTB, "001601", Names("Lai Kok Estate, Tonkin Street", "麗閣邨, 東京街"), 22.33870, 114.15340)
    private val stops = listOf(kmbAberdeen, ctbAberdeen, kmbLaiKok, ctbLaiKok, ctbLaiKokAcross)

    @Test fun showsEachPairAsTheCitybusStopWithBothCompanies() {
        val merged = StandMerge.merge(stops, table().stands)
        assertEquals(listOf("CTB:001016", "CTB:002595", "CTB:001601"), merged.map { it.key })
        val aberdeen = merged.first()
        assertEquals("Aberdeen Street, Caine Road", aberdeen.name.en)
        assertEquals(listOf(Company.CTB, Company.KMB), aberdeen.cos)
        assertEquals(listOf("2ECC1DBA0C28E93C"), aberdeen.idsFor(Company.KMB))
        assertEquals(listOf("001016"), aberdeen.idsFor(Company.CTB))
        // Across the road: same name, close by, but its buses go the other way.
        assertNull(merged.last().other)
    }

    @Test fun findsTheSharedStandByEitherCompanysId() {
        val index = StopMerge.index(StandMerge.merge(stops, table().stands))
        assertEquals("CTB:001016", index["KMB:2ECC1DBA0C28E93C"]?.key)
        assertEquals("CTB:001016", index["CTB:001016"]?.key)
        assertEquals("CTB:001601", index["CTB:001601"]?.key)
    }

    @Test fun pairsThroughStopsKmbListsTwice() {
        // KMB lists some poles twice; StopMerge makes them one stop, and the pair may name either id.
        val twin = kmbAberdeen.copy(id = "0000TWIN")
        val merged = StandMerge.merge(StopMerge.merge(listOf(twin, kmbAberdeen, ctbAberdeen)), listOf(listOf(kmbAberdeen.id, ctbAberdeen.id)))
        assertEquals(1, merged.size)
        assertEquals(setOf("0000TWIN", "2ECC1DBA0C28E93C"), merged.single().idsFor(Company.KMB).toSet())
    }

    @Test fun withoutTheTableNothingChanges() {
        assertSame(stops, StandMerge.merge(stops, emptyList()))
    }

    @Test fun keepsFavouritesUnderTheirOwnCompanysKey() {
        // A favourite saved at KMB's Aberdeen Street stays KMB's: if the table goes away it must still find its stop.
        val find = StopMerge.index(StandMerge.merge(stops, table().stands))::get
        assertNull(StopMerge.migrate(listOf(FavStop.of(kmbAberdeen)), listOf(FavRoute(Company.KMB, "13", "O", 1, Names("", ""), FavStop.of(kmbAberdeen))), find))
    }

    /**
     * Kwun Tong Station: Citybus 001510 shares a stand with KMB 36385EAEB9B9D091 (the KMB file here is another pole's
     * answer, standing in for it). Route 619 runs at both: its two rows must become one, not show every bus twice.
     */
    @Test fun aJointRouteAtASharedStandIsOneRow() = runBlocking {
        val stand = Stop(Company.CTB, "001510", Names("Kwun Tong Station", "觀塘站"), 22.3122, 114.2264, other = Stand(Company.KMB, listOf("36385EAEB9B9D091")))
        val etas = Feeds.parseKmbEta(Fixtures.read("kmb_eta_kwun_tong_stn.json")) + Feeds.parseCtbEta(Fixtures.read("ctb_eta_619_kwun_tong_stn_times.json"), "001510")
        val asked = mutableListOf<String>()
        val net = object : Net {
            override suspend fun get(url: String): String { asked += url; throw IOException(url) }
            override suspend fun bytes(url: String): ByteArray = requireNotNull(javaClass.classLoader!!.getResourceAsStream("feeds/joint.json.gz")).readBytes()
        }
        val repo = EtaRepository(net, StopRepository(tmp.newFolder(), net, CoroutineScope(Dispatchers.Default)), JointRepository(tmp.newFolder(), net, now = { builtAt + 60_000 }))
        val rows = repo.withPartners(stand, Arrivals.group(etas, now), now, etas)
        // Towards Central: Citybus calls it inbound, KMB outbound. (The fixture's one outbound Citybus bus is the other way.)
        val r619 = rows.filter { it.route == "619" && (it.co == Company.KMB || it.dir == "I") }
        assertEquals(1, r619.size)
        val row = r619.single()
        assertEquals(Company.CTB, row.co)
        // Citybus's own note isn't its "KMB Cycle" rows (those have no time).
        assertFalse("KMB Cycle" == row.remark.en)
        assertEquals(listOf(Company.CTB, Company.CTB, Company.KMB, Company.CTB, Company.KMB, Company.KMB), row.cos)
        // Nothing fetched for 619: both companies' buses were already here.
        assertTrue(asked.none { "619" in it || "36385" in it })
        // A KMB 619 favourite or alert made before the stops were shared still finds its bus.
        assertTrue(row.answersFor(Company.KMB, "619", "O", 1))
        assertTrue(row.answersFor(Company.CTB, "619", "I", 1))
        assertFalse(row.answersFor(Company.KMB, "619", "I", 1))
        // Other KMB routes here stay as they are.
        assertTrue(rows.any { it.co == Company.KMB && it.route != "619" })
    }

    @Test fun asksBothCompaniesAtASharedStand() = runBlocking {
        val asked = mutableListOf<String>()
        val net = object : Net {
            override suspend fun get(url: String): String { asked += url; return if ("etabus" in url) Fixtures.read("kmb_eta_kwun_tong_stn.json") else throw IOException(url) }
            override suspend fun bytes(url: String): ByteArray = throw IOException(url)
        }
        val repo = EtaRepository(net, StopRepository(tmp.newFolder(), net, CoroutineScope(Dispatchers.Default)))
        val stand = ctbAberdeen.copy(other = Stand(Company.KMB, listOf(kmbAberdeen.id)))
        val etas = repo.arrivals(stand)
        assertTrue(asked.any { kmbAberdeen.id in it })
        assertTrue(etas.isNotEmpty())
    }

    @Test fun aBusSavedAtASharedStandKeepsItsOwnCompanysStop() {
        val stand = StandMerge.merge(stops, table().stands).first()
        // KMB 13 at Aberdeen Street: saved (and alerted) under KMB's own stop, which finds its bus with or without the table.
        assertEquals("KMB:2ECC1DBA0C28E93C", stand.standOf(Company.KMB).key)
        assertEquals("Aberdeen Street", stand.standOf(Company.KMB).name.en)
        assertSame(stand, stand.standOf(Company.CTB))
    }

    @Test fun searchFindsASharedStandByEitherCompanysName() {
        val stand = StandMerge.merge(stops, table().stands)
        assertEquals("CTB:002595", app.busarrivals.ui.filterStops(stand, "Lai Tsui", null).single().key)
        assertEquals("CTB:002595", app.busarrivals.ui.filterStops(stand, "麗翠樓", Company.KMB).single().key)
    }

    @Test fun appliesTheStandsBeforeAskingForTimes() = runBlocking {
        // A cold start in the widget or an alert: the stop list is loaded but the table hasn't been applied yet.
        val net = object : Net {
            override suspend fun get(url: String): String = if ("etabus" in url) Fixtures.read("kmb_eta_kwun_tong_stn.json") else throw IOException(url)
            override suspend fun bytes(url: String): ByteArray = requireNotNull(javaClass.classLoader!!.getResourceAsStream("feeds/joint.json.gz")).readBytes()
        }
        val repo = StopRepository(tmp.newFolder(), net, CoroutineScope(Dispatchers.Default)).apply { seed(this@StandMergeTest.stops) }
        assertEquals("KMB:2ECC1DBA0C28E93C", repo.find("KMB:2ECC1DBA0C28E93C")?.key)
        EtaRepository(net, repo, JointRepository(tmp.newFolder(), net, now = { builtAt + 60_000 })).arrivals(kmbAberdeen)
        assertEquals("CTB:001016", repo.find("KMB:2ECC1DBA0C28E93C")?.key)
    }

    @Test fun aFoldedRowSeenFromTheOtherCompanyKeepsItsRouteAndNote() {
        val stand = Stop(Company.CTB, "001510", Names("Kwun Tong Station", "觀塘站"), 22.3122, 114.2264, other = Stand(Company.KMB, listOf("36385EAEB9B9D091")))
        val etas = Feeds.parseKmbEta(Fixtures.read("kmb_eta_kwun_tong_stn.json")) + Feeds.parseCtbEta(Fixtures.read("ctb_eta_619_kwun_tong_stn_times.json"), "001510")
        val folded = app.busarrivals.data.JointRoutes.merge(Arrivals.group(etas, now).first { it.co == Company.CTB && it.route == "619" && it.dir == "I" },
            app.busarrivals.data.Partner(Company.KMB, "O", ""), etas, now, local = true)
        val kmb = folded.seenAs(Company.KMB, "O", 1)
        assertEquals(listOf(Company.KMB, "O", 1), listOf(kmb.co, kmb.dir, kmb.serviceType))
        assertEquals(Company.CTB, kmb.partner?.co)
        assertEquals("I", kmb.partner?.dir)
        assertEquals(folded.times, kmb.times)
        assertEquals(folded.cos, kmb.cos)
        assertSame(folded, folded.seenAs(Company.CTB, "I", 1))
    }
}
