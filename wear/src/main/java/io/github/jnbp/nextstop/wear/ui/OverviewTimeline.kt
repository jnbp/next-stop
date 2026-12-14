package io.github.jnbp.nextstop.wear.ui

import io.github.jnbp.nextstop.wear.data.ChangeMap
import io.github.jnbp.nextstop.wear.data.PlanRide
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sqrt

/*
 * "Time travel" on the overview of the live trip: the list of the whole connection is also a
 * time line. Scrolling it (with the crown or a swipe) moves through the trip, and a small pill
 * at the top tells the time and place of the row in the middle and the buffer of the next
 * change from there. Pure, so the rows and their times are tested.
 */

/** The kinds of rows of the overview that stand for a moment of the trip. */
enum class TimelineKind { Connector, Ride, EndWalk, Arrival }

/**
 * One row of the overview, in the order of the list: [ride] its ride in the plan (the plan's
 * size for the way to the end and the arrival). [time] is when the traveller is there (epoch
 * ms), [place] where, [line] the line of a ride; [buffer] the minutes to spare at the next
 * change from there on, null where none follows or the phone sent none.
 */
data class TimelineRow(
    val kind: TimelineKind,
    val ride: Int,
    val time: Long,
    val place: String,
    val line: String? = null,
    val buffer: Int? = null,
)

/**
 * The rows of the overview below its header for [plan]: before every ride with a walk or a
 * rated change its connector, then the ride; the way to the end ([planWalkEnd] minutes) and
 * the arrival at [destination] at [arrival].
 */
fun overviewTimeline(plan: List<PlanRide>, planWalkEnd: Int, arrival: Long, destination: String): List<TimelineRow> {
    val rows = ArrayList<TimelineRow>(plan.size * 2 + 2)
    plan.forEachIndexed { index, ride ->
        if (ride.walkBefore > 0 || ride.rating != null) {
            val before = plan.getOrNull(index - 1)
            rows.add(
                TimelineRow(
                    kind = TimelineKind.Connector,
                    ride = index,
                    time = before?.arrival ?: (ride.departure - ride.walkBefore * 60_000L),
                    place = before?.to ?: ride.from,
                    // The change of this connector itself.
                    buffer = ride.spare,
                ),
            )
        }
        rows.add(
            TimelineRow(
                kind = TimelineKind.Ride,
                ride = index,
                time = ride.departure,
                place = ride.from,
                line = ride.line,
                buffer = plan.getOrNull(index + 1)?.spare,
            ),
        )
    }
    val last = plan.lastOrNull()
    if (planWalkEnd > 0) {
        rows.add(TimelineRow(TimelineKind.EndWalk, plan.size, last?.arrival ?: (arrival - planWalkEnd * 60_000L), last?.to ?: destination))
    }
    rows.add(TimelineRow(TimelineKind.Arrival, plan.size, arrival, destination))
    return rows
}

/** The row of [rows] at [centre], the index of the list item in the middle (0 is the header); null for the header and the actions. */
fun timelineAt(rows: List<TimelineRow>, centre: Int): TimelineRow? = rows.getOrNull(centre - 1)

/**
 * Whether the overview shows the pill of the time travel (#254): only with the option
 * "Zeitreise mit der Krone" ([option], off by default; without it the crown just scrolls the
 * list), with a plan to travel through, and not in ambient mode.
 */
fun timeTravelShown(option: Boolean, hasPlan: Boolean, ambient: Boolean): Boolean = option && hasPlan && !ambient

/**
 * The row of [rows] where the traveller is now ("You are here", r31wear): the ride [current]
 * of the plan of [planSize] rides, or the connector before it while [atConnector] (at the stop
 * or on the way there); from [planSize] on the way to the end, else the arrival. -1 for none.
 */
fun hereRow(rows: List<TimelineRow>, current: Int, atConnector: Boolean, planSize: Int): Int {
    if (rows.isEmpty() || current < 0) return -1
    if (current >= planSize) {
        val end = rows.indexOfFirst { it.kind == TimelineKind.EndWalk }
        return if (end >= 0) end else rows.indexOfFirst { it.kind == TimelineKind.Arrival }
    }
    if (atConnector) {
        val connector = rows.indexOfFirst { it.kind == TimelineKind.Connector && it.ride == current }
        if (connector >= 0) return connector
    }
    return rows.indexOfFirst { it.kind == TimelineKind.Ride && it.ride == current }
}

/** The list item of the overview that shows [row] of its time line, after the header and [leadItems]; -1 for none (see timelineAt). */
fun overviewItemOf(row: Int, leadItems: Int): Int = if (row < 0) -1 else row + 1 + leadItems

/**
 * The chip of the walk of a change on the time line (r43wwalk), as the first and the last walk
 * have one: [minutes] on foot (or by bike, [cycling]), else [meters] of its way where only that
 * is known; [map] where the way is known, so a tap opens its map.
 */
data class ChangeWalkChip(val minutes: Int, val cycling: Boolean, val map: Boolean, val meters: Int? = null)

/**
 * The chip of a change with a walk of [walkMinutes] and the way [map] (null where none is
 * known), as the change card of the live trip counts it: the longer of the minutes and those
 * of the way drawn. No chip where neither minutes nor a way are known (a change across the
 * platform, or nothing sent).
 */
fun changeWalkChip(walkMinutes: Int, map: ChangeMap?, cycling: Boolean): ChangeWalkChip? {
    val minutes = maxOf(walkMinutes, map?.minutes ?: 0).coerceAtLeast(0)
    if (minutes == 0 && map == null) return null
    val meters = map?.let { it.meters ?: straightMeters(it) }
    return ChangeWalkChip(minutes, cycling, map != null, meters)
}

/** The chip of the change to [ride] as the plan says (see changeWalkChip): the phone's minutes of the change where sent. */
fun planChangeWalkChip(ride: PlanRide): ChangeWalkChip? =
    changeWalkChip(ride.changeWalk ?: ride.walkBefore, ride.mapBefore, ride.bikeBefore)

// The straight line between the ends of [map] in metres.
private fun straightMeters(map: ChangeMap): Int {
    val east = (map.toLongitude - map.fromLongitude) * CHIP_METRES_PER_DEGREE * cos(Math.toRadians((map.fromLatitude + map.toLatitude) / 2))
    val north = (map.toLatitude - map.fromLatitude) * CHIP_METRES_PER_DEGREE
    return sqrt(east * east + north * north).roundToInt()
}

private const val CHIP_METRES_PER_DEGREE = 111_320.0
