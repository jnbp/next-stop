package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/*
 * rv81 (the owner, on the way to a main station for a regional express): the live trip decided the
 * express had been ridden ("Gefahren", next step the S-Bahn after it) while he still walked to
 * the station; realtime and position lagged. Now the traveller can say it: "Ich bin schon
 * eingestiegen", "Ich bin noch nicht eingestiegen", "Ich bin ausgestiegen". A choice pins the
 * progress of the trip to that ride ([ProgressPin]); the automatic detection does not override
 * it until the position clearly confirms a later step ([confirmsLater]) or the pin runs out
 * ([pinExpired]). "Wieder automatisch" undoes it. The pin becomes a position fix marked
 * [PositionFix.pinned] (see [pinnedFix]), so every place that shows the trip (step, timeline,
 * notification, watch, reminders) follows it through the one ride state.
 */

/** What the traveller said of a ride. */
enum class ProgressKind {
    /** On board of the ride. */
    OnBoard,

    /** Not boarded yet: on the way to its stop, or waiting there. */
    NotBoarded,

    /** Got off the ride, on foot from its end. */
    GotOff,
}

/**
 * The traveller's own word on the ride [legIndex] of the journey [journeyId], said at [atMillis].
 * rv96: [ride] tells that ride apart, so the word goes along to another journey with the same ride
 * (a taken suggestion, Plan B or repair, see [carriedPin]); null for a pin without it.
 */
data class ProgressPin(val journeyId: String, val legIndex: Int, val kind: ProgressKind, val atMillis: Long, val ride: PinRide? = null)

/**
 * rv96: what tells the pinned ride apart: its trip id where known, else its line, boarding stop
 * (by [stationNameKey]) and planned departure; its planned arrival and direction for the same
 * vehicle boarded further on.
 */
data class PinRide(
    val tripId: String?,
    val line: String?,
    val from: String,
    val plannedDepartureMillis: Long,
    val plannedArrivalMillis: Long,
    val direction: String?,
)

/** The [PinRide] of [leg]. */
fun pinRideOf(leg: Leg): PinRide = PinRide(
    tripId = leg.tripId?.takeIf { it.isNotEmpty() },
    line = leg.line,
    from = stationNameKey(leg.fromPlace?.name ?: leg.from),
    plannedDepartureMillis = (leg.plannedDeparture ?: leg.departure).toInstant().toEpochMilli(),
    plannedArrivalMillis = (leg.plannedArrival ?: leg.arrival).toInstant().toEpochMilli(),
    direction = leg.direction?.let { stationNameKey(it) }?.takeIf { it.isNotEmpty() },
)

/**
 * True when [leg] is the ride of [ride]: the same trip id (where both have one, only that); or the same line leaving the same stop
 * at the same planned minute; or the same line in the same direction leaving while that ride is
 * under way (the same vehicle boarded at a later stop of it, as a way searched from there has it).
 */
fun rideMatches(ride: PinRide, leg: Leg): Boolean {
    if (leg.walking) return false
    if (ride.tripId != null && leg.tripId != null) return ride.tripId == leg.tripId
    if (ride.line == null || leg.line != ride.line) return false
    val leaves = (leg.plannedDeparture ?: leg.departure).toInstant().toEpochMilli()
    val from = stationNameKey(leg.fromPlace?.name ?: leg.from)
    if (leaves == ride.plannedDepartureMillis) return from == ride.from
    val towards = leg.direction?.let { stationNameKey(it) }
    return ride.direction != null && towards == ride.direction && from != ride.from &&
        leaves > ride.plannedDepartureMillis && leaves < ride.plannedArrivalMillis
}

/**
 * rv96: [pin] for [journey]: as it is on its own journey; on another one, the same word on the
 * leg of [journey] that is the pinned ride (see [rideMatches]); null where [journey] does not
 * ride it (the word was of a way no longer taken).
 */
