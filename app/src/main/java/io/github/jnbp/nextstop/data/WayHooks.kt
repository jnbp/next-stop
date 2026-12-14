package io.github.jnbp.nextstop.data

/*
 * Ends of ways without hooks and spikes. A provider's way of a train often starts at the point
 * of the stop (beside the track, on the platform or at the middle of the station), runs from
 * there sideways onto the track, sometimes past the platform, and only then turns the way the
 * train goes: a hook or a "Z" at the start of the line where the walk to it ends (a change from
 * an RE to the S-Bahn, 0.3). A way through a station can run out from a platform and straight
 * back (an escalator up and the level above walked back over it): flat on a map a spike at the
 * pin of the platform. Pure logic, no Android.
 */

/** A first stretch of a ride this short that the way leaves at this angle or more is a stub to the track. */
const val STUB_METERS = 60.0
const val STUB_TURN_DEGREES = 60.0

/** A turn this sharp within [HOOK_METERS] of an end, the way after it passing that end, is a hook. */
const val HOOK_TURN_DEGREES = 100.0
const val HOOK_METERS = 150.0

/** The way after a stub or hook passes the end within this many metres. */
const val HOOK_NEAR_METERS = 60.0

/** A walk that runs out from an end at most this far and back within [SPIKE_NEAR_METERS] of it has a spike there. */
const val SPIKE_METERS = 60.0
const val SPIKE_NEAR_METERS = 8.0
const val SPIKE_TURN_DEGREES = 150.0

/** True for a ride of [product] on rails or the U-Bahn whose way never turns sharply right at a stop (not a tram: it may loop). */
fun ridesOnRailTracks(product: String): Boolean = product == "subway" || runsOnRails(product)

/** The index of the point of [p] after [index] that is not the same point; null where there is none. */
private fun nextDistinct(p: List<Pair<Double, Double>>, index: Int): Int? {
    for (k in index + 1 until p.size) if (PathJoin.meters(p[index], p[k]) > PathJoin.SAME_METERS) return k
    return null
}

/** The index of the point [length] metres along [p] from [from] (its last point where it is shorter). */
private fun indexAlong(p: List<Pair<Double, Double>>, from: Int, length: Double): Int {
    var run = 0.0
    for (k in from + 1 until p.size) {
        run += PathJoin.meters(p[k - 1], p[k])
        if (run >= length) return k
    }
    return p.lastIndex
}

/**
 * Where the way [p] (repeated points allowed) goes on after a hook at its start: the first
 * point within [maxMeters] along it where it turns by [minTurn] degrees or more ([stubTurn] at
 * the end of a first stretch of at most [stubMeters]) and after which it passes its start
 * within [near] metres; the point it passes nearest. Null where it has none.
 */
internal fun startHook(
    p: List<Pair<Double, Double>>,
    maxMeters: Double,
    near: Double,
    minTurn: Double,
    stubMeters: Double = 0.0,
    stubTurn: Double = minTurn,
): PathJoin.Hit? {
    if (p.size < 3) return null
    var before = 0
    var along = 0.0
    var first = true
    while (true) {
        val at = nextDistinct(p, before) ?: return null
        val after = nextDistinct(p, at) ?: return null
        along += PathJoin.meters(p[before], p[at])
        if (along > maxMeters) return null
        val turn = PathJoin.turnDegrees(p[before], p[at], p[after])
        val sharp = turn >= minTurn || (first && along <= stubMeters && turn >= stubTurn)
        if (sharp) {
            // The way after the turn, as far as the way to it and [near] more: it comes back by then.
            val hit = PathJoin.nearest(p, p[0], at, indexAlong(p, at, 2 * along + near))
            if (hit.meters <= near) return hit
        }
        first = false
        before = at
    }
}

/**
 * The way of a ride [path] on rails without the stub or hook at each end (see [startHook]): it
 * starts where its first point lies beside the way the train then goes (the projection of the
 * stop or platform onto the track) and ends likewise. [path] itself where nothing changes.
 */
