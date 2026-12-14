package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime

/**
 * A ride that leaves its planned way (a train on a diversion): on board, the own position at
 * the speed of a vehicle more than [DIVERSION_OFF_METERS] off the way of the ride for longer
 * than [DIVERSION_AFTER_MILLIS] makes the ride [DiversionState.diverted]. The traveller stays
 * on board; the times of the ride are uncertain then ("ca."), the vehicle is where the
 * traveller is, and getting off goes by the distance to the stop. Back within
 * [DIVERSION_BACK_METERS] of the way for [DIVERSION_BACK_MILLIS] the ride is on its way again.
 */

/** Farther than this (m) off the way of the ride on board, the vehicle may be on a diversion. */
const val DIVERSION_OFF_METERS = 2_000.0

/** ... once that lasted longer than this (ms). */
const val DIVERSION_AFTER_MILLIS = 3 * 60_000L

/** ... at this speed (m/s, about 25 km/h) or faster: nobody on foot. */
const val DIVERSION_SPEED = 7.0f

/** Back within this (m) of the way ... */
const val DIVERSION_BACK_METERS = 300.0

/** ... for this long (ms), the diversion is over. */
const val DIVERSION_BACK_MILLIS = 60_000L

/** A ride is not followed on a diversion longer than this (min) after its arrival by its times. */
const val DIVERSION_MAX_LATE_MINUTES = 180L

/**
 * Whether a diversion is looked after at all. Off for now: measured against recorded fixes the
 * watch hardly ever starts on a real diversion (the first fix a little off the way ends the
 * ride on board before [DIVERSION_OFF_METERS] is reached), and after a gap (a tunnel) a coarse
 * way that cuts a bend short can look like one. It comes back with a rule measured on real rides.
 */
@Volatile
var diversionWatch = false

/**
 * How the ride [legIndex] of the followed journey stands toward a diversion: off its way since
 * [offSinceMillis] (the first fast fix far off it), [diverted] once that lasted, back near it
 * since [backSinceMillis] (null while away). [leftAlongMeters] is how far along its way the
 * traveller was before leaving it.
 */
data class DiversionState(
    val legIndex: Int,
    val leftAlongMeters: Double,
    val offSinceMillis: Long,
    val diverted: Boolean = false,
    val backSinceMillis: Long? = null,
)

/**
 * The next [DiversionState] of the ride [legIndex] on board, from the one [before] (null for
 * none, or one of another ride) with a position [offMeters] off its way at [speed] (m/s, null
 * unknown) at [atMillis]; [alongMeters] is where on its way the traveller was last. Null while
 * there is nothing to watch: on the way, or far off it without the speed of a vehicle so far.
 */
fun diversionStep(before: DiversionState?, legIndex: Int, alongMeters: Double, offMeters: Double, speed: Float?, atMillis: Long): DiversionState? {
    val known = before?.takeIf { it.legIndex == legIndex }
    if (known?.diverted == true) {
        if (offMeters > DIVERSION_BACK_METERS) return known.copy(backSinceMillis = null)
        val since = known.backSinceMillis ?: atMillis
        return if (atMillis - since >= DIVERSION_BACK_MILLIS) null else known.copy(backSinceMillis = since)
    }
    if (offMeters <= DIVERSION_OFF_METERS) return null
    val fast = speed != null && speed >= DIVERSION_SPEED
    if (known == null) return if (fast) DiversionState(legIndex, alongMeters, atMillis) else null
    return known.copy(diverted = fast && atMillis - known.offSinceMillis > DIVERSION_AFTER_MILLIS)
}

/**
 * The fix of [sample] with the diversion of the ride on board looked after: [fix] is what the
 * ways of the rides say ([matchOnWays]), [prev] the fix before of the same journey.
 * - Far off the way of the ride the traveller was on, the fix carries the watch
 *   ([PositionFix.diversion]) until it lasted;
 * - on a diversion the traveller stays on board that ride ([PositionFix.diverted]): the way to
 *   its end is the straight distance to the stop to get off (so the reminders still come by
 *   distance, see alightEventsByPosition), within [AT_END_METERS] of it it is time to get off;
 * - back on its way, at the stop of a later ride, or long past its arrival, [fix] as it is.
 */
internal fun withDiversion(journey: Journey, sample: PositionSample, now: OffsetDateTime, prev: PositionFix?, fix: PositionFix): PositionFix {
    if (prev == null || !diversionWatch) return fix
    val watched = prev.diversion
    val index = when {
        prev.kind == FixKind.OnRide && !prev.byTimes -> prev.legIndex
        prev.kind == FixKind.Off && watched != null -> watched.legIndex
        else -> return fix
    }
    val leg = journey.plausible().legs.getOrNull(index)?.takeIf { !it.walking && !it.cancelled } ?: return fix
    // A position that says nothing leaves a diversion as it stands.
    if (noEvidence(sample)) return if (prev.diverted) prev else fix
    // At the end of the ride, off it on foot, or on another ride by its way: nothing to watch.
    if (fix.kind != FixKind.Off && (fix.legIndex != index || fix.kind == FixKind.AtEnd || fix.kind == FixKind.Alighted)) return fix
    val way = rideWay(leg)
    if (way.size < 2) return fix
    val off = alongPath(way, sample.spot).second
    val along = watched?.takeIf { it.legIndex == index }?.leftAlongMeters ?: prev.alongMeters
    val state = diversionStep(watched, index, along, off, sample.speed, sample.atMillis) ?: return fix
    if (!state.diverted) return fix.copy(diversion = state)
    if (now.isAfter(leg.arrival.plusMinutes(DIVERSION_MAX_LATE_MINUTES))) return fix
    val end = leg.toPlace?.position ?: way.last()
    val toEnd = PathJoin.meters(end, sample.spot)
    return PositionFix(
        journeyId = journey.id,
        legIndex = index,
        kind = if (toEnd <= AT_END_METERS) FixKind.AtEnd else FixKind.OnRide,
        alongMeters = state.leftAlongMeters,
        metersToEnd = toEnd,
        // Which stop comes next is not known off the way.
        nextStop = -1,
        atMillis = sample.atMillis,
        speed = sample.speed,
        boardMeters = fix.boardMeters,
        diversion = state,
    )
}

/**
 * The arrival of the ride [leg] on a diversion ([PositionFix.diverted]), else null: its live
 * arrival as it is (never before [now]), a guess. Neither the way left nor the speed say more.
 */
internal fun divertedArrival(fix: PositionFix, leg: Leg, now: OffsetDateTime): EtaEstimate? {
    if (!fix.diverted || fix.kind != FixKind.OnRide) return null
    return EtaEstimate(if (leg.arrival.isBefore(now)) now else leg.arrival, standing = false, realtimeUsed = true, realtimeDiscarded = false)
}
