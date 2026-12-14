package io.github.jnbp.nextstop.data

/*
 * Ways of rides without the short runs back that a provider's shape has where it was stitched
 * together stop by stop: a part from one stop to the next can run past the station (or into it,
 * to the point of the whole station) and the next part start behind that, so the way runs
 * forward, back and forward again. On the map that is a zigzag or a loop at the station, with a
 * direction arrow pointing back (S41, 0.3). Pure logic, no Android.
 */

/** A way that turns by this much or more at one point runs back the way it came. */
const val BACKTRACK_DEGREES = 150.0

/**
 * A run back that rejoins the way it came within this many metres (along the way from where it
 * turned) is a fault of the shape; a longer one is a real reversal (a train in a terminus
 * station that leaves the way it came, a hairpin), and stays.
 */
const val BACKTRACK_METERS = 300.0

/** A way back that keeps this close to the way it came runs along it. */
const val BACKTRACK_NEAR_METERS = 25.0

/**
 * True for a ride of [product] on tracks (U-Bahn, tram, S-Bahn, trains), whose way never runs
 * back a short stretch between two stops. A bus, a coach or a ferry may (a turning place, a
 * pier on the other bank) and keeps its way as it is.
 */
fun ridesOnTracks(product: String): Boolean = product == "subway" || product == "tram" || runsOnRails(product)

/**
 * [path] without its short runs back: where the way turns back by [minTurn] degrees or more and
 * the run back rejoins the way it came (within [near] metres of it) after at most [maxMeters],
 * the forward run past that point and the run back are left out, and the way goes on from where
 * it rejoined. A run back that does not rejoin, or only after [maxMeters], stays. [path] itself
 * (the same instance) where nothing is left out.
 */
fun withoutBacktracks(
    path: List<Pair<Double, Double>>,
    maxMeters: Double = BACKTRACK_METERS,
    near: Double = BACKTRACK_NEAR_METERS,
    minTurn: Double = BACKTRACK_DEGREES,
): List<Pair<Double, Double>> {
    if (path.size < 3) return path
    // Cut in place: a cut moves the rest of the list along, but makes no new lists (a cut per
    // station on a long way made three copies of the whole way each time).
    val p = ArrayList(PathJoin.deduped(path))
    var changed = false
    var i = 1
    // Each cut leaves out at least one point, so this ends.
    while (i < p.size - 1) {
        if (PathJoin.turnDegrees(p[i - 1], p[i], p[i + 1]) < minTurn) {
            i++
            continue
        }
        // The way it came: back from the turn until [maxMeters] lie behind.
        var start = i - 1
        var behind = PathJoin.meters(p[start], p[i])
        while (start > 0 && behind < maxMeters) {
            behind += PathJoin.meters(p[start - 1], p[start])
            start--
        }
        // The last point of the run back within [maxMeters] that lies beside the way it came.
        var rejoin = -1
        var run = 0.0
        for (k in i + 1 until p.size) {
            run += PathJoin.meters(p[k - 1], p[k])
            if (run > maxMeters) break
            if (PathJoin.nearest(p, p[k], start, i).meters <= near) rejoin = k
        }
        if (rejoin < 0) {
            i++
            continue
        }
        val hit = PathJoin.nearest(p, p[rejoin], start, i)
        // The point after it must leave the way it came, or go on along it in its direction:
        // a way that still runs back there is a real reversal, longer than [maxMeters].
        val after = p.getOrNull(rejoin + 1)
        val onward = after == null || PathJoin.nearest(p, after, start, i).let { next ->
            next.meters > near || next.index > hit.index || (next.index == hit.index && next.share >= hit.share)
        }
        if (!onward) {
            i++
            continue
        }
        cutBetween(p, hit.index, rejoin, hit.point)
        changed = true
        i = maxOf(1, hit.index)
    }
    return if (changed) p else path
}

/**
 * [p] (without repeated points) with its points after [from] up to [to] replaced by [point], and
 * then, as PathJoin.deduped would, without points that repeat the one before them: only the new
 * joins can, the rest of [p] had none.
 */
private fun cutBetween(p: ArrayList<Pair<Double, Double>>, from: Int, to: Int, point: Pair<Double, Double>) {
    p.subList(from + 1, to + 1).clear()
    p.add(from + 1, point)
    var k = from + 1
    while (k < p.size) {
        if (PathJoin.meters(p[k - 1], p[k]) <= PathJoin.SAME_METERS) {
            p.removeAt(k)
        } else if (p[k] === point) {
            k++
        } else {
            // A point of the way behind the cut, kept: from here on its joins are the old ones.
            break
        }
    }
}

/** [ride] with its way without short runs back (see [withoutBacktracks]) where it rides on tracks; [ride] itself where nothing changes. */
fun withoutBacktracks(ride: Leg): Leg {
    if (ride.walking || !ridesOnTracks(ride.product) || ride.path.size < 3) return ride
    val path = withoutBacktracks(ride.path)
    return if (path === ride.path) ride else ride.copy(path = path)
}

/** [course] with its way without short runs back (see [withoutBacktracks]) where it runs on tracks; [course] itself where nothing changes. */
fun withoutBacktracks(course: TripCourse): TripCourse {
    if (!ridesOnTracks(course.product) || course.path.size < 3) return course
    val path = withoutBacktracks(course.path)
    return if (path === course.path) course else course.copy(path = path)
}
