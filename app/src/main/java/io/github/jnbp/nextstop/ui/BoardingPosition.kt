package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.DiagLog
import kotlin.math.abs
import kotlin.math.hypot
import io.github.jnbp.nextstop.data.BoardingDecision
import io.github.jnbp.nextstop.data.BoardingEstimate
import io.github.jnbp.nextstop.data.BoardingGeometry
import io.github.jnbp.nextstop.data.BoardingRules
import io.github.jnbp.nextstop.data.ChangePosition
import io.github.jnbp.nextstop.data.ChangePositions
import io.github.jnbp.nextstop.data.ChangeQuery
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.LookupCache
import io.github.jnbp.nextstop.data.OsmPlatform
import io.github.jnbp.nextstop.data.OsmStation
import io.github.jnbp.nextstop.data.OsmStations
import io.github.jnbp.nextstop.data.PlaceKind
import io.github.jnbp.nextstop.data.PlatformChange
import io.github.jnbp.nextstop.data.StationIdentity
import io.github.jnbp.nextstop.data.StationPaths
import io.github.jnbp.nextstop.data.StationWalkWay
import io.github.jnbp.nextstop.data.WalkSegmentKind
import io.github.jnbp.nextstop.data.Stop
import io.github.jnbp.nextstop.data.Stopover
import io.github.jnbp.nextstop.data.WalkTarget
import io.github.jnbp.nextstop.data.WalkTargetKind
import io.github.jnbp.nextstop.data.departurePointOf
import io.github.jnbp.nextstop.data.normalStationId
import io.github.jnbp.nextstop.data.samePlatformRecordAllowed
import io.github.jnbp.nextstop.data.segmentMeters
import io.github.jnbp.nextstop.data.stationNameKey

// The dataset only knows trains. Buses, trams and ferries are left out; a ride whose provider
// names no product is asked all the same, as the dataset only holds lines of trains.
internal val ROAD_PRODUCTS = setOf("bus", "coach", "tram", "ferry")

/**
 * A change between two trains as the dataset of change positions asks for it: the station
 * and line the traveller arrives with and the station before, the station and line to
 * change to and the station after. [arriving] and [next] are the two rides, also with a walk
 * between them. [arrivingStops] and [nextStops] are the stops of both rides from boarding to
 * getting off, by default those the journey brought; while they are unknown the stations
 * before and after are guessed. [arrivingBeyond] is the stop the arriving vehicle calls at
 * after the change and [nextBefore] the one the departing vehicle comes from, where the runs
 * of the vehicles are known: they settle the direction when the stops in between are not.
 * Null for buses and trams.
 */
fun changeQuery(
    arriving: Leg,
    next: Leg,
    arrivingStops: List<Stopover> = arriving.stopovers,
    nextStops: List<Stopover> = next.stopovers,
    arrivingBeyond: Stopover? = null,
    nextBefore: Stopover? = null,
): ChangeQuery? {
    if (arriving.walking || next.walking) return null
    if (arriving.product in ROAD_PRODUCTS || next.product in ROAD_PRODUCTS) return null
    val fromLine = arriving.line?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val toLine = next.line?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    // The stops of a ride run from where the traveller boards to where they get off.
    val fromStop = arriving.toPlace ?: arrivingStops.lastOrNull()?.place
    val toStop = next.fromPlace ?: nextStops.firstOrNull()?.place
    val fromStation = fromStop?.id ?: return null
    val toStation = toStop?.id ?: return null
    val fromName = fromStop.name.ifEmpty { arriving.to }
    val toName = toStop.name.ifEmpty { next.from }
    // The stop right before the change: the last one of the ride that is not the change
    // station itself (a provider may list it twice, for two platforms). With stops in between
    // it is known; with only the two ends (a ride of one stop, or one whose stops are not
    // loaded) it is the boarding stop, which the dataset then confirms as a neighbour or
    // drops. The same for the stop after.
    val before = arrivingStops.dropLast(1).lastOrNull { !sameStop(it, fromStation, fromName) }
    val after = nextStops.drop(1).firstOrNull { !sameStop(it, toStation, toName) }
    val previousCertain = arrivingStops.size >= 3 && before?.place != null && !sameStop(before, arriving.fromPlace?.id, arriving.from)
    val nextCertain = nextStops.size >= 3 && after?.place != null && !sameStop(after, next.toPlace?.id, next.to)
    val previousStop = before?.place ?: arriving.fromPlace
    val nextStop = after?.place ?: next.toPlace
    return ChangeQuery(
        fromStation = fromStation,
        fromLine = fromLine,
        previousStation = previousStop?.id,
        toStation = toStation,
        toLine = toLine,
        nextStation = nextStop?.id,
        // A ride of truly one stop names its boarding stop as the one before: that is certain too.
        previousCertain = previousCertain || (arrivingStops.size == 2 && arrivingStops === arriving.stopovers),
        nextCertain = nextCertain || (nextStops.size == 2 && nextStops === next.stopovers),
        fromName = fromName,
        previousName = previousStop?.name ?: before?.name ?: arriving.from,
        toName = toName,
        nextName = nextStop?.name ?: after?.name ?: next.to,
        previousExcluded = arrivingBeyond?.place?.id,
        previousExcludedName = arrivingBeyond?.name,
        nextExcluded = nextBefore?.place?.id,
        nextExcludedName = nextBefore?.name,
    )
}

