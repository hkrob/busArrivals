package app.busarrivals

import app.busarrivals.data.Feeds
import app.busarrivals.data.Names
import app.busarrivals.data.RouteStop
import app.busarrivals.data.RouteTrack
import app.busarrivals.ui.StopState
import app.busarrivals.ui.stateOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime

class RouteTrackTest {
    private val now = Instant.parse("2026-11-27T08:00:00Z")
    private fun stops(vararg minutes: Long?) = minutes.mapIndexed { i, m -> RouteStop(i + 1, "S$i", Names("S$i", ""), m?.let { now.plusSeconds(it * 60) }) }

    @Test fun theBusIsWhereTheNextTimesJumpUp() {
        // Next bus at stops 0..6. Stops 0-2 show the *following* bus (15, 17, 19); from stop 3 on it's ours (2, 4, 6, 8).
        val s = stops(15, 17, 19, 2, 4, 6, 8)
        val (before, at) = RouteTrack.locate(s, mine = 5, now = now)
        assertEquals(3, before)
        assertFalse(at)
    }

    @Test fun aBusDueNowIsAtTheStop() {
        val (before, at) = RouteTrack.locate(stops(12, 0, 3, 5), mine = 3, now = now)
        assertEquals(1, before)
        assertTrue(at)
    }

    @Test fun noTimeAtYourStopMeansNoBusToPlace() {
        assertNull(RouteTrack.locate(stops(1, 2, null), mine = 2, now = now).first)
    }

    @Test fun aGapInTheTimesStopsTheWalkBack() {
        // Stop 1 has no time: we can't see past it, so the bus is placed no further back than stop 2.
        assertEquals(2, RouteTrack.locate(stops(1, null, 3, 5), mine = 3, now = now).first)
    }

    @Test fun statesAroundYourStop() {
        val line = RouteTrack.build((0 until 7).map { "S$it" }, { Names(it, it) }, listOf(900L, 1020L, 1140L, 120L, 240L, 360L, 480L).withIndex().associate { (i, sec) -> i + 1 to listOf(now.plusSeconds(sec)) }, "S5", now)
        assertEquals(listOf(StopState.Passed, StopState.Passed, StopState.Passed, StopState.Ahead, StopState.Ahead, StopState.Mine, StopState.Beyond), line.stops.indices.map { stateOf(line, it) })
    }

    /** Real KMB route 1 outbound, captured at 15:59:28 HKT: the bus for the last stop left stop 19 at 15:58. */
    @Test fun realKmbRouteFeed() {
        val ids = Feeds.parseKmbRouteStops(Fixtures.read("kmb_route_stop_1_O.json"))
        assertEquals(25, ids.size)
        val at = OffsetDateTime.parse("2026-11-27T15:59:28+08:00").toInstant()
        val next = Feeds.parseKmbRouteEta(Fixtures.read("kmb_route_eta_1.json")).filter { it.dir == "O" && it.eta != null && it.eta!!.isAfter(at.minus(Duration.ofMinutes(1))) }
            .groupBy { it.stopSeq }.mapValues { (_, l) -> l.map { it.eta!! }.sorted() }
        val line = RouteTrack.build(ids, { Names(it, it) }, next, ids.last(), at)
        assertEquals(24, line.mine)
        // Stops 1-19 (indexes 0-18) are behind the bus; it's on its way to stop 20.
        assertEquals(19, line.busBefore)
        assertEquals(StopState.Passed, stateOf(line, 18))
        assertEquals(StopState.Ahead, stateOf(line, 19))
    }

    @Test fun afterYourStopTheTimeIsYourBusNotTheOneAhead() {
        // Your stop is index 1 (bus due in 4). At index 2 the next bus is in 1 min: that's the bus ahead; yours comes at 7.
        val times = mapOf(1 to listOf(now.plusSeconds(60)), 2 to listOf(now.plusSeconds(240)), 3 to listOf(now.plusSeconds(60), now.plusSeconds(420)))
        val line = RouteTrack.build(listOf("A", "B", "C"), { Names(it, it) }, times, "B", now)
        assertEquals(now.plusSeconds(420), RouteTrack.ourTime(line, 2))
        assertEquals(now.plusSeconds(240), RouteTrack.ourTime(line, 1))
    }
}
