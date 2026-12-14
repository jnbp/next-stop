package io.github.jnbp.nextstop.data

import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.roundToInt

/*
 * The habits of the automatic widget in short, for the watch (PhoneBridge.syncPlaces, key
 * "habits"): its automatic tile and complication decide with the twin of decideAuto, but the ways
 * the user took stay on the phone (RouteUseLog). Per way, start (rounded to about 100 m), kind of
 * day and time of day: on how many days, when last, and whether it is saved; only what can make
 * a habit, at most [HABIT_SUMMARY_MAX]. The watch turns it back into uses (habitUses there).
 * Tested in AutoHabitSummaryTest.
 */

/**
 * The way [routeKey] started near [start] at about [minuteOfDay] on [days] different days of one
 * kind ([weekend] or not), the last time at [lastAt]; [saved] when "Meine Wege" has it from there.
 */
data class AutoHabitSummary(
    val routeKey: String,
    val start: AutoPoint,
    val minuteOfDay: Int,
    val weekend: Boolean,
    val days: Int,
    val saved: Boolean,
    val lastAt: Long,
)

/** At most this many habits go to the watch (a few KB of its places). */
const val HABIT_SUMMARY_MAX = 20

/**
 * The summary of [uses] (with the ways [saved] in "Meine Wege") at [now]: the uses of the last
 * HABIT_MAX_AGE_DAYS grouped by way, start rounded to about 100 m and kind of day, then by time
 * of day into spans of at most HABIT_WINDOW_MINUTES (the middle of each span is its time). Spans
 * of fewer than HABIT_MIN_DAYS days are left out unless the way is saved. Most days first, then
 * the one used last.
 */
fun autoHabitSummary(
    uses: List<AutoRouteUse>,
    saved: List<AutoSavedRoute>,
    now: Long,
    zone: ZoneId,
    max: Int = HABIT_SUMMARY_MAX,
): List<AutoHabitSummary> {
    val oldest = now - HABIT_MAX_AGE_DAYS * 24 * 60 * 60_000L
    val recent = uses.filter { it.at in oldest..now }
    val groups = recent.groupBy { use ->
        val time = ZonedDateTime.ofInstant(Instant.ofEpochMilli(use.at), zone)
        Triple(use.routeKey, roundedStart(use.start), summaryWeekend(time.dayOfWeek))
    }
    val entries = groups.flatMap { (group, list) ->
        val (key, start, weekend) = group
        val timed = list.map { use ->
            val time = ZonedDateTime.ofInstant(Instant.ofEpochMilli(use.at), zone)
            Triple(time.hour * 60 + time.minute, time.toLocalDate(), use.at)
        }.sortedBy { it.first }
        val spans = ArrayList<MutableList<Triple<Int, java.time.LocalDate, Long>>>()
        for (item in timed) {
            val span = spans.lastOrNull()
            if (span != null && item.first - span.first().first <= HABIT_WINDOW_MINUTES) span += item else spans += mutableListOf(item)
        }
        val isSaved = saved.any { it.routeKey == key && (it.start == null || autoDistanceMeters(it.start, start) <= HABIT_START_METERS) }
        spans.map { span ->
            AutoHabitSummary(
                routeKey = key,
                start = start,
                minuteOfDay = (span.first().first + span.last().first) / 2,
                weekend = weekend,
                days = span.map { it.second }.toSet().size,
                saved = isSaved,
                lastAt = span.maxOf { it.third },
            )
        }
    }
    return entries
        .filter { it.days >= HABIT_MIN_DAYS || (it.saved && it.days >= 1) }
        .sortedWith(compareByDescending<AutoHabitSummary> { it.days }.thenByDescending { it.lastAt })
        .take(max)
}

/** [point] rounded to 0.001 degrees (about 110 m north-south, 70 m east-west here). */
internal fun roundedStart(point: AutoPoint): AutoPoint =
    AutoPoint((point.latitude * 1000).roundToInt() / 1000.0, (point.longitude * 1000).roundToInt() / 1000.0)

private fun summaryWeekend(day: DayOfWeek) = day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY
