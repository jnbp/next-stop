package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import kotlinx.coroutines.flow.MutableStateFlow

/** One position of the device, as the trip companion gets it (see ui/CompanionLocation.kt). */
data class PositionSample(
    val latitude: Double,
    val longitude: Double,
    /** Radius of 68 % confidence in metres; 0 when unknown. */
    val accuracy: Float,
    /** Speed over ground in metres per second; null when the device gives none. */
    val speed: Float?,
    val atMillis: Long,
    /** How old the position was when it came (ms): a cached one in a tunnel is old. */
    val ageMillis: Long = 0L,
) {
    val spot: Pair<Double, Double> get() = latitude to longitude
}

/** Where the traveller is on a followed journey, by position. */
enum class FixKind {
    /** On the vehicle of the ride, away from where it was boarded and short of where to get off. */
    OnRide,

    /** At the stop where the ride is boarded, standing (the vehicle has not left with them). */
    AtBoarding,

    /** At or right before the stop where the ride is left: time to get off. */
    AtEnd,

    /** Moving at the speed of a vehicle toward the stop where the ride is boarded: on board already (boarded earlier). */
    OnBoardEarly,

    /**
     * Got off the ride at its end (an earlier fix was [AtEnd]) and on foot near it, on the way
     * to the next ride or the destination: that ride is over, whatever its live times say.
     */
    Alighted,

    /** Near none of the rides that matter now: the time-based step stands. */
    Off,
}

/**
 * The position of the device matched to a followed journey: the ride [legIndex] (an index of
 * [Journey.legs]) and how it stands there ([kind]). [alongMeters] and [metersToEnd] are measured
 * along the way of that ride, [nextStop] is the index in its [Leg.stopovers] of the next stop
 * ahead (-1 where unknown). [boardMeters] is the straight distance to where the next ride is
 * boarded (for [FixKind.OnBoardEarly], which needs two samples coming closer), [speed] the
 * speed of the sample in m/s.
 */
data class PositionFix(
    val journeyId: String,
    val legIndex: Int,
    val kind: FixKind,
    val alongMeters: Double,
    val metersToEnd: Double,
    val nextStop: Int,
    val atMillis: Long,
    val speed: Float? = null,
    val boardMeters: Double? = null,
    /**
     * #216: on the way of the ride [aheadLeg] beyond its boarding stop at the speed of a vehicle
     * while its live departure is still to come (live times that are wrong): [aheadCount]
     * fixes in a row so far, the latest [aheadAlong] metres along its way. -1 / 0 for none.
     */
    val aheadLeg: Int = -1,
    val aheadAlong: Double = 0.0,
    val aheadCount: Int = 0,
    /**
     * On board ([FixKind.OnRide]) a ride whose live times lag behind the vehicle (#216): boarded
     * before its live departure. Its arrival is estimated from the position (see aheadArrival).
     */
    val aheadOfLive: Boolean = false,
    /**
     * #224: not placed by this position but by the times: the last usable fix had the traveller
     * at the stop of the ride [legIndex], which has left by its times since without a usable fix
     * saying otherwise (see [boardedByTimes]). On board ([FixKind.OnRide]) as its live times go.
     */
    val byTimes: Boolean = false,
    /**
     * Speed alone is thin evidence (a position that jumps in a station hall comes with a speed):
     * [speedCount] fixes in a row so far, each accurate and fast, that speak for being on board
     * the ride [speedLeg] at or before its boarding stop (see [SPEED_FIXES]). -1 / 0 for none.
     */
    val speedLeg: Int = -1,
    val speedCount: Int = 0,
    /**
     * The ride the traveller stood at the boarding stop of ([FixKind.AtBoarding]), kept over
     * fixes off every way since: whoever waited there did not board it at an earlier stop. -1 for none.
     */
    val waitedLeg: Int = -1,
    /**
     * The ride on board off its planned way (see RideDiversion): watched while it lasts, and
     * [diverted] once the vehicle is taken to be on a diversion. Null on the way.
     */
    val diversion: DiversionState? = null,
    /**
     * rv81: the ride the times have under way (left at least [NOT_ON_GRACE_SECONDS] ago) that an
     * accurate fix off its way says the traveller is not on (walking to its station, say), kept
     * over fixes until one places them on it, at its stop or later. -1 for none.
     */
    val notOnLeg: Int = -1,
    /** rv81: an accurate, fresh fix off the ways of every ride (kind [FixKind.Off]): the traveller is somewhere else. */
    val offWays: Boolean = false,
    /** rv81: such fixes in a row while the ride [offLeg] is under way by its times (see [NOT_ON_FIXES]). */
    val offLeg: Int = -1,
    val offCount: Int = 0,
    /** rv81: not a position but the traveller's own word (see TripProgressPin); null for a real fix. */
    val pinned: ProgressKind? = null,
    /** rv81: counts up when the traveller's word changes, so the screens that collect the fix compose anew; means nothing else. */
    val pinStamp: Int = 0,
    /** rv81: on board ([FixKind.OnRide]) by the times alone: near the ride's way, not moving with it, not seen on it before. */
    val timesOnly: Boolean = false,
    /** Which ride [legIndex] is and where it is left, so the fix goes along to another plan with it (see [carriedFix]); null for none. */
    val ride: FixRide? = null,
) {
    /** On board a ride that left its planned way (a diversion): its times are uncertain. */
    val diverted: Boolean get() = diversion?.diverted == true && legIndex == diversion.legIndex
}

/**
 * The latest position of the device on the followed trip, for every place that shows its next
 * step ([io.github.jnbp.nextstop.ui.tripStep] reads it). Only set while the trip companion runs
 * with "Standort im Begleiter nutzen" on; a fix older than [FIX_MAX_AGE_MILLIS] is not used, so
 * a position that stopped coming hands the step back to the times.
 */
