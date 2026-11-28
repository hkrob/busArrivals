package app.busarrivals

import app.busarrivals.data.Company
import app.busarrivals.data.Feeds
import app.busarrivals.ui.filterRoutes
import app.busarrivals.ui.filterStops
import app.busarrivals.data.LatLon
import app.busarrivals.data.Names
import app.busarrivals.data.Stop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Routes tab's list, parsed from trimmed copies of the real route feeds. */
class RoutesTest {
    private val kmb = Feeds.parseKmbRoutes(Fixtures.read("kmb_routes_trimmed.json"))
    private val ctb = Feeds.parseCtbRouteInfos(Fixtures.read("ctb_routes_trimmed.json"))
    private val all = kmb + ctb

    @Test fun kmbKeepsEveryDirectionAndServiceType() {
        assertEquals(13, kmb.size)
        val r1 = kmb.first { it.route == "1" && it.dir == "O" }
        assertEquals("Chuk Yuen Estate", r1.orig.en)
        assertEquals("Star Ferry", r1.dest.en)
        assertEquals("尖沙咀碼頭", r1.dest.tc)
        assertTrue(kmb.single { it.route == "101" && it.dir == "O" && it.serviceType == 2 }.special)
    }

    @Test fun citybusGetsBothDirectionsTheOtherWayRound() {
        assertEquals(14, ctb.size)
        val out = ctb.single { it.route == "H2" && it.dir == "O" }
        val back = ctb.single { it.route == "H2" && it.dir == "I" }
        assertEquals(out.orig, back.dest)
        assertEquals(out.dest, back.orig)
    }

    @Test fun searchIsByRouteNumberPrefixWithTheExactRouteFirst() {
        val r = filterRoutes(all, "1", null).map { it.route }.distinct()
        assertEquals(listOf("1", "1A", "10", "101"), r)
        // Route 1 itself: KMB first, then Citybus; outbound before inbound.
        val ones = filterRoutes(all, "1", null).filter { it.route == "1" }.map { "${it.co.short} ${it.dir}" }
        assertEquals(listOf("KMB O", "KMB I", "CTB O", "CTB I"), ones)
    }

    @Test fun companyFilter() {
        assertTrue(filterRoutes(all, "", Company.CTB).all { it.co == Company.CTB })
        assertEquals(setOf("A21"), filterRoutes(all, "a2", Company.CTB).map { it.route }.toSet())
        assertTrue(filterRoutes(all, "A21", Company.KMB).isEmpty())
    }

    @Test fun stopNamesMatchInEitherLanguageStartsFirstThenNearest() {
        val stops = listOf(
            Stop(Company.KMB, "far", Names("CANTON ROAD, PEKING ROAD", "廣東道"), 22.40, 114.17),
            Stop(Company.KMB, "near", Names("PEKING ROAD", "北京道"), 22.30, 114.17),
            Stop(Company.CTB, "farStart", Names("Peking Road", "北京道"), 22.35, 114.17),
            Stop(Company.KMB, "other", Names("STAR FERRY", "尖沙咀碼頭"), 22.29, 114.17),
        )
        val here = LatLon(22.30, 114.17)
        assertEquals(listOf("near", "farStart", "far"), filterStops(stops, "Peking  rd", null, here).map { it.id })
        assertEquals(listOf("farStart"), filterStops(stops, "peking", Company.CTB, here).map { it.id })
        assertEquals(listOf("near", "farStart"), filterStops(stops, "北京", null, here).map { it.id })
        assertEquals(listOf("other"), filterStops(stops, "碼", null).map { it.id })
        assertTrue(filterStops(stops, "p", null).isEmpty())
        // A route number with spaces or punctuation isn't a route search.
        assertTrue(filterRoutes(all, "peking road", null).isEmpty())
    }
}