/** True when [stop] is the station [id] (or, without a VBB number in it, the one named [name]). */
private fun sameStop(stop: Stopover, id: String?, name: String?): Boolean {
    val own = stop.place?.id?.let { normalStationId(it) }
    val other = id?.let { normalStationId(it) }
    if (own != null && other != null && own.length == 9 && own.startsWith("900") && other.length == 9 && other.startsWith("900")) {
        return own == other
    }
    // The same stop place by its DHID or UIC code; never by a platform's last number alone.
    val ownId = stop.place?.id
    if (ownId != null && id != null && StationIdentity.stationKey(Stop(ownId, "", null, null, null)) != null &&
        StationIdentity.sameStopPlaceId(ownId, id)
    ) {
        return true
    }
    val key = stationNameKey(stop.place?.name ?: stop.name)
    return key.isNotEmpty() && name != null && key == stationNameKey(name)
}

/** Where to be in [arriving] for the change to [next] by the dataset alone, outside of Compose; null while it is not loaded. */
fun changePositionOf(arriving: Leg, next: Leg): ChangePosition? =
    changeQuery(arriving, next)?.let { ChangePositions.find(it) }?.checkedFor(arriving, next)

/**
 * This record with "same platform" kept only where it may be believed for the change from
 * [arriving] to [next] (see [samePlatformRecordAllowed]): one station, and one family of
 * transport, or S-Bahn and U-Bahn where the dataset names a cross-platform interchange.
 */
fun ChangePosition.checkedFor(arriving: Leg, next: Leg): ChangePosition =
    if (samePlatform && !samePlatformRecordAllowed(arriving, next)) copy(samePlatform = false) else this

/**
 * Where to board [arriving] for the change to [next]: the record of the dataset where it has
 * one, else the same platform by the map (see [samePlatformByMap]), else an estimate from
 * the map (see [geometryPosition]). Outside of Compose; the
 * arguments are those of [changeQuery]. Null for staying on board and where neither knows.
 */
fun boardingPositionOf(
    arriving: Leg,
    next: Leg,
    arrivingStops: List<Stopover> = arriving.stopovers,
    nextStops: List<Stopover> = next.stopovers,
    arrivingBeyond: Stopover? = null,
    nextBefore: Stopover? = null,
): ChangePosition? {
    if (arriving.walking || next.walking) return null
    if (arriving.tripId != null && arriving.tripId == next.tripId) return null
    return BoardingMemo.of(BoardingMemo.Key(arriving, next, arrivingStops, nextStops, arrivingBeyond, nextBefore)) {
        computeBoardingPosition(arriving, next, arrivingStops, nextStops, arrivingBeyond, nextBefore)
    }
}