object CompanionPosition {
    /** The latest fix; null without one. */
    val fix = MutableStateFlow<PositionFix?>(null)

    /**
     * The fix for [journey] at [nowMillis], when it belongs to it and is fresh. Where the last
     * usable fix had the traveller at the stop of a ride that has left by its times since, the
     * ride on board by the times ([boardedByTimes], #224); where it had them on foot to or at the
     * stop of a ride not left yet, that fix for a while ([heldOnFoot]): no position is no
     * evidence that they went elsewhere.
     */
    fun fixFor(journey: Journey, nowMillis: Long = System.currentTimeMillis()): PositionFix? {
        // rv81: the traveller's own word wins until the position confirms a later step (see TripProgressPin).
        val pin = TripProgressPin.pin.value ?: return detectedFor(journey, nowMillis)
        val real = detectedFor(journey, nowMillis)
        if (pinExpired(pin, journey, nowMillis) || confirmsLater(real, pin)) {
            if (pin.journeyId == journey.id) TripProgressPin.clear()
            return real
        }
        return pinnedFix(journey, pin, real, nowMillis)
    }

    /** The latest fix, whatever its age, where it is of [journey] or goes along to it with its ride (see [carriedFix]). */
    fun carried(journey: Journey): PositionFix? = fix.value?.let { carriedFix(it, journey) }

    /** The fix for [journey] by detection alone, without the traveller's pin (see [fixFor]). */
    private fun detectedFor(journey: Journey, nowMillis: Long): PositionFix? {
        val current = carried(journey) ?: return null
        if (current.atMillis - nowMillis > FIX_MAX_AGE_MILLIS) return null
        boardedByTimes(journey, current, nowMillis)?.let { return it }
        // On board, a fix holds longer: a tunnel or a train standing before the station leaves
        // the ride on board for a while, not ended by the clock at once (#170).
        val onBoard = current.kind == FixKind.OnRide || current.kind == FixKind.OnBoardEarly
        val maxAge = if (onBoard) ON_BOARD_FIX_MAX_AGE_MILLIS else FIX_MAX_AGE_MILLIS
        if (nowMillis - current.atMillis > maxAge) return current.takeIf { heldOnFoot(journey, it, nowMillis) }
        return current
    }

    /**
     * rv81: the latest position of the device that says where the traveller is (accurate and
     * fresh, see [noEvidence]), for the map's walk under way; null for none. In memory only.
     */
    @Volatile
    var spot: PositionSample? = null

    /** [spot] where it is at most [FIX_MAX_AGE_MILLIS] old at [nowMillis]. */
    fun freshSpot(nowMillis: Long = System.currentTimeMillis()): Pair<Double, Double>? =
        spot?.takeIf { nowMillis - it.atMillis in 0..FIX_MAX_AGE_MILLIS }?.spot

    fun clear() {
        fix.value = null
        spot = null
    }
}

/** The ride of a fix, as the traveller's own word keeps it ([PinRide]), and the stop it is left at ([end], by [stationNameKey]). */
data class FixRide(val ride: PinRide, val end: String)

/** The [FixRide] of [leg]. */
fun fixRideOf(leg: Leg): FixRide = FixRide(pinRideOf(leg), stationNameKey(leg.toPlace?.name ?: leg.to))

/**
 * [fix] for [journey]: as it is on its own journey. On another one (another way on was taken, a
 * new destination) the traveller still sits in the same vehicle, or stands at the same stop:
 * the same fix on the leg of [journey] that is that ride, boarded at the same stop; the way
 * left and the next stop by that leg, which may end elsewhere. Null where [journey] does not
 * ride it. Without this every change of plan threw the position away until the next one came,
 * and what the row of positions before had shown (live times lagging behind) for good.
 */
fun carriedFix(fix: PositionFix, journey: Journey): PositionFix? {
    if (fix.journeyId == journey.id) return fix
    val known = fix.ride ?: return null
    if (fix.kind == FixKind.Off) return null
    val index = journey.legs.indices.firstOrNull { rideMatches(known.ride, journey.legs[it]) } ?: return null
    val leg = journey.legs[index]
    if (leg.cancelled || stationNameKey(leg.fromPlace?.name ?: leg.from) != known.ride.from) return null
    val moved = PositionFix(
        journeyId = journey.id,
        legIndex = index,
        kind = fix.kind,
        alongMeters = fix.alongMeters,
        metersToEnd = fix.metersToEnd,
        nextStop = fix.nextStop,
        atMillis = fix.atMillis,
        speed = fix.speed,
        aheadOfLive = fix.aheadOfLive,
        byTimes = fix.byTimes,
        diversion = fix.diversion?.takeIf { it.legIndex == fix.legIndex }?.copy(legIndex = index),
        pinStamp = fix.pinStamp,
        timesOnly = fix.timesOnly,
        ride = fixRideOf(leg),
    )
    if (moved.ride?.end == known.end) return moved.copy(boardMeters = if (fix.kind == FixKind.OnBoardEarly) fix.boardMeters else null)
    // Left at another stop: the way is measured anew. Off that ride already, it would be another ride altogether.
    if (fix.kind == FixKind.Alighted) return null
    val way = rideWay(leg)
    if (way.size < 2) return null
    val toEnd = wayMeters(way) - fix.alongMeters
    if (toEnd < -AT_END_METERS) return null
    return moved.copy(
        kind = if (fix.kind == FixKind.AtEnd && toEnd > AT_END_METERS) FixKind.OnRide else fix.kind,
        metersToEnd = toEnd.coerceAtLeast(0.0),
        nextStop = nextStopIndex(leg, way, fix.alongMeters),
    )
}

