package app.busarrivals

import app.busarrivals.data.Company
import app.busarrivals.data.FavRoute
import app.busarrivals.data.FavStop
import app.busarrivals.data.Lang
import app.busarrivals.data.Names
import app.busarrivals.data.RouteArrivals
import app.busarrivals.widget.WidgetData
import app.busarrivals.widget.clock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class WidgetDataTest {
    private val now = Instant.parse("2026-11-27T08:00:00Z")
    private fun at(min: Long) = now.plusSeconds(min * 60)
    private val stopA = FavStop(Company.KMB, "A", Names("PEKING ROAD", "北京道"), 22.3, 114.17)
    private val stopB = FavStop(Company.CTB, "B", Names("Exchange Square", "交易廣場"), 22.28, 114.16)
    private val f1 = FavRoute(Company.KMB, "1", "O", 1, Names("STAR FERRY", "尖沙咀碼頭"), stopA)
    private val f2 = FavRoute(Company.CTB, "H2", "O", 1, Names("Central", "中環"), stopB)
    private fun row(r: FavRoute, vararg mins: Long) = RouteArrivals(r.co, r.route, r.dir, r.serviceType, r.dest, mins.map(::at), Names("", ""))

    @Test fun soonestBusFirstWithClockTimes() {
        val m = WidgetData.build(listOf(f1, f2), mapOf(stopA.key to listOf(row(f1, 9, 20)), stopB.key to listOf(row(f2, 3))), Lang.En, now, null)
        assertEquals(listOf("H2", "1"), m.rows.map { it.route })
        assertEquals("16:09", clock(m.rows[1].times[0]))
        assertEquals(now.toEpochMilli(), m.updatedAt)
        assertFalse(m.stale)
        assertEquals("Exchange Square", m.rows[0].stop)
    }

    @Test fun aStopThatDidntAnswerKeepsItsUpcomingOldTimes() {
        val first = WidgetData.build(listOf(f1, f2), mapOf(stopA.key to listOf(row(f1, 9, 20)), stopB.key to listOf(row(f2, 3))), Lang.Tc, now, null)
        val later = now.plusSeconds(600)
        val m = WidgetData.build(listOf(f1, f2), mapOf(stopA.key to null, stopB.key to null), Lang.Tc, later, first)
        assertTrue(m.stale)
        assertEquals(now.toEpochMilli(), m.updatedAt)
        // 1 at 9 min has gone (10 min later); 20 is still to come. H2 at 3 min has gone.
        assertEquals(listOf(at(20).toEpochMilli()), m.rows.first { it.route == "1" }.times)
        assertTrue(m.rows.first { it.route == "H2" }.times.isEmpty())
        assertEquals("尖沙咀碼頭", m.rows.first { it.route == "1" }.dest)
    }
}
