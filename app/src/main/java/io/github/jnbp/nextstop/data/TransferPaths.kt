package io.github.jnbp.nextstop.data

import kotlin.math.cos
import kotlin.math.sqrt

/*
 * The ways of the change walks through the stations (© OpenStreetMap contributors, ODbL 1.0):
 * transfer-paths-berlin.json and osm-regions/transfer-paths-<state>.json, built by
 * tools/build_transfer_walks.py --paths beside the walks of TransferWalks.kt, one complex in
 * the same order and with the same platform and stop indices. Read only for the small map of a
 * change (see StationPaths), one complex at a time.
 */

/** What a part of a walk through a station is (one letter in the paths file). */
enum class WalkSegmentKind(val code: Char) {
    Open('o'), Tunnel('t'), Corridor('c'), Bridge('b'), Steps('s'), Escalator('e'), Lift('l'), Ramp('r'), Platform('p');

    /** True for a part under a roof or below ground (drawn dashed on the small map). */
    val covered: Boolean get() = this == Tunnel || this == Corridor

    companion object {
        fun of(code: Char): WalkSegmentKind = values().firstOrNull { it.code == code } ?: Open
    }
}

/**
 * A walk through a station: [points] from start to end, [kinds] one per segment (one fewer
 * than the points), and the platform numbers at its ends where it starts or ends at a platform.
 */
data class StationWalkWay(
    val points: List<Pair<Double, Double>>,
    val kinds: List<WalkSegmentKind>,
    val fromRef: String? = null,
    val toRef: String? = null,
) {
    /** The same walk the other way round. */
    fun reversed(): StationWalkWay = StationWalkWay(points.reversed(), kinds.reversed(), toRef, fromRef)
}

/** One walk of the paths file: the way from i to j, and the step-free one where it differs. */
class TransferPathEntry(val line: String, val kinds: String, val freeLine: String?, val freeKinds: String?)

/** The ways of one complex: [refs] the platform numbers by platform index, [ways] by pair (smaller index first). */
class TransferPathStation(val id: String, val name: String, val refs: List<String>, private val ways: Map<Long, TransferPathEntry>) {
    /**
     * The way from the place with index [from] to [to] (platforms first, then stops, as in the
     * walks file), the step-free one where [stepFree] and known; null where none is known.
     */
    fun way(from: Int, to: Int, stepFree: Boolean): StationWalkWay? {
        val entry = ways[TransferWalkStation.pairKey(minOf(from, to), maxOf(from, to))] ?: return null
        val line = if (stepFree && entry.freeLine != null) entry.freeLine else entry.line
        val kinds = if (stepFree && entry.freeKinds != null) entry.freeKinds else entry.kinds
        val points = decodePolyline(line)
        if (points.size < 2 || kinds.length != points.size - 1) return null
        val forward = StationWalkWay(
            points,
            kinds.map { WalkSegmentKind.of(it) },
            refs.getOrNull(minOf(from, to))?.takeIf { it.isNotBlank() },
            refs.getOrNull(maxOf(from, to))?.takeIf { it.isNotBlank() },
        )
        return if (from <= to) forward else forward.reversed()
    }

    companion object {
        /** An entry of "g": [i, j, line, kinds] or [i, j, line, kinds, freeLine, freeKinds]. */
        fun build(id: String, name: String, refs: List<String>, rows: List<List<Any?>>): TransferPathStation {
            val ways = HashMap<Long, TransferPathEntry>()
            for (row in rows) {
                if (row.size < 4) continue
                val i = (row[0] as? Number)?.toInt() ?: continue
                val j = (row[1] as? Number)?.toInt() ?: continue
                val line = row[2] as? String ?: continue
                val kinds = row[3] as? String ?: continue
                ways[TransferWalkStation.pairKey(minOf(i, j), maxOf(i, j))] =
                    TransferPathEntry(line, kinds, row.getOrNull(4) as? String, row.getOrNull(5) as? String)
            }
            return TransferPathStation(id, name, refs, ways)
        }
    }
}