// A position less accurate than this (m) is no evidence of where the traveller is (#224) ...
const val POOR_ACCURACY_METERS = 50f

// ... nor one older than this (ms) when it comes: a cached one, as in a tunnel.
const val POOR_AGE_MILLIS = 60_000L

// The vehicle is taken to have left with the traveller this long (s) after its departure by its
// times, when no usable fix came since (a fix every 15 s would have said otherwise) ...
const val BOARDED_GRACE_SECONDS = 45L

// ... where the last usable fix was at its stop at most this long (min) before that departure ...
const val BOARDED_FIX_WINDOW_MINUTES = 15L

// ... or on foot from the ride before within this distance (m) of where it is boarded.
const val BOARDED_NEAR_METERS = 300.0

// On foot to (or at the stop of) a ride not left yet, the last fix holds this long (ms) at most.
const val ON_FOOT_HOLD_MILLIS = 15 * 60_000L

/**
 * True when [sample] says nothing about where the traveller is (#224): older than
 * [POOR_AGE_MILLIS], or less accurate than [POOR_ACCURACY_METERS] without the speed of a
 * vehicle (a cell or Wi-Fi fix underground). An accuracy of 0 is unknown and counts.
 */
fun noEvidence(sample: PositionSample): Boolean =
    sample.ageMillis > POOR_AGE_MILLIS ||
        (sample.accuracy > POOR_ACCURACY_METERS && (sample.speed == null || sample.speed < RIDING_SPEED))

/** The ride [last] has the traveller waiting for (or walking to, near its stop); null for none. */
private fun boardingRideOf(legs: List<Leg>, last: PositionFix): Int? = when (last.kind) {
    FixKind.AtBoarding -> last.legIndex
    FixKind.OnRide -> last.legIndex.takeIf { last.byTimes }
    FixKind.Alighted -> legs.indices.firstOrNull { it > last.legIndex && !legs[it].walking }
        ?.takeIf { (last.boardMeters ?: Double.MAX_VALUE) <= BOARDED_NEAR_METERS }
    else -> null
}?.takeIf { it in legs.indices && !legs[it].walking && !legs[it].cancelled }

/**
 * #224: the ride the traveller is on by the times, from the last usable fix [last] at [nowMillis]:
 * that fix had them at the stop where the ride is boarded (or on foot near it, from the ride
 * before) at most [BOARDED_FIX_WINDOW_MINUTES] before its departure, and its departure by its
 * (live, plausible) times passed [BOARDED_GRACE_SECONDS] ago with no usable fix since; or [last]
 * is such a ride already ([PositionFix.byTimes]). Until its arrival. Underground the position
 * stays at the platform while the live times follow the train: the times win then, until a
 * usable fix comes. Null where none applies. The fix is of kind [FixKind.OnRide] with
 * [PositionFix.byTimes], the next stop and the way by the times.
 */
fun boardedByTimes(journey: Journey, last: PositionFix, nowMillis: Long): PositionFix? {
    if (last.journeyId != journey.id) return null
    if (last.kind != FixKind.AtBoarding && last.kind != FixKind.Alighted && !(last.kind == FixKind.OnRide && last.byTimes)) return null
    val legs = journey.plausible().legs
    val index = boardingRideOf(legs, last) ?: return null
    val leg = legs[index]
    val departure = leg.departure.toInstant().toEpochMilli()
    if (nowMillis < departure + BOARDED_GRACE_SECONDS * 1000) return null
    if (nowMillis >= leg.arrival.toInstant().toEpochMilli()) return null
    if (!last.byTimes) {
        if (last.atMillis >= departure) return null
        if (last.atMillis < departure - BOARDED_FIX_WINDOW_MINUTES * 60_000) return null
    }
    // Where the times put the vehicle: the next stop ahead and the way to the end from the one before.
    val stops = leg.stopovers
    val nextStop = stops.indices.firstOrNull { it > 0 && (stops[it].arrival ?: stops[it].departure)?.toInstant()?.toEpochMilli()?.let { at -> at > nowMillis } == true }
        ?: if (stops.isEmpty()) -1 else stops.lastIndex
    val way = rideWay(leg)
    val total = wayMeters(way)
    val along = stops.getOrNull(nextStop - 1)?.place?.position?.takeIf { way.size >= 2 }?.let { alongPath(way, it).first } ?: 0.0
    return PositionFix(
        journeyId = journey.id,
        legIndex = index,
        kind = FixKind.OnRide,
        alongMeters = along,
        metersToEnd = (total - along).coerceAtLeast(0.0),
        nextStop = nextStop,
        atMillis = last.atMillis,
        byTimes = true,
    )
}

/**
 * True when the fix [last], too old to be fresh, still stands at [nowMillis]: the traveller at
 * the stop of a ride, or on foot from the ride before toward it, which has not left yet by its
 * times ([BOARDED_GRACE_SECONDS] after its departure at the latest), for [ON_FOOT_HOLD_MILLIS]
 * at most. Without a usable fix since, nothing says they went elsewhere (#224: underground, the
 * times alone took the bus of a wrong delay for the ride under way).
 */
fun heldOnFoot(journey: Journey, last: PositionFix, nowMillis: Long): Boolean {
    if (last.kind != FixKind.AtBoarding && last.kind != FixKind.Alighted) return false
    if (nowMillis - last.atMillis > ON_FOOT_HOLD_MILLIS) return false
    val legs = journey.plausible().legs
    val index = when (last.kind) {
        FixKind.AtBoarding -> last.legIndex
        else -> legs.indices.firstOrNull { it > last.legIndex && !legs[it].walking }
    } ?: return false
    val leg = legs.getOrNull(index)?.takeIf { !it.walking && !it.cancelled } ?: return false
    return nowMillis < leg.departure.toInstant().toEpochMilli() + BOARDED_GRACE_SECONDS * 1000
}