/**
 * The answers of [boardingPositionOf] (r38anr): a trip asks the same change from many places at
 * once, the hints on the trip page and in the companion (main thread), the notification, the
 * widget and the watch's state (each ride twice per write, and a write with every new way on
 * foot). Each change is worked out once and the answer shared, until the dataset or the map
 * data is another object (a pack or the records were read), so the hints follow the new data.
 * Keyed by the very objects asked with (a journey refreshed brings new legs, and is asked anew);
 * no deep comparison of their ways. Thread-safe (see [LookupCache]).
 */
internal object BoardingMemo {
    /** The arguments of one [boardingPositionOf], equal only for the same objects. */
    class Key(
        val arriving: Leg,
        val next: Leg,
        val arrivingStops: List<Stopover>,
        val nextStops: List<Stopover>,
        val arrivingBeyond: Stopover?,
        val nextBefore: Stopover?,
    ) {
        override fun equals(other: Any?): Boolean = other is Key && other.arriving === arriving && other.next === next &&
            other.arrivingStops === arrivingStops && other.nextStops === nextStops &&
            other.arrivingBeyond === arrivingBeyond && other.nextBefore === nextBefore

        override fun hashCode(): Int {
            var h = System.identityHashCode(arriving)
            h = 31 * h + System.identityHashCode(next)
            h = 31 * h + System.identityHashCode(arrivingStops)
            h = 31 * h + System.identityHashCode(nextStops)
            h = 31 * h + System.identityHashCode(arrivingBeyond)
            return 31 * h + System.identityHashCode(nextBefore)
        }
    }

    // Far more changes than a trip and the journeys shown have (each key holds two legs).
    private val answers = LookupCache<Key, ChangePosition>(64)

    // The data the answers were worked out from; another object of any clears them.
    private var osm: Any? = null
    private var records: Any? = null
    private var regions: Any? = null
    private var ways = -1

    /** The kept answer for [key], else the one [compute] gives now (kept, also none). */
    fun of(key: Key, compute: () -> ChangePosition?): ChangePosition? {
        synchronized(this) {
            val nowOsm = OsmStations.ratingData
            val nowRecords = ChangePositions.ratingRecords
            val nowRegions = ChangePositions.ratingRegions
            // A way of a change read since (StationPaths, for platforms side by side) asks again.
            val nowWays = StationPaths.version.value
            if (nowOsm !== osm || nowRecords !== records || nowRegions !== regions || nowWays != ways) {
                ways = nowWays
                answers.clear()
                osm = nowOsm
                records = nowRecords
                regions = nowRegions
            }
        }
        return answers.getOrCompute(key) { compute() }
    }

    /** Forgets every answer (for tests). */
    fun clear() = answers.clear()
}

/** [boardingPositionOf] itself, without the memo. */
private fun computeBoardingPosition(
    arriving: Leg,
    next: Leg,
    arrivingStops: List<Stopover>,
    nextStops: List<Stopover>,
    arrivingBeyond: Stopover?,
    nextBefore: Stopover?,
): ChangePosition? {
    val query = changeQuery(arriving, next, arrivingStops, nextStops, arrivingBeyond, nextBefore)
    if (query != null) {
        ChangePositions.find(query)?.let { record ->
            DiagLog.d(LOG_TAG) { "boarding ${arriving.line} -> ${next.line}: dataset record" }
            return record.checkedFor(arriving, next)
        }
    }
    samePlatformByMap(arriving, next)?.let { same ->
        DiagLog.d(LOG_TAG) { "boarding ${arriving.line} -> ${next.line}: same platform by the map" }
        return same
    }
    val estimate = geometryPosition(arriving, next, arrivingStops, nextStops)
    DiagLog.d(LOG_TAG) {
        "boarding ${arriving.line} -> ${next.line}: " +
            (if (query == null) "no dataset query" else "no dataset record") +
            ", geometry ${if (estimate == null) "none" else "part ${estimate.part}"}"
    }
    return estimate
}

/**
 * Where to board [arriving] by the map: the direction the train runs in at the change (from
 * its way, else the stop before) and where the departing ride leaves from, ahead or behind.
 * Only for trains; marked as estimated. Null where a position is missing or tells nothing.
 */
fun geometryPosition(
    arriving: Leg,
    next: Leg,
    arrivingStops: List<Stopover> = arriving.stopovers,
    nextStops: List<Stopover> = next.stopovers,
): ChangePosition? {
    if (arriving.walking || next.walking || arriving.product in ROAD_PRODUCTS) return null
    // The platform from OpenStreetMap first: the source's positions are often those of the
    // whole station, for the U-Bahn and the trams in front of it alike (one stop for all).
    val byPlatform = try {
        platformPosition(arriving, next, arrivingStops)
    } catch (e: RuntimeException) {
        DiagLog.w(LOG_TAG, e) { "platform geometry" }
        null
    }
    if (byPlatform === AMBIGUOUS) return null
    if (byPlatform != null) return estimatedPosition(byPlatform.part)
    // The stop positions the source gives, which for many sources are those of the platform;
    // for a bus or tram its own stop position where it is known (see departurePointOf).
    val change = arriving.toPlace?.position ?: arrivingStops.lastOrNull()?.place?.position ?: arriving.path.lastOrNull()
    val departure = departurePointOf(next, nextStops)
    if (change == null || departure == null) {
        DiagLog.d(LOG_TAG) { "geometry: no position (change ${change != null}, departure ${departure != null})" }
        return null
    }
    // The direction of travel: along the way of the ride, else from the stop before, else from boarding.
    val fromPath = BoardingGeometry.tangentPoint(arriving.path, change)
    val fromStop = arrivingStops.dropLast(1).asReversed().firstNotNullOfOrNull { stop ->
        stop.place?.position?.takeIf { BoardingGeometry.distance(it, change) >= BoardingGeometry.MIN_BASE }
    }
    val previous = fromPath ?: fromStop ?: arriving.fromPlace?.position
    if (previous == null) {
        DiagLog.d(LOG_TAG) { "geometry: no direction of travel" }
        return null
    }
    val source = when (previous) {
        fromPath -> "path"
        fromStop -> "previous stop"
        else -> "boarding stop"
    }
    val decision = BoardingGeometry.estimate(previous, change, departure, arriving.product)
    DiagLog.d(LOG_TAG) { "geometry by $source: ${decision.reason}" }
    val estimate = decision.estimate ?: return null
    return estimatedPosition(estimate.part)
}

/** An estimated position in the third [part] of the train (0 rear, 1 middle, 2 front). */
private fun estimatedPosition(part: Int): ChangePosition = ChangePosition(
    fromPosition = when (part) {
        0 -> 0.15f
        2 -> 0.85f
        else -> 0.5f
    },
    samePlatform = false,
    estimated = true,
)

/**
 * Where to board [arriving] by the platform it arrives at, from OpenStreetMap: the direction
 * the train runs along it (from its way, else the stop before, else where it was boarded)
 * and where the change leaves the platform (see [platformExits]). Of several platforms the
 * line may use, the one where its way ends; without a way, all of them must agree. Null where
 * the platform, the direction or where the next ride leaves from is not known; [AMBIGUOUS]
 * where the exit and the stop the change may leave by point to opposite ends of the train
 * (see [BoardingRules.agreedPart]), or where a regional train of unknown length may lean to
 * either end (see [BoardingGeometry.VARIABLE_LENGTHS]): then no estimate is better than one from the coarser
 * points of the stations.
 */
private fun platformPosition(arriving: Leg, next: Leg, arrivingStops: List<Stopover>): BoardingEstimate? {
    // A regional train without its platform number: the platforms of such trains (r40board).
    val (station, platforms) = OsmStations.alightingPlatforms(arriving) ?: OsmStations.regionalPlatforms(arriving) ?: return null
    val exits = platformExits(arriving, next, station, platforms) ?: return null
    val pathEnd = arriving.path.lastOrNull()
    val candidates = if (pathEnd != null && platforms.size > 1) {
        listOfNotNull(platforms.minByOrNull { BoardingGeometry.distance(PlatformChange.middle(it), pathEnd) })
    } else {
        platforms
    }
    val estimates = candidates.map { platform ->
        val parts = exits.map { exit ->
            val decision = platformEstimateOf(arriving, arrivingStops, platform, exit) ?: return null
            // A regional train of unknown length that may stop either way: nothing, not the station's point.
            if (decision.unclear) return AMBIGUOUS
            decision.estimate ?: return null
        }
        val first = parts.firstOrNull() ?: return null
        if (parts.any { BoardingRules.agreedPart(first.part, it.part) == null }) {
            DiagLog.d(LOG_TAG) { "platform geometry: exit and stop at opposite ends" }
            return AMBIGUOUS
        }
        first
    }
    val first = estimates.firstOrNull() ?: return null
    return if (estimates.all { it.part == first.part }) first else null
}

