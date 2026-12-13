package app.busarrivals

import app.busarrivals.data.Company
import app.busarrivals.data.DestHit
import app.busarrivals.data.Destination
import app.busarrivals.data.Names
import app.busarrivals.data.Stand
import app.busarrivals.data.Stop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The stop page's "Going to" filter. The same cases are in the web app's destination tests. */
class DestinationTest {
    private fun stop(co: Company, id: String, en: String, tc: String, other: Stand? = null) = Stop(co, id, Names(en, tc), 22.3, 114.2, other = other)
    private val here = stop(Company.KMB, "HERE", "NATHAN ROAD, MONG KOK", "彌敦道, 旺角")
    private val before = stop(Company.KMB, "A", "CENTRAL (EXCHANGE SQUARE)", "中環(交易廣場)")
    private val mid = stop(Company.KMB, "B", "YAU MA TEI STATION", "油麻地站")
    private val shared = stop(Company.CTB, "001016", "Aberdeen Street, Caine Road", "鴨巴甸街, 堅道", Stand(Company.KMB, listOf("2ECC"), Names("LAI TSUI COURT", "麗翠樓")))
    private val end = stop(Company.KMB, "C", "CENTRAL (MACAU FERRY)", "中環(港澳碼頭)")
    private val dest = Names("CENTRAL (MACAU FERRY)", "中環(港澳碼頭)")
    private val line = listOf(before, here, mid, shared, end)
    private fun hit(q: String, l: List<Stop>? = line) = Destination.hit(here, l, dest, Destination.searchKey(q))

    @Test fun findsTheFirstMatchingStopAfterThisOneAndHowFarOnItIs() {
        val h = hit("central")!!
        // The Exchange Square stop comes before this one: the bus has already been there.
        assertEquals("KMB:C", h.via?.key)
        assertEquals(3, h.stops)
    }

    @Test fun readsAllCapitalKmbNamesChineseAndShortForms() {
        assertEquals(1, hit("Yau Ma Tei Stn")?.stops)
        assertEquals(1, hit("油麻地")?.stops)
    }

    @Test fun matchesTheOtherCompanysNameAtASharedStand() {
        assertEquals("CTB:001016", hit("Lai Tsui")?.via?.key)
    }

    @Test fun doesNotMatchThisStopOrOnesBeforeIt() {
        assertNull(hit("Mong Kok"))
        assertNull(hit("Exchange Square"))
    }

    @Test fun onACircularRouteCountsFromTheFirstTimeTheBusReachesThisStop() {
        assertEquals(2, hit("Macau Ferry", listOf(here, mid, end, here))?.stops)
    }

    @Test fun fallsBackToTheDestinationsNameWhenTheRoutesStopsArentKnown() {
        assertEquals(DestHit(null, null), hit("Macau", null))
        assertNull(hit("Yau Ma Tei", null))
        // This stop isn't on the list it got (another of its poles is): only the destination counts.
        assertNull(hit("Yau Ma Tei", listOf(before, mid, end)))
    }

    @Test fun needsTwoLettersOrOneChineseCharacter() {
        assertEquals("", Destination.searchKey("c"))
        assertEquals("中", Destination.searchKey("中"))
        assertEquals("centralroad", Destination.searchKey(" Central  Rd "))
    }
}

class GoogleMapsLinkTest {
    /** The same link as the web app's. */
    @Test fun putsAPinAtTheStop() {
        assertEquals("https://www.google.com/maps/search/?api=1&query=22.283040%2C114.151680", app.busarrivals.data.Geo.googleMapsUrl(22.28304, 114.15168))
    }
}
