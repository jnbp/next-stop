package io.github.jnbp.nextstop.data

import java.time.Duration
import java.time.OffsetDateTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** On board, a new destination is searched from at most this many of the next stops of the vehicle. */
const val RETARGET_MAX_STOPS = 8

// Searches on their way at the same time, and the pause between two that start.
private const val RETARGET_PARALLEL = 3
private const val RETARGET_STAGGER_MILLIS = 250L

// As many ways from each stop as a search of connections asks for: providers send them by
// departure, so among only a few a quicker one that leaves a little later was missing.
private const val RETARGET_RESULTS = 6

// Getting off one vehicle to board another at the same stop needs at least this many minutes.
private const val RETARGET_CHANGE_MINUTES = 2L

// The mark at the end of a stage whose ride goes on beyond where the followed journey left it.
private const val EXTENDED = "+"

/**
 * Where a followed [journey] can be left at [now] for another destination. On board: the next
 * stops of the vehicle (up to [max]) that come late enough to get off, also beyond the stop
 * where the journey leaves it, as far as its whole run [course] is known; else the end of the
 * ride. Waiting or walking: where the next leg starts, from now on. Once all is done: the end.
 *
 * [timed] is [journey] with its times as the live trip shows them (see shownRideJourney): the
 * points and their times go by it, the legs kept stay those of [journey] with the provider's
 * times. Asked by the provider's arrival alone, a search on a train whose live times lagged
 * minutes behind the position looked for ways only from that later minute on, and the way on
 * the traveller could catch in fact was never among those found.
 */
fun retargetPoints(
    journey: Journey,
    now: OffsetDateTime,
    course: TripCourse?,
    max: Int = RETARGET_MAX_STOPS,
    timed: Journey = journey,
): List<ReplanPoint> {
    val legs = journey.legs
    val times = timed.takeIf { it.legs.size == legs.size } ?: journey
    val index = times.legs.indexOfFirst { it.arrival.isAfter(now) }
    if (index < 0) {
        val end = legs.last().toPlace ?: return emptyList()
        return listOf(ReplanPoint(end.copy(distanceMeters = null), now, legs, false, "end"))
    }
    val leg = legs[index]
    if (!leg.walking && !now.isBefore(times.legs[index].departure)) {
        val limit = now.plusSeconds(GET_OFF_MARGIN_SECONDS)
        val stops = vehicleStops(leg, course)
        // How far the arrival shown is off the provider's: the vehicle's stops ahead move with it.
        val off = Duration.between(leg.arrival, times.legs[index].arrival)
        fun timeAt(position: Int): OffsetDateTime? = stops[position].time?.plus(off)
        val points = (1 until stops.size)
            .filter { position -> stops[position].place != null && timeAt(position)?.isAfter(limit) == true }
            .take(max)
            .map { position ->
                val stop = stops[position]
                val own = position < leg.stopovers.size && leg.stopovers[position].name == stop.name
                ReplanPoint(
                    place = stop.place!!.copy(distanceMeters = null),
                    time = timeAt(position)!!,
                    kept = legs.take(index) + if (own) cutLeg(leg, position) else rideUntil(leg, stops, position, course),
                    cut = true,
                    stage = "ride$index@$position" + if (own) "" else EXTENDED,
                )
            }
        if (points.isNotEmpty()) return points
        val end = leg.toPlace ?: return emptyList()
        return listOf(ReplanPoint(end.copy(distanceMeters = null), times.legs[index].arrival, legs.take(index + 1), false, "ride$index@end"))
    }
    val start = leg.fromPlace ?: legs.getOrNull(index - 1)?.toPlace ?: return emptyList()
    val stage = if (leg.walking) "walk$index" else "wait$index"
    return listOf(ReplanPoint(start.copy(distanceMeters = null), now, legs.take(index), false, stage))
}

/**
 * The stops of the vehicle of [leg] from the stop where it was boarded on: from its whole run
 * [course] where that is known and reaches at least as far as the ride, else the ride's own.
 */
fun vehicleStops(leg: Leg, course: TripCourse?): List<Stopover> {
    val own = leg.stopovers
    val stops = course?.stops ?: return own
    // On a ring the boarding stop comes round more than once: the call at the time of the ride.
    val board = TripMatch.boardIndex(stops, leg)
    if (board < 0 || stops.size - board < own.size) return own
    return stops.drop(board)
}

