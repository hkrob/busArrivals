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