// rv81: a ride is taken as left without the traveller by an accurate fix off its way this long (s) after its departure at the earliest.
const val NOT_ON_GRACE_SECONDS = 30L

// rv81: after an accurate fix off every way, the times alone put nobody on a ride within this long (ms).
const val OFF_WAYS_HOLD_MILLIS = 180_000L

/**
 * This fix with [PositionFix.notOnLeg] and [PositionFix.offWays] (rv81): a fix that places the
 * traveller on a ride, at its stop or later than the ride kept clears it; [NOT_ON_FIXES] accurate,
 * fresh fixes in a row of kind [FixKind.Off] on foot or still set it to the ride the times have
 * under way ([riding], left [NOT_ON_GRACE_SECONDS] ago at least, its way known by more than its
 * two ends, so a bus drawn as a straight line is never taken as left by a position off that
 * line), unless an earlier one is kept from [prev]. One stray fix says nothing.
 */
internal fun PositionFix.withNotOn(legs: List<Leg>, riding: Int?, prev: PositionFix?, sample: PositionSample, now: OffsetDateTime): PositionFix {
    val kept = prev?.takeIf { it.journeyId == journeyId }?.notOnLeg ?: -1
    val evidence = !noEvidence(sample) && sample.accuracy <= POOR_ACCURACY_METERS
    val still = sample.speed == null || sample.speed < 3.0f
    val off = kind == FixKind.Off && evidence && still
    // Off the way of the ride under way, left a while ago, its way known by more than its two ends.
    val offRide = riding?.takeIf {
        off && it in legs.indices && !now.isBefore(legs[it].departure.plusSeconds(NOT_ON_GRACE_SECONDS)) && rideWay(legs[it]).size >= 3
    }
    val count = when {
        offRide == null -> 0
        prev != null && prev.journeyId == journeyId && prev.offLeg == offRide && sample.atMillis - prev.atMillis in 1..NOT_ON_GAP_MILLIS -> prev.offCount + 1
        else -> 1
    }
    val notOn = when {
        kind != FixKind.Off && legIndex >= 0 && kept >= 0 && legIndex >= kept -> -1
        kept >= 0 -> kept
        offRide != null && count >= NOT_ON_FIXES -> offRide
        else -> -1
    }
    val offLeg = offRide ?: -1
    if (notOn == notOnLeg && off == offWays && offLeg == this.offLeg && count == offCount) return this
    return copy(notOnLeg = notOn, offWays = off, offLeg = offLeg, offCount = count)
}

// rv81: accurate fixes in a row, on foot or still, off the way of a ride under way, that take it as gone without the traveller ...
const val NOT_ON_FIXES = 3

// ... each no more than this (ms) after the one before.
private const val NOT_ON_GAP_MILLIS = 90_000L

/** A fix older than this is not used any more. */
const val FIX_MAX_AGE_MILLIS = 90_000L

/** A fix on board is used this long (see CompanionPosition.fixFor). */
const val ON_BOARD_FIX_MAX_AGE_MILLIS = 180_000L

// Within this many metres of the start of a ride's way the traveller is still at its stop.
const val AT_STOP_METERS = 150.0

// Within this many metres of the end of a ride's way the traveller is at the stop to get off.
const val AT_END_METERS = 150.0

// A position counts as on a way within this distance of it at the least and at the most,
// widened by the accuracy of the position in between.
private const val NEAR_MIN_METERS = 60.0
private const val NEAR_MAX_METERS = 220.0

// Faster than this (m/s, 10.8 km/h) a traveller is not walking.
private const val RIDING_SPEED = 3.0f

// Faster than this (m/s, about 25 km/h) a traveller is in a vehicle, not on a bike.
private const val VEHICLE_SPEED = 7.0f

/** Below this (m/s) a traveller stands still. */
const val STANDING_SPEED = 1.5f

// After getting off, a position on foot within this distance of the end of the ride counts as walking on from it.
private const val ALIGHTED_MAX_METERS = 1_000.0

// An early boarding is only looked for this long before the departure of the ride.
private const val EARLY_WINDOW_MINUTES = 30L

// ... and within this distance of its boarding stop.
private const val EARLY_MAX_METERS = 15_000.0

// ... and only when the traveller gets to the boarding stop at most this long before the ride
// leaves there: a vehicle stands at a station a few minutes, not half an hour. Arriving much
// earlier, the traveller comes on another vehicle and changes there (#88: ICE 621 from the
// airport into Frankfurt Hbf 25 minutes before the ICE to Berlin).
private const val EARLY_DWELL_MINUTES = 8L

// A ride is not boarded away from its start more than this before its (live) departure.
private const val DEPART_GRACE_MINUTES = 2L

// Past its live arrival a ride still counts as ridden by position this long at most (#170) ...
const val OVERDUE_ON_BOARD_MINUTES = 30L

// ... and only more than this far (m, along the way) before its end ...
private const val OVERDUE_MIN_TO_END_METERS = 300.0

// ... and not within this distance of a stop on its way: standing at a station is ambiguous.
private const val OVERDUE_STOP_METERS = 250.0

// Moving this far (m) back along a ride's way from the fix before: going the other way.
private const val BACKWARD_METERS = 300.0

// #216: on a ride before its live departure, the traveller is on board once this many fixes in
// a row ([AHEAD_FIXES]) follow its way away from the boarding stop: beyond it by this much (m,
// along the way) or past the next stop ...
const val AHEAD_MIN_METERS = 300.0

// ... at the speed of a vehicle (m/s, 15 km/h), by the device or by the way made between fixes ...
const val AHEAD_SPEED = 4.2f

// ... each fix this much (m) further along than the one before ...
private const val AHEAD_STEP_METERS = 20.0

