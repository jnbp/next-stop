package io.github.jnbp.nextstop.ui

import kotlin.math.floor
import kotlin.math.sqrt

/*
 * A way on the map zoomed out. The road of a mountain bus turns back on itself every few hundred
 * metres; seen from far away all of it lies within the width of the line, which became a row of
 * knots, and a chevron took the direction of whatever hairpin it fell on: "down" on a bus that
 * goes up the valley. So the further out the camera, the more of what is smaller than a few dp
 * is left out of the line (Douglas-Peucker, as thinnedRoute), and the chevrons point the way the
 * line goes over a longer stretch (see walkArrows). Close up the exact way is drawn. Pure logic,
 * no Android.
 */

/** From this zoom on the exact way is drawn and every chevron follows it. */
const val EXACT_WAY_ZOOM = 14.0

/** Below this zoom all of [COARSE_WAY_DP] is left out. */
const val COARSE_WAY_ZOOM = 12.0

/** What is smaller than this on the screen (dp) is left out of a way far out: less than its line is wide. */
const val COARSE_WAY_DP = 4.0

/** A chevron far out points where the way goes from this far (dp) before it to as far after it. */
const val ARROW_LOOK_DP = 36f

// The ways are made anew at every half zoom level, not for each step of a pinch.
private const val COARSE_STEPS = 2.0

/** The step of [zoom] a way is made for: the same way within half a zoom level; [Int.MAX_VALUE] for the exact one. */
fun coarseStep(zoom: Double): Int = if (zoom.isNaN() || zoom >= EXACT_WAY_ZOOM) Int.MAX_VALUE else floor(zoom * COARSE_STEPS).toInt()

/** How much of the full simplifying holds at the step [step] (see [coarseStep]), 0 (exact) to 1. */
fun coarseShare(step: Int): Float =
    if (step == Int.MAX_VALUE) 0f else ((EXACT_WAY_ZOOM - step / COARSE_STEPS) / (EXACT_WAY_ZOOM - COARSE_WAY_ZOOM)).coerceIn(0.0, 1.0).toFloat()

/** [path] as drawn at the step [step] (see [coarseStep]): the exact one close up, else without what is too small to see. */
fun coarseWay(path: List<Pair<Double, Double>>, step: Int): List<Pair<Double, Double>> {
    val share = coarseShare(step)
    if (share <= 0f || path.size <= 2) return path
    // At the near end of the step: never more left out than the screen hides.
    val metres = COARSE_WAY_DP * share * metersPerDp((step + 1) / COARSE_STEPS, path[0].first)
    return simplifiedRoute(path, metres)
}

/**
 * The direction of the way through [places] (x and y in turn, [count] points) around the place
 * [x], [y] on its stretch [stretch] (from that point to the next), seen from [look] pixels
 * before it to [look] pixels after it along the way: a unit vector, its x in the upper and its
 * y in the lower 32 bits (see [directionX]), so nothing is made while drawing. The stretch's own
 * direction where the way comes back to where it was.
 */
fun wayDirection(places: FloatArray, count: Int, stretch: Int, x: Float, y: Float, look: Float): Long {
    var ax = x
    var ay = y
    var left = look
    var point = stretch
    while (left > 0f && point >= 0) {
        val dx = places[point * 2] - ax
        val dy = places[point * 2 + 1] - ay
        val length = sqrt(dx * dx + dy * dy)
        val share = if (length <= left || length <= 0f) 1f else left / length
        ax += dx * share
        ay += dy * share
        left -= length
        point--
    }
    var bx = x
    var by = y
    left = look
    point = stretch + 1
    while (left > 0f && point < count) {
        val dx = places[point * 2] - bx
        val dy = places[point * 2 + 1] - by
        val length = sqrt(dx * dx + dy * dy)
        val share = if (length <= left || length <= 0f) 1f else left / length
        bx += dx * share
        by += dy * share
        left -= length
        point++
    }
    var dx = bx - ax
    var dy = by - ay
    var length = sqrt(dx * dx + dy * dy)
    if (length < 1f) {
        dx = places[stretch * 2 + 2] - places[stretch * 2]
        dy = places[stretch * 2 + 3] - places[stretch * 2 + 1]
        length = sqrt(dx * dx + dy * dy)
        if (length <= 0f) return packedDirection(1f, 0f)
    }
    return packedDirection(dx / length, dy / length)
}

private fun packedDirection(x: Float, y: Float): Long = (x.toRawBits().toLong() shl 32) or (y.toRawBits().toLong() and 0xFFFFFFFFL)

/** The x of a direction of [wayDirection]. */
fun directionX(direction: Long): Float = Float.fromBits((direction shr 32).toInt())

/** The y of a direction of [wayDirection]. */
fun directionY(direction: Long): Float = Float.fromBits(direction.toInt())
