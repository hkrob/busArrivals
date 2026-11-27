package app.busarrivals

import app.busarrivals.data.Company
import app.busarrivals.data.Feeds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.OffsetDateTime

class FeedsTest {
    @Test fun kmbStopsParseAndDropPlaceholderCoordinates() {
        val stops = Feeds.parseKmbStops(Fixtures.read("kmb_stop.json"))
        assertEquals(3, stops.size)
        val s = stops.first()
        assertEquals(Company.KMB, s.co)
        assertEquals("18492910339410B1", s.id)
        assertEquals("CHUK YUEN ESTATE BUS TERMINUS", s.name.en)
        assertEquals("竹園邨總站", s.name.tc)
        assertEquals(22.345415, s.lat, 1e-9)
        assertEquals(114.192640, s.lon, 1e-9)
        assertTrue(stops.none { it.id == "BAD0" })
    }

    @Test fun kmbEtaKeepsRouteDirectionServiceTypeAndTime() {
        val etas = Feeds.parseKmbEta(Fixtures.read("kmb_eta.json"))
        assertEquals(6, etas.size)
        val first = etas.first()
        assertEquals("1", first.route)
        assertEquals("O", first.dir)
        assertEquals(1, first.serviceType)
        assertEquals("STAR FERRY", first.dest.en)
        assertEquals("尖沙咀碼頭", first.dest.tc)
        assertEquals("Scheduled Bus", first.remark.en)
        assertEquals(OffsetDateTime.parse("2026-11-27T14:49:00+08:00").toInstant(), first.eta)
        assertEquals(setOf("O", "I"), etas.map { it.dir }.toSet())
    }

    @Test fun kmbEtaWithoutATimeKeepsTheRemark() {
        val body = """{"data":[{"co":"KMB","route":"N39","dir":"O","service_type":1,"seq":3,"dest_en":"X","dest_tc":"X","eta_seq":1,"eta":null,"rmk_en":"Final bus has departed from this stop","rmk_tc":"最後班次已過本站"}]}"""
        val e = Feeds.parseKmbEta(body).single()
        assertNull(e.eta)
        assertEquals("Final bus has departed from this stop", e.remark.en)
    }

    @Test fun citybusRoutesRouteStopsStopAndEta() {
        assertEquals(listOf("1", "10", "101", "101R"), Feeds.parseCtbRoutes(Fixtures.read("ctb_routes.json")))
        val ids = Feeds.parseCtbRouteStops(Fixtures.read("ctb_rs.json"))
        assertEquals(20, ids.size)
        assertEquals("001027", ids.first())
        val stop = Feeds.parseCtbStop(Fixtures.read("ctb_stop.json"))
        assertNotNull(stop)
        stop!!
        assertEquals(Company.CTB, stop.co)
        assertEquals("002403", stop.id)
        assertEquals("Happy Valley (Upper)", stop.name.en)
        val etas = Feeds.parseCtbEta(Fixtures.read("ctb_eta.json"), "002403")
        assertEquals(6, etas.size)
        assertTrue(etas.all { it.co == Company.CTB && it.serviceType == 1 })
        // Rows for another stop are dropped.
        assertEquals(0, Feeds.parseCtbEta(Fixtures.read("ctb_eta.json"), "999999").size)
    }

    @Test fun emptyOrMissingDataIsEmptyNotACrash() {
        assertEquals(0, Feeds.parseKmbEta("""{"data":[]}""").size)
        assertEquals(0, Feeds.parseKmbStops("""{"type":"StopList"}""").size)
        assertNull(Feeds.parseCtbStop("""{"data":{}}"""))
    }
}

class SnapshotFormatTest {
    /** A trimmed copy of a real tools/build_stops.py output: the script and the app agree on the format. */
    @org.junit.Test fun theBuildScriptsOutputParses() {
        val bytes = requireNotNull(javaClass.classLoader!!.getResourceAsStream("feeds/snapshot_trimmed.json.gz")).readBytes()
        val built = Regex("\"builtAt\":(\\d+)").find(String(java.util.zip.GZIPInputStream(bytes.inputStream()).readBytes()))!!.groupValues[1].toLong()
        val snap = app.busarrivals.data.StopSnapshot.parse(bytes, now = built + 3600_000)
        org.junit.Assert.assertNotNull(snap)
        org.junit.Assert.assertEquals(1100, snap!!.kmb.size)
        org.junit.Assert.assertEquals(550, snap.ctb.stops.size)
        org.junit.Assert.assertTrue(snap.ctb.routes.values.all { it.isNotEmpty() })
        // Too old to trust once the daily job has been failing for days.
        org.junit.Assert.assertNull(app.busarrivals.data.StopSnapshot.parse(bytes, now = built + 4L * 24 * 3600_000))
    }
}