fun withoutEndHooks(path: List<Pair<Double, Double>>): List<Pair<Double, Double>> {
    if (path.size < 3) return path
    var p = PathJoin.deduped(path)
    var changed = false
    for (end in 0..1) {
        // At most a few cuts per end: each one shortens the way.
        for (round in 0 until 3) {
            val hit = startHook(p, HOOK_METERS, HOOK_NEAR_METERS, HOOK_TURN_DEGREES, STUB_METERS, STUB_TURN_DEGREES) ?: break
            val cut = PathJoin.deduped(listOf(hit.point) + p.subList(hit.index + 1, p.size))
            if (cut.size < 2) break
            p = cut
            changed = true
        }
        p = p.asReversed().toList()
    }
    return if (changed) p else path
}

/** [ride] with its way without hooks at its ends (see [withoutEndHooks]) where it runs on rails; [ride] itself otherwise. */
fun withoutEndHooks(ride: Leg): Leg {
    if (ride.walking || !ridesOnRailTracks(ride.product) || ride.path.size < 3) return ride
    val path = withoutEndHooks(ride.path)
    return if (path === ride.path) ride else ride.copy(path = path)
}

/**
 * [way] through a station without the spike at each end: where it runs out from an end at most
 * [SPIKE_METERS] and turns straight back to within [SPIKE_NEAR_METERS] of it, it goes from that
 * end straight to where it came back. Both ends stay where they are (the pins of the
 * platforms); each part keeps its kind. [way] itself where nothing changes.
 */
fun withoutEndSpikes(way: StationWalkWay): StationWalkWay {
    if (way.points.size < 3 || way.kinds.size != way.points.size - 1) return way
    var points = way.points
    var kinds = way.kinds
    var changed = false
    for (end in 0..1) {
        val hit = startHook(points, SPIKE_METERS, SPIKE_NEAR_METERS, SPIKE_TURN_DEGREES)
        if (hit != null) {
            val newPoints = ArrayList<Pair<Double, Double>>()
            val newKinds = ArrayList<WalkSegmentKind>()
            newPoints.add(points[0])
            val kind = kinds[hit.index]
            if (PathJoin.meters(points[0], hit.point) > PathJoin.SAME_METERS &&
                PathJoin.meters(hit.point, points[hit.index + 1]) > PathJoin.SAME_METERS
            ) {
                newPoints.add(hit.point)
                newKinds.add(kind)
            }
            newPoints.addAll(points.subList(hit.index + 1, points.size))
            newKinds.add(kind)
            newKinds.addAll(kinds.subList(hit.index + 1, kinds.size))
            points = newPoints
            kinds = newKinds
            changed = true
        }
        points = points.asReversed().toList()
        kinds = kinds.asReversed().toList()
    }
    return if (changed) way.copy(points = points, kinds = kinds) else way
}

/**
 * The rides of [legs] around the walk [walk] of a change that is no leg of them (the way on foot
 * a small map of a change shows, see changeFocusWalk): the ride it starts from (left where and
 * when the walk starts) and the one it leads to (boarded where and when it ends); null where
 * not found.
 */
fun changeRidesAround(legs: List<Leg>, walk: Leg): Pair<Leg?, Leg?> {
    val before = legs.indexOfFirst { !it.walking && it.arrival == walk.departure && it.to == walk.from }
    val after = legs.indexOfFirst { !it.walking && it.departure == walk.arrival && it.from == walk.to }
    return legs.getOrNull(before) to legs.getOrNull(after)?.takeIf { after > before }
}

/**
 * The way on foot [way] of a change joined to the rides around it: from where the ride before
 * ends ([rideEnd]) and on to where the next one starts ([rideStart]), each cut where that point
 * lies beside the way, so it does not run past it and back (see PathJoin.attachStart).
 */
fun joinedChangeWalk(
    way: List<Pair<Double, Double>>,
    rideEnd: Pair<Double, Double>?,
    rideStart: Pair<Double, Double>?,
): List<Pair<Double, Double>> {
    if (way.size < 2) return way
    var path = way
    if (rideEnd != null) path = PathJoin.attachStart(path, rideEnd, always = true)
    if (rideStart != null) path = PathJoin.attachEnd(path, rideStart, always = true)
    return PathJoin.smoothEnds(path)
}

