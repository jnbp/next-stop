package io.github.jnbp.nextstop.data

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sqrt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/*
 * Air lines drawn along known railways. Where no source lends a train its track (see
 * RoutingSource.withTrack and spliceTrack: a Railjet whose every copy at Transitous is drawn
 * from station to station, a lookup that failed), the long-distance network the app keeps
 * anyway for the map far out (see LongDistanceNetwork: the ways of ICE and IC trains from stop
 * to stop) may still know the railway between two of its stations. Only for drawing: a
 * journey and the course of a trip keep their own way, nothing that decides a route changes.
 * No request and no asset of its own. Pure logic, no Android.
 */

/** A station this close to a way of the network lies on it. */
const val RAIL_FILL_STOP_METERS = 400.0

/** Two ways of the network whose ends lie this close meet there (at the same station). */
const val RAIL_FILL_JOIN_METERS = 300.0

/** At most this many ways of the network are joined for the hop between two stations. */
const val RAIL_FILL_MAX_WAYS = 6

/** A way through the network is at most this many times as long as the straight hop (plus [RAIL_FILL_DETOUR_EXTRA_METERS]). */
const val RAIL_FILL_DETOUR_FACTOR = 1.6

/** See [RAIL_FILL_DETOUR_FACTOR]. */
const val RAIL_FILL_DETOUR_EXTRA_METERS = 2000.0

/**
 * The ways of a railway network (latitude, longitude), each with its box, for finding the ways
 * near a station and the ways that meet at an end.
 */
class RailWays(ways: List<List<Pair<Double, Double>>>) {
    internal val ways: List<List<Pair<Double, Double>>> = ways.filter { way -> way.size >= 2 && way.all { placeOnEarth(it) } }

    // South, north, west, east of every way.
    private val boxes = DoubleArray(this.ways.size * 4).also { boxes ->
        this.ways.forEachIndexed { index, way ->
            boxes[index * 4] = way.minOf { it.first }
            boxes[index * 4 + 1] = way.maxOf { it.first }
            boxes[index * 4 + 2] = way.minOf { it.second }
            boxes[index * 4 + 3] = way.maxOf { it.second }
        }
    }

    /** The indexes of the ways whose box, widened by [meters], holds [point]. */
    internal fun near(point: Pair<Double, Double>, meters: Double): List<Int> {
        val lat = meters / 111_320.0
        val lon = meters / (111_320.0 * cos(point.first * PI / 180).coerceAtLeast(0.01))
        return ways.indices.filter { index ->
            point.first >= boxes[index * 4] - lat && point.first <= boxes[index * 4 + 1] + lat &&
                point.second >= boxes[index * 4 + 2] - lon && point.second <= boxes[index * 4 + 3] + lon
        }
    }

    /** The ways with an end within [meters] of [point]: the index and true where it is their first point. */
    internal fun endsNear(point: Pair<Double, Double>, meters: Double): List<Pair<Int, Boolean>> {
        val found = ArrayList<Pair<Int, Boolean>>()
        ways.forEachIndexed { index, way ->
            if (railMeters(way.first(), point) <= meters) found.add(index to true)
            if (railMeters(way.last(), point) <= meters) found.add(index to false)
        }
        return found
    }
}

/** Where a point comes to lie on a way: on its [segment] (from point [segment] to the next) at [share] of it, [at], [meters] away. */
internal class OnWay(val segment: Int, val share: Double, val at: Pair<Double, Double>, val meters: Double)

