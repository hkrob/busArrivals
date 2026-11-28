package app.busarrivals.ui

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** The Home tab's greeting, by the hour of the day. */
fun greeting(now: Instant, zone: ZoneId = ZoneId.systemDefault()): String = when (now.atZone(zone).hour) {
    in 5..11 -> "Good morning"
    in 12..17 -> "Good afternoon"
    else -> "Good evening"
}

private val hm = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)
private val weekday = DateTimeFormatter.ofPattern("EEE HH:mm", Locale.ENGLISH)
private val date = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

/** When the stop list was built, as briefly as is still clear: "today 04:17", "yesterday 16:47", "Wed 16:47", "21 Nov". */
fun stopsUpdatedLabel(builtAt: Instant, now: Instant, zone: ZoneId = ZoneId.systemDefault()): String {
    val t = builtAt.atZone(zone)
    val days = ChronoUnit.DAYS.between(t.toLocalDate(), now.atZone(zone).toLocalDate())
    return "updated " + when {
        days <= 0 -> "today " + hm.format(t)
        days == 1L -> "yesterday " + hm.format(t)
        days < 7 -> weekday.format(t)
        else -> date.format(t)
    }
}

/** Home's live check: when each operator's arrival feed last answered, and which ones failed on the latest try. */
data class LiveCheck(
    val okAt: Map<app.busarrivals.data.Company, Instant> = emptyMap(),
    val failing: Set<app.busarrivals.data.Company> = emptySet(),
)

enum class LiveLevel { Checking, Live, Partial, Stale, Down }

/** A check older than this (missed polls, the phone asleep) no longer counts as current. */
const val LIVE_FRESH_MS = 90_000L

/** What Home says about the live arrival times, under the greeting. */
fun liveStatus(check: LiveCheck, now: Instant, zone: ZoneId = ZoneId.systemDefault()): Pair<String, LiveLevel> {
    val all = app.busarrivals.data.Company.entries
    val fresh = all.filter { co -> co !in check.failing && check.okAt[co]?.let { now.toEpochMilli() - it.toEpochMilli() < LIVE_FRESH_MS } == true }
    val newest = check.okAt.values.maxOrNull()
    return when {
        fresh.size == all.size -> "Live arrivals up to date · checked " + hm.format(newest!!.atZone(zone)) to LiveLevel.Live
        check.failing.size == all.size -> "Can't reach live arrivals · times may be out of date" to LiveLevel.Down
        check.failing.isNotEmpty() && fresh.isNotEmpty() ->
            check.failing.joinToString(" and ") { it.short } + " arrivals not responding · " +
                fresh.joinToString(" and ") { it.short } + " up to date" to LiveLevel.Partial
        newest != null && check.failing.isEmpty() -> "Live arrivals last checked " + hm.format(newest.atZone(zone)) to LiveLevel.Stale
        check.failing.isNotEmpty() -> check.failing.joinToString(" and ") { it.short } + " arrivals not responding" to LiveLevel.Partial
        else -> "Checking live arrivals…" to LiveLevel.Checking
    }
}
