package io.github.jnbp.nextstop.data

import java.time.Duration

/*
 * The walk of a change inside one station complex (or between two stops of one station area)
 * by the app's own measured way: the bundled change walks (transfer-walks-<region>.json, its
 * seconds) and their ways (transfer-paths-<region>.json). Before, only the small map of a
 * change took that way; the card of the walk, its minutes and the big map took the foot
 * router's way between the two ends the provider gave, at a big station its point of the whole
 * complex: at S Südkreuz from platform 7/8 to Pos. 1 of the bus 11 minutes in an M-shaped way,
 * where the measured way takes 179 s. The router is asked only where no measured way is known.
 */

/**
 * The way of the change from [arriving] to [next] where both use one platform (see
 * [OsmStations.sameIsland], [island]): straight across it, from where the one train is left to
 * where the next one is boarded. Null for every other change, and where an end is not known.
 */
fun acrossPlatformWay(arriving: Leg, next: Leg, island: (Leg, Leg) -> Boolean = OsmStations::sameIsland): List<Pair<Double, Double>>? {
    val start = arriving.path.lastOrNull() ?: return null
    val end = next.path.firstOrNull() ?: return null
    return if (island(arriving, next)) listOf(start, end) else null
}

/** True where the tracks of a change on one platform are known and differ: the next train is across, on its other edge. */
fun otherEdge(arriving: Leg, next: Leg): Boolean {
    val from = platformNumber(arriving.arrivalPlatform) ?: return false
    val to = platformNumber(next.departurePlatform) ?: return false
    return from != to
}

/**
 * The rides right before and right after the walk [walk] of [legs] (the same object, else an
 * equal one, else the walk whose times and places fit, see changeRidesAround); null where it is
 * no walk of a change.
 */
fun changeRidesOf(legs: List<Leg>, walk: Leg): Pair<Leg, Leg>? {
    if (!walk.walking || legs.isEmpty()) return null
    val index = legs.indexOfFirst { it === walk }.takeIf { it >= 0 } ?: legs.indexOf(walk)
    if (index >= 0) {
        val before = legs.getOrNull(index - 1)?.takeIf { !it.walking } ?: return null
        val after = legs.getOrNull(index + 1)?.takeIf { !it.walking } ?: return null
        return before to after
    }
    val (before, after) = changeRidesAround(legs, walk)
    return if (before != null && after != null) before to after else null
}

/**
 * The whole minutes to show for a walk planned at [plannedMinutes] whose way was measured at
 * [measuredSeconds] (usual pace, see pacedSeconds) where it is: the measured minutes at the
 * traveller's pace, but never fewer than planned (the times of the journey are the provider's);
 * [otherwise] where nothing was measured.
 */
fun measuredWalkMinutes(plannedMinutes: Long, measuredSeconds: Int?, factor: Double = walkSpeedFactor, otherwise: () -> Long): Long {
    val seconds = measuredSeconds ?: return otherwise()
    return maxOf(plannedMinutes.coerceAtLeast(0), walkSecondsToMinutes(pacedSeconds(seconds, factor)))
}

/**
 * The measured seconds of the change from [arriving] to [next] on foot where the bundled data
 * has its way through the station (see [OsmStations.changeWayPlaces]), not only an estimate;
 * step-free where the setting asks. Null where none is, and while the change walks are not read
 * yet (they are not read here: this may run on the main thread).
 */
fun measuredChangeSeconds(arriving: Leg, next: Leg): Int? {
    if (!OsmStations.loaded || OsmStations.walksPending()) return null
    return try {
        OsmStations.changeWayPlaces(arriving, next, stepFreeWalks) ?: return null
        OsmStations.transferWalkSeconds(arriving, next, stepFreeWalks)
    } catch (e: RuntimeException) {
        null
    }
}

/**
 * True where the walk [walk] of [legs] is a change whose way through the station the bundled
 * paths file has: it is drawn and timed by that way, no foot router for it. Not for a change
 * whose seconds are measured but whose way is in the open air (two stops in the street, some
 * 3,600 of the 9,700 measured pairs of Berlin): the paths file leaves those to the foot router
 * (see tools/build_transfer_walks.py), so the router is asked for them as before. False while
 * the change walks or that complex's ways are not read yet (they are read now, off the main thread).
 */
