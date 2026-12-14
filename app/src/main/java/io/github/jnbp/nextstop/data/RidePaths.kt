package io.github.jnbp.nextstop.data

/*
 * rv131 (Warsaw, 11.12.): the way of a ride on the map follows its stops. A FlixBus from Berlin
 * to Warsaw came with a way from Berlin down to Munich and back up (the shape of the feed runs
 * off far beyond the stops): the connection's map and the line course drew that loop. A way is
 * now taken between the stops of the ride, stretch by stretch, and a stretch that runs absurdly
 * far for the two stops it joins (more than DETOUR_FACTOR times their distance and more than
 * DETOUR_MIN_METERS beyond it) is drawn straight between them instead. Pure logic.
 */

/** A stretch of a way longer than this many times the distance of its two stops is no way between them. */
internal const val DETOUR_FACTOR = 2.0

// A way whose end lies this near to the stop at that end starts (ends) there.
private const val OWN_END_METERS = 1_000.0

/** A stretch counts as a detour only where it runs at least this much farther than its stops lie apart (a bus around a block is none). */
internal const val DETOUR_MIN_METERS = 20_000.0

/**
 * The way [shape] of a ride along its [stops] (their positions in order, null where unknown):
 * where [cut], only from the first stop to the last (a way of the whole run is cut to the ride);
 * else the whole way. Every stretch between two stops that runs absurdly far (see above), or that
 * the way does not tell apart, is a straight line between them. [shape] itself where all of it
 * fits; [shape] where it has fewer than two points or fewer than two stops are known.
 */
internal fun plausibleRidePath(
    shape: List<Pair<Double, Double>>,
    stops: List<Pair<Double, Double>?>,
    cut: Boolean = true,
): List<Pair<Double, Double>> {
    val points = ArrayList<Pair<Double, Double>>(stops.size)
    stops.forEach { point -> if (point != null && point != points.lastOrNull()) points.add(point) }
    if (shape.size < 2 || points.size < 2) return shape
    val at = TripMatch.stopPathIndices(shape, points)
    // A way that starts (ends) at its first (last) stop keeps its ends as they are; one of the
    // whole run starts and ends farther away and is cut there.
    if (!cut || groundDistance(shape.first(), points.first()) <= OWN_END_METERS) at[0] = 0
    if (!cut || groundDistance(shape.last(), points.last()) <= OWN_END_METERS) at[at.lastIndex] = shape.lastIndex
    var changed = at.first() != 0 || at.last() != shape.lastIndex
    val result = ArrayList<Pair<Double, Double>>(shape.size)
    fun add(point: Pair<Double, Double>) {
        if (result.lastOrNull() != point) result.add(point)
    }
    for (index in 0 until points.lastIndex) {
        val from = at[index]
        val to = at[index + 1]
        val straight = groundDistance(points[index], points[index + 1])
        val stretch = if (to > from) shape.subList(from, to + 1) else null
        val length = stretch?.let { wayLength(it) }
        val plausible = when {
            // The way does not tell the two stops apart: fine where they lie close together.
            stretch == null -> straight < DETOUR_MIN_METERS
            else -> length!! <= straight * DETOUR_FACTOR || length - straight <= DETOUR_MIN_METERS
        }
        if (plausible) {
            (stretch ?: listOf(shape[from])).forEach(::add)
        } else {
            changed = true
            add(points[index])
            add(points[index + 1])
        }
    }
    return if (changed) result else shape
}

private fun wayLength(way: List<Pair<Double, Double>>): Double = way.zipWithNext { a, b -> groundDistance(a, b) }.sum()