/**
 * The measured way through a station [way] (see StationPaths) as a map draws it between the
 * ride before it ([rideBefore], its way) and the ride after it ([rideAfter]) (rv159): exactly
 * as its small map draws it, never cut short to where a ride's way happens to end (that is
 * what [joinedChangeWalk] does for a way on foot, and it cut the stairs and lifts off the
 * platform end of the way). Where an end of the way lies more than [STATION_JOIN_METERS] off
 * the way of its ride, a straight link joins it to the nearest point of that ride.
 */
fun joinedStationWalk(
    way: List<Pair<Double, Double>>,
    rideBefore: List<Pair<Double, Double>>?,
    rideAfter: List<Pair<Double, Double>>?,
): List<Pair<Double, Double>> {
    if (way.size < 2) return way
    val head = rideBefore?.takeIf { it.isNotEmpty() }?.let { PathJoin.nearest(it, way.first()) }?.takeIf { it.meters > STATION_JOIN_METERS }?.point
    val tail = rideAfter?.takeIf { it.isNotEmpty() }?.let { PathJoin.nearest(it, way.last()) }?.takeIf { it.meters > STATION_JOIN_METERS }?.point
    return listOfNotNull(head) + way + listOfNotNull(tail)
}

/** An end of a measured way through a station this close to the way of its ride needs no link to it. */
const val STATION_JOIN_METERS = 15.0

/** The body of clippedRide (RoutingSource.kt), here to be tested without Android: see there. */
fun clippedAtStops(ride: Leg): Leg {
    if (ride.walking || ride.path.size < 2) return ride
    // First without the runs back of a shape stitched stop by stop (zigzags at the stations of the S41).
    var path = withoutBacktracks(ride).path
    // On rails without the stub from the point of a stop onto the track and the hook back (see
    // withoutEndHooks), before and after the cuts: a cut at a stop beside the stub left the stub
    // and the "Z" at the start of the line where the walk to it ends (RE to S-Bahn, 0.3).
    val rails = ridesOnRailTracks(ride.product)
    if (rails) path = withoutEndHooks(path)
    ride.fromPlace?.position?.let { path = PathJoin.clipStartAtStop(path, it) }
    ride.toPlace?.position?.let { path = PathJoin.clipEndAtStop(path, it) }
    if (rails) path = withoutEndHooks(path)
    return if (path == ride.path) ride else ride.copy(path = path)
}

/**
 * rv166: the way of a ride as the big map draws it beside a walk that ends at [walkEnd] (the pin
 * of the platform or stop position): cut where the ride passes nearest to it and led on to the
 * pin itself, after it ([arriving], the ride left there) or before it (the ride boarded there).
 * Before, a straight dotted link joined the pin to the ride (see joinedStationWalk), which the
 * small map of the walk never has: the big map showed the walk with one or two extra pieces.
 * A ride that does not pass within [RIDE_TO_WALK_METERS] of the pin stays as it is.
 */
fun rideToWalkEnd(ride: List<Pair<Double, Double>>, walkEnd: Pair<Double, Double>, arriving: Boolean): List<Pair<Double, Double>> {
    if (ride.size < 2) return ride
    val hit = PathJoin.nearest(ride, walkEnd)
    if (hit.meters > RIDE_TO_WALK_METERS) return ride
    val end = walkEnd.takeIf { hit.meters > 1.0 }
    return if (arriving) {
        (ride.subList(0, hit.index + 1) + hit.point + listOfNotNull(end)).distinctConsecutive()
    } else {
        (listOfNotNull(end) + hit.point + ride.subList(hit.index + 1, ride.size)).distinctConsecutive()
    }
}

/** A ride passing farther than this from the end of a walk is not led on to it (see rideToWalkEnd). */
const val RIDE_TO_WALK_METERS = 250.0

private fun List<Pair<Double, Double>>.distinctConsecutive(): List<Pair<Double, Double>> =
    filterIndexed { index, point -> index == 0 || point != this[index - 1] }
