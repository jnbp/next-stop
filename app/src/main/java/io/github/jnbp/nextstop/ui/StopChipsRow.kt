package io.github.jnbp.nextstop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.Stop
import io.github.jnbp.nextstop.data.shortStopName
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.max

/** At most one change of the chips in this time while the map moves (rv168). */
internal const val STOP_CHIPS_INTERVAL_MILLIS = 400L

/** A distance changes on its chip only when it moved by at least this many metres... */
internal const val STOP_CHIP_DISTANCE_STEP_M = 30

/** ...or by this share of what the chip shows, whichever is more. */
internal const val STOP_CHIP_DISTANCE_SHARE = 0.1

/**
 * How long a new set of chips waits before it shows: none when the last change is at least
 * [interval] ago, else until then. So the chips follow a moving map at most every [interval]
 * and the last set always comes.
 */
internal fun stopChipsWait(lastShownAtMillis: Long, nowMillis: Long, interval: Long = STOP_CHIPS_INTERVAL_MILLIS): Long =
    if (lastShownAtMillis <= 0L) 0L else max(0L, lastShownAtMillis + interval - nowMillis)

/**
 * The chips to show for [stops]: one per stop id (the first wins, a lazy row needs unique
 * keys), and a stop that was shown already keeps the distance it showed unless it moved
 * clearly ([STOP_CHIP_DISTANCE_STEP_M], [STOP_CHIP_DISTANCE_SHARE]), so the chips do not
 * twitch with every small move of the map.
 */
internal fun steadyStopChips(shown: List<Stop>, stops: List<Stop>): List<Stop> {
    val before = shown.associateBy { it.id }
    val seen = HashSet<String>()
    return stops.filter { seen.add(it.id) }.map { stop ->
        val old = before[stop.id]?.distanceMeters
        val new = stop.distanceMeters
        if (old != null && new != null && abs(new - old) < max(STOP_CHIP_DISTANCE_STEP_M, (old * STOP_CHIP_DISTANCE_SHARE).toInt())) {
            stop.copy(distanceMeters = old)
        } else {
            stop
        }
    }
}

/**
 * The stops in view on top of the start page (rv168): chips that stay keep their place and
 * slide when others come or go, a new chip fades in, one that leaves fades out. Changes come
 * at most every [STOP_CHIPS_INTERVAL_MILLIS] while the map moves. With animations off, in
 * the extreme battery saver or where the map switches at once (MapMotion), no animation.
 */
@Composable
fun StopChips(
    stops: List<Stop>,
    selectedStopId: String?,
    onSelectStop: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state = rememberLazyListState()
    var shown by remember { mutableStateOf(steadyStopChips(emptyList(), stops)) }
    var shownAt by remember { mutableLongStateOf(0L) }
    LaunchedEffect(stops) {
        delay(stopChipsWait(shownAt, System.currentTimeMillis()))
        val next = steadyStopChips(shown, stops)
        if (next != shown) {
            // A row at its start stays at its start when a chip comes in front.
            val atStart = state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset == 0
            shown = next
            shownAt = System.currentTimeMillis()
            if (atStart) state.requestScrollToItem(0)
        }
    }
    val scale by SystemAnimation.scale
    val animate = MapMotion.level(animationsAllowed(scale) && !BatterySaver.extreme) == MapMotionLevel.Pop
    LazyRow(
        state = state,
        // rv99: a longer fade, so a chip that runs on under the gear melts away instead of ending cut.
        modifier = modifier.fadeEdges(state, horizontal = true, length = 32.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items(shown, key = { it.id }) { stop ->
            val distance = stop.distanceMeters
            val label = if (distance != null) {
                stringResource(R.string.stop_with_distance, stop.name.shortStopName(), formatDistance(distance))
            } else {
                stop.name.shortStopName()
            }
            ChoiceChip(
                text = label,
                active = stop.id == selectedStopId,
                onClick = { onSelectStop(stop.id) },
                modifier = if (animate) {
                    Modifier.animateItem(fadeInSpec = Motion.fadeIn(), placementSpec = Motion.settle(), fadeOutSpec = Motion.fadeOut())
                } else {
                    Modifier.animateItem(fadeInSpec = null, placementSpec = null, fadeOutSpec = null)
                },
            )
        }
    }
}
