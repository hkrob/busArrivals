package app.busarrivals.ui

import app.busarrivals.tr
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** The Home tab's greeting, by the hour of the day. */
fun greeting(now: Instant, zone: ZoneId = ZoneId.systemDefault()): String = when (now.atZone(zone).hour) {
    in 5..11 -> tr("Good morning", "早晨")
    in 12..17 -> tr("Good afternoon", "午安")
    else -> tr("Good evening", "晚安")
}

private val hm = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)
private val weekday = DateTimeFormatter.ofPattern("EEE HH:mm", Locale.ENGLISH)
private val date = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
private val zhWeekday = DateTimeFormatter.ofPattern("EEE HH:mm", Locale.TRADITIONAL_CHINESE)
private val zhDate = DateTimeFormatter.ofPattern("M月d日", Locale.TRADITIONAL_CHINESE)

/** When the stop list was built, as briefly as is still clear: "today 04:17", "yesterday 16:47", "Wed 16:47", "21 Nov". */
fun stopsUpdatedLabel(builtAt: Instant, now: Instant, zone: ZoneId = ZoneId.systemDefault()): String {
    val t = builtAt.atZone(zone)
    val days = ChronoUnit.DAYS.between(t.toLocalDate(), now.atZone(zone).toLocalDate())
    return tr("updated ", "更新於") + when {
        days <= 0 -> tr("today ", "今日 ") + hm.format(t)
        days == 1L -> tr("yesterday ", "昨日 ") + hm.format(t)
        days < 7 -> if (app.busarrivals.Tr.zh) zhWeekday.format(t) else weekday.format(t)
        else -> if (app.busarrivals.Tr.zh) zhDate.format(t) else date.format(t)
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
        fresh.size == all.size -> tr("Live arrivals up to date · checked ", "實時到站資料最新 · 檢查於 ") + hm.format(newest!!.atZone(zone)) to LiveLevel.Live
        check.failing.size == all.size -> tr("Can't reach live arrivals · times may be out of date", "無法連接實時到站資料 · 時間可能已過時") to LiveLevel.Down
        check.failing.isNotEmpty() && fresh.isNotEmpty() ->
            check.failing.joinToString(tr(" and ", "及")) { it.short } + tr(" arrivals not responding · ", " 到站資料沒有回應 · ") +
                fresh.joinToString(tr(" and ", "及")) { it.short } + tr(" up to date", " 資料最新") to LiveLevel.Partial
        newest != null && check.failing.isEmpty() -> tr("Live arrivals last checked ", "實時到站資料最後檢查於 ") + hm.format(newest.atZone(zone)) to LiveLevel.Stale
        check.failing.isNotEmpty() -> check.failing.joinToString(tr(" and ", "及")) { it.short } + tr(" arrivals not responding", " 到站資料沒有回應") to LiveLevel.Partial
        else -> tr("Checking live arrivals…", "正在檢查實時到站資料…") to LiveLevel.Checking
    }
}
