package app.busarrivals

import app.busarrivals.data.Company
import app.busarrivals.data.Feeds
import app.busarrivals.ui.filterRoutes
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
        assertEquals("CHUK YUEN ESTATE", r1.orig.en)
        assertEquals("STAR FERRY", r1.dest.en)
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
}
