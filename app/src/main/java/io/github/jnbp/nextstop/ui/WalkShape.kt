package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.FootPaths
import io.github.jnbp.nextstop.data.FootWay
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.OsmLine
import io.github.jnbp.nextstop.data.OsmStations
import io.github.jnbp.nextstop.data.PathJoin
import io.github.jnbp.nextstop.data.StationPaths
import io.github.jnbp.nextstop.data.StationWalkWay
import io.github.jnbp.nextstop.data.WalkDetails
import io.github.jnbp.nextstop.data.WalkSegmentKind
import io.github.jnbp.nextstop.data.WalkTarget
import io.github.jnbp.nextstop.data.WalkTargetKind
import io.github.jnbp.nextstop.data.acrossPlatformMinutes
import io.github.jnbp.nextstop.data.acrossPlatformWay
import io.github.jnbp.nextstop.data.platformNumber
import io.github.jnbp.nextstop.data.changeRidesAround
import io.github.jnbp.nextstop.data.changeRidesOf
import io.github.jnbp.nextstop.data.hasMeasuredChangeWay
import io.github.jnbp.nextstop.data.joinedChangeWalk
import io.github.jnbp.nextstop.data.joinedStationWalk
import io.github.jnbp.nextstop.data.plainStopName
import io.github.jnbp.nextstop.data.railChange
import io.github.jnbp.nextstop.data.routeMeters
import io.github.jnbp.nextstop.data.shownWalkMinutes
import io.github.jnbp.nextstop.data.walkDetails
import io.github.jnbp.nextstop.data.walkMinutesFor
import io.github.jnbp.nextstop.data.wayParts

/*
 * One walk, as every map draws it (rv147). Before, each small map (the walk's own, the change
 * between two stop positions, the change without a walk leg, the way to a stop position) and the
 * big map each worked out the way, its ends and what lies along it on their own: the small map
 * of a change through a station took the measured way through it (tunnels, stairs, "Gl. 5"),
 * while "open the big map" handed over a walk along the foot router's way and the followed trip
 * drew a straight dotted link, without the platform labels. Now the way of a walk is worked out
 * here only ([walkWayOf]: the source of truth for its geometry), and what is shown with it
 * ([WalkShape]: ends, labels, details) from that; the small maps, the big map's overlay, its
 * route layer and the card over the big map all take it from here.
 */

/** What an end of a walk is labelled with on a map. */
sealed interface WalkEndLabel {
    /** Its own short text: "4" of "Pos. 4", the letter of an entrance. */
    data class Text(val text: String) : WalkEndLabel

    /** The track of a platform the way through a station starts or ends at ("Gl. 5"). */
    data class Track(val ref: String) : WalkEndLabel

    /** An entrance without a short letter. */
    data object Entrance : WalkEndLabel
}

/** Which way a walk takes on the map: the one place it is decided (see the file's comment). */
enum class WalkWayKind {
    /** A walk of its own (a leg of the journey, or one built for the big map, see [boardingWalk]). */
    Leg,

    /** A change between two stop positions of buses or trams without a walk leg (see hasSpotWalkMap). */
    Spots,

    /** From a ride to the stop position of the next bus or tram at a stop of many positions. */
    Boarding,

    /** A change without a walk leg whose next ride is boarded elsewhere (see hasChangeMap). */
    Change,
}

/**
 * The way of a walk to draw: [walk] (a leg of the journey or one built for the change, its path
 * this way), [path] as drawn, the [target] it leads to (the last point where it is not on the
 * path), whether only the straight line is known ([straight]), the measured way through a
 * station where there is one ([stationWay], with what each segment is), the rides it comes from
 * and leads to where it is a change ([arriving], [next]) and the ride of a stop position it
 * leads to ([ride], for its colour).
 */
data class WalkWay(
    val kind: WalkWayKind,
    val walk: Leg,
    val path: List<Pair<Double, Double>>,
    val target: Pair<Double, Double>?,
    val straight: Boolean,
    val stationWay: StationWalkWay?,
    val arriving: Leg? = null,
    val next: Leg? = null,
    val ride: Leg? = null,
    val change: Pair<Leg, Leg>? = null,
    /** Both rides use one platform (see acrossPlatformWay): the way is straight across it, past no stairs or lifts. */
    val onePlatform: Boolean = false,
) {
    /** The points of the way to its target. */
    val points: List<Pair<Double, Double>>
        get() = if (target != null && path.lastOrNull() != target) path + target else path

    val segments: List<WalkSegmentKind> get() = stationWay?.kinds.orEmpty()
}

