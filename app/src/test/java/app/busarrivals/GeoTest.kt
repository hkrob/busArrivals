package app.busarrivals

import app.busarrivals.data.Company
import app.busarrivals.data.Geo
import app.busarrivals.data.LatLon
import app.busarrivals.data.Names
import app.busarrivals.data.Stop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeoTest {
    private fun stop(id: String, lat: Double, lon: Double) = Stop(Company.KMB, id, Names(id, id), lat, lon)

    @Test fun distanceIsRoughlyRight() {
        // Star Ferry Central to Star Ferry TST is about 1.4 km across the harbour.
        val m = Geo.metres(LatLon(22.2871, 114.1610), LatLon(22.2939, 114.1686))
        assertTrue("$m", m in 1000.0..1200.0)
    }

    @Test fun nearestAreSortedAndWidenTheSearchWhenNeeded() {
        val here = LatLon(22.30, 114.17)
        val stops = listOf(stop("far", 22.40, 114.17), stop("near", 22.3001, 114.17), stop("mid", 22.305, 114.17))
        assertEquals(listOf("near", "mid"), Geo.nearest(stops, here, 2).map { it.first.id })
        // Only one stop within the first box, but three were asked for: the box widens.
        assertEquals(listOf("near", "mid", "far"), Geo.nearest(stops, here, 3).map { it.first.id })
    }

    @Test fun onlyHongKongCounts() {
        assertTrue(Geo.inHongKong(Geo.DEFAULT))
        assertFalse(Geo.inHongKong(LatLon(37.42, -122.08)))
    }

    @Test fun labels() {
        assertEquals("120 m", Geo.distanceLabel(127.0))
        assertEquals("1.5 km", Geo.distanceLabel(1490.0))
    }
}
