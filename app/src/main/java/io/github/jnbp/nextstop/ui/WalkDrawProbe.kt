package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.PathJoin
import kotlin.math.roundToLong

/**
 * rv166: what the small map of a walk handed to the big map and what the big map then drew, for
 * the walkthrough (step "change: the same walk on both maps"): the two must be the same points,
 * and the big map must draw no dotted link to the walk's ends (seen 14.12.: Hannover Gl. 11 to
 * Gl. 3 and Zoologischer Garten U9 to S5 each had one or two pieces more on the big map).
 */
object WalkDrawProbe {
    /** The hash of the points of the way the small map handed over last (see WalkWayHandoff.hand). */
    @Volatile
    var handed: Int? = null
        private set

    /** The hash of the points of the walk the big map drew last. */
    @Volatile
    var drawn: Int? = null
        private set

    /** Dotted ways the big map drew besides the walk that touch its ends (see walkEndLinks); 0 is right. */
    @Volatile
    var extraWalkSegments: Int = 0
        private set

    fun clear() {
        handed = null
        drawn = null
        extraWalkSegments = 0
    }

    fun handed(points: List<Pair<Double, Double>>) {
        handed = walkPointsHash(points)
    }

    fun drawnOnBigMap(points: List<Pair<Double, Double>>, extra: Int) {
        drawn = walkPointsHash(points)
        extraWalkSegments = extra
    }
}

/** rv166: a hash of [points] to a tenth of a metre or so (7 decimals), the same for the same way. */
fun walkPointsHash(points: List<Pair<Double, Double>>): Int =
    points.fold(17) { hash, (lat, lon) -> 31 * (31 * hash + (lat * 1e7).roundToLong().hashCode()) + (lon * 1e7).roundToLong().hashCode() }

/**
 * rv166: how many of the dotted ways [dotted] start or end at an end of the walk [points]
 * (within [WALK_END_TOUCH_METERS]): links to it that its small map does not draw.
 */
fun walkEndLinks(dotted: List<List<Pair<Double, Double>>>, points: List<Pair<Double, Double>>): Int {
    if (points.size < 2) return 0
    val ends = listOf(points.first(), points.last())
    return dotted.count { way ->
        way.size >= 2 && listOf(way.first(), way.last()).any { p -> ends.any { PathJoin.meters(it, p) <= WALK_END_TOUCH_METERS } }
    }
}

const val WALK_END_TOUCH_METERS = 3.0