/**
 * A walk with everything shown with it: its [way], the labels of its ends, the stop position
 * lines there, whether the target is a stop position, and what OpenStreetMap knows along it
 * ([details]); [summaryPos], [minutes], [targetName] for the line of text below a small map.
 * The ride ends ([startRide], [targetRide]) give the colours of the ends where they have one.
 */
data class WalkShape(
    val way: WalkWay,
    val startLabel: WalkEndLabel?,
    val targetLabel: WalkEndLabel?,
    val startRide: Leg?,
    val targetRide: Leg?,
    val startLines: List<OsmLine>,
    val targetLines: List<OsmLine>,
    val targetIsPosition: Boolean,
    val details: WalkDetails,
    val summaryPos: String?,
    val minutes: Long?,
    val targetName: String?,
) {
    val walk: Leg get() = way.walk
    val path: List<Pair<Double, Double>> get() = way.path
    val points: List<Pair<Double, Double>> get() = way.points
    val target: Pair<Double, Double>? get() = way.target
    val segments: List<WalkSegmentKind> get() = way.segments
    val wayParts: List<Pair<Double, WalkSegmentKind>> get() = way.stationWay?.let { wayParts(it) }.orEmpty()
}

/**
 * Where the ways come from: the measured ways through stations and the foot router's ways.
 * Replaced in tests only.
 */
internal object WalkWaySources {
    var stationWay: (Leg, Leg) -> StationWalkWay? = { arriving, next -> StationPaths.wayFor(arriving, next) }
    var acrossPlatform: (Leg, Leg) -> List<Pair<Double, Double>>? = { arriving, next -> acrossPlatformWay(arriving, next) }
    var footWay: (Pair<Double, Double>, Pair<Double, Double>) -> List<Pair<Double, Double>> = { a, b -> FootPaths.wayBetween(a, b) }
    var footPath: (Leg) -> List<Pair<Double, Double>> = { FootPaths.pathFor(it) }
    var straightBetween: (Pair<Double, Double>, Pair<Double, Double>) -> Boolean = { a, b -> FootPaths.statusBetween(a, b) == FootWay.Straight }
    var straightWalk: (Leg) -> Boolean = { FootPaths.status(it) == FootWay.Straight }

    fun reset() {
        stationWay = { arriving, next -> StationPaths.wayFor(arriving, next) }
        acrossPlatform = { arriving, next -> acrossPlatformWay(arriving, next) }
        footWay = { a, b -> FootPaths.wayBetween(a, b) }
        footPath = { FootPaths.pathFor(it) }
        straightBetween = { a, b -> FootPaths.statusBetween(a, b) == FootWay.Straight }
        straightWalk = { FootPaths.status(it) == FootWay.Straight }
    }
}

/**
 * Which way the change from [arriving] to [next] without a walk leg of its own takes, in the
 * order its small map is chosen (see BlueChange, the companion and the journey detail); null
 * where it shows none.
 */
fun changeWayKind(arriving: Leg, next: Leg): WalkWayKind? = when {
    hasSpotWalkMap(arriving, next) -> WalkWayKind.Spots
    arriving.boardingSpot == null && arriving.alightingSpot == null && hasBoardingPositionMap(next) -> WalkWayKind.Boarding
    !hasBoardingPositionMap(next) && hasChangeMap(arriving, next) -> WalkWayKind.Change
    else -> null
}

/** The way of the change from [arriving] to [next] without a walk leg of its own (see [changeWayKind]); null where it has none. */
fun changeWalkWay(arriving: Leg, next: Leg): WalkWay? = when (changeWayKind(arriving, next)) {
    WalkWayKind.Spots -> spotsWay(arriving, next)
    WalkWayKind.Boarding -> {
        val start = arriving.path.lastOrNull() ?: arriving.toPlace?.position ?: next.fromPlace?.position
        boardingWay(next, start)?.copy(arriving = arriving, next = next)
    }
    WalkWayKind.Change -> stationChangeWay(arriving, next)
    else -> null
}

