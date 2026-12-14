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
