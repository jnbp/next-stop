package io.github.jnbp.nextstop.wear.data

/*
 * #184 on the watch, as on the phone (waitPhase in TripSteps there): a ride the traveller waits
 * for at its stop is not a counter stuck at "now" while the vehicle is late without news. Due
 * within the minute or late by less than [WATCH_OVERDUE_MINUTES]: "S1 kommt jeden Moment"; from
 * then on "S1 überfällig · +2′". Only while the phone has the traveller at the stop ("waiting").
 */

/** How a ride waited for stands against its time; the twin of the phone's WaitPhase. */
enum class WatchWaitPhase { Coming, AnyMoment, Overdue }

/** A ride waited for is called overdue from this many minutes past its time (OVERDUE_SHOWN_MINUTES on the phone). */
const val WATCH_OVERDUE_MINUTES = 2L

/**
 * The [WatchWaitPhase] of [trip] at [now] (epoch ms), and for [WatchWaitPhase.Overdue] the whole
 * minutes past its time (else 0): by the phone's due time ([TripSnapshot.dueAt]) where it sent
 * one, else the step's [TripSnapshot.time]. Every step not waited for counts down ([WatchWaitPhase.Coming]).
 */
fun waitPhaseOf(trip: TripSnapshot, now: Long): Pair<WatchWaitPhase, Long> {
    if (!trip.waiting || trip.missed || trip.leave || trip.kind != StepKind.Board) return WatchWaitPhase.Coming to 0L
    val due = if (trip.dueAt > 0) trip.dueAt else trip.time
    // Whole seconds, as the phone counts them (Duration.seconds).
    val seconds = Math.floorDiv(due - now, 1000L)
    if (seconds >= 60) return WatchWaitPhase.Coming to 0L
    val late = (-seconds).coerceAtLeast(0) / 60
    return if (late >= WATCH_OVERDUE_MINUTES) WatchWaitPhase.Overdue to late else WatchWaitPhase.AnyMoment to 0L
}

/**
 * What the big line of the depart page shows (r30wear: a small label above one big value):
 * the minutes, the seconds of the last minute, the clock time when far, "now / Board" at the
 * moment of boarding, "now / Leave" when a walk to the first ride starts, "any moment" and
 * "overdue" while waited for at the stop.
 */
enum class DepartShow { Minutes, Seconds, Clock, BoardNow, LeaveNow, AnyMoment, Overdue }

/**
 * The [DepartShow] for [left] milliseconds to the departure in wait [phase]: [seconds] whether
 * the last minute counts seconds (not in ambient), [clockShown] whether the time is far enough
 * for the clock (see watchShowsClock), [leave] whether the countdown runs to leaving for a walk.
 */
fun departShow(left: Long, phase: WatchWaitPhase, seconds: Boolean, clockShown: Boolean, leave: Boolean): DepartShow = when (phase) {
    WatchWaitPhase.AnyMoment -> DepartShow.AnyMoment
    WatchWaitPhase.Overdue -> DepartShow.Overdue
    WatchWaitPhase.Coming -> when {
        left <= 0 || (left < 60_000 && !seconds) -> if (leave) DepartShow.LeaveNow else DepartShow.BoardNow
        left < 60_000 -> DepartShow.Seconds
        clockShown -> DepartShow.Clock
        else -> DepartShow.Minutes
    }
}

/**
 * Whether the page fills with the colour of the line (r30wear): only at the moment of boarding,
 * never in ambient (white on black there).
 */
fun boardingMoment(show: DepartShow, ambient: Boolean): Boolean = show == DepartShow.BoardNow && !ambient
