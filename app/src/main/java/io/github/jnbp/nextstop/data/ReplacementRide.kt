package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime

/**
 * A cancelled ride of the followed trip and the run that goes in its place: where a ride to
 * board "fällt aus" while the board of its stop shows a run of the same line standing in for
 * it (see [standsIn]) that calls at the stop to get off, the trip goes on with that run
 * ("Fährt als Ersatzfahrt") instead of ending in "Fällt aus" and other ways.
 */

/** How long before its planned departure a cancelled ride ahead is looked at (min). */
const val REPLACEMENT_LOOK_AHEAD_MINUTES = 90L

/** How long after its planned departure a stand-in for a cancelled ride is still looked for (min). */
const val REPLACEMENT_LOOK_BACK_MINUTES = 5L

/**
 * The cancelled ride of [journey] to look up a stand-in for at [now]: the first ride that has
 * not left by the timetable ([REPLACEMENT_LOOK_BACK_MINUTES] of grace) when it is cancelled and
 * leaves within [REPLACEMENT_LOOK_AHEAD_MINUTES]; a ride after the one in progress counts as
 * well. Null where the next ride to board goes, or the trip was put together by the user at
 * that ride in another way already (a ride that [Leg.replaces] another is no cancelled one).
 */
fun cancelledRideAhead(journey: Journey, now: OffsetDateTime): Int? {
    val legs = journey.legs
    val index = legs.indices.firstOrNull { index ->
        val leg = legs[index]
        !leg.walking && (leg.plannedDeparture ?: leg.departure).isAfter(now.minusMinutes(REPLACEMENT_LOOK_BACK_MINUTES))
    } ?: return null
    val leg = legs[index]
    if (!leg.cancelled) return null
    return index.takeIf { !(leg.plannedDeparture ?: leg.departure).isAfter(now.plusMinutes(REPLACEMENT_LOOK_AHEAD_MINUTES)) }
}

/** The cancelled ride [leg] as a row of the board of its stop, to compare runs with (see [standsIn]). */
fun cancelledRunOf(leg: Leg): Departure = Departure(
    line = rapidLineName(leg.line, leg.product) ?: leg.line.orEmpty(),
    product = leg.product,
    direction = leg.direction.orEmpty(),
    time = leg.plannedDeparture ?: leg.departure,
    plannedTime = leg.plannedDeparture ?: leg.departure,
    delaySeconds = null,
    platform = leg.plannedDeparturePlatform ?: leg.departurePlatform,
    cancelled = true,
    tripId = leg.tripId,
    stop = leg.fromPlace,
)

private fun lineKey(line: String?, product: String): String =
    (rapidLineName(line, product) ?: line.orEmpty()).filter { !it.isWhitespace() }.lowercase()

/**
 * The runs of [board] (the departures at the boarding stop of the cancelled ride [leg]) that
 * may go in its place, the nearest to its planned time first: runs that go, with a run id,
 * of the same line, which stand in for it by [standsIn] or which the board already marked as
 * standing in for a run of that line ([Departure.replaces], its cancelled twin folded away)
 * within [REPLACEMENT_WINDOW_MINUTES].
 */
fun replacementCandidates(leg: Leg, board: List<Departure>): List<Departure> {
    val cancelled = cancelledRunOf(leg)
    val planned = cancelled.plannedTime ?: return emptyList()
    fun apart(run: Departure): Long? = (run.plannedTime ?: run.time)?.let { kotlin.math.abs(it.toEpochSecond() / 60 - planned.toEpochSecond() / 60) }
    return board.filter { run ->
        if (run.cancelled || run.tripId == null || run.tripId in leg.tripIds) return@filter false
        if (lineKey(run.line, run.product) != lineKey(leg.line, leg.product) || run.product != leg.product) return@filter false
        val near = apart(run)?.let { it <= REPLACEMENT_WINDOW_MINUTES } == true
        // The board is the one of the boarding stop: its runs are compared as of one list. Where
        // the cancelled ride leads (its stop to get off) tells an extra run back the other way apart.
        val row = run.copy(line = cancelled.line, stop = null, at = run.at ?: leg.fromPlace?.position)
        near && (standsIn(row, cancelled.copy(stop = null, destination = leg.toPlace)) ||
            (run.replaces != null && lineKey(run.replaces, run.product) == lineKey(leg.line, leg.product)))
    }.sortedBy { apart(it) ?: Long.MAX_VALUE }
}

/**
 * The ride that goes in the place of the cancelled ride [leg]: the run [run] from the stop
 * where [leg] is boarded to the stop where it is left, by its [stopovers] (the stops of the
 * whole run with their times). Null where the run does not call at both in that order (it ends
 * before the stop to get off, or goes another way): then it is no way on. The ride keeps the
 * places and the way on the map of [leg] and names the line it stands in for ([Leg.replaces]).
 */
