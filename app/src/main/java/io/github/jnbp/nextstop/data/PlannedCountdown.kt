package io.github.jnbp.nextstop.data

import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/*
 * rv88plan: the countdown of the next planned trip on the start page, the widget and the watch
 * ("Geplant: Potsdam Hbf · los in 1 h 20 min"), worked out from the local clock alone, and the
 * state the last background check left (pünktlich, +N, Plan B verfügbar, fällt aus). Nothing
 * here loads anything: the checks of PlannedTripWatch keep the trip's journey fresh.
 */

/** Up to this far ahead the countdown says the minutes ("los in 1 h 20 min"); beyond, the clock time. */
const val PLANNED_COUNTDOWN_IN_MINUTES = 180L

/** How far off the time to leave is. */
sealed class PlannedCountdown {
    /** Under a minute, or past. */
    object Now : PlannedCountdown()

    /** [hours] and [minutes] from now (whole minutes, rounded down). */
    data class In(val hours: Long, val minutes: Long) : PlannedCountdown()

    /** At [time] (local), [days] after today (0 today, 1 tomorrow), on [weekday]. */
    data class At(val time: LocalTime, val days: Long, val weekday: DayOfWeek) : PlannedCountdown()
}

/**
 * The countdown to [leaveAt] at [now]: [PlannedCountdown.Now] under a minute, the minutes under
 * [inUpTo] minutes, the clock time (in [zone]) beyond.
 */
fun plannedCountdown(leaveAt: OffsetDateTime, now: OffsetDateTime, zone: ZoneId, inUpTo: Long = PLANNED_COUNTDOWN_IN_MINUTES): PlannedCountdown {
    val seconds = Duration.between(now, leaveAt).seconds
    if (seconds < 60) return PlannedCountdown.Now
    val minutes = seconds / 60
    if (minutes < inUpTo) return PlannedCountdown.In(minutes / 60, minutes % 60)
    val local = leaveAt.atZoneSameInstant(zone)
    val days = ChronoUnit.DAYS.between(now.atZoneSameInstant(zone).toLocalDate(), local.toLocalDate())
    return PlannedCountdown.At(local.toLocalTime(), days, local.dayOfWeek)
}

/** The words of the countdown, as format strings (Android's getString formats the same way). */
data class CountdownWords(
    /** "jetzt los" */
    val now: String,
    /** "los in %1$d min" */
    val inMinutes: String,
    /** "los in %1$d h" */
    val inHours: String,
    /** "los in %1$d h %2$d min" */
    val inHoursMinutes: String,
    /** "los um %1$s" */
    val at: String,
    /** "los morgen um %1$s" */
    val atTomorrow: String,
    /** "los %1$s um %2$s" (weekday, time) */
    val atDay: String,
)

/** [countdown] in [words]; [clock] writes a time, [weekday] a short day name. */
fun plannedCountdownText(countdown: PlannedCountdown, words: CountdownWords, clock: (LocalTime) -> String, weekday: (DayOfWeek) -> String): String =
    when (countdown) {
        PlannedCountdown.Now -> words.now
        is PlannedCountdown.In -> when {
            countdown.hours == 0L -> words.inMinutes.format(countdown.minutes)
            countdown.minutes == 0L -> words.inHours.format(countdown.hours)
            else -> words.inHoursMinutes.format(countdown.hours, countdown.minutes)
        }
        is PlannedCountdown.At -> when (countdown.days) {
            0L -> words.at.format(clock(countdown.time))
            1L -> words.atTomorrow.format(clock(countdown.time))
            else -> words.atDay.format(weekday(countdown.weekday), clock(countdown.time))
        }
    }

/** "Starten" beside the countdown: from [PLAN_INSTEAD_OF_START_MINUTES] before leaving until the time to leave. */
fun plannedStartOffered(leaveAt: OffsetDateTime, now: OffsetDateTime): Boolean {
    val seconds = Duration.between(now, leaveAt).seconds
    return seconds >= 0 && seconds <= PLAN_INSTEAD_OF_START_MINUTES * 60
}

/** What the last check found, in short. */
enum class PlannedStateKind { OnTime, Late, PlanB, Fails, Broken }

/** The state of a planned trip; [delay] the minutes of the first ride for [PlannedStateKind.Late]. */
data class PlannedTripState(val kind: PlannedStateKind, val delay: Long = 0)

/**
 * The state of a planned trip that looks like [look]: null before its first background check
 * ([checked] false: the look at planning is no news); a Plan B found ([hasPlanB]) first, then a
 * cancelled ride, a broken change, a late first ride, on time.
 */
fun plannedTripState(look: PlannedLook, hasPlanB: Boolean, checked: Boolean): PlannedTripState? = when {
    !checked -> null
    hasPlanB -> PlannedTripState(PlannedStateKind.PlanB)
    look.cancelled.isNotEmpty() -> PlannedTripState(PlannedStateKind.Fails)
    look.broken != null -> PlannedTripState(PlannedStateKind.Broken)
    look.firstDelay > 0 -> PlannedTripState(PlannedStateKind.Late, look.firstDelay)
    else -> PlannedTripState(PlannedStateKind.OnTime)
}

/** The state of [trip] by its journey as the last check left it (see [plannedTripState]). */
fun plannedTripState(trip: PlannedTrip): PlannedTripState? =
    plannedTripState(plannedLookOf(trip.journey), trip.planB != null, trip.checkedAt != null)

/** The words of the states, as format strings. */
data class PlannedStateWords(
    /** "pünktlich" */
    val onTime: String,
    /** "+%1$d" */
    val late: String,
    /** "Plan B verfügbar" */
    val planB: String,
    /** "Verbindung fällt aus" */
    val fails: String,
    /** "Umstieg klappt nicht" */
    val broken: String,
)

fun plannedStateText(state: PlannedTripState, words: PlannedStateWords): String = when (state.kind) {
    PlannedStateKind.OnTime -> words.onTime
    PlannedStateKind.Late -> words.late.format(state.delay)
    PlannedStateKind.PlanB -> words.planB
    PlannedStateKind.Fails -> words.fails
    PlannedStateKind.Broken -> words.broken
}

/**
 * The next planned trip of [trips] at [now] to count down to (widget, watch): not offered yet,
 * its time to leave still ahead and within [horizonMinutes]. Null without one.
 */
fun nextPlannedTrip(trips: List<PlannedTrip>, now: OffsetDateTime, horizonMinutes: Long): PlannedTrip? =
    trips.filter { !it.offered && it.leaveAt.isAfter(now) && !it.leaveAt.isAfter(now.plusMinutes(horizonMinutes)) }
        .minByOrNull { it.leaveAt.toInstant() }