/** The points of a polyline encoded with Google's algorithm at 6 decimals (as the paths file has them). */
fun decodePolyline(text: String): List<Pair<Double, Double>> {
    val out = ArrayList<Pair<Double, Double>>()
    var index = 0
    var lat = 0L
    var lon = 0L
    while (index < text.length) {
        val values = LongArray(2)
        for (k in 0..1) {
            var shift = 0
            var result = 0L
            while (true) {
                if (index >= text.length) return out
                val b = text[index++].code - 63
                result = result or ((b and 0x1F).toLong() shl shift)
                shift += 5
                if (b < 0x20) break
            }
            values[k] = if (result and 1L != 0L) (result shr 1).inv() else result shr 1
        }
        lat += values[0]
        lon += values[1]
        out.add(lat / 1e6 to lon / 1e6)
    }
    return out
}

/**
 * The pair of places (indices of [station]) whose way the small map of a change from one of
 * [from] to one of [to] shows: the longest walk, as [changeWalkSeconds] counts it; null where a
 * place or a walk is not known or one is only an estimate.
 */
fun changeWayPair(station: TransferWalkStation, from: List<WalkEnd>, to: List<WalkEnd>, stepFree: Boolean): Pair<Int, Int>? {
    var best: Pair<Int, Int>? = null
    var longest = -1
    for (a in from) for (b in to) {
        val i = station.indexOf(a) ?: return null
        val j = station.indexOf(b) ?: return null
        val walk = station.walk(i, j) ?: return null
        if (walk.estimate) return null
        val seconds = walk.seconds(stepFree)
        if (seconds > longest) {
            longest = seconds
            best = i to j
        }
    }
    return best
}

/**
 * The parts of a walk worth naming in its summary, with where each starts on the way (0 start,
 * 1 end): a tunnel or underpass, a corridor or passage, a bridge, steps, a ramp, each run once
 * (lifts and escalators are named from the station data, see walkDetails). A covered part or a
 * bridge shorter than [minMeters] is left out (a door's frame, a roof over the stairs).
 */
fun wayParts(way: StationWalkWay, minMeters: Double = 8.0): List<Pair<Double, WalkSegmentKind>> {
    val points = way.points
    if (points.size < 2 || way.kinds.size != points.size - 1) return emptyList()
    val lengths = (0 until points.size - 1).map { flatWayMeters(points[it], points[it + 1]) }
    val total = lengths.sum().takeIf { it > 0.0 } ?: return emptyList()
    val out = ArrayList<Pair<Double, WalkSegmentKind>>()
    var start = 0
    var done = 0.0
    while (start < way.kinds.size) {
        val kind = way.kinds[start]
        var end = start
        var meters = 0.0
        while (end < way.kinds.size && way.kinds[end] == kind) {
            meters += lengths[end]
            end++
        }
        val named = when (kind) {
            WalkSegmentKind.Steps, WalkSegmentKind.Ramp -> true
            WalkSegmentKind.Tunnel, WalkSegmentKind.Corridor, WalkSegmentKind.Bridge -> meters >= minMeters
            else -> false
        }
        if (named && out.lastOrNull()?.second != kind) out.add(done / total to kind)
        done += meters
        start = end
    }
    return out
}

private fun flatWayMeters(a: Pair<Double, Double>, b: Pair<Double, Double>): Double {
    val north = (b.first - a.first) * 111_320.0
    val east = (b.second - a.second) * 111_320.0 * cos(Math.toRadians((a.first + b.first) / 2))
    return sqrt(north * north + east * east)
}

/** The complex ([region] of its pack, [id], [name]) and the places [from] and [to] of a change's way (see OsmStations.changeWayPlaces). */
data class ChangeWayPlaces(val region: String, val id: String, val name: String, val from: Int, val to: Int)

/**
 * [way] with the platform numbers the provider names for the rides ([arrivalPlatform] of the
 * one left, [departurePlatform] of the one boarded) at its ends that are platforms; the
 * numbers of OpenStreetMap ("6;7", the whole island) where the provider names none.
 */
fun withRideTracks(way: StationWalkWay, arrivalPlatform: String?, departurePlatform: String?): StationWalkWay = way.copy(
    fromRef = way.fromRef?.let { arrivalPlatform?.trim()?.takeIf { it.isNotEmpty() } ?: it },
    toRef = way.toRef?.let { departurePlatform?.trim()?.takeIf { it.isNotEmpty() } ?: it },
)