fun hasMeasuredChangeWay(legs: List<Leg>, walk: Leg): Boolean {
    val (before, after) = changeRidesOf(legs, walk) ?: return false
    if (acrossPlatformWay(before, after) != null) return true
    // Not before the change walks are read (they are not read here: this may run on the main thread).
    if (!OsmStations.loaded || OsmStations.walksPending()) return false
    return try {
        StationPaths.wayFor(before, after) != null
    } catch (e: RuntimeException) {
        false
    }
}

/**
 * The way of the walk [walk] of [legs] to draw: the measured way through the station of its
 * change where it is known (see StationPaths; read on first ask, then its version grows), else
 * the way on foot of [FootPaths].
 */
fun walkPathFor(walk: Leg, legs: List<Leg>?): List<Pair<Double, Double>> {
    // A new way from where the traveller left the walk (see FootPaths.setDetour) wins.
    if (FootPaths.hasDetour(walk)) return FootPaths.pathFor(walk)
    val rides = legs?.let { changeRidesOf(it, walk) }
    // One platform: straight across, no way through the station.
    rides?.let { (before, after) -> acrossPlatformWay(before, after) }?.let { return it }
    rides?.let { (before, after) -> StationPaths.wayFor(before, after)?.points?.takeIf { it.size >= 2 } }?.let { return it }
    return FootPaths.pathFor(walk)
}

/** True where [walkPathFor] draws the measured way of a station for [walk] of [legs] (not while it is re-routed, see FootPaths.setDetour). */
fun drawsStationWay(walk: Leg, legs: List<Leg>?): Boolean {
    if (FootPaths.hasDetour(walk)) return false
    val (before, after) = legs?.let { changeRidesOf(it, walk) } ?: return false
    return acrossPlatformWay(before, after) != null || StationPaths.wayFor(before, after) != null
}

/**
 * The whole minutes to show for the walk [walk] of [legs]: by the measured way of its change
 * where the bundled data has one (see [measuredWalkMinutes]), else as [shownWalkMinutes] has them.
 * Across one platform (see [acrossPlatformWay]) the way itself, never more than planned: the
 * minutes the provider allows there are for its way through the station.
 */
fun shownWalkMinutes(walk: Leg, legs: List<Leg>?): Long {
    if (walk.cycling) return shownWalkMinutes(walk)
    legs?.let { changeRidesOf(it, walk) }?.let { (before, after) -> acrossPlatformWay(before, after) }?.let { way ->
        return acrossPlatformMinutes(way, Duration.between(walk.departure, walk.arrival).toMinutes().coerceAtLeast(0))
    }
    val measured = legs?.let { changeRidesOf(it, walk) }?.let { (before, after) -> measuredChangeSeconds(before, after) }
    val planned = Duration.between(walk.departure, walk.arrival).toMinutes().coerceAtLeast(0)
    return measuredWalkMinutes(planned, measured) { shownWalkMinutes(walk) }
}

/** The minutes of [way] across a platform (see [acrossPlatformWay]), at most the [planned] ones. */
internal fun acrossPlatformMinutes(way: List<Pair<Double, Double>>, planned: Long): Long = minOf(planned, walkMinutesFor(routeMeters(way)))

/** As [walkMinutesAbout], but a walk timed by its measured station way is never "about". */
fun walkMinutesAbout(walk: Leg, legs: List<Leg>?): Boolean =
    walkMinutesAbout(walk) && legs?.let { changeRidesOf(it, walk) }?.let { (b, a) -> measuredChangeSeconds(b, a) } == null

/**
 * The way the walk [walk] of [legs] is watched along for leaving it (see OffRouteWatch): a new
 * way from where the traveller left it, else the measured way through its station where that is
 * drawn (see [drawsStationWay]; the router is not asked for it), else the real way on foot once
 * known. Null while only a straight line is known: a straight line is no way to leave.
 */
fun watchedWalkWay(walk: Leg, legs: List<Leg>?): List<Pair<Double, Double>>? = when {
    FootPaths.hasDetour(walk) -> FootPaths.pathFor(walk)
    drawsStationWay(walk, legs) -> walkPathFor(walk, legs).takeIf { it.size >= 2 }
    FootPaths.status(walk) == FootWay.Real -> FootPaths.pathFor(walk)
    else -> null
}