// ... no more than this (ms) apart.
private const val AHEAD_GAP_MILLIS = 90_000L

/** Fixes in a row that put the traveller on a ride ahead of its live departure (#216). */
const val AHEAD_FIXES = 3

/**
 * Fixes in a row, each no less accurate than [POOR_ACCURACY_METERS] and fast, that put the
 * traveller on board by their speed alone: at the boarding stop of a ride, or toward it on its
 * vehicle (boarded earlier). One fast sample is what a position jumping about a station gives.
 */
const val SPEED_FIXES = 3

// ... no more than this (ms) apart.
private const val SPEED_GAP_MILLIS = 90_000L

/**
 * At its boarding stop, speed alone puts nobody on a ride earlier than this (s) before its
 * departure by its times (live where known, else the timetable): the vehicle does not leave
 * before. Away from the stop along its way the same holds for whoever waited there.
 */
const val SPEED_BEFORE_DEPARTURE_SECONDS = 30L

/**
 * How many fixes in a row (this one included) speak for being on board by speed alone, with
 * [before] the count of the fix before for the same ride (0 for none or one too long ago):
 * one that does not qualify starts the row again.
 */
internal fun speedFixes(before: Int, qualifies: Boolean): Int = if (qualifies) before + 1 else 0

// Of two ways about as near, the one of the ride the traveller was on wins within this (m).
private const val STICKY_WAY_METERS = 40.0

/**
 * #216: how many fixes in a row (this one included) follow the way of [leg] like its vehicle,
 * with [sample] [along] metres along [way] and [track] the fix before when it tracked the same
 * ride ([PositionFix.aheadLeg]); 0 for a fix beyond the stop not at the speed of a vehicle (it
 * still lets the next one measure the way made), -1 while within [AHEAD_MIN_METERS] of the
 * boarding stop and short of the next stop: standing at the stop is no evidence. A fix that
 * stands or moves little keeps the count; one far back, or long after the one before, starts
 * it again.
 */
internal fun aheadCount(leg: Leg, way: List<Pair<Double, Double>>, along: Double, sample: PositionSample, track: PositionFix?): Int {
    val past = along >= AHEAD_MIN_METERS || nextStopIndex(leg, way, along) >= 2
    if (!past) return -1
    val gap = track?.let { sample.atMillis - it.atMillis }
    val before = track?.takeIf { gap != null && gap in 1..AHEAD_GAP_MILLIS }
    val rate = before?.let { (along - it.aheadAlong) / (gap!! / 1000.0) }
    val fast = (sample.speed ?: 0f) >= AHEAD_SPEED || (rate != null && rate >= AHEAD_SPEED)
    if (before == null || along < before.aheadAlong - BACKWARD_METERS) return if (fast) 1 else 0
    val forward = along - before.aheadAlong >= AHEAD_STEP_METERS
    return if (fast && forward) before.aheadCount + 1 else before.aheadCount
}

/** True when [along] metres on [way] lie within [OVERDUE_STOP_METERS] of a stop of [leg] with a position. */
private fun nearStopOnWay(leg: Leg, way: List<Pair<Double, Double>>, along: Double): Boolean =
    leg.stopovers.any { stop ->
        val spot = stop.place?.position ?: return@any false
        kotlin.math.abs(alongPath(way, spot).first - along) <= OVERDUE_STOP_METERS
    }

/** The length of [path] in metres. */
fun wayMeters(path: List<Pair<Double, Double>>): Double {
    var sum = 0.0
    for (i in 1 until path.size) sum += PathJoin.meters(path[i - 1], path[i])
    return sum
}

/** How far along [path] (metres from its start) the point nearest to [spot] lies, and how far off the way [spot] is. */
fun alongPath(path: List<Pair<Double, Double>>, spot: Pair<Double, Double>): Pair<Double, Double> {
    val hit = PathJoin.nearest(path, spot)
    var along = 0.0
    for (i in 1..hit.index) along += PathJoin.meters(path[i - 1], path[i])
    if (hit.index < path.lastIndex) along += PathJoin.meters(path[hit.index], hit.point)
    return along to hit.meters
}

// A stretch between two points of a way at least this long (m) is a straight line for a real way ...
private const val COARSE_STRETCH_METERS = 1_000.0

// ... that bows out from it by up to this share of its length, and this far (m) at most.
private const val COARSE_BOW_SHARE = 0.25
private const val COARSE_MAX_METERS = 1_500.0

/**
 * How far (m) the real way may run beside [way] at [spot]: 0 where its points lie close
 * together, a share of the stretch between two of them where that is long.
 */
internal fun coarseWayReach(way: List<Pair<Double, Double>>, spot: Pair<Double, Double>): Double {
    if (way.size < 2) return 0.0
    val index = PathJoin.nearest(way, spot).index.coerceAtMost(way.size - 2)
    val stretch = PathJoin.meters(way[index], way[index + 1])
    return if (stretch < COARSE_STRETCH_METERS) 0.0 else minOf(stretch * COARSE_BOW_SHARE, COARSE_MAX_METERS)
}

// Two positions this far apart in time (ms) tell a speed ...
private val IMPLIED_SPEED_GAP_MILLIS = 5_000L..90_000L

// ... where each is this accurate (m) at least and the way between them more than twice what both may be off ...
private const val IMPLIED_SPEED_ACCURACY = 150f

// ... and no faster than any train (m/s): a position that jumped is no ride.
private const val IMPLIED_SPEED_MAX = 95.0

/**
 * [this] position with the speed the way from [before] tells, where the device gave none: a fix
 * from Wi-Fi and cells comes without a speed, and a traveller on a train whose every position
 * said nothing of moving was never seen boarding it. Itself where it has a speed or the two
 * positions do not tell one.
 */
