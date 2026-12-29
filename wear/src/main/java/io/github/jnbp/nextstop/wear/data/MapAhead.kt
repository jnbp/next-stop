package io.github.jnbp.nextstop.wear.data

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.selects.select

/*
 * A map moved by hand asks for its pictures ahead: larger ones than the screen, the next as soon
 * as the view leaves the middle of the last, a little on in the direction it moves. So the edge
 * of what is there seldom comes into sight; where it does, it fades into the ground of the map.
 */

/** The side of a picture asked for ahead, in pixels: the largest the phone draws. */
const val AHEAD_SIDE = 800

// Of the margin of such a picture: the part that must be left on every side, and how far it leads at most.
private const val ROOM_SHARE = 0.5
private const val LEAD_SHARE = 0.4

// Earlier pictures of another zoom than this off would show labels of an odd size beside the new ones.
private const val TRAIL_ZOOM_OFF = 0.6

/** The margin of an ahead picture around a view of [this] size, on each side, as a share of the view. */
private fun MapImageRequest.aheadMargin(): Double = max(0.0, (AHEAD_SIDE.toDouble() / max(width, height) - 1) / 2)

/**
 * The picture to ask for ahead of [this] view, after one around ([fromX], [fromY]) (null: the
 * view rests): the largest there is, led on in the direction the view has moved since.
 */
fun MapImageRequest.ahead(fromX: Double?, fromY: Double?): MapImageRequest {
    val lead = aheadMargin() * LEAD_SHARE
    fun led(at: Double, from: Double?, view: Double) = if (from == null) at else at + ((at - from) / 2).coerceIn(-lead * view, lead * view)
    return copy(
        longitude = WebMercator.longitude(led(x, fromX, unitsWide)),
        latitude = WebMercator.latitude(led(y, fromY, unitsHigh)),
        width = max(width, AHEAD_SIDE),
        height = max(height, AHEAD_SIDE),
    )
}

/** Whether [this] picture covers [view] with room to move on every side, so none is asked for ahead yet. */
fun MapFrame.hasRoomFor(view: MapImageRequest): Boolean {
    if (!covers(view)) return false
    val room = view.aheadMargin() * ROOM_SHARE
    return abs(view.x - x) + view.unitsWide * (0.5 + room) <= unitsWide / 2 && abs(view.y - y) + view.unitsHigh * (0.5 + room) <= unitsHigh / 2
}

/** Whether an earlier picture of [this] frame is drawn under [view]: its style, about its zoom, and in sight. */
fun MapFrame.trailsUnder(view: MapImageRequest): Boolean =
    dark == view.dark && abs(zoom - view.zoom) <= TRAIL_ZOOM_OFF && overlap(view) > 0.0

// Pictures this near in zoom show the same at the same size.
private const val SAME_ZOOM = 0.05

fun sameZoom(one: MapFrame, other: MapFrame): Boolean = abs(one.zoom - other.zoom) <= SAME_ZOOM

/**
 * The order to draw the pictures of a moved map in, from the bottom to the top, as places in
 * [frames] (the oldest first; [quick]: the small first ones). Of the pictures at the zoom of the
 * newest the older lies on top: what is in sight stays as it is, down to its labels, and a new
 * picture only adds what is beyond. Quick ones and those of another zoom lie under all of them.
 */
fun pictureOrder(frames: List<MapFrame>, quick: List<Boolean>): List<Int> {
    val newest = frames.lastOrNull() ?: return emptyList()
    val (same, other) = frames.indices.partition { quick[it] == quick.last() && sameZoom(frames[it], newest) }
    // A quick picture never covers a sharp one.
    return if (quick.last()) same + other.filter { quick[it] } + other.filter { !quick[it] } else other.sortedBy { !quick[it] } + same.reversed()
}

/** Which of [frames] (the oldest first) goes when there are too many: the one that shows least of [view], never the newest. */
fun pictureToDrop(frames: List<MapFrame>, view: MapImageRequest?): Int =
    if (view == null) 0 else frames.indices.toList().dropLast(1).minByOrNull { frames[it].overlap(view) } ?: 0

/** How wide the edge of a picture of [this] frame fades out, as a share of it: most of its margin around [view]. */
fun MapFrame.softEdge(view: MapImageRequest?): Float {
    val margin = if (view == null || unitsWide <= 0) 0.0 else (1 - view.unitsWide / unitsWide) / 2
    return (margin * 0.8).coerceIn(0.05, 0.18).toFloat()
}

/** How long a stop sign takes to come in, and how much later the next one starts, at most [STOP_WAIT_MAX_MILLIS]. */
const val STOP_ENTER_MILLIS = 320L
const val STOP_STEP_MILLIS = 28L
const val STOP_WAIT_MAX_MILLIS = 280L

/** The size (0..1, a touch over it on the way) of a stop sign [millis] after its turn came: it springs up softly. */
fun stopEntrance(millis: Long): Float {
    if (millis <= 0) return 0f
    if (millis >= STOP_ENTER_MILLIS) return 1f
    val t = millis.toFloat() / STOP_ENTER_MILLIS - 1
    return 1 + 2.2f * t * t * t + 1.2f * t * t
}

/**
 * Where stops were loaded: around ([latitude], [longitude]), all known up to [known] metres (the
 * farthest stop found), when they were asked for a view reaching [asked] metres (0: around the user).
 */
class StopArea(private val latitude: Double, private val longitude: Double, private val known: Double, private val asked: Double) {
    /**
     * Whether a view around ([latitude], [longitude]) reaching [reach] metres needs no load: it lies
     * within what is known, or it hardly differs from the view asked for. The service gives only so
     * many stops, so a wide view of a city is never known to its edge; asked again, it would be told the same.
     */
    fun does(latitude: Double, longitude: Double, reach: Double): Boolean {
        val east = (longitude - this.longitude) * METRES_PER_DEGREE * cos(Math.toRadians(this.latitude))
        val north = (latitude - this.latitude) * METRES_PER_DEGREE
        val moved = hypot(east, north)
        if (moved + reach * VIEW_SHARE <= max(known, MIN_KNOWN_METRES)) return true
        // Never on to ground beyond what is known, or its middle would stay without stops.
        return moved <= (if (known <= 0) asked * MOVE_SHARE else min(asked * MOVE_SHARE, max(known, MIN_KNOWN_METRES) * KNOWN_SHARE)) && reach >= asked * ZOOMED_IN && reach <= asked * ZOOMED_OUT
    }

    private companion object {
        const val METRES_PER_DEGREE = 111_320.0

        // The part of the view's reach that must lie inside: the corners may show ground without stops.
        const val VIEW_SHARE = 0.6
        const val MIN_KNOWN_METRES = 150.0

        // How far a view moves, and how far it zooms in or out, before it is another one.
        const val MOVE_SHARE = 0.25
        const val KNOWN_SHARE = 0.5
        const val ZOOMED_IN = 0.6
        const val ZOOMED_OUT = 1.5
    }
}

/** What [work] gives, or null as soon as [end] returns before it; the other one is cancelled. */
suspend fun <T : Any> unlessEnded(work: suspend () -> T, end: suspend () -> Unit): T? = coroutineScope {
    val working = async { work() }
    val ending = async { end() }
    select<T?> {
        working.onAwait { it }
        ending.onAwait { null }
    }.also {
        working.cancel()
        ending.cancel()
    }
}