/** Between two stop positions of buses or trams (see SpotWalkMap). */
fun spotsWay(arriving: Leg, next: Leg): WalkWay? {
    val from = arriving.alightingSpot ?: return null
    val to = next.boardingSpot ?: return null
    // rv166: the stop positions themselves where a ride's way ends elsewhere: a bus's way from the
    // provider often ends at the middle of its station (U Mehringdamm: a side street north of the
    // street its positions are on), and the walk then started there, not at the position left.
    val start = arriving.path.lastOrNull()?.takeIf { PathJoin.meters(it, from.position) <= SPOT_PATH_END_METERS } ?: from.position
    val end = next.path.firstOrNull()?.takeIf { PathJoin.meters(it, to.position) <= SPOT_PATH_END_METERS } ?: to.position
    val path = WalkWaySources.footWay(start, end).ifEmpty { listOf(start, end) }
    return WalkWay(
        WalkWayKind.Spots, spotWalk(arriving, next, path), path, end,
        straight = WalkWaySources.straightBetween(start, end), stationWay = null, arriving = arriving, next = next,
    )
}

/** A ride's way ending farther than this from its stop position ends elsewhere (see spotsWay). */
const val SPOT_PATH_END_METERS = 25.0

/** From a ride's end (or the stop's own point, [from]) to the stop position where [ride] is boarded. */
fun boardingWay(ride: Leg, from: Pair<Double, Double>?): WalkWay? {
    val spot = ride.boardingSpot ?: return null
    val start = from ?: ride.fromPlace?.position ?: return null
    val end = spot.position
    val path = WalkWaySources.footWay(start, end).ifEmpty { listOf(start, end) }
    return WalkWay(
        WalkWayKind.Boarding, boardingWalk(ride, path), path, end,
        straight = WalkWaySources.straightBetween(start, end), stationWay = null, ride = ride,
    )
}

/** A change without a walk leg whose next ride is boarded elsewhere: through the station where its way is measured. */
fun stationChangeWay(arriving: Leg, next: Leg): WalkWay? {
    val ends = changeEndsOf(arriving, next) ?: return null
    val station = WalkWaySources.stationWay(arriving, next)?.takeIf { it.points.size >= 2 }
    val path = station?.points ?: WalkWaySources.footWay(ends.start, ends.end).ifEmpty { listOf(ends.start, ends.end) }
    val target = station?.points?.last() ?: ends.end
    return WalkWay(
        WalkWayKind.Change, spotWalk(arriving, next, path), path, target,
        straight = station == null && WalkWaySources.straightBetween(ends.start, ends.end),
        stationWay = station, arriving = arriving, next = next,
    )
}

/**
 * The way of the walk leg [walk], between the rides [change] where it is the walk of a change:
 * straight across where both stop at one platform (see acrossPlatformWay), the measured way
 * through the station where it is known, else its way on foot.
 */
fun legWalkWay(walk: Leg, change: Pair<Leg, Leg>?): WalkWay {
    change?.let { WalkWaySources.acrossPlatform(it.first, it.second) }?.let { across ->
        return WalkWay(WalkWayKind.Leg, walk, across, across.last(), straight = false, stationWay = null, change = change, onePlatform = true)
    }
    val station = change?.let { WalkWaySources.stationWay(it.first, it.second) }?.takeIf { it.points.size >= 2 }
    val path = station?.points ?: WalkWaySources.footPath(walk)
    // A way through the station leads to the platform itself, not to the entrance the walk aims for.
    val target = walk.walkTarget?.takeUnless { station != null && it.kind != WalkTargetKind.StopPosition }
    return WalkWay(
        WalkWayKind.Leg, walk, path, target?.position ?: station?.points?.last(),
        straight = station == null && WalkWaySources.straightWalk(walk), stationWay = station, change = change,
    )
}

/**
 * The way of [walk] shown on the big map, opened from a small map of [legs] (its journey):
 * a walk leg of them by [legWalkWay]; a walk built for a change without a walk leg (see
 * [changeFocusWalk]) as the small map of that change has it, by the rides around it; a walk to
 * the stop position of a ride of them as its small map has it. The same way as the small map
 * it was opened from, whatever came in since.
 */
fun focusedWalkWay(walk: Leg, legs: List<Leg>?): WalkWay {
    if (legs != null && legs.none { it === walk } && walk !in legs) {
        val (before, after) = changeRidesAround(legs, walk)
        if (before != null && after != null) changeWalkWay(before, after)?.let { return it }
        val target = walk.walkTarget
        if (target != null) {
            val ride = legs.firstOrNull { !it.walking && it.boardingSpot == target && it.from == walk.from && it.departure == walk.departure }
            if (ride != null) boardingWay(ride, walk.path.firstOrNull())?.let { return it }
        }
    }
    return legWalkWay(walk, legs?.let { changeRidesOf(it, walk) })
}

