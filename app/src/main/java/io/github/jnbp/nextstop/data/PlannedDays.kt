package io.github.jnbp.nextstop.data

import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/*
 * rv153: several trips planned ahead. The start page shows only the next one, with thin card
 * edges under it for the others; "Meine Wege" lists them all along a line, one group per day.
 */

/** The planned trips of one day, soonest first; [days] from today (0 today, 1 tomorrow). */
data class PlannedDay(val date: LocalDate, val days: Long, val trips: List<PlannedTrip>)

/** [trips] grouped by the local day they leave on, in time order (days and trips within). */
fun plannedDays(trips: List<PlannedTrip>, now: OffsetDateTime, zone: ZoneId): List<PlannedDay> {
    val today = now.atZoneSameInstant(zone).toLocalDate()
    return trips.sortedBy { it.leaveAt }
        .groupBy { it.leaveAt.atZoneSameInstant(zone).toLocalDate() }
        .map { (date, list) -> PlannedDay(date, ChronoUnit.DAYS.between(today, date), list) }
        .sortedBy { it.date }
}

/** The words of a day's heading: [today], [tomorrow], and [other] for any other day ("Montag, 14.12."). */
class PlannedDayWords(val today: String, val tomorrow: String, val other: (LocalDate) -> String)

/** "Heute", "Morgen", "Montag, 14.12." for [day]. */
fun plannedDayLabel(day: PlannedDay, words: PlannedDayWords): String = when (day.days) {
    0L -> words.today
    1L -> words.tomorrow
    else -> words.other(day.date)
}

/** Most edges drawn under the start page's card of the next planned trip. */
const val PLANNED_STACK_MAX_EDGES = 2

/** How many thin edges show under the next planned trip when [count] trips are planned (none for one). */
fun plannedStackEdges(count: Int): Int = (count - 1).coerceIn(0, PLANNED_STACK_MAX_EDGES)

/** Most planned trips listed on "Meine Wege" (a long list stays usable). */
const val MAX_PLANNED_LISTED = 30

/** Up to this many planned trips "Geplant" on "My routes" shows all of them, folded or not. */
const val PLANNED_FOLD_ALL_UP_TO = 3

/** With more than [PLANNED_FOLD_ALL_UP_TO], the folded list shows the soonest this many. */
const val PLANNED_FOLD_SHOWN = 2

/**
 * What "Geplant" shows: the [shown] trips (soonest first) and how many are [hidden] behind the
 * row "N weitere geplant". [foldable] is whether that row is there at all (folded or open).
 */
data class PlannedFold(val shown: List<PlannedTrip>, val hidden: Int, val foldable: Boolean)

/**
 * Folds a long list of planned trips: up to [PLANNED_FOLD_ALL_UP_TO] all show; beyond that the
 * soonest [PLANNED_FOLD_SHOWN] while [open] is false, all of them once it is true.
 */
fun plannedFold(trips: List<PlannedTrip>, open: Boolean): PlannedFold {
    val sorted = trips.sortedBy { it.leaveAt }
    if (sorted.size <= PLANNED_FOLD_ALL_UP_TO) return PlannedFold(sorted, 0, foldable = false)
    if (open) return PlannedFold(sorted, 0, foldable = true)
    return PlannedFold(sorted.take(PLANNED_FOLD_SHOWN), sorted.size - PLANNED_FOLD_SHOWN, foldable = true)
}
