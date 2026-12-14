package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime

/**
 * rv155: what the import sheet can do with the connection it found, given the trips planned
 * already and the time now. The sheet never ends without a way on: a trip that is over offers a
 * later connection, one planned already opens it, one that overlaps another planned trip says
 * which and offers to replace it or to plan both.
 */
sealed interface ImportTakeState {
    /** Nothing in the way: plan it (and start it live, if [live]). */
    data class Free(val live: Boolean) : ImportTakeState

    /** The connection arrived already: only a later one can still be taken. */
    data object Over : ImportTakeState

    /** The same rides are planned already as [trip]. */
    data class Planned(val trip: PlannedTrip, val live: Boolean) : ImportTakeState

    /** It overlaps the planned trip [trip] (other rides, same time). */
    data class Overlaps(val trip: PlannedTrip, val live: Boolean) : ImportTakeState
}

/**
 * The state of [journey] against [planned] at [now]. "Same" is by the rides (see [journeyKey]):
 * the id of a journey changes with the walks and refresh tokens of each search. Live is offered
 * from half an hour before departure until the arrival (see [importLiveNow]).
 */
fun importTakeState(journey: Journey, planned: List<PlannedTrip>, now: OffsetDateTime): ImportTakeState {
    if (!now.isBefore(journey.arrival)) return ImportTakeState.Over
    val live = importLiveNow(journey.departure, journey.arrival, now)
    val key = journeyKey(journey)
    planned.firstOrNull { it.journey.id == journey.id || journeyKey(it.journey) == key }
        ?.let { return ImportTakeState.Planned(it, live) }
    planned
        .filter { journey.departure.isBefore(it.journey.arrival) && it.journey.departure.isBefore(journey.arrival) }
        .minByOrNull { it.journey.departure }
        ?.let { return ImportTakeState.Overlaps(it, live) }
    return ImportTakeState.Free(live)
}