fun PositionSample.withImpliedSpeed(before: PositionSample?): PositionSample {
    if (speed != null || before == null) return this
    val millis = (atMillis - ageMillis) - (before.atMillis - before.ageMillis)
    if (millis !in IMPLIED_SPEED_GAP_MILLIS || ageMillis > POOR_AGE_MILLIS || before.ageMillis > POOR_AGE_MILLIS) return this
    if (accuracy !in 1f..IMPLIED_SPEED_ACCURACY || before.accuracy !in 1f..IMPLIED_SPEED_ACCURACY) return this
    val meters = PathJoin.meters(before.spot, spot)
    if (meters <= 2.0 * (accuracy + before.accuracy)) return this
    val implied = meters / (millis / 1000.0)
    return if (implied > IMPLIED_SPEED_MAX) this else copy(speed = implied.toFloat())
}

/** The way of [leg] to match a position to: its path, else the line through the stops it calls at. */
fun rideWay(leg: Leg): List<Pair<Double, Double>> {
    if (leg.path.size >= 2) return leg.path
    val stops = leg.stopovers.mapNotNull { it.place?.position }
    if (stops.size >= 2) return stops
    return listOfNotNull(leg.fromPlace?.position, leg.toPlace?.position).takeIf { it.size == 2 }.orEmpty()
}

/**
 * The index in [leg]'s stops of the next stop ahead of [along] metres on [way]; -1 where its
 * stops have no positions. A stop counts as passed once the position is 30 m beyond it.
 */
fun nextStopIndex(leg: Leg, way: List<Pair<Double, Double>>, along: Double): Int {
    val stops = leg.stopovers
    if (stops.isEmpty() || way.size < 2) return -1
    var known = false
    for (index in stops.indices) {
        val spot = stops[index].place?.position ?: continue
        known = true
        if (alongPath(way, spot).first > along + 30.0) return index
    }
    return if (known) stops.lastIndex else -1
}

/**
 * Matches [sample] to [journey] at [now]: which ride the traveller is on, at the stop of, or
 * near the end of. Only the rides that matter at this time are looked at: the one the times
 * say is under way, the next one, the one before it, and the one of [previous]. A position on
 * the way of a ride but away from its stops counts as on board only at the speed of a vehicle,
 * when the times say it is under way, or when [previous] already had the traveller on it (a
 * train standing at a station between). The times count only where the position does not
 * speak against them: not after the traveller was seen waiting at its stop (then the vehicle
 * has to be seen moving), and not after the traveller got off it. At a stop, moving on
 * board takes the speed of a vehicle or an earlier fix on board, never the time alone.
 * Waiting at the stop of a later ride wins over the end of an earlier one once the traveller
 * was at that end (or is nearer the later stop), and over a ride that only the times call
 * under way. A ride is never boarded away from its start before its live departure, unless
 * [AHEAD_FIXES] fixes in a row follow its way like its vehicle once its timetable time has come
 * (live times that lag behind, #216; see [aheadCount]): then on board ahead of the live times.
 * On foot near the end of the ride just left: [FixKind.Alighted]. Returns a fix of
 * kind [FixKind.Off] where nothing matches (it still carries the distance to the next
 * boarding stop).
 */
fun matchPosition(journey: Journey, sample: PositionSample, now: OffsetDateTime, previous: PositionFix?): PositionFix =
    withDiversion(journey, sample, now, previous?.takeIf { it.journeyId == journey.id }, matchOnWays(journey, sample, now, previous))

