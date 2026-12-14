package io.github.jnbp.nextstop.data

/**
 * General rules for the boarding hint where the map decides, not the dataset of change
 * positions (see boardingPositionOf in the ui package): they hold for every station alike,
 * from what OpenStreetMap has mapped there, so no station needs a rule of its own. Pure
 * logic: the platforms and entrances come from [OsmStations].
 */
object BoardingRules {
    /**
     * A stop position farther than this (in metres) from every mapped entrance of the platform
     * is not reached through one of them as far as the map knows: an entrance on its side may
     * simply not be mapped.
     */
    const val ENTRANCE_REACH = 80.0

    /** A stop position within this (in metres) of the axis of a platform of the train lies at that platform. */
    const val AT_PLATFORM = 100.0

    /**
     * The change on one platform by the map: no part of the train, as it does not matter where
     * the doors or stairs are; the hint only says "same platform". Estimated, as it comes from
     * the map, not the dataset.
     */
    val SAME_PLATFORM = ChangePosition(fromPosition = 0.5f, samePlatform = true, estimated = true)

    /**
     * [SAME_PLATFORM] where the train is left at [from] and the next one boarded at [to] on one
     * platform of one station (see [PlatformChange.samePlatform]: an island with both tracks,
     * as a platform ref "3;4" or one platform area with both lines) and the change may be one
     * platform at all ([allowed]: one station, and one family of transport or a known
     * cross-platform interchange). Null otherwise and where either is not known.
     */
    fun samePlatformPosition(from: PlatformChange.Ends?, to: PlatformChange.Ends?, allowed: Boolean): ChangePosition? =
        if (allowed && from != null && to != null && PlatformChange.samePlatform(from, to)) SAME_PLATFORM else null

    /** A lift or escalator within this (in metres) of the axis of a platform is one of that platform. */
    const val LIFT_AT_PLATFORM = 30.0

    /**
     * How much nearer (in metres) to the stop a lift or escalator of the platform must be than
     * every entrance to show a way out at the stop's end: one beside the entrances shows none.
     */
    const val LIFT_NEARER = 50.0

    /**
     * Where the change from the [platforms] of a train to a bus or tram that leaves from [stop]
     * leaves the platform, as the points the estimate is made for; where there are two, the
     * exit first, see [agreedPart]. [exit] is the station exit nearest to the stop by the way
     * (null where none is mapped), [entrances] all mapped entrances of the station that lead to
     * the platform, [lifts] its lifts and escalators.
     *
     * - No exit mapped: the stop itself.
     * - The stop within [ENTRANCE_REACH] of an entrance: that exit.
     * - Else, with the stop at a platform ([AT_PLATFORM]) and a lift or escalator of that
     *   platform clearly nearer to it than every entrance ([LIFT_NEARER]): the stop itself. The platform is left there,
     *   by a way the map has the lift of but not the entrance; the nearest mapped entrance
     *   would send the traveller to the other end.
     * - Else both the exit and the stop: an entrance near the stop may be missing on the map,
     *   or there is none; nothing tells which.
     */
    fun stopTargets(
        stop: Pair<Double, Double>,
        exit: Pair<Double, Double>?,
        entrances: List<Pair<Double, Double>>,
        lifts: List<Pair<Double, Double>>,
        platforms: List<OsmPlatform>,
    ): List<Pair<Double, Double>> {
        if (exit == null || entrances.isEmpty()) return listOf(exit ?: stop)
        val entrance = entrances.minOf { BoardingGeometry.distance(it, stop) }
        if (entrance <= ENTRANCE_REACH) return listOf(exit)
        val atPlatform = platforms.any { segmentMeters(stop, it.a, it.b) <= AT_PLATFORM }
        val lift = lifts.filter { point -> platforms.any { segmentMeters(point, it.a, it.b) <= LIFT_AT_PLATFORM } }
            .minOfOrNull { BoardingGeometry.distance(it, stop) }
        if (atPlatform && lift != null && lift + LIFT_NEARER <= entrance) return listOf(stop)
        return listOf(exit, stop)
    }

    /**
     * The part of the train (0 rear, 1 middle, 2 front) where the estimate by the exit gives
     * [byExit] and the one by the stop itself [byStop] (see [stopTargets]): the exit's where they
     * are at most one third apart, as the way most likely leads through it; null where one says
     * the front and the other the rear, as either could be wrong by the whole train.
     */
    fun agreedPart(byExit: Int, byStop: Int): Int? = if (kotlin.math.abs(byExit - byStop) >= 2) null else byExit
}