fun carriedPin(pin: ProgressPin, journey: Journey): ProgressPin? {
    if (pin.journeyId == journey.id) return pin
    val ride = pin.ride ?: return null
    val index = journey.legs.indices.firstOrNull { rideMatches(ride, journey.legs[it]) } ?: return null
    return pin.copy(journeyId = journey.id, legIndex = index)
}

/**
 * rv96: the pin of [pins] follows the followed trip to [journey] (another id: a suggestion, Plan
 * B or a repair taken, see [carriedPin]); dropped where the pinned ride is not part of it. No
 * trip (a moment between two) leaves it as it is: it runs out by itself ([pinExpired]).
 * Returns true when the pin changed.
 */
fun followPin(pins: MutableStateFlow<ProgressPin?>, journey: Journey?): Boolean {
    val current = pins.value ?: return false
    if (journey == null || current.journeyId == journey.id) return false
    val carried = carriedPin(current, journey)
    return pins.compareAndSet(current, carried)
}

/** rv96: true when [flow] changes within [millis] (false at the end of the time): wakes a loop early. */
suspend fun <T> awaitChange(flow: StateFlow<T>, millis: Long): Boolean {
    val seen = flow.value
    return withTimeoutOrNull(millis) { flow.first { it != seen } } != null
}

/** rv96: the pin as it is kept in the mark of the trip (see tripMarkJson). */
fun pinJson(pin: ProgressPin): JSONObject {
    val json = JSONObject().put("leg", pin.legIndex).put("kind", pin.kind.name).put("at", pin.atMillis)
    pin.ride?.let { ride ->
        json.put(
            "ride",
            JSONObject().putOpt("trip", ride.tripId).putOpt("line", ride.line).put("from", ride.from)
                .put("dep", ride.plannedDepartureMillis).put("arr", ride.plannedArrivalMillis).putOpt("dir", ride.direction),
        )
    }
    return json
}

/** rv96: the pin of [json] for the resumed [journey]; null where it cannot be read or is of no ride of it. */
fun pinOf(json: JSONObject, journey: Journey): ProgressPin? = try {
    val ride = json.optJSONObject("ride")?.let {
        PinRide(
            tripId = it.optString("trip").takeIf { t -> t.isNotEmpty() },
            line = it.optString("line").takeIf { t -> t.isNotEmpty() },
            from = it.getString("from"),
            plannedDepartureMillis = it.getLong("dep"),
            plannedArrivalMillis = it.getLong("arr"),
            direction = it.optString("dir").takeIf { t -> t.isNotEmpty() },
        )
    }
    val pin = ProgressPin(journey.id, json.getInt("leg"), ProgressKind.valueOf(json.getString("kind")), json.getLong("at"), ride)
    val leg = journey.legs.getOrNull(pin.legIndex)
    when {
        leg == null || leg.walking -> null
        ride == null || rideMatches(ride, leg) -> pin
        else -> carriedPin(pin.copy(journeyId = ""), journey)
    }
} catch (e: Exception) {
    null
}

/** A pin never holds longer than this (ms) without the position confirming it. */
const val PIN_MAX_MILLIS = 45 * 60_000L

/** A pin "on board" holds this long (ms) past the live arrival of its ride at most: then the times and the position take over. */
const val PIN_ON_BOARD_AFTER_ARRIVAL_MILLIS = 5 * 60_000L

/** The pin of the followed trip, if any; set and cleared by the live trip's controls. */
object TripProgressPin {
    val pin = MutableStateFlow<ProgressPin?>(null)

    fun set(journey: Journey, legIndex: Int, kind: ProgressKind, nowMillis: Long = System.currentTimeMillis()) {
        pin.value = ProgressPin(journey.id, legIndex, kind, nowMillis, journey.legs.getOrNull(legIndex)?.let { pinRideOf(it) })
        nudge()
    }