// The answer of [platformPosition] where the change may leave the platform by points that disagree.
private val AMBIGUOUS = BoardingEstimate(part = 1, along = 0.0, across = 0.0, bearing = 0.0, threshold = 0.0)

/** [platformPosition] for one [platform] the change leaves towards [exit]; null where the direction of travel is not known. */
private fun platformEstimateOf(
    arriving: Leg,
    arrivingStops: List<Stopover>,
    platform: OsmPlatform,
    exit: Pair<Double, Double>,
): BoardingDecision? {
    val middle = PlatformChange.middle(platform)
    val fromPath = BoardingGeometry.tangentPoint(arriving.path, middle)
    val fromStop = arrivingStops.dropLast(1).asReversed().firstNotNullOfOrNull { stop ->
        stop.place?.position?.takeIf { BoardingGeometry.distance(it, middle) >= BoardingGeometry.MIN_BASE }
    }
    val previous = fromPath ?: fromStop ?: arriving.fromPlace?.position ?: return null
    val source = when (previous) {
        fromPath -> "path"
        fromStop -> "previous stop"
        else -> "boarding stop"
    }
    val decision = BoardingGeometry.platformEstimate(platform.a, platform.b, previous, exit, arriving.product)
    DiagLog.d(LOG_TAG) { "platform geometry by $source: ${decision.reason}" }
    return decision
}

/**
 * Where the change from [arriving], left at [platforms] of [station], to [next] leaves the
 * platform, as the points whose estimates must agree: for a bus or tram with a known stop
 * position, by [BoardingRules.stopTargets] (the exit nearest to it, or the stop itself where
 * no mapped entrance is near it); for a bus or tram without one or a train at another
 * station, the exit of the station nearest to where [next] leaves from (the source's
 * position where it is not that of the whole station), else that place itself; for a train
 * at another platform of the same station, the point of the platform closest to that one.
 * Null where that is not known, for the same platform (see [samePlatformByMap]), and for
 * platforms side by side (the way between them, by stairs at either end or across a bridge,
 * is not known).
 */
