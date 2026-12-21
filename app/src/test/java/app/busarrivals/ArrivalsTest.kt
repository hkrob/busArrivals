package app.busarrivals

import app.busarrivals.data.ArrivalSort
import app.busarrivals.data.Arrivals
import app.busarrivals.data.Company
import app.busarrivals.data.Eta
import app.busarrivals.data.Feeds
import app.busarrivals.data.JointInfo
import app.busarrivals.data.Names
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.OffsetDateTime

class ArrivalsTest {
    private val now: Instant = OffsetDateTime.parse("2026-11-27T14:45:00+08:00").toInstant()
    private fun at(min: Long) = now.plusSeconds(min * 60)
    private fun eta(route: String, min: Long?, seq: Int = 1, dir: String = "O", co: Company = Company.KMB, rmk: String = "") =
        Eta(co, route, dir, 1, Names("Dest $route", "目的地"), min?.let { at(it) }, Names(rmk, ""), seq)

    @Test fun groupsByRouteAndDirectionWithTimesInOrder() {
        val rows = Arrivals.group(Feeds.parseKmbEta(Fixtures.read("kmb_eta.json")), now)
        assertEquals(2, rows.size)
        val out = rows.first { it.dir == "O" }
        assertEquals(3, out.times.size)
        assertEquals(4L, Arrivals.minutes(out.next!!, now))
        assertTrue(out.times.zipWithNext().all { (a, b) -> a < b })
    }

    @Test fun busesThatHaveGoneAreDroppedButOneJustDueStays() {
        val r = Arrivals.group(listOf(eta("1", -5, 1), eta("1", 0, 2), eta("1", 9, 3)), now).single()
        assertEquals(listOf(at(0), at(9)), r.times)
        assertEquals("Due", Arrivals.label(r.next!!, now))
        assertEquals("9 min", Arrivals.label(at(9), now))
    }

    @Test fun savedTimesDropBusesGoneSinceWithTheirCompaniesAndNotes() {
        val r = Arrivals.group(listOf(eta("619", 2, 1, rmk = "Scheduled Bus"), eta("619", 12, 2), eta("619", 30, 3)), now).single()
            .copy(cos = listOf(Company.KMB, Company.CTB, Company.KMB), partner = JointInfo(Company.CTB, Names("Theirs", ""), "O", local = true))
        assertTrue(Arrivals.current(r, now) === r)
        // A minute's grace, as when they're fetched: due at +2, still listed at +2:59, gone at +3.
        assertEquals(listOf(at(2), at(12), at(30)), Arrivals.current(r, at(3).minusSeconds(1)).times)
        val later = Arrivals.current(r, at(3))
        assertEquals(listOf(at(12), at(30)), later.times)
        assertEquals(listOf(Company.CTB, Company.KMB), later.cos)
        assertEquals("Scheduled Bus", later.remark.en)
        val gone = Arrivals.current(r, at(180))
        assertEquals(emptyList<Instant>(), gone.times)
        assertEquals(emptyList<Company>(), gone.cos)
        assertEquals("", gone.remark.en + gone.partner!!.remark.en)
        // Still the same bus, for favourites and the bus page.
        assertTrue(gone.answersFor(Company.CTB, "619", "O", 1))
        val noTimes = Arrivals.group(listOf(eta("N1", null, rmk = "Final bus has departed")), now).single()
        assertEquals("Final bus has departed", Arrivals.current(noTimes, at(180)).remark.en)
    }

    @Test fun defaultSortIsNextBusThenRoutesWithoutTimesLast() {
        val rows = Arrivals.group(listOf(eta("2", 12), eta("1A", 3), eta("N1", null, rmk = "Final bus has departed"), eta("10", 7)), now)
        assertEquals(listOf("1A", "10", "2", "N1"), Arrivals.sort(rows, ArrivalSort.Next).map { it.route })
        assertEquals("Final bus has departed", rows.first { it.route == "N1" }.remark.en)
    }

    @Test fun routeSortIsNumericWithLettersAfter() {
        val rows = Arrivals.group(listOf("10", "2", "N8", "1A", "1", "101R", "101", "A41").map { eta(it, 5) }, now)
        assertEquals(listOf("1", "1A", "2", "10", "101", "101R", "A41", "N8"), Arrivals.sort(rows, ArrivalSort.Route).map { it.route })
    }

    @Test fun sameRouteFromTwoOperatorsStaysSeparate() {
        val rows = Arrivals.group(listOf(eta("101", 5, co = Company.KMB), eta("101", 8, co = Company.CTB)), now)
        assertEquals(2, rows.size)
    }

    @Test fun serviceTypeVariantsWithTheSameBusesCollapseToOneRow() {
        fun v(st: Int, dest: String, min: Long, seq: Int) = Eta(Company.KMB, "110", "O", st, Names(dest, ""), at(min), Names("", ""), seq)
        val rows = Arrivals.group(listOf(v(2, "Mody Road", 7, 1), v(2, "Mody Road", 37, 2), v(1, "Circular", 7, 1), v(1, "Circular", 37, 2)), now)
        assertEquals(1, rows.size)
        assertEquals(1, rows.single().serviceType)
        assertEquals("Circular", rows.single().dest.en)
        // A variant with its own, different times is a different bus and stays.
        assertEquals(2, Arrivals.group(listOf(v(1, "Circular", 7, 1), v(3, "Special", 12, 1)), now).size)
    }
}