/** The rides [this] way is the change between, where it is one: the walk's, else those it was worked out from. */
val WalkWay.changeRides: Pair<Leg, Leg>?
    get() = change ?: arriving?.let { a -> next?.let { a to it } }

/**
 * [this] way worked out again from the same inputs, once a way on foot or through a station
 * came in since (rv159): the big map keeps the very way its small map handed over (see
 * [WalkWayHandoff]), not one found again from another copy of the journey. Null where it no
 * longer has one.
 */
fun WalkWay.again(): WalkWay? = when (kind) {
    WalkWayKind.Leg -> legWalkWay(walk, change)
    WalkWayKind.Spots -> arriving?.let { a -> next?.let { n -> spotsWay(a, n) } }
    WalkWayKind.Boarding -> ride?.let { boardingWay(it, path.firstOrNull())?.copy(arriving = arriving, next = next) }
    WalkWayKind.Change -> arriving?.let { a -> next?.let { n -> stationChangeWay(a, n) } }
}

/**
 * The way a small map (or the card of a change) hands to the big map when it is opened from
 * there (rv159): the screens pass the walk on (onFocusWalk), and before, the big map worked
 * out its way again from whatever journey it was given, which could be another copy of it or
 * miss the rides around the walk. Now the opener hands its way here, and the walk in focus
 * (see WalkFocus) takes it, by the identity of its walk.
 */
internal object WalkWayHandoff {
    @Volatile
    private var handed: WalkWay? = null

    /** Hands [way] over and gives its walk, to pass on to onFocusWalk. */
    fun hand(way: WalkWay): Leg {
        handed = way
        WalkDrawProbe.handed(way.points)
        return way.walk
    }

    /** The walk handed over as [from] is passed on as [to] (another copy of the same leg, see the companion). */
    fun moved(from: Leg, to: Leg) {
        val way = handed ?: return
        if (to !== from && way.walk === from) handed = way.copy(walk = to)
    }

    /** The way handed over for [walk], if the last one handed is its. */
    fun wayFor(walk: Leg): WalkWay? = handed?.takeIf { it.walk === walk }

    fun clear() {
        handed = null
    }
}

/** The way of the walk in [focus] on the big map: the one its small map handed over (see [WalkWayHandoff]), else [focusedWalkWay]. */
fun focusWay(focus: WalkFocus): WalkWay = focus.way?.let { it.again() ?: it } ?: focusedWalkWay(focus.walk, focus.journey?.legs)

/**
 * The points a map draws for [way] between the ride before it ([rideBefore], its way) and the
 * ride after it ([rideAfter]) (rv159): a measured way through a station exactly as its small
 * map draws it (see joinedStationWalk), any other way joined to the rides (see joinedChangeWalk).
 */
fun drawnWalkPoints(way: WalkWay, rideBefore: List<Pair<Double, Double>>?, rideAfter: List<Pair<Double, Double>>?): List<Pair<Double, Double>> =
    if (way.stationWay != null) {
        joinedStationWalk(way.points, rideBefore, rideAfter)
    } else {
        joinedChangeWalk(way.points, rideBefore?.lastOrNull(), rideAfter?.firstOrNull())
    }

/** Whether [leg] of a journey is the walk of [way] (the same leg, or a copy of it from another copy of the journey). */
fun isFocusedWalk(way: WalkWay, leg: Leg): Boolean {
    if (way.kind != WalkWayKind.Leg || !leg.walking) return false
    val walk = way.walk
    // Another copy of the journey (live times came in since): the same walk between the same places, near the same time.
    return leg === walk || leg == walk ||
        (leg.from == walk.from && leg.to == walk.to && kotlin.math.abs(java.time.Duration.between(walk.departure, leg.departure).toMinutes()) <= SAME_WALK_MINUTES)
}

/** Whether [way] is the way of the change from [arriving] to [next] without a walk leg (see changeWalkWay). */
fun isFocusedChange(way: WalkWay, arriving: Leg, next: Leg): Boolean {
    if (way.kind == WalkWayKind.Leg) return false
    val a = way.arriving ?: return false
    val n = way.next ?: return false
    return sameRide(a, arriving) && sameRide(n, next)
}

