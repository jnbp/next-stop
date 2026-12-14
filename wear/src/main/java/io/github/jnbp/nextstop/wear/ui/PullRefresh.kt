package io.github.jnbp.nextstop.wear.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.rotary.onPreRotaryScrollEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.ScalingLazyListState
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import io.github.jnbp.nextstop.wear.R
import io.github.jnbp.nextstop.wear.data.CROWN_PULL_PX
import io.github.jnbp.nextstop.wear.data.PullGesture
import io.github.jnbp.nextstop.wear.data.TOUCH_PULL_DP
import io.github.jnbp.nextstop.wear.data.TOUCH_PULL_RESISTANCE
import io.github.jnbp.nextstop.wear.data.crownGestureOver
import io.github.jnbp.nextstop.wear.data.pullArrowTurn
import io.github.jnbp.nextstop.wear.data.pullStep
import io.github.jnbp.nextstop.wear.data.CROWN_GESTURE_GAP_MILLIS
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * Pull to refresh on the watch (r32wear), one helper for every list with live data: at the top
 * of the list, the crown turned further up or the finger pulling further down loads the list
 * again, once per gesture and never while it loads already (see pullStep). Under the time a
 * circular arrow turns with the pull and becomes the turning spinner while it loads (r41wear); a
 * light tick when the pull is far enough. TalkBack offers the same as an action of the list.
 * r41wear: the stop board and the start page no longer have a button "Aktualisieren" at their
 * end, the pull is the way; r42wear: the journey results too.
 */

/** The pull of a list and whether it is loading; see [rememberPullRefresh]. */
@Stable
class PullRefreshState internal constructor(refreshing: State<Boolean>, busy: State<Boolean>) {
    private val refreshingState = refreshing
    private val busyState = busy

    /** Whether the list is loading again after a pull (or the TalkBack action): the indicator turns. */
    val refreshing: Boolean get() = refreshingState.value

    /** Whether any load of the list runs (also its own refresh every so often): no pull loads meanwhile. */
    val busy: Boolean get() = busyState.value || refreshingState.value

    /** How far the pull is, 0 to 1, for the indicator. */
    var fraction by mutableFloatStateOf(0f)
        internal set

    internal var gesture by mutableStateOf(PullGesture())
    internal var lastCrownMillis = 0L
    internal var crownRelease: Job? = null
}

/**
 * The pull state of a list that is loading again after a pull while [refreshing], and loading
 * anyhow (also its own regular refresh, shown nowhere) while [busy].
 */
@Composable
fun rememberPullRefresh(refreshing: Boolean, busy: Boolean = false): PullRefreshState {
    val current = rememberUpdatedState(refreshing)
    val loading = rememberUpdatedState(busy)
    return remember { PullRefreshState(current, loading) }
}

/**
 * Lets [list] be pulled past its top to call [onRefresh] (crown and finger, see the top of this
 * file). Put it before crownFocus() in the list's modifiers, so it sees the crown's turn before
 * the list does; the list keeps every turn and drag it can scroll itself. Off while not [enabled]
 * (ambient mode).
 */
@Composable
fun Modifier.pullRefresh(list: ScalingLazyListState, state: PullRefreshState, enabled: Boolean = true, onRefresh: () -> Unit): Modifier {
    val haptics = LocalHapticFeedback.current
    val refresh by rememberUpdatedState(onRefresh)
    val scope = rememberCoroutineScope()
    val touchThreshold = with(LocalDensity.current) { TOUCH_PULL_DP.dp.toPx() }
    val label = stringResource(R.string.r30wear_refresh)
    val on by rememberUpdatedState(enabled)
    // One movement of the pull: the new gesture, and the load with its tick when it fires.
    fun move(delta: Float, threshold: Float): Boolean {
        val atTop = !list.canScrollBackward
        val step = pullStep(state.gesture, delta, atTop, busy = state.busy, threshold = threshold)
        state.gesture = step.gesture
        state.fraction = (step.gesture.pulled / threshold).coerceIn(0f, 1f)
        if (step.fire) {
            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
            refresh()
        }
        return atTop
    }
    fun release() {
        state.gesture = PullGesture()
        state.fraction = 0f
    }
    val connection = remember(state, list, touchThreshold) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // Pushing back up while pulled: the pull shrinks before the list scrolls.
                if (!on || source != NestedScrollSource.UserInput || state.gesture.pulled <= 0f || available.y >= 0f) return Offset.Zero
                val before = state.gesture.pulled
                move(available.y * TOUCH_PULL_RESISTANCE, touchThreshold)
                val taken = (before - state.gesture.pulled) / TOUCH_PULL_RESISTANCE
                return Offset(0f, -taken)
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                // What the list could not scroll at its top: the pull.
                if (!on || source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
                return if (move(available.y * TOUCH_PULL_RESISTANCE, touchThreshold)) Offset(0f, available.y) else Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                // The finger has let go: the gesture ends.
                release()
                return Velocity.Zero
            }
        }
    }
    return this
        .semantics { customActions = listOf(CustomAccessibilityAction(label) { refresh(); true }) }
        .onPreRotaryScrollEvent { event ->
            if (!on) return@onPreRotaryScrollEvent false
            if (crownGestureOver(state.lastCrownMillis, event.uptimeMillis)) state.gesture = PullGesture()
            state.lastCrownMillis = event.uptimeMillis
            val atTop = move(-event.verticalScrollPixels, CROWN_PULL_PX)
            // The pull falls back when the crown rests.
            state.crownRelease?.cancel()
            state.crownRelease = scope.launch {
                delay(CROWN_GESTURE_GAP_MILLIS)
                release()
            }
            // Consumed only while pulling at the top; any other turn scrolls the list.
            atTop && event.verticalScrollPixels < 0f
        }
        .nestedScroll(connection)
}