/** The point of [way] nearest to [point] (see [OnWay]); [way] has at least two points. */
internal fun nearestOnWay(point: Pair<Double, Double>, way: List<Pair<Double, Double>>): OnWay {
    val scale = cos(point.first * PI / 180) * 111_320.0
    var best = OnWay(0, 0.0, way[0], Double.MAX_VALUE)
    for (index in 0 until way.size - 1) {
        val a = way[index]
        val b = way[index + 1]
        val ax = (a.second - point.second) * scale
        val ay = (a.first - point.first) * 111_320.0
        val dx = (b.second - a.second) * scale
        val dy = (b.first - a.first) * 111_320.0
        val length = dx * dx + dy * dy
        val share = if (length <= 0.0) 0.0 else (-(ax * dx + ay * dy) / length).coerceIn(0.0, 1.0)
        val x = ax + dx * share
        val y = ay + dy * share
        val meters = sqrt(x * x + y * y)
        if (meters < best.meters) {
            best = OnWay(index, share, (a.first + (b.first - a.first) * share) to (a.second + (b.second - a.second) * share), meters)
        }
    }
    return best
}

/** The piece of [way] from [from] to [to] (both on it), backwards along it where [to] comes first. */
internal fun wayPiece(way: List<Pair<Double, Double>>, from: OnWay, to: OnWay): List<Pair<Double, Double>> {
    val forward = from.segment < to.segment || from.segment == to.segment && from.share <= to.share
    val inner = if (forward) way.subList(from.segment + 1, to.segment + 1) else way.subList(to.segment + 1, from.segment + 1).asReversed()
    return listOf(from.at) + inner + listOf(to.at)
}

/** Where a way is entered at its first point ([first]) or at its last. */
private fun wayEnd(way: List<Pair<Double, Double>>, first: Boolean): OnWay =
    if (first) OnWay(0, 0.0, way.first(), 0.0) else OnWay(way.size - 2, 1.0, way.last(), 0.0)

/**
 * The railway between the stations at [start] and [end] along the ways of [rail]: along one
 * way that passes both (within [RAIL_FILL_STOP_METERS]), else along up to [RAIL_FILL_MAX_WAYS]
 * ways that meet at their ends (within [RAIL_FILL_JOIN_METERS]); the shortest such way, never
 * longer than the straight hop allows (see [RAIL_FILL_DETOUR_FACTOR]). Null where none is found.
 */
fun railBetween(start: Pair<Double, Double>, end: Pair<Double, Double>, rail: RailWays): List<Pair<Double, Double>>? {
    var best: List<Pair<Double, Double>>? = null
    var bestMeters = railMeters(start, end) * RAIL_FILL_DETOUR_FACTOR + RAIL_FILL_DETOUR_EXTRA_METERS

    fun follow(index: Int, entry: OnWay, before: List<Pair<Double, Double>>, beforeMeters: Double, visited: Set<Int>) {
        val way = rail.ways[index]
        val exit = nearestOnWay(end, way)
        if (exit.meters <= RAIL_FILL_STOP_METERS) {
            val piece = wayPiece(way, entry, exit)
            val meters = beforeMeters + pathLengthMeters(piece)
            if (meters < bestMeters) {
                bestMeters = meters
                best = before + piece
            }
            return
        }
        if (visited.size >= RAIL_FILL_MAX_WAYS) return
        for (first in listOf(true, false)) {
            val piece = wayPiece(way, entry, wayEnd(way, first))
            val pieceMeters = pathLengthMeters(piece)
            // Back to the end it was entered by: the ways that meet there were tried from there.
            if (pieceMeters <= 0.0) continue
            val meters = beforeMeters + pieceMeters
            val tip = piece.last()
            // Too long already for a way on to the end.
            if (meters + railMeters(tip, end) >= bestMeters) continue
            for ((next, atFirst) in rail.endsNear(tip, RAIL_FILL_JOIN_METERS)) {
                if (next in visited) continue
                follow(next, wayEnd(rail.ways[next], atFirst), before + piece, meters, visited + next)
            }
        }
    }

    for (index in rail.near(start, RAIL_FILL_STOP_METERS)) {
        val entry = nearestOnWay(start, rail.ways[index])
        if (entry.meters <= RAIL_FILL_STOP_METERS) follow(index, entry, emptyList(), 0.0, setOf(index))
    }
    // A way of the network that is itself only an air line (a feed without shapes) is no railway.
    return best?.takeIf { longestGap(it) <= TRACK_STRAIGHT_MAX_METRES }
}

