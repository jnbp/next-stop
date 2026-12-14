package io.github.jnbp.nextstop.wear.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import io.github.jnbp.nextstop.wear.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop

/*
 * The credit of the map data on the watch's full-screen maps (r39wui; OSMF attribution
 * guideline): "© OpenStreetMap" legible at the foot once the map picture is there; it fades
 * after MAP_CREDIT_MILLIS or at the first move, zoom or tap of the map, and a small drawn (i)
 * brings it back. The full licence text stays in the watch settings (About).
 * rv142: both sit small in one slot at the bottom edge of the screen (MapCreditEdge), below
 * whatever the page shows at its foot (which keeps MAP_CREDIT_CLEAR free), never over the
 * middle of the map (the (i) was at the right edge in the middle before).
 */

/** Whether the credit is shown now; [touched] when the map is moved, zoomed or tapped, [again] from the (i). */
@Stable
class MapCreditState internal constructor() {
    var shown by mutableStateOf(true)
        internal set
    internal var round by mutableIntStateOf(0)

    fun touched() {
        shown = false
    }

    fun again() {
        round++
    }
}

/**
 * The credit of a map whose picture is there while [pictured] (the five seconds count from
 * then); with [zoom] (a map of MapCrownZoom), a crown notch or a drag counts as touching it.
 */
@Composable
fun rememberMapCredit(pictured: Boolean, zoom: MapZoomState? = null): MapCreditState {
    val state = remember { MapCreditState() }
    LaunchedEffect(state.round, pictured) {
        if (!pictured) return@LaunchedEffect
        state.shown = true
        delay(MAP_CREDIT_MILLIS)
        state.shown = false
    }
    if (zoom != null) {
        LaunchedEffect(zoom) {
            snapshotFlow { Triple(zoom.step, zoom.panX, zoom.panY) }.drop(1).collect { state.touched() }
        }
    }
    return state
}

/**
 * The credit [state] on a full-screen map while [visible], at the bottom edge of the screen:
 * the credit, else (once faded) the (i) in its place. The page keeps [MAP_CREDIT_CLEAR] free
 * above the lowest point of the screen for it.
 */
@Composable
fun BoxScope.MapCreditEdge(state: MapCreditState, visible: Boolean) {
    AnimatedVisibility(
        visible = visible && state.shown,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = MAP_CREDIT_EDGE),
    ) {
        MapCreditPill()
    }
    MapCreditButton(state, visible, Modifier.align(Alignment.BottomCenter))
}

/** The (i) of [state] while [visible] and the credit has faded (see MapCreditEdge). */
@Composable
fun MapCreditButton(state: MapCreditState, visible: Boolean, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = visible && !state.shown,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier,
    ) {
        MapCreditInfo(onClick = { state.again() })
    }
}

/** "© OpenStreetMap", small, on a dark ground of its own, legible on the light and the dark map. */
@Composable
fun MapCreditPill(modifier: Modifier = Modifier) {
    Text(
        stringResource(R.string.map_attribution),
        style = MaterialTheme.typography.labelSmall,
        fontSize = MAP_CREDIT_TEXT,
        color = MAP_CREDIT_INK,
        maxLines = 1,
        softWrap = false,
        modifier = modifier
            .background(Color.Black.copy(alpha = MAP_CREDIT_GROUND_ALPHA), RoundedCornerShape(50))
            .padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

/** The small drawn (i): a white "i" in a ring on a dark disc, with a larger area to tap; TalkBack reads what it does. */
@Composable
private fun MapCreditInfo(onClick: () -> Unit) {
    val spoken = stringResource(R.string.r39wui_map_credit_show)
    Box(
        modifier = Modifier
            .size(MAP_CREDIT_TOUCH)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = spoken },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(MAP_CREDIT_ICON)) {
            val radius = size.minDimension / 2
            val stroke = 1.2.dp.toPx()
            drawCircle(Color.Black.copy(alpha = MAP_CREDIT_GROUND_ALPHA), radius)
            drawCircle(Color.White, radius - stroke / 2, style = Stroke(stroke))
            val x = size.width / 2
            drawCircle(Color.White, radius = 0.9.dp.toPx(), center = Offset(x, size.height * 0.3f))
            drawLine(Color.White, Offset(x, size.height * 0.46f), Offset(x, size.height * 0.72f), strokeWidth = 1.5.dp.toPx(), cap = StrokeCap.Round)
        }
    }
}

// The credit fades after this long (the OSMF guideline allows five seconds); the (i), the
// area to tap it, and the opacity of the ground under both.
const val MAP_CREDIT_MILLIS = 5_000L
// rv142: the slot at the bottom edge (its lowest point this far above the screen's, where a
// round screen is wide enough for the credit), the room a page keeps free under its foot for
// it, and the credit's small type and light grey.
private val MAP_CREDIT_ICON = 12.dp
private val MAP_CREDIT_TOUCH = 26.dp
private const val MAP_CREDIT_GROUND_ALPHA = 0.7f
private val MAP_CREDIT_EDGE = 7.dp
val MAP_CREDIT_CLEAR = 24.dp
private val MAP_CREDIT_TEXT = 8.sp
private val MAP_CREDIT_INK = Color(0xFFD6D6D6)
