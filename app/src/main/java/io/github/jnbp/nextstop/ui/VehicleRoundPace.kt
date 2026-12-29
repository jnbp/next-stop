package io.github.jnbp.nextstop.ui

/*
 * How often the map asks for the vehicles in view (see loadMapVehicles), and how long it waits
 * after a move. Pure logic, no Android.
 */

// The vehicles in view are asked for this often ...
internal const val VEHICLE_ROUND_MILLIS = 15_000L

// ... and this often over mobile data: an answer about a large city holds the way of every vehicle
// in it, hundreds of KB; a vehicle glides along its way for 30 s by itself (see VEHICLE_GLIDE_MILLIS).
internal const val VEHICLE_METERED_ROUND_MILLIS = 30_000L

// The map has to rest this long before the vehicles of its new view are asked for.
private const val VEHICLE_REST_MILLIS = 600L

// A step of less than this share of the view shows (almost) the same vehicles.
private const val VEHICLE_SMALL_STEP = 0.25

/** The pause between two rounds of the vehicles: [millis], over a [metered] network at least VEHICLE_METERED_ROUND_MILLIS. */
internal fun vehicleRoundMillis(millis: Long, metered: Boolean): Long =
    if (metered) maxOf(millis, VEHICLE_METERED_ROUND_MILLIS) else millis

// A view this much higher or wider than the one loaded shows edges without vehicles.
private const val VEHICLE_GROWN_VIEW = 1.1

/** A view of the map: its middle and how far it reaches, in degrees. */
internal data class VehicleView(val latitude: Double, val longitude: Double, val high: Double, val wide: Double)

/** How far [now] went from the view [loaded], as a share of its size; null where it shows more than that one (zoomed out). */
internal fun vehicleSteps(loaded: VehicleView, now: VehicleView): Double? {
    if (now.high > loaded.high * VEHICLE_GROWN_VIEW || now.wide > loaded.wide * VEHICLE_GROWN_VIEW) return null
    return maxOf(kotlin.math.abs(now.latitude - loaded.latitude) / now.high, kotlin.math.abs(now.longitude - loaded.longitude) / now.wide)
}

/**
 * How long a rested map waits before it asks for its vehicles: a moment after a real move; over a
 * [metered] network after a small one ([steps]: how far the view went since the last request, as
 * a share of its size; null for another zoom tier or none yet) until the round of the last
 * request, [sinceLastMillis] ago, is through. A map that follows a train rests every few seconds
 * and asked for everything around it anew each time.
 */
internal fun vehicleWaitMillis(steps: Double?, sinceLastMillis: Long, metered: Boolean): Long =
    if (!metered || steps == null || steps >= VEHICLE_SMALL_STEP) {
        VEHICLE_REST_MILLIS
    } else {
        (VEHICLE_METERED_ROUND_MILLIS - sinceLastMillis).coerceIn(VEHICLE_REST_MILLIS, VEHICLE_METERED_ROUND_MILLIS)
    }
