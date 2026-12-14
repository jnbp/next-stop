package io.github.jnbp.nextstop.data

/**
 * The way of a change for the map of the watch (r43wway): [points] from where the ride before
 * is left to where the next one is boarded; [known] false while only the straight line between
 * the two ends is known (then the phone sends the plan again once the way came in).
 */
data class WatchChangeWay(val points: List<Pair<Double, Double>>, val known: Boolean)

/**
 * The way of a change as the small map of the phone draws it (WalkMapFold there): the way
 * through the station where it is known ([station], StationPaths), else the real way on foot
 * ([foot], more than its two ends: FootPaths), else the straight line from [start] to [end].
 */
fun watchChangeWay(
    station: List<Pair<Double, Double>>?,
    foot: List<Pair<Double, Double>>,
    start: Pair<Double, Double>,
    end: Pair<Double, Double>,
): WatchChangeWay = when {
    station != null && station.size >= 2 -> WatchChangeWay(station, known = true)
    foot.size > 2 -> WatchChangeWay(foot, known = true)
    else -> WatchChangeWay(listOf(start, end), known = false)
}

/**
 * The minutes on foot the map of a change on the watch says: those of the change as the phone
 * counts them ([changeMinutes], JourneyChange.walkMinutes, as its change card) where it has
 * any, else those of the way drawn ([drawnMinutes]); null without either.
 */
fun watchChangeMinutes(changeMinutes: Long?, drawnMinutes: Long?): Long? =
    changeMinutes?.takeIf { it > 0 } ?: drawnMinutes

/**
 * The walk of a change for the time line of the watch ("changeWalk" of the plan): the phone's
 * minutes of the change ([changeMinutes]) where fewer than those of its walk legs
 * ([walkMinutes], a walk the provider stretched over the wait), and for a change without a
 * walk leg ([hasWalk] false) whenever it has any, so its chip says minutes, not metres.
 */
fun planChangeWalk(changeMinutes: Long, walkMinutes: Long, hasWalk: Boolean): Long? = when {
    !hasWalk -> changeMinutes.takeIf { it > 0 }
    changeMinutes < walkMinutes -> changeMinutes
    else -> null
}