/** rv166: whether [ride] is the ride whose stop position [way] leads to, without a ride before it (see boardingWay). */
fun isFocusedBoarding(way: WalkWay, ride: Leg): Boolean {
    if (way.kind != WalkWayKind.Boarding || way.arriving != null) return false
    val boarded = way.ride ?: return false
    return sameRide(boarded, ride)
}

/** Two copies of a walk this many minutes apart or less are the same walk (live times move them). */
private const val SAME_WALK_MINUTES = 30L

private fun sameRide(a: Leg, b: Leg): Boolean =
    a === b || a == b || (a.line == b.line && a.from == b.from && a.to == b.to && a.plannedDeparture == b.plannedDeparture && a.departure.toLocalDate() == b.departure.toLocalDate())

/** The walk the big map shows for the change from [arriving] to [next] without a walk leg (#191): its way's. */
internal fun changeFocusWalk(arriving: Leg, next: Leg): Leg? = changeWalkWay(arriving, next)?.walk

/** The shape of a way across one platform: its two tracks, and nothing on the way (no escalator of that platform is taken). */
private fun onePlatformShape(way: WalkWay): WalkShape {
    val (arriving, next) = way.change!!
    val planned = java.time.Duration.between(way.walk.departure, way.walk.arrival).toMinutes().coerceAtLeast(0)
    return WalkShape(
        way = way,
        startLabel = platformNumber(arriving.arrivalPlatform)?.let { WalkEndLabel.Track(it) },
        targetLabel = platformNumber(next.departurePlatform)?.let { WalkEndLabel.Track(it) },
        startRide = null,
        targetRide = null,
        startLines = emptyList(),
        targetLines = emptyList(),
        targetIsPosition = false,
        details = WalkDetails.EMPTY,
        summaryPos = null,
        minutes = acrossPlatformMinutes(way.path, planned),
        targetName = null,
    )
}

/** [way] with what is shown with it (see [WalkShape]). */
fun walkShapeOf(way: WalkWay): WalkShape {
    val points = way.points
    if (way.onePlatform) return onePlatformShape(way)
    return when (way.kind) {
        WalkWayKind.Leg -> {
            val walk = way.walk
            val station = way.stationWay
            val target = walk.walkTarget?.takeUnless { station != null && it.kind != WalkTargetKind.StopPosition }
            val exit = walk.walkExit?.takeIf { station == null }
            val change = way.change
            val details = walkDetails(
                points,
                targetPos = target?.takeIf { it.kind == WalkTargetKind.StopPosition }?.label,
                entrance = target?.takeIf { it.kind == WalkTargetKind.Entrance },
                exit = exit,
                roadPositions = change == null || !railChange(listOf(change.first, walk, change.second), walk),
            )
            WalkShape(
                way = way,
                startLabel = station?.fromRef?.let { WalkEndLabel.Track(it) }
                    ?: exit?.takeIf { it.position == way.path.firstOrNull() }?.label?.takeIf { it.length <= 3 }?.let { WalkEndLabel.Text(it) },
                targetLabel = when {
                    target == null -> station?.toRef?.let { WalkEndLabel.Track(it) }
                    target.kind == WalkTargetKind.StopPosition -> target.label?.let { WalkEndLabel.Text(it) }
                    else -> target.label?.takeIf { it.length <= 3 }?.let { WalkEndLabel.Text(it) } ?: WalkEndLabel.Entrance
                },
                startRide = null,
                targetRide = null,
                startLines = emptyList(),
                targetLines = target?.let { linesOf(it) }.orEmpty(),
                targetIsPosition = target?.kind == WalkTargetKind.StopPosition,
                details = details,
                summaryPos = target?.takeIf { it.kind == WalkTargetKind.StopPosition }?.label,
                // As the card of the walk says: planned, but never fewer than the drawn way takes.
                minutes = if (walk.cycling) null else shownWalkMinutes(walk, change?.let { listOf(it.first, walk, it.second) }),
                targetName = walk.to.plainStopName(),
            )
        }
        WalkWayKind.Spots -> {
            val arriving = way.arriving!!
            val next = way.next!!
            val from = arriving.alightingSpot
            val to = next.boardingSpot
            WalkShape(
                way = way,
                startLabel = from?.label?.let { WalkEndLabel.Text(it) },
                targetLabel = to?.label?.let { WalkEndLabel.Text(it) },
                startRide = arriving,
                targetRide = next,
                startLines = from?.let { linesOf(it) }.orEmpty(),
                targetLines = to?.let { linesOf(it) }.orEmpty(),
                targetIsPosition = true,
                details = walkDetails(points, targetPos = to?.label, startPos = from?.label),
                summaryPos = to?.label,
                minutes = walkMinutesFor(routeMeters(way.path)),
                targetName = null,
            )
        }
        WalkWayKind.Boarding -> {
            val ride = way.ride!!
            val spot = ride.boardingSpot
            WalkShape(
                way = way,
                startLabel = null,
                targetLabel = spot?.label?.let { WalkEndLabel.Text(it) },
                startRide = null,
                targetRide = ride,
                startLines = emptyList(),
                targetLines = spot?.let { linesOf(it) }.orEmpty(),
                targetIsPosition = true,
                details = walkDetails(points, targetPos = spot?.label),
                summaryPos = spot?.label,
                minutes = walkMinutesFor(routeMeters(way.path)),
                targetName = null,
            )
        }
        WalkWayKind.Change -> {
            val arriving = way.arriving!!
            val next = way.next!!
            val from = arriving.alightingSpot
            val to = next.boardingSpot
            val station = way.stationWay
            WalkShape(
                way = way,
                startLabel = from?.label?.let { WalkEndLabel.Text(it) } ?: station?.fromRef?.let { WalkEndLabel.Track(it) },
                targetLabel = to?.label?.let { WalkEndLabel.Text(it) } ?: station?.toRef?.let { WalkEndLabel.Track(it) },
                startRide = arriving,
                targetRide = next,
                startLines = from?.let { linesOf(it) }.orEmpty(),
                targetLines = to?.let { linesOf(it) }.orEmpty(),
                targetIsPosition = to != null,
                details = walkDetails(points, targetPos = to?.label, startPos = from?.label, roadPositions = !railChange(listOf(arriving, next), way.walk)),
                summaryPos = to?.label,
                minutes = walkMinutesFor(routeMeters(way.path)),
                targetName = null,
            )
        }
    }
}