/** [matchPosition] by the ways of the rides alone, before a diversion is looked after (see [withDiversion]). */
internal fun matchOnWays(journey: Journey, sample: PositionSample, now: OffsetDateTime, previous: PositionFix?): PositionFix {
    val legs = journey.plausible().legs
    val rides = legs.indices.filter { !legs[it].walking && !legs[it].cancelled }
    val riding = rides.firstOrNull { !now.isBefore(legs[it].departure) && now.isBefore(legs[it].arrival) }
    val upcoming = rides.firstOrNull { legs[it].departure.isAfter(now) }
    val beforeUpcoming = upcoming?.let { u -> rides.lastOrNull { it < u } }
    val prev = previous?.takeIf { it.journeyId == journey.id }
    // A position that says nothing (old, or vague and still, as underground) changes nothing of
    // a wait or a walk to the next ride: the last usable fix stands (#224, see fixFor).
    // (It ends a row of fast fixes all the same.)
    if (prev != null && noEvidence(sample) && (prev.kind == FixKind.AtBoarding || prev.kind == FixKind.Alighted)) {
        return if (prev.speedCount == 0) prev else prev.copy(speedLeg = -1, speedCount = 0)
    }
    // On board by the times since the last usable fix (#224): the ride is the one the traveller was on.
    val boarded = prev?.let { boardedByTimes(journey, it, sample.atMillis) }
    // The ride the traveller got off, by the fixes before: the times no longer count for it.
    val leftRide = prev?.takeIf { it.kind == FixKind.AtEnd || it.kind == FixKind.Alighted }?.legIndex
    val candidates = linkedSetOf<Int>().apply {
        riding?.let { add(it) }
        // The ride after it as well: a late ride by its live times may already lie behind the traveller.
        riding?.let { r -> rides.firstOrNull { it > r }?.let { add(it) } }
        prev?.legIndex?.takeIf { it in rides && it >= 0 }?.let { add(it) }
        boarded?.let { add(it.legIndex) }
        // After getting off: the ride after it, wherever the times are.
        leftRide?.let { left -> rides.firstOrNull { it > left }?.let { add(it) } }
        beforeUpcoming?.let { add(it) }
        upcoming?.let { add(it) }
        if (riding == null && upcoming == null) rides.lastOrNull()?.let { add(it) }
    }
    val speed = sample.speed
    val near = (sample.accuracy * 1.5).coerceIn(NEAR_MIN_METERS, NEAR_MAX_METERS)
    val moving = speed != null && speed >= RIDING_SPEED
    // Every ride the position matches, with how far off its way and whether only the times put it there.
    class Match(val fix: PositionFix, val off: Double, val byTimesOnly: Boolean, val timeSaysOn: Boolean, val wasOn: Boolean = false)
    val matches = mutableListOf<Match>()
    // A ride followed ahead of its live departure (#216), kept on the fix returned: (leg, along, count).
    var aheadSeen: Triple<Int, Double, Int>? = null
    // Fast, accurate fixes in a row per ride, for boarding by speed alone ([SPEED_FIXES]).
    val accurate = sample.accuracy <= POOR_ACCURACY_METERS
    val speedSeen = mutableMapOf<Int, Int>()
    fun speedRow(index: Int, qualifies: Boolean): Int {
        val before = prev?.takeIf { it.speedLeg == index && sample.atMillis - it.atMillis in 1..SPEED_GAP_MILLIS }?.speedCount ?: 0
        return speedFixes(before, qualifies).also { speedSeen[index] = it }
    }
    fun PositionFix.tracked(): PositionFix {
        val ahead = (aheadSeen?.let { (leg, along, count) -> copy(aheadLeg = leg, aheadAlong = along, aheadCount = count) } ?: this)
            .withNotOn(legs, riding, prev, sample, now)
        val row = speedSeen[legIndex]?.let { legIndex to it } ?: speedSeen.maxByOrNull { it.value }?.toPair()
        val waited = when (kind) {
            FixKind.AtBoarding -> legIndex
            FixKind.Off -> prev?.waitedLeg ?: -1
            else -> -1
        }
        return if (row == null && waited == -1) ahead else ahead.copy(speedLeg = row?.first ?: -1, speedCount = row?.second ?: 0, waitedLeg = waited)
    }
    for (index in candidates) {
        val leg = legs[index]
        val way = rideWay(leg)
        if (way.size < 2) continue
        val (along, off) = alongPath(way, sample.spot)
        if (off > near) {
            // A way of few, far points (a feed without exact shapes) runs beside the rails by more
            // than any position is off: riding as the times say, the vehicle counts as on it.
            val fast = speed != null && speed >= VEHICLE_SPEED && sample.accuracy <= POOR_ACCURACY_METERS
            val onIt = prev != null && prev.legIndex == index && prev.kind == FixKind.OnRide
            if (index != riding || !(fast || onIt) || off > coarseWayReach(way, sample.spot)) continue
        }
        val total = wayMeters(way)
        val toEnd = (total - along).coerceAtLeast(0.0)
        val onBefore = prev != null && prev.legIndex == index && (prev.kind == FixKind.OnRide || prev.kind == FixKind.OnBoardEarly)
        val wasOn = onBefore || boarded?.legIndex == index
        val waited = prev != null && prev.legIndex == index && prev.kind == FixKind.AtBoarding && boarded == null
        val left = leftRide != null && index <= leftRide
        val timeSaysOn = index == riding
        // The times alone put the traveller on board only where the position does not speak against it.
        // rv81: nor right after an accurate fix off every way (on foot beside the line, walking to
        // its station), nor on a ride an accurate fix had them off after it left (see notOnLeg).
        val seenElsewhere = prev != null && !moving && (
            prev.notOnLeg == index || (prev.offWays && sample.atMillis - prev.atMillis in 0..OFF_WAYS_HOLD_MILLIS)
            )
        val trustTimes = timeSaysOn && !waited && !left && !seenElsewhere
        // Away from its start on a ride that has not left yet: impossible, whatever way lies
        // nearest (#170: the next ride leaves the station back along the same track) ...
        // (Whoever stood waiting at its stop is not carried off by a fast sample before it leaves.)
        val stoodHere = waited || prev?.waitedLeg == index && !wasOn
        val beforeLive = along > AT_STOP_METERS &&
            leg.departure.isAfter(if (stoodHere) now.plusSeconds(SPEED_BEFORE_DEPARTURE_SECONDS) else now.plusMinutes(DEPART_GRACE_MINUTES))
        // ... unless the traveller is on it already, ahead of live times that lag behind ...
        val keptAhead = wasOn && prev?.aheadOfLive == true
        var boardedAhead = false
        if (beforeLive && !keptAhead) {
            // ... or follows its way like its vehicle for some fixes, its timetable time come
            // (#216: the live times said +11 for a bus on time, and kept the traveller "waiting").
            val planned = leg.plannedDeparture ?: leg.departure
            val due = !planned.isAfter(now.plusMinutes(DEPART_GRACE_MINUTES)) || leg.plannedDeparture == null
            val count = if (due) aheadCount(leg, way, along, sample, prev?.takeIf { it.aheadLeg == index }) else -1
            if (count >= 0) aheadSeen = Triple(index, along, count)
            if (count < AHEAD_FIXES) continue
            boardedAhead = true
        }
        // Moving back toward its start on the ride the fix before put the traveller on: the
        // other way along a shared track, not this ride.
        if (onBefore && moving && prev != null && along < prev.alongMeters - BACKWARD_METERS) continue
        // Past its live arrival, on its way well before its end and not at a stop on it: still on
        // the vehicle, late or standing on the track before the station (#170), for a while.
        val overdue = !left && !leg.arrival.isAfter(now) && now.isBefore(leg.arrival.plusMinutes(OVERDUE_ON_BOARD_MINUTES)) &&
            toEnd > OVERDUE_MIN_TO_END_METERS && !nearStopOnWay(leg, way, along)
        val kind = when {
            toEnd <= AT_END_METERS && along > AT_STOP_METERS -> if (left && !moving) FixKind.Alighted else FixKind.AtEnd
            along <= AT_STOP_METERS && (speed == null || speed < STANDING_SPEED) -> FixKind.AtBoarding
            // At the stop, not on board before: speed alone needs fixes in a row, and the departure near.
            along <= AT_STOP_METERS -> when {
                wasOn -> FixKind.OnRide
                speedRow(index, moving && accurate) >= SPEED_FIXES &&
                    !leg.departure.isAfter(now.plusSeconds(SPEED_BEFORE_DEPARTURE_SECONDS)) -> FixKind.OnRide
                else -> FixKind.AtBoarding
            }
            moving || wasOn || trustTimes || overdue || boardedAhead -> FixKind.OnRide
            else -> null
        } ?: continue
        matches.add(
            Match(
                PositionFix(
                    journeyId = journey.id,
                    legIndex = index,
                    kind = kind,
                    alongMeters = along,
                    metersToEnd = toEnd,
                    nextStop = nextStopIndex(leg, way, along),
                    atMillis = sample.atMillis,
                    speed = speed,
                    aheadOfLive = kind == FixKind.OnRide && (boardedAhead || keptAhead),
                    timesOnly = kind == FixKind.OnRide && !moving && !wasOn && !overdue && !boardedAhead,
                ),
                off,
                byTimesOnly = kind == FixKind.OnRide && !moving && !wasOn && !overdue,
                timeSaysOn = timeSaysOn,
                wasOn = wasOn,
            ),
        )
    }
    // The nearest way wins; on a tie the ride the times say is under way. The ride the traveller
    // was on keeps them within [STICKY_WAY_METERS]: two ways side by side do not flicker (#170).
    var best = matches.minByOrNull { it.off - (if (it.timeSaysOn) 1.0 else 0.0) - (if (it.wasOn) STICKY_WAY_METERS else 0.0) }
    // Standing at the stop of a later ride: waiting for it, not on (or getting off) an earlier one.
    val waiting = matches.filter { it.fix.kind == FixKind.AtBoarding }.maxByOrNull { it.fix.legIndex }
    if (best != null && waiting != null && waiting !== best && waiting.fix.legIndex > best.fix.legIndex) {
        val wasAtEnd = leftRide != null && leftRide >= best.fix.legIndex
        val prefer = when (best.fix.kind) {
            FixKind.AtEnd, FixKind.Alighted -> wasAtEnd || waiting.off < best.off
            FixKind.OnRide -> best.byTimesOnly
            else -> false
        }
        if (prefer) best = waiting
    }
    // The distance to where the next ride is boarded, for an early boarding.
    val boardSpot = upcoming?.let { u -> legs[u].fromPlace?.position ?: rideWay(legs[u]).firstOrNull() }
    val boardMeters = boardSpot?.let { PathJoin.meters(it, sample.spot) }
    if (best != null && best.fix.kind != FixKind.AtBoarding) return best.fix.copy(boardMeters = boardMeters).tracked()
    // Got off and walking on, off the ways of the rides: still on foot from the ride just left.
    if (best == null && leftRide != null && !moving) {
        val end = rideWay(legs[leftRide]).lastOrNull()
        if (end != null && PathJoin.meters(end, sample.spot) <= ALIGHTED_MAX_METERS) {
            return PositionFix(journey.id, leftRide, FixKind.Alighted, wayMeters(rideWay(legs[leftRide])), 0.0, -1, sample.atMillis, speed, boardMeters).tracked()
        }
    }
    // Boarded at an earlier stop than planned: before the departure, fast like a vehicle, the
    // stop of the ride coming closer since the last sample, and no ride under way by the times.
    if (riding == null && upcoming != null && boardMeters != null && best == null) {
        val departure = legs[upcoming].departure
        val soon = !departure.isAfter(now.plusMinutes(EARLY_WINDOW_MINUTES))
        val cycling = legs.subList(0, upcoming).lastOrNull()?.let { it.walking && it.cycling } == true
        val closer = prev?.boardMeters?.let { before ->
            val seconds = ((sample.atMillis - prev.atMillis) / 1000.0).coerceAtLeast(1.0)
            before - boardMeters >= 0.5 * (speed ?: 0f) * seconds
        } == true
        // When the traveller gets to the boarding stop at this speed.
        val there = speed?.takeIf { it > 0f }?.let { now.plusSeconds((boardMeters / it).toLong()) }
        val dwellFits = there != null && !there.isBefore(departure.minusMinutes(EARLY_DWELL_MINUTES))
        // Speed alone again: fixes in a row, accurate, away from the stop, and not for whoever
        // stood waiting at that very stop (a position jumping about the station).
        val kept = prev?.kind == FixKind.OnBoardEarly && prev.legIndex == upcoming
        val stoodThere = prev?.waitedLeg == upcoming || prev?.kind == FixKind.AtBoarding && prev.legIndex == upcoming
        val fast = speed != null && speed >= VEHICLE_SPEED
        val row = speedRow(upcoming, fast && accurate && closer && !stoodThere && boardMeters > AT_STOP_METERS)
        if (soon && dwellFits && !cycling && fast && boardMeters <= EARLY_MAX_METERS && (kept || row >= SPEED_FIXES)) {
            return PositionFix(journey.id, upcoming, FixKind.OnBoardEarly, 0.0, wayMeters(rideWay(legs[upcoming])), 0, sample.atMillis, speed, boardMeters).tracked()
        }
    }
    return (
        best?.fix?.copy(boardMeters = boardMeters)
            ?: PositionFix(journey.id, -1, FixKind.Off, 0.0, 0.0, -1, sample.atMillis, speed, boardMeters)
        ).tracked()
}
