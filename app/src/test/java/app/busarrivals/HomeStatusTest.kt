package app.busarrivals

import app.busarrivals.data.Company
import app.busarrivals.ui.LiveCheck
import app.busarrivals.ui.LiveLevel
import app.busarrivals.ui.greeting
import app.busarrivals.ui.favouritesProblem
import app.busarrivals.ui.liveStatus
import app.busarrivals.ui.stopStatus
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

    @Test fun saysWhenTheTimesOnScreenAreFrom() {
        val now = at(28, 14, 42)
        fun say(error: String?, updatedAt: java.time.Instant?, online: Boolean) = stopStatus(error, updatedAt, online, now, hk)
        assertEquals("Loading…" to LiveLevel.Checking, say(null, null, true))
        assertEquals("Couldn't load the times" to LiveLevel.Down, say("x", null, true))
        assertEquals("Offline · no saved times" to LiveLevel.Down, say("x", null, false))
        assertEquals("Couldn't refresh · times from 14:40" to LiveLevel.Down, say("x", at(28, 14, 40), true))
        assertEquals("Offline · times from yesterday 16:47" to LiveLevel.Down, say("x", at(27, 16, 47), false))
        assertEquals("Live · updated 14:41:05" to LiveLevel.Live, say(null, at(28, 14, 41).plusSeconds(5), true))
        assertEquals("Updating… · times from 11:42" to LiveLevel.Stale, say(null, at(28, 11, 42), true))
    }

    @Test fun favouritesSaySoOnlyWhenAStopFailedWithTheOldestTimeShown() {
        val now = at(28, 14, 42)
        val ok = StopArrivals(updatedAt = now)
        assertEquals(null, favouritesProblem(listOf(ok), true, now, hk))
        assertEquals(
            "Couldn't refresh · times from 14:20",
            favouritesProblem(listOf(ok, StopArrivals(updatedAt = at(28, 14, 30), error = "x"), StopArrivals(updatedAt = at(28, 14, 20), error = "x")), true, now, hk),
        )
        assertEquals("Offline · no saved times", favouritesProblem(listOf(StopArrivals(error = "x")), false, now, hk))
    }

    @Test fun saysWhetherLiveArrivalsAreCurrent() {
        val t = at(28, 10, 22)
        val later = t.plusSeconds(20)
        assertEquals("Checking live arrivals…" to LiveLevel.Checking, liveStatus(LiveCheck(), later, hk))
        val both = LiveCheck(mapOf(Company.KMB to t, Company.CTB to t))
        assertEquals("Live arrivals up to date · checked 10:22" to LiveLevel.Live, liveStatus(both, later, hk))
        // No new answer for a while (polls missed, phone asleep): no longer claimed as current.
        assertEquals("Live arrivals last checked 10:22" to LiveLevel.Stale, liveStatus(both, t.plusSeconds(120), hk))
        assertEquals(
            "CTB arrivals not responding · KMB up to date" to LiveLevel.Partial,
            liveStatus(both.copy(failing = setOf(Company.CTB)), later, hk),
        )
        assertEquals(
            "Can't reach live arrivals · times may be out of date" to LiveLevel.Down,
            liveStatus(both.copy(failing = setOf(Company.KMB, Company.CTB)), later, hk),
        )
    }

    @Test fun speaksChineseWhenTheAppLanguageIsChinese() {
        try {
            Tr.apply(UiLang.Zh)
            assertEquals("早晨", greeting(at(28, 8), hk))
            assertEquals("更新於昨日 16:47", stopsUpdatedLabel(at(27, 16, 47), at(28, 10, 18), hk))
            val t = at(28, 10, 22)
            assertEquals("實時到站資料最新 · 檢查於 10:22" to LiveLevel.Live, liveStatus(LiveCheck(mapOf(Company.KMB to t, Company.CTB to t)), t.plusSeconds(5), hk))
            assertEquals("巴士站", Tab.Stop.title)
            Tr.apply(UiLang.En)
            assertEquals("Good morning", greeting(at(28, 8), hk))
        } finally {
            Tr.apply(UiLang.En)
        }
    }
}