/** Whether the way on foot of [way] should be asked for: not for a change whose measured way through the station is known. */
fun wantsFootWay(way: WalkWay): Boolean = when (way.kind) {
    WalkWayKind.Leg -> way.change.let { it == null || !hasMeasuredChangeWay(listOf(it.first, way.walk, it.second), way.walk) }
    WalkWayKind.Change -> way.stationWay == null
    else -> true
}

/** The two ends the foot router is asked for, for a way not of a walk leg; null for a walk leg (asked by the walk). */
fun footWayEnds(way: WalkWay): Pair<Pair<Double, Double>, Pair<Double, Double>>? = when (way.kind) {
    WalkWayKind.Leg -> null
    WalkWayKind.Change -> way.arriving?.let { a -> way.next?.let { n -> changeEndsOf(a, n) } }?.let { it.start to it.end }
    else -> way.path.firstOrNull()?.let { start -> way.target?.let { start to it } }
}

/** The way on foot to the stop position of [ride] along [path], as a walk to show on the map; no leg of the journey. */
internal fun boardingWalk(ride: Leg, path: List<Pair<Double, Double>>): Leg = Leg(
    line = null,
    product = "",
    walking = true,
    from = ride.from,
    to = ride.from,
    departure = ride.departure,
    plannedDeparture = null,
    arrival = ride.departure,
    plannedArrival = null,
    departurePlatform = null,
    arrivalPlatform = null,
    direction = null,
    cancelled = false,
    path = path,
    fromPlace = ride.fromPlace,
    toPlace = ride.fromPlace,
    walkTarget = ride.boardingSpot,
)

/** The way on foot between two rides along [path], as a walk to show on the map; it is no leg of the journey. */
internal fun spotWalk(arriving: Leg, next: Leg, path: List<Pair<Double, Double>>): Leg = Leg(
    line = null,
    product = "",
    walking = true,
    from = arriving.to,
    to = next.from,
    departure = arriving.arrival,
    plannedDeparture = null,
    arrival = next.departure,
    plannedArrival = null,
    departurePlatform = null,
    arrivalPlatform = null,
    direction = null,
    cancelled = false,
    path = path,
    fromPlace = arriving.toPlace,
    toPlace = next.fromPlace,
)

private fun linesOf(target: WalkTarget): List<OsmLine> = when {
    target.kind != WalkTargetKind.StopPosition -> emptyList()
    OsmStations.loaded -> OsmStations.linesAt(target)
    else -> target.lines
}