private fun platformExits(
    arriving: Leg,
    next: Leg,
    station: OsmStation,
    platforms: List<OsmPlatform>,
): List<Pair<Double, Double>>? {
    val arrival = arriving.toPlace?.position
    // A position of the source counts only where it is not the one of the whole station.
    fun distinct(point: Pair<Double, Double>?): Pair<Double, Double>? =
        point?.takeIf { arrival == null || BoardingGeometry.distance(it, arrival) >= BoardingGeometry.MIN_GAP }
    val target: Pair<Double, Double>
    if (next.product in ROAD_PRODUCTS) {
        val stop = next.boardingSpot?.position ?: OsmStations.rideSpot(next, boarding = true)?.position
        if (stop != null) {
            val exit = OsmStations.exitToward(station, platforms, stop, arriving.product)?.position
            val targets = BoardingRules.stopTargets(
                stop, exit, OsmStations.platformEntrances(station, arriving.product), station.lifts.map { it.latitude to it.longitude }, platforms,
            )
            DiagLog.d(LOG_TAG) {
                when {
                    targets.size > 1 -> "stop far from all entrances: by the exit, unless the stop is at the other end"
                    targets.first() == stop && exit != null -> "stop far from all entrances, by a lift of the platform: by the stop"
                    else -> "by ${if (exit == null) "the stop" else "the exit"}"
                }
            }
            return targets
        }
        target = distinct(next.fromPlace?.position) ?: distinct(next.path.firstOrNull()) ?: return null
    } else {
        val to = OsmStations.platformEnds(next, boarding = true)
        if (to != null && to.station === station) {
            if (to.platforms.any { it in platforms }) return null
            // Platforms side by side: the way between them by stairs, an escalator or a lift at
            // some point of the platform, from the ways of the changes (r40board2); none known, nothing.
            if (to.platforms.all { other -> platforms.all { sideBySide(it, other) } }) {
                val way = try {
                    BoardingWays.lookup(arriving, next)
                } catch (e: RuntimeException) {
                    DiagLog.w(LOG_TAG, e) { "way of the change" }
                    null
                }
                val leave = way?.let { platformLeavePoint(it, platforms) }
                DiagLog.d(LOG_TAG) { "platforms side by side: ${if (way == null) "no way known" else if (leave == null) "way leaves no platform of the ride" else "by the way's access"}" }
                return leave?.let { listOf(it) }
            }
            return PlatformChange.closestPoints(platforms, to.platforms)?.first?.let { listOf(it) }
        }
        target = to?.platforms?.firstOrNull()?.let { PlatformChange.middle(it) } ?: distinct(next.fromPlace?.position) ?: return null
    }
    return listOf(OsmStations.exitToward(station, platforms, target, arriving.product)?.position ?: target)
}

/**
 * The change from [arriving] to [next] on one platform by the map (see
 * [BoardingRules.samePlatformPosition]), for trains only; null where it is not or not known.
 */
fun samePlatformByMap(arriving: Leg, next: Leg): ChangePosition? {
    if (arriving.walking || next.walking || arriving.product in ROAD_PRODUCTS || next.product in ROAD_PRODUCTS) return null
    return try {
        BoardingRules.samePlatformPosition(
            OsmStations.platformEnds(arriving, boarding = false),
            OsmStations.platformEnds(next, boarding = true),
            samePlatformRecordAllowed(arriving, next),
        )
    } catch (e: RuntimeException) {
        DiagLog.w(LOG_TAG, e) { "same platform by the map" }
        null
    }
}

/** True when the platforms [a] and [b] run within 30 degrees of each other. */
private fun sideBySide(a: OsmPlatform, b: OsmPlatform): Boolean {
    val (eastA, northA) = BoardingGeometry.offset(a.a, a.b)
    val (eastB, northB) = BoardingGeometry.offset(b.a, b.b)
    val lengths = hypot(eastA, northA) * hypot(eastB, northB)
    if (lengths <= 0.0) return true
    return abs(eastA * eastB + northA * northB) / lengths > SIDE_BY_SIDE_COS
}

// The cosine of 30 degrees.
private const val SIDE_BY_SIDE_COS = 0.866

/**
 * True when the map estimate for boarding [arriving] towards [next] wants the stops of the
 * ride: a train whose way is not known, so the stop before the change gives the direction.
 */
fun needsStopsForGeometry(arriving: Leg, next: Leg): Boolean =
    !arriving.walking && !next.walking && arriving.product !in ROAD_PRODUCTS &&
        arriving.path.size < 2 && (arriving.tripId == null || arriving.tripId != next.tripId)

/** The ride after [leg] in [journey], walks left out; null when [leg] is the last ride or not part of it. */
fun rideAfter(journey: Journey, leg: Leg): Leg? {
    val index = journey.legs.indexOfFirst { it === leg }.takeIf { it >= 0 } ?: journey.legs.indexOf(leg)
    if (index < 0) return null
    return journey.legs.drop(index + 1).firstOrNull { !it.walking }
}

private const val LOG_TAG = "ChangePos"

/**
 * For a journey to a place (an address or a point of interest, not a station) that ends on
 * foot after a train: where to board that last ride for the shortest way out of its station
 * toward the place (see [destinationTarget]). The same map estimate as for a change to a bus
 * (see [geometryPosition]): the target stands in for the stop of the bus. Returns the ride and
 * the position; null where it does not apply or is not known.
 */
fun destinationPositionOf(journey: Journey): Pair<Leg, ChangePosition>? {
    val last = journey.legs.lastOrNull() ?: return null
    if (!last.walking) return null
    if (last.toPlace?.kind == PlaceKind.Stop) return null
    val ride = journey.legs.lastOrNull { !it.walking } ?: return null
    if (ride.product in ROAD_PRODUCTS || ride.cancelled) return null
    val target = destinationTarget(last) ?: return null
    // A made-up bus at the target: the estimate leads to it as to a bus outside the station.
    val probe = ride.copy(
        line = null,
        product = "bus",
        tripId = null,
        from = ride.to,
        fromPlace = Stop("", "", target.first, target.second, null),
        path = listOf(target),
        boardingSpot = WalkTarget(WalkTargetKind.StopPosition, null, target.first, target.second),
        stopovers = emptyList(),
        throughRuns = emptyList(),
    )
    val position = try {
        geometryPosition(ride, probe)
    } catch (e: RuntimeException) {
        DiagLog.w(LOG_TAG, e) { "destination geometry" }
        null
    } ?: return null
    return ride to position
}

/**
 * Where the last walk [walk] of a journey leaves the station of the ride before it, for the
 * hint where to board that ride (r40board): the exit it leaves by (OpenStreetMap, see
 * [Leg.walkExit]); where no exit is known (many S-Bahn and regional stations have no mapped
 * entrances), the first stretch of the walk's own way, the point [DESTINATION_LOOKAHEAD]
 * metres along it (without a way of its own, along the straight line from its start to the
 * place), so the direction it leaves in counts, not how far away the place is (a place more
 * than [BoardingGeometry.MAX_GAP] away gave no hint at all); a shorter walk its end. Without
 * its start, the place itself. Null where none of these is known.
 */
fun destinationTarget(walk: Leg): Pair<Double, Double>? {
    walk.walkExit?.position?.let { return it }
    // Without a way of its own, the straight line from where the walk starts to the place.
    val path = walk.path.takeIf { it.size >= 2 } ?: listOfNotNull(walk.fromPlace?.position, walk.toPlace?.position)
    if (path.size >= 2) return pointAlong(path, DESTINATION_LOOKAHEAD)
    return walk.toPlace?.position ?: walk.path.lastOrNull()
}

/** The point [meters] along [path] from its start, or its end where it is shorter. */
internal fun pointAlong(path: List<Pair<Double, Double>>, meters: Double): Pair<Double, Double> {
    var left = meters
    for (index in 1 until path.size) {
        val a = path[index - 1]
        val b = path[index]
        val step = BoardingGeometry.distance(a, b)
        if (step >= left && step > 0.0) {
            val share = left / step
            return (a.first + (b.first - a.first) * share) to (a.second + (b.second - a.second) * share)
        }
        left -= step
    }
    return path.last()
}

// How far along the last walk its direction is taken, where it leaves by no known exit: beyond
// the platform, well within the reach of the estimate (BoardingGeometry.MAX_GAP).
internal const val DESTINATION_LOOKAHEAD = 200.0

/**
 * Where the way of a change between platforms side by side comes from (r40board2): the way
 * through the station of the small map of the change (StationPaths.wayFor, read from the pack
 * off the main thread at the first ask; until then null, and BoardingMemo asks again once read).
 * Replaced in tests.
 */
internal object BoardingWays {
    // As the paths file has it: the map's cut of an end spike would move where it leaves the platform.
    var lookup: (Leg, Leg) -> StationWalkWay? = { arriving, next -> StationPaths.rawWayFor(arriving, next) }
}

/**
 * Where the way [way] of a change leaves the platform it starts on, one of [platforms] (r40board2):
 * the end of its first stretch along the platform, where the stairs, the escalator, the lift or
 * the passage begin; its start where it leaves at once. Null where that point lies on none of
 * [platforms] (more than [LEAVE_NEAR_PLATFORM] metres from each), or the way is empty.
 */
fun platformLeavePoint(way: StationWalkWay, platforms: List<OsmPlatform>): Pair<Double, Double>? {
    val points = way.points
    if (points.isEmpty()) return null
    val first = way.kinds.indexOfFirst { it != WalkSegmentKind.Platform }
    // All along the platform (a way to another stop on it): its end.
    val point = if (first < 0) points.last() else points[first]
    val near = platforms.any { segmentMeters(point, it.a, it.b) <= LEAVE_NEAR_PLATFORM }
    return point.takeIf { near }
}

// How far from the axis of a mapped platform its access may lie (wide island platforms, edges).
private const val LEAVE_NEAR_PLATFORM = 25.0
