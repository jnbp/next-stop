package io.github.jnbp.nextstop.data

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * rv179: on the map, the own position and a saved place it stands at (home, work, a favourite)
 * become one mark: the place's pin with the position's ring around it. They join closer than
 * [PLACE_MERGE_IN_METERS] and part only beyond [PLACE_MERGE_OUT_METERS], so a position that
 * wanders a little at home never makes the marks jump apart and back.
 */

const val PLACE_MERGE_IN_METERS = 40.0
const val PLACE_MERGE_OUT_METERS = 70.0

/**
 * The index in [places] of the place the position [device] is merged with, or null: the one
 * merged before ([current]) while it is within [PLACE_MERGE_OUT_METERS], else the nearest within
 * [PLACE_MERGE_IN_METERS]. A place without a position (null) is never merged.
 */
fun mergedPlace(device: Pair<Double, Double>?, places: List<Pair<Double, Double>?>, current: Int?): Int? {
    if (device == null) return null
    if (current != null) {
        val kept = places.getOrNull(current)
        if (kept != null && mergeMeters(device, kept) <= PLACE_MERGE_OUT_METERS) return current
    }
    var best: Int? = null
    var bestMeters = PLACE_MERGE_IN_METERS
    places.forEachIndexed { index, place ->
        if (place == null) return@forEachIndexed
        val meters = mergeMeters(device, place)
        if (meters <= bestMeters) {
            best = index
            bestMeters = meters
        }
    }
    return best
}

/** The distance on the ground between two positions (latitude, longitude), in metres. */
internal fun mergeMeters(a: Pair<Double, Double>, b: Pair<Double, Double>): Double {
    val lat1 = Math.toRadians(a.first)
    val lat2 = Math.toRadians(b.first)
    val dLat = lat2 - lat1
    val dLon = Math.toRadians(b.second - a.second)
    val h = sin(dLat / 2) * sin(dLat / 2) + cos(lat1) * cos(lat2) * sin(dLon / 2) * sin(dLon / 2)
    return 2 * 6_371_000.0 * asin(sqrt(h.coerceIn(0.0, 1.0)))
}