    /** rv96: the pin goes along to the followed [journey] where it rides the pinned ride (see [followPin]). */
    fun follow(journey: Journey?) {
        if (followPin(pin, journey)) nudge()
    }

    /** rv96: the pin of a trip resumed after an update (see TripMark), before the trip itself is set. */
    fun restore(restored: ProgressPin?) {
        if (restored == null || pin.value != null) return
        pin.value = restored
    }

    fun clear() {
        if (pin.value == null) return
        pin.value = null
        nudge()
    }

    // The screens that collect the position compose anew (see PositionFix.pinStamp).
    private fun nudge() {
        CompanionPosition.fix.value?.let { CompanionPosition.fix.value = it.copy(pinStamp = it.pinStamp + 1) }
    }
}

/** True when [pin] no longer holds at [nowMillis] for [journey]: another journey, too old, or (on board) its ride long arrived. */
fun pinExpired(pin: ProgressPin, journey: Journey, nowMillis: Long): Boolean {
    if (pin.journeyId != journey.id) return true
    if (nowMillis - pin.atMillis > PIN_MAX_MILLIS) return true
    val leg = journey.plausible().legs.getOrNull(pin.legIndex) ?: return true
    if (leg.walking) return true
    if (pin.kind == ProgressKind.OnBoard) {
        return nowMillis > leg.arrival.toInstant().toEpochMilli() + PIN_ON_BOARD_AFTER_ARRIVAL_MILLIS
    }
    if (pin.kind == ProgressKind.GotOff) {
        // What was said is of the ride left; once the next ride has left a while, the times and the
        // position say where the traveller is (underground, without positions: on board of it).
        val next = journey.plausible().legs.drop(pin.legIndex + 1).firstOrNull { !it.walking && !it.cancelled } ?: return false
        return nowMillis > next.departure.toInstant().toEpochMilli() + PIN_GOT_OFF_AFTER_NEXT_MILLIS
    }
    return false
}

/** A pin "got off" holds this long (ms) past the live departure of the next ride at most. */
const val PIN_GOT_OFF_AFTER_NEXT_MILLIS = 2 * 60_000L

/** "Not boarded yet" goes once an accurate position on the ride is this far (m) along its way from its boarding stop, a stop on. */
const val PIN_CONFIRM_AWAY_METERS = 800.0

/**
 * True when the position fix [real] clearly has the traveller at a later step than [pin]: on a
 * later ride (moving with it, not only by the times), at the stop of a later ride, at the end of
 * the pinned ride or a later one, or got off it; and for "not boarded yet", on the pinned ride
 * moving with it, or a stop further on it, well away from its boarding stop. Fixes by the times
 * alone, or near none of the rides, confirm nothing.
 */
fun confirmsLater(real: PositionFix?, pin: ProgressPin): Boolean {
    if (real == null || real.journeyId != pin.journeyId || real.pinned != null || real.byTimes) return false
    val moving = (real.speed ?: 0f) >= RIDING_SPEED_FOR_PIN
    val leg = real.legIndex
    return when (real.kind) {
        FixKind.Off -> false
        FixKind.OnRide, FixKind.OnBoardEarly -> (moving && (leg > pin.legIndex || (leg == pin.legIndex && pin.kind == ProgressKind.NotBoarded))) ||
            // Not boarded yet, then on the ride a stop further on and well away from where it is
            // boarded (underground the positions come at the stations, without a speed).
            (leg == pin.legIndex && pin.kind == ProgressKind.NotBoarded && real.nextStop >= 2 && real.alongMeters >= PIN_CONFIRM_AWAY_METERS)
        FixKind.AtBoarding -> leg > pin.legIndex
        FixKind.AtEnd -> leg > pin.legIndex || (leg == pin.legIndex && pin.kind != ProgressKind.GotOff)
        FixKind.Alighted -> leg > pin.legIndex || (leg == pin.legIndex && pin.kind != ProgressKind.GotOff)
    }
}

