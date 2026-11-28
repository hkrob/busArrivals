package app.busarrivals

import app.busarrivals.ui.greeting
import app.busarrivals.ui.stopsUpdatedLabel
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class HomeStatusTest {
    private val hk = ZoneId.of("Asia/Hong_Kong")
    private fun at(d: Int, h: Int, m: Int = 0) = ZonedDateTime.of(2026, 11, d, h, m, 0, 0, hk).toInstant()

    @Test fun greetsByTheHourOfTheDay() {
        assertEquals("Good evening", greeting(at(28, 4, 59), hk))
        assertEquals("Good morning", greeting(at(28, 5), hk))
        assertEquals("Good morning", greeting(at(28, 11, 59), hk))
        assertEquals("Good afternoon", greeting(at(28, 12), hk))
        assertEquals("Good evening", greeting(at(28, 18), hk))
        assertEquals("Good evening", greeting(at(28, 23, 30), hk))
    }

    @Test fun saysWhenTheListWasBuiltBriefly() {
        val now = at(28, 10, 18)
        assertEquals("updated today 04:17", stopsUpdatedLabel(at(28, 4, 17), now, hk))
        assertEquals("updated yesterday 16:47", stopsUpdatedLabel(at(27, 16, 47), now, hk))
        assertEquals("updated Wed 16:47", stopsUpdatedLabel(at(25, 16, 47), now, hk))
        assertEquals("updated 21 Nov", stopsUpdatedLabel(at(21, 16, 47), now, hk))
        // Days are calendar days where the phone is, not 24-hour spans.
        assertEquals("updated yesterday 23:50", stopsUpdatedLabel(at(27, 23, 50), at(28, 0, 10), hk))
    }
}