/** [leg] ridden on to the stop at [position] of [stops] (see [vehicleStops]), beyond where it ended. */
fun rideUntil(leg: Leg, stops: List<Stopover>, position: Int, course: TripCourse?): Leg {
    val stop = stops[position]
    val arrival = stop.arrival ?: stop.departure ?: leg.arrival
    val target = stop.place?.position
    val way = course?.path.orEmpty()
    val start = leg.path.firstOrNull() ?: stops.first().place?.position
    // Where the stops come from the whole run, the way is cut between their own calls on it: on
    // a ring the nearest point to a stop anywhere may lie a lap away (see TripMatch).
    val runStops = course?.stops
    val board = if (runStops != null && way.size >= 2) TripMatch.boardIndex(runStops, leg) else -1
    val fromRun = board >= 0 && runStops != null && runStops.size - board == stops.size
    val cut = if (fromRun && runStops != null) {
        TripMatch.cutBetween(way, runStops.map { it.place?.position }, board, board + position)
    } else {
        null
    }
    val path = if (cut != null) {
        cut
    } else if (way.size >= 2 && start != null && target != null) {
        val from = TripMatch.pathIndex(way, start, 0)
        val to = TripMatch.pathIndex(way, target, from)
        if (to > from) way.subList(from, to + 1) else leg.path + target
    } else if (target != null) {
        leg.path + target
    } else {
        leg.path
    }
    return leg.copy(
        to = stop.name,
        toPlace = stop.place,
        arrival = arrival,
        plannedArrival = stop.plannedArrival ?: stop.delaySeconds?.let { arrival.minusSeconds(it.toLong()) },
        arrivalPlatform = null,
        stopovers = stops.take(position + 1),
        path = path,
    )
}

/** A way to the new destination: leave the followed journey at [point], then take [option]. */
data class RetargetChoice(val point: ReplanPoint, val option: Journey)

/**
 * The best of the [found] journeys, each found from its point: the one that arrives first,
 * then the one with fewer changes, then the one that leaves the followed journey sooner.
 * Journeys that leave before the traveller is there are left out; one that changes from the
 * vehicle on board to another one leaves room for the change.
 *
 * Before that the rules every list of connections goes by: ways whose changes keep the transfer
 * level [comfort] of the search first, tighter ones only where there is no other; a way with a change that can no
 * longer be made (see [reachableAt]) only where there is no other, and none that another one
 * makes pointless (see [withoutClearlyWorse]: no later, no tighter, no more changes).
 */
fun bestRetarget(found: List<Pair<ReplanPoint, List<Journey>>>, comfort: TransferComfort = TransferComfort.VeryRisky): RetargetChoice? {
    val usable = found.flatMap { (point, options) -> options.filter { usable(point, it) }.map { RetargetChoice(point, it) } }
    val possible = usable.filter { reachableAt(it.point.asTimed(), it.option, comfort) }
        .ifEmpty { usable.filter { reachableAt(it.point.asTimed(), it.option, TransferComfort.VeryRisky) } }
        .ifEmpty { usable }
    val whole = possible.map { joinedAtPoint(it.point.asTimed(), it.option) }
    val left = withoutClearlyWorse(whole)
    return possible.filterIndexed { index, _ -> left.any { it === whole[index] } }
        .minWithOrNull(
            compareBy<RetargetChoice> { it.option.arrival }
                .thenBy { it.option.transfers }
                .thenBy { it.point.time },
        )
}

/** This point with the ride kept up to it arriving when the traveller is there ([ReplanPoint.time]), for rating the change there. */
private fun ReplanPoint.asTimed(): ReplanPoint {
    val last = kept.lastOrNull()?.takeIf { onBoard && !it.walking } ?: return this
    return if (last.arrival == time) this else copy(kept = kept.dropLast(1) + last.copy(arrival = time))
}

private fun usable(point: ReplanPoint, option: Journey): Boolean {
    if (option.cancelled || option.legs.isEmpty()) return false
    if (option.departure.isBefore(point.time.minusSeconds(GET_OFF_MARGIN_SECONDS))) return false
    val onBoard = point.kept.lastOrNull()?.takeIf { point.cut }?.tripId
    val first = option.legs.first()
    // Staying on the same vehicle, or a walk first, needs no room; boarding another one there does.
    if (first.walking || onBoard == null || first.tripId == onBoard) return true
    return !first.departure.isBefore(point.time.plusMinutes(RETARGET_CHANGE_MINUTES))
}

/** The followed [journey] up to where [choice] leaves it, then the way it found. */
fun retargeted(journey: Journey, choice: RetargetChoice): Journey {
    val point = choice.point
    if (!point.stage.endsWith(EXTENDED)) return spliceAt(journey, point, choice.option)
    // The ride goes on beyond where the followed journey left it: the head cannot be loaded
    // again as it was, so only the new part keeps its handle for fresh live data.
    val keep = point.kept.size
    return mergeThroughRuns(
        Journey(
            legs = point.kept + choice.option.legs,
            split = JourneySplit(headLegs = keep, headToken = null, tailToken = choice.option.refreshToken, headCut = point.kept.last().to),
            via = splicedVia(journey, keep, choice.option),
        ),
    )
}

/**
 * Searches the way to [target] from every one of [points] at once, a few at a time and a
 * little apart, with [options]; a point whose search fails counts as one with no way.
 */
suspend fun searchRetarget(
    source: TransitSource,
    points: List<ReplanPoint>,
    target: Stop,
    options: SearchOptions,
): RetargetChoice? {
    val gate = Semaphore(RETARGET_PARALLEL)
    val found = coroutineScope {
        points.mapIndexed { index, point ->
            async {
                delay(index * RETARGET_STAGGER_MILLIS)
                gate.withPermit {
                    val journeys = try {
                        source.journeys(from = point.place, to = target, options = options, results = RETARGET_RESULTS, departure = point.time).journeys
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        emptyList()
                    }
                    point to journeys
                }
            }
        }.awaitAll()
    }
    return bestRetarget(found, options.comfort)
}
