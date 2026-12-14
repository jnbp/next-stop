package io.github.jnbp.nextstop.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.jnbp.nextstop.data.Journey
import java.time.Duration
import java.time.OffsetDateTime
import kotlin.math.cos
import kotlin.math.hypot
import kotlinx.coroutines.delay

/*
 * Where the traveller of a followed trip is without a position of the device: one answer for
 * the dot on the map, the camera that follows it and the frame of the trip, by the same times
 * the step of the trip uses (shownRideJourney). Before, the dot went at an even pace by the raw
 * times of the journey while the badge of the vehicle went by the stops of its run: on a long
 * ride kilometres apart, and the map centred on the dot, not on the train ("0' Aussteigen" with
 * the train still stations away).
 */

/**
 * The traveller on [journey] (its times as the step shows them) at [now]: on a ride whose
 * vehicle is placed on the map ([vehicleAt] of its trip, the very place its badge is drawn), in
 * that vehicle; else along the way of the leg under way at an even pace by its times; waiting
 * at the start of the next leg; at the end after the last. Null without any way.
 */
fun travellerByTimes(
    journey: Journey,
    now: OffsetDateTime,
    vehicleAt: (String) -> Pair<Double, Double>? = { null },
): Pair<Double, Double>? {
    val legs = journey.legs.filter { it.path.size >= 2 }
    if (legs.isEmpty()) return null
    val current = legs.firstOrNull { now.isBefore(it.arrival) } ?: return legs.last().path.last()
    if (now.isBefore(current.departure)) return current.path.first()
    if (!current.walking) current.tripId?.let(vehicleAt)?.let { return it }
    val total = Duration.between(current.departure, current.arrival).seconds.coerceAtLeast(1)
    val done = Duration.between(current.departure, now).seconds
    return pointAtShareOf(current.path, done.toDouble() / total)
}

/** The trip the traveller rides in by the times at [now] (no position of the device): null on foot, waiting or with a position. */
fun rideByTimes(journey: Journey, now: OffsetDateTime, ownKnown: Boolean): String? {
    if (ownKnown) return null
    val leg = journey.legs.firstOrNull { !it.walking && !now.isBefore(it.departure) && now.isBefore(it.arrival) } ?: return null
    return leg.tripId
}

/** The point after [share] (0 to 1) of the length of [path] (flat metres, fine for a ride). */
internal fun pointAtShareOf(path: List<Pair<Double, Double>>, share: Double): Pair<Double, Double> {
    val k = cos(Math.toRadians(path.first().first))
    val steps = path.zipWithNext { a, b -> hypot(b.first - a.first, (b.second - a.second) * k) }
    var left = steps.sum() * share.coerceIn(0.0, 1.0)
    steps.forEachIndexed { index, step ->
        if (step > 0.0 && left <= step) {
            val part = left / step
            val start = path[index]
            val end = path[index + 1]
            return (start.first + (end.first - start.first) * part) to (start.second + (end.second - start.second) * part)
        }
        left -= step
    }
    return path.last()
}

// In a vehicle the guess is taken again this often, so the dot (and the camera that follows it)
// stays on the badge; on foot or waiting it moves slowly.
private const val RIDE_GUESS_MILLIS = 2_000L
private const val WALK_GUESS_MILLIS = 15_000L

/**
 * [travellerByTimes] for the followed [journey] while [active] (the trip page in front), taken
 * again every 2 s in a vehicle and every 15 s else; null while not active. Only while the app is
 * seen (started): in the background, where nothing is drawn, the loop rests and the last answer
 * stays until it is seen again. [vehicleAt] places a vehicle as its badge is drawn.
 */
@Composable
internal fun rememberTravellerByTimes(
    journey: Journey?,
    active: Boolean,
    vehicleAt: (String) -> Pair<Double, Double>?,
): State<Pair<Double, Double>?> {
    val locate by rememberUpdatedState(vehicleAt)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    return produceState<Pair<Double, Double>?>(null, journey, active, lifecycle) {
        if (!active || journey == null) {
            value = null
            return@produceState
        }
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val now = OffsetDateTime.now()
                val shown = shownRideJourney(journey, now)
                value = travellerByTimes(shown, now) { locate(it) }
                delay(if (rideByTimes(shown, now, ownKnown = false) != null) RIDE_GUESS_MILLIS else WALK_GUESS_MILLIS)
            }
        }
    }
}

/** Where the vehicle of [tripId] stands on the map: where its badge is drawn, else by the clock of its [track]. */
internal fun drawnVehicle(tripId: String, track: TripTrack?, millis: Long = System.currentTimeMillis()): Pair<Double, Double>? {
    val spot = DoubleArray(2)
    if (DrawnVehicles.locate(tripId, spot)) return spot[0] to spot[1]
    return if (track?.locate(millis, spot) == true) spot[0] to spot[1] else null
}