fun replacementRide(leg: Leg, run: Departure, stopovers: List<Stopover>): Leg? {
    val runPlanned = run.plannedTime ?: run.time
    // Where it is boarded: the call at that station nearest to the time of the run on the board
    // (a ring train calls at a station again an hour later).
    val boards = stopovers.indices.filter { index ->
        val stop = stopovers[index]
        index < stopovers.lastIndex && (stop.departure ?: stop.plannedDeparture) != null && sameStation(stop.place, stop.name, leg.fromPlace, leg.from)
    }
    val board = boards.minByOrNull { index ->
        val at = stopovers[index].plannedDeparture ?: stopovers[index].departure
        if (at == null || runPlanned == null) 0L else kotlin.math.abs(at.toEpochSecond() - runPlanned.toEpochSecond())
    } ?: return null
    val alight = (board + 1..stopovers.lastIndex).firstOrNull { index ->
        val stop = stopovers[index]
        (stop.arrival ?: stop.plannedArrival ?: stop.departure) != null && sameStation(stop.place, stop.name, leg.toPlace, leg.to)
    } ?: return null
    val first = stopovers[board]
    val last = stopovers[alight]
    val departure = first.departure ?: first.plannedDeparture ?: return null
    val arrival = last.arrival ?: last.plannedArrival ?: last.departure ?: return null
    if (!arrival.isAfter(departure)) return null
    return leg.copy(
        line = rapidLineName(run.line, run.product) ?: run.line,
        direction = run.direction.takeIf { it.isNotBlank() } ?: leg.direction,
        departure = departure,
        plannedDeparture = first.plannedDeparture ?: run.plannedTime?.takeIf { boards.size == 1 } ?: departure,
        arrival = arrival,
        plannedArrival = last.plannedArrival ?: arrival,
        departurePlatform = run.platform?.takeIf { it.isNotBlank() },
        arrivalPlatform = null,
        plannedDeparturePlatform = null,
        plannedArrivalPlatform = null,
        cancelled = false,
        realtime = first.delaySeconds != null || run.delaySeconds != null,
        stopovers = stopovers.subList(board, alight + 1).toList(),
        tripId = run.tripId,
        additional = run.additional,
        replaces = leg.replaces ?: leg.line ?: run.replaces ?: run.line,
        warnings = run.warnings,
        throughRuns = emptyList(),
        seatedParts = emptyList(),
        stayOnBoard = false,
        arrivalEstimated = false,
        arrivalBasis = null,
        occupancy = run.occupancy,
        providerColor = run.providerColor ?: leg.providerColor,
        providerTextColor = run.providerTextColor ?: leg.providerTextColor,
        timetableLine = null,
        trainNumber = null,
        hafasLive = false,
        liveSource = run.liveSource,
    )
}

/**
 * A stand-in kept for the followed trip: the ride [ride] goes in the place of the cancelled
 * ride with [cancelledKey] (see [replacedRideKey]), the leg [index] of the journey [journeyId].
 */
data class HeldReplacement(val journeyId: String, val index: Int, val cancelledKey: String, val ride: Leg)

/** What names a cancelled ride over the refreshes of its journey: line, planned departure and where it starts. */
fun replacedRideKey(leg: Leg): String = "${lineKey(leg.line, leg.product)}|${(leg.plannedDeparture ?: leg.departure).toEpochSecond()}|${leg.from}"

/**
 * [journey] with the cancelled ride [index] swapped for [ride] (see [replacementRide]). The
 * journey stays the one it was: its id is kept ([Journey.keptId]) while its rides stay these,
 * and so are its handles, so its other rides still get their live times.
 */
fun withReplacementRide(journey: Journey, index: Int, ride: Leg): Journey {
    val legs = journey.legs.toMutableList().also { it[index] = ride }
    // The ride after the cancelled one may have gone on in its vehicle (Leg.stayOnBoard; never
    // joined with it, as cancelled rides are not): the stand-in is another vehicle, so getting
    // from it into that ride is a change to rate (see staysOnBoard), not staying seated.
    val after = (index + 1..legs.lastIndex).firstOrNull { !legs[it].walking }
    if (after != null && legs[after].stayOnBoard && legs[after].tripId != ride.tripId) legs[after] = legs[after].copy(stayOnBoard = false)
    return journey.copy(legs = legs, keptId = KeptJourneyId(journey.id, journeyRideStamp(legs)))
}

/**
 * [fresh], the followed journey as the provider just sent it again (with its cancelled ride),
 * with the stand-in [held] in its place once more; [fresh] itself where [held] is not for this
 * journey, or its ride there is no longer the cancelled one (it goes again, or the trip took
 * another way).
 */
fun withHeldReplacement(fresh: Journey, held: HeldReplacement?): Journey {
    if (held == null || !holdsFor(fresh, held)) return fresh
    return withReplacementRide(fresh, held.index, held.ride)
}

/** True while [held] belongs to [journey]: the cancelled ride it stands in for is still at its place, cancelled. */
fun holdsFor(journey: Journey, held: HeldReplacement): Boolean {
    if (journey.id != held.journeyId) return false
    val leg = journey.legs.getOrNull(held.index) ?: return false
    // Already swapped in: the stand-in itself sits there.
    if (leg.replaces != null && leg.tripId == held.ride.tripId) return true
    return !leg.walking && leg.cancelled && replacedRideKey(leg) == held.cancelledKey
}

/**
 * The stand-in [ride] with the fresh times of its run ([stopovers], the stops of the whole
 * run): the same two stops again; [ride] as it is where they are no longer among them.
 */
fun replacementRideFresh(ride: Leg, stopovers: List<Stopover>): Leg {
    val first = ride.stopovers.firstOrNull() ?: return ride
    val last = ride.stopovers.lastOrNull() ?: return ride
    val planned = first.plannedDeparture ?: ride.plannedDeparture
    val board = stopovers.indices.filter { stopovers[it].name == first.name }
        .minByOrNull { index ->
            val at = stopovers[index].plannedDeparture ?: stopovers[index].departure
            if (at == null || planned == null) 0L else kotlin.math.abs(at.toEpochSecond() - planned.toEpochSecond())
        } ?: return ride
    val alight = (board + 1..stopovers.lastIndex).firstOrNull { stopovers[it].name == last.name } ?: return ride
    val departure = stopovers[board].departure ?: return ride
    val arrival = stopovers[alight].arrival ?: stopovers[alight].departure ?: return ride
    if (!arrival.isAfter(departure)) return ride
    return ride.copy(
        departure = departure,
        arrival = arrival,
        realtime = ride.realtime || stopovers[board].delaySeconds != null,
        stopovers = stopovers.subList(board, alight + 1).toList(),
    )
}
