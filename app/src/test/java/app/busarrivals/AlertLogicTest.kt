package app.busarrivals

import app.busarrivals.alert.AlertLogic
import app.busarrivals.alert.AlertLogic.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class AlertLogicTest {
    private val now = Instant.parse("2026-11-27T08:00:00Z")
    private fun at(min: Long, sec: Long = 0) = now.plusSeconds(min * 60 + sec)

    @Test fun watchesTheFirstBusStillFurtherAwayThanTheThreshold() {
        // The 3-min bus is already inside 5 min: watch the 12-min one.
        assertEquals(at(12), AlertLogic.pickTarget(listOf(at(3), at(12), at(25)), now, 5))
        assertEquals(at(3), AlertLogic.pickTarget(listOf(at(3), at(12)), now, 2))
        assertNull(AlertLogic.pickTarget(listOf(at(1), at(4)), now, 5))
        assertNull(AlertLogic.pickTarget(emptyList(), now, 5))
    }

    @Test fun followsTheSameBusAsItsTimeMoves() {
        // Watching the 12-min bus; it's now expected at 14, and the next one at 27.
        assertEquals(Step.Wait(at(14)), AlertLogic.step(at(12), listOf(at(14), at(27)), now, 5))
        // Five minutes later it's 5 min away: alert.
        assertEquals(Step.Alert(at(14)), AlertLogic.step(at(14), listOf(at(14), at(27)), at(9), 5))
    }

    @Test fun anEarlierBusDoesntSetItOff() {
        // Watching the 12-min bus; an earlier one at 4 min is close, but it isn't ours.
        assertEquals(Step.Wait(at(12)), AlertLogic.step(at(12), listOf(at(4), at(12)), now, 5))
    }

    @Test fun aBusThatDisappearsIsLost() {
        assertEquals(Step.Lost, AlertLogic.step(at(12), listOf(at(40)), now, 5))
        assertEquals(Step.Lost, AlertLogic.step(at(12), emptyList(), now, 5))
    }
}