/**
 * The pull of [state] as it grows, and its loading (r41wear): under the time, in the accent, a
 * circular refresh arrow slides in with the pull and turns with it (see pullArrowTurn); once the
 * pull is far enough and the list loads, the arrow gives way to the turning spinner, which
 * slides out after. The same for every watch list with a pull. r42wear: arrow and spinner are
 * one size and sit on a small round disc of a dark surface with a faint edge and shadow (as
 * Material's pull refresh), so they read over coloured cards too. Nothing in [ambient] mode; with
 * animations off the arrow still follows the pull, the switch is instant and the spinner stands.
 */
@Composable
fun PullRefreshIndicator(state: PullRefreshState, ambient: Boolean = false, modifier: Modifier = Modifier) {
    if (ambient) return
    val animate = rememberWatchAnimationsOn()
    val loading = state.refreshing
    val shown by animateFloatAsState(
        targetValue = if (loading) 1f else state.fraction,
        animationSpec = if (!animate) snap() else if (loading || state.fraction > 0f) spring(stiffness = Spring.StiffnessHigh) else tween(220),
        label = "pullShown",
    )
    // 0: the arrow of the pull, 1: the spinner of the load.
    val morph by animateFloatAsState(
        targetValue = if (loading) 1f else 0f,
        animationSpec = if (animate) tween(200) else snap(),
        label = "pullMorph",
    )
    if (shown <= 0.001f && !loading) return
    val turn = if (loading && animate) {
        // Only composed while loading: no animation runs when nothing loads.
        val transition = rememberInfiniteTransition(label = "pullTurn")
        transition.animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "pullTurnAngle").value
    } else {
        0f
    }
    // The pull ends as the load starts: the arrow keeps the turn of a full pull while it gives way.
    val arrowTurn = if (loading) pullArrowTurn(1f) else pullArrowTurn(state.fraction)
    val accent = Brand.BlueOnDark
    val disc = MaterialTheme.colorScheme.surfaceContainerHigh
    val edge = MaterialTheme.colorScheme.outlineVariant
    val track = MaterialTheme.colorScheme.outlineVariant
    val loadingText = stringResource(R.string.r32wear_refreshing)
    val arrow = painterResource(R.drawable.ic_refresh)
    Box(modifier.fillMaxSize()) {
        val visible = shown.coerceIn(0f, 1f)
        // Under the time, sliding down into place as it shows; clear of the scroll indicator at the right edge (r36wear).
        Box(
            Modifier.align(Alignment.TopCenter).padding(top = PULL_DISC_TOP).size(PULL_DISC).graphicsLayer {
                translationY = -(1f - visible) * 12.dp.toPx()
                alpha = visible
            }.shadow(PULL_DISC_ELEVATION, CircleShape).background(disc, CircleShape).border(1.dp, edge, CircleShape).then(
                if (loading) {
                    Modifier.semantics {
                        contentDescription = loadingText
                        liveRegion = LiveRegionMode.Polite
                    }
                } else {
                    Modifier
                },
            ),
            contentAlignment = Alignment.Center,
        ) {
            if (morph < 1f) {
                // The glyph of the Material icon fills 16 of its 24 units: drawn that much larger,
                // the arrow is as wide as the spinner's ring.
                Icon(
                    arrow,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.requiredSize(PULL_MARK * ICON_GLYPH_SCALE).graphicsLayer {
                        rotationZ = arrowTurn
                        alpha = 1f - morph
                        val scale = 1f - 0.4f * morph
                        scaleX = scale
                        scaleY = scale
                    },
                )
            }
            if (morph > 0f) {
                Canvas(Modifier.size(PULL_MARK).graphicsLayer { alpha = morph }) {
                    // The ring's outer edge on the mark's edge, as the arrow's.
                    val stroke = PULL_STROKE.toPx()
                    val radius = (size.minDimension - stroke) / 2
                    val centre = Offset(size.width / 2, size.height / 2)
                    drawCircle(track, radius, centre, style = Stroke(stroke))
                    drawArc(
                        accent,
                        startAngle = -90f + arrowTurn + turn,
                        sweepAngle = 100f,
                        useCenter = false,
                        topLeft = Offset(centre.x - radius, centre.y - radius),
                        size = Size(2 * radius, 2 * radius),
                        style = Stroke(stroke, cap = StrokeCap.Round),
                    )
                }
            }
        }
    }
}

// The disc of the pull under the time (r42wear): its size, where it stands, its shadow; the
// arrow and the spinner on it are one size (PULL_MARK), the spinner's ring as thick as the arrow.
private val PULL_DISC = 32.dp
private val PULL_DISC_TOP = 24.dp
private val PULL_DISC_ELEVATION = 3.dp
private val PULL_MARK = 18.dp
private val PULL_STROKE = 2.5.dp

// How much larger than its glyph a Material icon is drawn (the glyph fills 16 of 24 units).
private const val ICON_GLYPH_SCALE = 1.5f
