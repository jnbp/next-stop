package io.github.jnbp.nextstop.wear.data

import kotlin.math.cos
import kotlin.math.sqrt

/*
 * The map of where a departure leaves (r33wear, "Abfahrtsposition"): the exact stop position
 * where the phone found it, else the stop; the user's way to it where the user is near.
 */

/** Where a departure leaves: the [point], and whether it is the exact stop position ([exact]) or only the stop. */
data class DepartureSpot(val point: Pair<Double, Double>, val exact: Boolean)

/** Where [departure] leaves [stop]: its exact place where known, else the stop's; null without either. */
fun departureSpot(departure: Departure, stop: Place?, asked: Pair<Double, Double>? = null): DepartureSpot? {
    (departure.spot ?: asked)?.let { return DepartureSpot(it, exact = true) }
    val latitude = stop?.latitude ?: return null
    val longitude = stop.longitude ?: return null
    return DepartureSpot(latitude to longitude, exact = false)
}

/** Metres between two points (flat, good enough within a town). */
fun spotMetres(a: Pair<Double, Double>, b: Pair<Double, Double>): Double {
    val north = (b.first - a.first) * METRES_PER_DEGREE
    val east = (b.second - a.second) * METRES_PER_DEGREE * cos(Math.toRadians((a.first + b.first) / 2))
    return sqrt(north * north + east * east)
}

/**
 * What the map of the departure frames: the way from the user at [own] to [spot] where the user
 * is within [OWN_NEAR_METRES] (a walk worth drawing), else the spot alone; [withUser] tells which.
 */
data class SpotFrame(val map: ChangeMap, val withUser: Boolean)

fun spotFrame(spot: Pair<Double, Double>, own: Pair<Double, Double>?): SpotFrame {
    val near = own?.takeIf { spotMetres(it, spot) <= OWN_NEAR_METRES }
    val from = near ?: spot
    return SpotFrame(ChangeMap(from.first, from.second, spot.first, spot.second), withUser = near != null)
}

/** The user farther away than this is not drawn on the map of the departure (the walk would shrink the map to nothing). */
const val OWN_NEAR_METRES = 2_000.0

private const val METRES_PER_DEGREE = 111_320.0