/**
 * [path], the way of a train through [stops] (their positions in order, null where one has
 * none), with its air hops (see [airHops]) drawn along [rail] where it knows the railway
 * between their stations (see [railBetween]). The other hops keep their own way; [path]
 * itself where nothing changes. As spliceTrack, with the network in place of one lent track.
 */
fun railFilled(path: List<Pair<Double, Double>>, stops: List<Pair<Double, Double>?>, rail: RailWays): List<Pair<Double, Double>> {
    if (rail.ways.isEmpty()) return path
    val air = airHops(path, stops)
    if (air.isEmpty()) return path
    val placed = stops.indices.filter { stops[it] != null }
    val own = if (path.size >= 2) path else placed.map { stops[it]!! }
    val ownIndexes = stopIndexes(own, stops)
    val result = ArrayList<Pair<Double, Double>>(own.size)
    var taken = false
    for ((a, b) in placed.zipWithNext()) {
        val fromRail = if (a in air) railBetween(stops[a]!!, stops[b]!!, rail) else null
        if (fromRail != null) taken = true
        val section = fromRail ?: own.subList(ownIndexes[a]!!, maxOf(ownIndexes[a]!!, ownIndexes[b]!!) + 1)
        section.forEachIndexed { index, point -> if (index > 0 || result.lastOrNull() != point) result.add(point) }
    }
    if (!taken) return path
    val head = own.subList(0, ownIndexes[placed.first()]!!)
    val tail = own.subList(minOf(own.size, ownIndexes[placed.last()]!! + 1), own.size)
    return head + result + tail
}

/**
 * The railway network for drawing air hops (see [railFilled]): the long-distance network as the
 * map shows it ([take]), and the ways drawn with it per ride, the last few kept. [version]
 * counts up when the network changes, so the maps draw their rides again.
 */
object RailFill {
    private const val SIZE = 32

    @Volatile
    private var rail: RailWays? = null

    private val drawnWays = object : LinkedHashMap<String, List<Pair<Double, Double>>>(SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<Pair<Double, Double>>>?): Boolean = size > SIZE
    }

    private val versionFlow = MutableStateFlow(0)

    /** Counts up whenever the network changes. */
    val version: StateFlow<Int> = versionFlow.asStateFlow()

    /** Takes [ways] as the network (see LongDistanceNetwork); the ways drawn before are forgotten. */
    fun take(ways: List<List<Pair<Double, Double>>>) {
        rail = RailWays(ways)
        synchronized(drawnWays) { drawnWays.clear() }
        versionFlow.update { it + 1 }
    }

    /**
     * The way to draw for a ride of [product] named [line] with the way [path] through [stops]
     * (see [railFilled]): only a train across the land (see runsOnRails); [path] itself
     * otherwise or without a network. Kept under [key] (the trip and what is drawn of it).
     */
    fun drawn(
        key: String?,
        product: String,
        line: String?,
        path: List<Pair<Double, Double>>,
        stops: List<Pair<Double, Double>?>,
    ): List<Pair<Double, Double>> {
        val known = rail ?: return path
        if (!runsOnRails(product, line) || stops.count { it != null } < 2) return path
        val kept = key?.let { "$it|${path.size}|${path.firstOrNull()}|${path.lastOrNull()}|${stops.size}" }
        kept?.let { synchronized(drawnWays) { drawnWays[it] } }?.let { return it }
        val way = railFilled(path, stops, known)
        kept?.let { synchronized(drawnWays) { drawnWays[it] = way } }
        return way
    }
}

private fun pathLengthMeters(points: List<Pair<Double, Double>>): Double {
    var total = 0.0
    for (index in 1 until points.size) total += railMeters(points[index - 1], points[index])
    return total
}

private fun railMeters(a: Pair<Double, Double>, b: Pair<Double, Double>): Double {
    val north = (b.first - a.first) * 111_320.0
    val east = (b.second - a.second) * 111_320.0 * cos((a.first + b.first) / 2 * PI / 180)
    return sqrt(north * north + east * east)
}
