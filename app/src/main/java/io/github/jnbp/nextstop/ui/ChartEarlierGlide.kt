package io.github.jnbp.nextstop.ui

import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import io.github.jnbp.nextstop.data.HURRY_EARLIER_MAX_MINUTES
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.hurryPace
import io.github.jnbp.nextstop.data.journeyBegun
import io.github.jnbp.nextstop.data.journeyReachable
import java.time.OffsetDateTime
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/*
 * The connections to be quick for stand left of the column the chart opens at: they come in a
 * moment later (tighter changes, the page of earlier journeys), and the row keeps the column it
 * showed. Nobody saw them (the owner missed one that left the next minute). So once per search,
 * when the chart has stood still and untouched for CHART_GLIDE_WAIT_MILLIS, the row glides softly
 * to the left by itself, by CHART_GLIDE_COLUMNS columns at most, and stays there. Only where a
 * column there can still be caught, only for a search from now (at a picked time the columns
 * before the fitting one show already), never once the user touched the page, never with TalkBack,
 * with the animations off or while the battery saver is on.
 */

/** How long the chart stands still and untouched before the row glides (ms). */
const val CHART_GLIDE_WAIT_MILLIS = 2_500L

/** Later than this after the chart came up the row stays where it is (ms): somebody is reading it. */
const val CHART_GLIDE_UNTIL_MILLIS = 15_000L

/** The most columns the row glides over: a look at what is there, not a jump to the start. */
const val CHART_GLIDE_COLUMNS = 2

/** How long the glide takes (ms): slow enough to see where the columns come from. */
const val CHART_GLIDE_MILLIS = 900

/** What the glide knows of one search (see ConnectionsState). */
class ChartEarlierGlide {
    /** The user touched the page of the connections: the row never moves by itself any more. */
    var touched by mutableStateOf(false)

    /** The row has glided for this search. */
    var done = false

    /** When the chart of this search came up (System.nanoTime), 0 before. */
    var shownAt = 0L
}

/** Whether [journey] can still be made at [now]: it has not begun, or hurrying to its first ride does it (see hurryPace). */
fun stillCaught(journey: Journey, now: OffsetDateTime): Boolean =
    journeyReachable(journey) && (!journeyBegun(journey, now) || hurryPace(journey, now, HURRY_EARLIER_MAX_MINUTES) != null)

/**
 * The column the row glides to, or null where it stays: [caught] says for every column in order
 * whether it can still be caught, [first] is the first column in view and [cut] whether that one
 * is cut at the start of the view. The furthest column to the left within [CHART_GLIDE_COLUMNS]
 * that can be caught, so the row never stops at one that is gone.
 */
fun chartGlideTarget(caught: List<Boolean>, first: Int, cut: Boolean): Int? {
    if (first !in caught.indices) return null
    // A column cut at the start counts as one to glide to.
    val last = if (cut) first else first - 1
    return (maxOf(0, last - CHART_GLIDE_COLUMNS + 1)..last).firstOrNull { caught[it] }
}

/** Whether the row may glide by itself at all (see the top of the file). */
fun chartGlideAllowed(
    timed: Boolean,
    touched: Boolean,
    done: Boolean,
    screenReader: Boolean,
    animations: Boolean,
    batterySaver: Boolean,
    shownMillis: Long,
): Boolean = !timed && !touched && !done && !screenReader && animations && !batterySaver && shownMillis <= CHART_GLIDE_UNTIL_MILLIS

/** Glides the row to the column [target], softly; a touch on the page stops it where it is. */
internal suspend fun LazyListState.glideTo(target: Int, glide: ChartEarlierGlide) {
    val item = layoutInfo.visibleItemsInfo.firstOrNull() ?: return
    val pitch = item.size + layoutInfo.mainAxisItemSpacing
    val delta = (firstVisibleItemIndex - target) * pitch + firstVisibleItemScrollOffset
    if (delta <= 0) return
    coroutineScope {
        val moving = launch { animateScrollBy(-delta.toFloat(), tween(CHART_GLIDE_MILLIS)) }
        val stop = launch {
            snapshotFlow { glide.touched }.first { it }
            moving.cancel()
        }
        moving.join()
        stop.cancel()
    }
}