// Faster than this (m/s) the position moves with a vehicle, not on foot (as RIDING_SPEED).
private const val RIDING_SPEED_FOR_PIN = 3.0f

/**
 * The fix for [journey] at [nowMillis] with the traveller's [pin]: [real] where there is no pin,
 * it ran out or the position confirms a later step; else a fix of the pin ([PositionFix.pinned]):
 * on board the ride by its times, got off at its end, or not boarded yet (see rideState).
 */
fun pinnedFix(journey: Journey, pin: ProgressPin?, real: PositionFix?, nowMillis: Long): PositionFix? {
    if (pin == null || pinExpired(pin, journey, nowMillis) || confirmsLater(real, pin)) return real
    val legs = journey.plausible().legs
    val leg = legs[pin.legIndex]
    val kind = when (pin.kind) {
        ProgressKind.OnBoard -> FixKind.OnRide
        ProgressKind.GotOff -> FixKind.Alighted
        ProgressKind.NotBoarded -> FixKind.AtBoarding
    }
    val way = wayMeters(rideWay(leg))
    val stops = leg.stopovers
    val nextStop = if (pin.kind != ProgressKind.OnBoard) -1 else {
        stops.indices.firstOrNull { it > 0 && (stops[it].arrival ?: stops[it].departure)?.toInstant()?.toEpochMilli()?.let { at -> at > nowMillis } == true }
            ?: if (stops.isEmpty()) -1 else stops.lastIndex
    }
    return PositionFix(
        journeyId = journey.id,
        legIndex = pin.legIndex,
        kind = kind,
        alongMeters = if (pin.kind == ProgressKind.GotOff) way else 0.0,
        metersToEnd = if (pin.kind == ProgressKind.GotOff) 0.0 else way,
        nextStop = nextStop,
        atMillis = nowMillis,
        byTimes = pin.kind == ProgressKind.OnBoard,
        pinned = pin.kind,
    )
}

/** One choice of "Wo bin ich?": [kind] for the ride [legIndex]. */
data class ProgressChoice(val legIndex: Int, val kind: ProgressKind)

/**
 * What "Wo bin ich?" offers at the ride state [state] of [journey]: on board a ride, not
 * boarded yet and got off; walking to or waiting for a ride, already on board of it, and for
 * the ride before (which the trip takes as ridden) not boarded yet or still on board. Only
 * rides, never one the state already says (a pin of what is shown changes nothing).
 */
fun progressChoices(journey: Journey, state: RideState): List<ProgressChoice> {
    val legs = journey.legs
    val rides = legs.indices.filter { !legs[it].walking && !legs[it].cancelled }
    if (rides.isEmpty()) return emptyList()
    val index = state.legIndex
    val pinned = state.pinned
    val out = mutableListOf<ProgressChoice>()
    when (state.stage) {
        RideStage.OnBoard, RideStage.Alighting -> if (index in rides) {
            out += ProgressChoice(index, ProgressKind.NotBoarded)
            out += ProgressChoice(index, ProgressKind.GotOff)
            rides.lastOrNull { it < index }?.let { out += ProgressChoice(it, ProgressKind.OnBoard) }
        }
        RideStage.Walking, RideStage.Waiting, RideStage.Before -> {
            val next = index.takeIf { it in rides }
            val before = rides.lastOrNull { it < (next ?: legs.size) }
            next?.let { out += ProgressChoice(it, ProgressKind.OnBoard) }
            before?.let {
                out += ProgressChoice(it, ProgressKind.NotBoarded)
                out += ProgressChoice(it, ProgressKind.OnBoard)
            }
        }
        RideStage.Arrived -> rides.lastOrNull()?.let {
            out += ProgressChoice(it, ProgressKind.OnBoard)
            out += ProgressChoice(it, ProgressKind.NotBoarded)
        }
    }
    return out.distinct().filter { pinned == null || it != ProgressChoice(index, pinned) }
}
