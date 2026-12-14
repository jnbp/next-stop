package io.github.jnbp.nextstop.wear.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.rememberCoroutineScope
import android.content.Context
import android.view.accessibility.AccessibilityManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.AmbientMode
import androidx.wear.compose.foundation.LocalAmbientModeManager
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CompactButton
import androidx.wear.compose.material3.CompactButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import io.github.jnbp.nextstop.wear.R
import io.github.jnbp.nextstop.wear.data.TransferComfort
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.delay

/*
 * The transfer level of a route search on the watch (r38wlevel, variant B of the draft): a chip
 * with the stick figure of the phone's level bar (LevelGait.kt) and the level; a tap opens a
 * picker with an arc along the right edge, one stop per level. The crown moves along it (a tick
 * of the haptics per level), a finger taps a stop or drags along the arc. It closes by itself
 * shortly after a pick by touch or after a while without input (LevelArc), with "Fertig", a tap
 * away from the arc or back, and only then applies the level. The figure plays for a moment
 * after each change and, on the chip, each time it comes into view; it rests in ambient mode
 * and with animations off.
 */

/** The play of a figure now: seconds into it, its length (0 while it rests), the phase of its stride. */
private class LevelGaitClock {
    var seconds by mutableFloatStateOf(0f)
    var duration by mutableFloatStateOf(0f)
    var phase by mutableFloatStateOf(GAIT_REST_PHASE)

    val envelope: Float get() = levelGaitEnvelope(seconds, duration)

    fun rest() {
        seconds = 0f
        duration = 0f
        phase = GAIT_REST_PHASE
    }
}

// The three wind lines behind the figure at Sprint: from x, to x, at y (shares of the size).
private val GAIT_WIND = floatArrayOf(0.02f, 0.14f, 0.40f, -0.02f, 0.10f, 0.58f, 0.04f, 0.14f, 0.76f)

/**
 * The figure of [level] in [ink], [size] square. It plays when the level changes; with
 * [playOnAppear] once when it appears (the picker opening); with [playInView] (as the phone's
 * LevelGaitFigure) once each time it comes into view: the screen opened or come back to, or
 * scrolled back into the visible part of its list (at least half of it, see levelGaitInView).
 * Frames are only asked for during a play, none in [ambient] mode or with animations off.
 */
@Composable
internal fun LevelFigure(
    level: TransferComfort,
    ink: Color,
    size: Dp,
    ambient: Boolean,
    playOnAppear: Boolean,
    modifier: Modifier = Modifier,
    playInView: Boolean = false,
) {
    // Also where the page does not pass its ambient state (the overview of a connection): the
    // ambient mode of the activity where one is known, read without turning always-on on.
    val asleep = ambient || LocalAmbientModeManager.current?.currentAmbientMode is AmbientMode.Ambient
    val moving = !asleep && rememberWatchAnimationsOn()
    val clock = remember { LevelGaitClock() }
    // The level shown before; null until the figure has appeared. Only read by the effect.
    val seen = remember { mutableStateOf<TransferComfort?>(null) }
    // How often it came into view, whether it is in view now, and the count the effect saw last.
    val views = remember { mutableIntStateOf(0) }
    val inView = remember { booleanArrayOf(false) }
    val seenViews = remember { intArrayOf(0) }
    val viewCount = views.intValue
    LaunchedEffect(level, moving, viewCount) {
        val previous = seen.value
        seen.value = level
        val cameIntoView = viewCount != seenViews[0]
        seenViews[0] = viewCount
        val seconds = levelGaitPlay(previous, level, entering = (previous == null && playOnAppear) || cameIntoView)
        if (seconds == null || !moving) {
            clock.rest()
            return@LaunchedEffect
        }
        val gait = levelGait(level)
        // A change while it still moves goes on from where the figure is, not from the rest pose.
        val start = if (clock.duration > 0f) levelGaitResume(clock.envelope) else 0f
        if (clock.duration <= 0f) clock.phase = GAIT_REST_PHASE
        clock.duration = seconds
        clock.seconds = start
        var elapsed = start
        var last = withFrameNanos { it }
        while (elapsed < seconds) {
            val now = withFrameNanos { it }
            val step = (now - last) / 1_000_000_000f
            last = now
            elapsed += step
            clock.phase = levelGaitStep(clock.phase, gait.hz, step, levelGaitEnvelope(elapsed, seconds))
            clock.seconds = elapsed
        }
        clock.rest()
    }
    val watch = if (!playInView) {
        Modifier
    } else {
        Modifier.onGloballyPositioned { coordinates ->
            // The bounds clipped by every parent (the viewport of the list included).
            val shown = levelGaitInView(coordinates.boundsInWindow().height, coordinates.size.height.toFloat())
            if (levelGaitEntered(inView[0], shown)) views.intValue += 1
            inView[0] = shown
        }
    }
    val gait = levelGait(level)
    val rest = remember { FloatArray(POSE_SIZE) }
    val live = remember { FloatArray(POSE_SIZE) }
    val pose = remember { FloatArray(POSE_SIZE) }
    val body = remember { Path() }
    val cup = remember { Path() }
    val steam = remember { Path() }
    Canvas(modifier = modifier.then(watch).size(size)) {
        // Read while drawing: a play redraws the figure without composing again.
        val envelope = clock.envelope
        levelGaitRest(gait, rest)
        levelGaitPose(gait, clock.phase, out = live)
        levelGaitBlend(rest, live, envelope, pose)
        drawLevelGait(gait, pose, envelope, clock.seconds, ink, body, cup, steam)
    }
}

/** A quadratic curve from the pen at ([x0], [y0]) over ([cx], [cy]) to ([x1], [y1]), as a cubic, in shares of [w]. */
private fun Path.gaitQuad(w: Float, x0: Float, y0: Float, cx: Float, cy: Float, x1: Float, y1: Float) {
    val two = 2f / 3f
    cubicTo(
        w * (x0 + two * (cx - x0)), w * (y0 + two * (cy - y0)),
        w * (x1 + two * (cx - x1)), w * (y1 + two * (cy - y1)),
        w * x1, w * y1,
    )
}

/** Draws the figure of [gait] in [pose], as on the phone: wind lines at Sprint, the cup with its steam at Relaxed. */
private fun DrawScope.drawLevelGait(
    gait: LevelGait,
    pose: FloatArray,
    envelope: Float,
    seconds: Float,
    ink: Color,
    body: Path,
    cup: Path,
    steam: Path,
) {
    val w = size.width
    if (gait.windLines) {
        val windInk = ink.copy(alpha = ink.alpha * levelGaitWindAlpha(seconds, envelope))
        for (line in 0 until 3) {
            val i = line * 3
            drawLine(
                windInk,
                Offset(w * GAIT_WIND[i], w * GAIT_WIND[i + 2]),
                Offset(w * GAIT_WIND[i + 1], w * GAIT_WIND[i + 2]),
                strokeWidth = w * 0.07f,
                cap = StrokeCap.Round,
            )
        }
    }
    body.reset()
    for (start in intArrayOf(POSE_SPINE, POSE_FRONT_LEG, POSE_BACK_LEG, POSE_FRONT_ARM, POSE_BACK_ARM)) {
        val points = if (start == POSE_SPINE) 2 else 3
        body.moveTo(w * pose[start], w * pose[start + 1])
        for (point in 1 until points) body.lineTo(w * pose[start + 2 * point], w * pose[start + 2 * point + 1])
    }
    drawPath(body, ink, style = Stroke(width = w * 0.1f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawCircle(ink, radius = w * 0.09f, center = Offset(w * pose[POSE_HEAD], w * pose[POSE_HEAD + 1]))
    if (gait.cup) {
        val x = pose[POSE_HAND]
        val y = pose[POSE_HAND + 1]
        cup.reset()
        cup.moveTo(w * (x - 0.035f), w * (y - 0.135f))
        cup.lineTo(w * (x + 0.115f), w * (y - 0.135f))
        cup.lineTo(w * (x + 0.097f), w * (y + 0.045f))
        cup.lineTo(w * (x - 0.017f), w * (y + 0.045f))
        cup.close()
        drawPath(cup, ink)
        val sway = envelope * sin(seconds * 4f) * 0.035f
        val sx = x + 0.04f
        val sy = y - 0.18f
        steam.reset()
        steam.moveTo(w * sx, w * sy)
        steam.gaitQuad(w, sx, sy, sx + 0.05f + sway, sy - 0.06f, sx, sy - 0.12f)
        steam.gaitQuad(w, sx, sy - 0.12f, sx - 0.05f + sway, sy - 0.18f, sx, sy - 0.24f)
        drawPath(steam, ink, style = Stroke(width = w * 0.05f, cap = StrokeCap.Round))
    }
}

/**
 * The transfer level of the search as a small chip of one line in the colour of its level, the
 * figure in front (replaces the cycling ComfortChip): a tap calls [onClick], which opens the
 * picker. The pill is slim, its touch target the 48 dp of a Wear button.
 */
@Composable
internal fun LevelChip(comfort: TransferComfort, ambient: Boolean, onClick: () -> Unit) {
    val press = rememberWatchPress()
    val tone = comfortColor(comfort)
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        CompactButton(
            onClick = onClick,
            modifier = press.modifier,
            interactionSource = press.source,
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                contentColor = tone,
            ),
            icon = { LevelFigure(comfort, tone, CompactButtonDefaults.ExtraSmallIconSize, ambient, playOnAppear = false, playInView = true) },
            label = {
                Text(
                    stringResource(R.string.comfort_chip, stringResource(comfortLabel(comfort))),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            },
        )
    }
}

/**
 * The picker of the transfer level over the whole screen while [open], starting at [current]:
 * it pops in and out (at once with animations off or in [ambient] mode) and calls [onDone] once
 * with the level chosen when it closes.
 */
@Composable
internal fun LevelArcPicker(open: Boolean, current: TransferComfort, ambient: Boolean, onDone: (TransferComfort) -> Unit) {
    val animate = !ambient && rememberWatchAnimationsOn()
    AnimatedVisibility(
        visible = open,
        enter = if (animate) {
            fadeIn(tween(LEVEL_PICKER_FADE_MILLIS)) +
                scaleIn(spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow), initialScale = LEVEL_PICKER_SCALE)
        } else {
            EnterTransition.None
        },
        exit = if (animate) {
            fadeOut(tween(LEVEL_PICKER_FADE_MILLIS)) + scaleOut(tween(LEVEL_PICKER_FADE_MILLIS), targetScale = LEVEL_PICKER_SCALE)
        } else {
            ExitTransition.None
        },
    ) {
        LevelArcPickerContent(current, ambient, animate, onDone)
    }
}

// How the picker pops in and out: from and to this size, fading over this long.
private const val LEVEL_PICKER_SCALE = 0.92f
private const val LEVEL_PICKER_FADE_MILLIS = 180

@Composable
private fun LevelArcPickerContent(current: TransferComfort, ambient: Boolean, animate: Boolean, onDone: (TransferComfort) -> Unit) {
    val levels = TransferComfort.entries
    val view = LocalView.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // With TalkBack exploring by touch the picker waits for "Fertig" (see LevelArc.closeDelayMillis).
    val explore = remember(context) { (context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager)?.isTouchExplorationEnabled == true }
    var level by remember { mutableIntStateOf(current.ordinal) }
    val ticks = remember { arrayOfNulls<Job>(1) }
    // Each input restarts the wait until it closes; how long it is depends on the last one.
    var inputs by remember { mutableIntStateOf(0) }
    var picked by remember { mutableStateOf(false) }
    var holding by remember { mutableStateOf(false) }
    var closed by remember { mutableStateOf(false) }
    val crownRest = remember { floatArrayOf(0f) }
    // The gestures below are set up once; they reach the newest callback through this.
    val done by rememberUpdatedState(onDone)
    val finish: () -> Unit = {
        if (!closed) {
            closed = true
            done(levels[level])
        }
    }
    fun moveTo(next: Int) {
        if (next == level) return
        // One tick per level crossed, a moment apart (r38rwatch); a newer move takes over.
        val count = LevelArc.ticksBetween(level, next)
        level = next
        ticks[0]?.cancel()
        ticks[0] = scope.launch {
            repeat(count) { tick ->
                if (tick > 0) delay(LevelArc.TICK_SPACING_MILLIS)
                mapZoomTick(view)
            }
        }
    }
    LaunchedEffect(inputs, picked, holding) {
        val wait = LevelArc.closeDelayMillis(picked, holding, explore) ?: return@LaunchedEffect
        delay(wait)
        finish()
    }
    // Into always-on: closes and keeps what was chosen.
    LaunchedEffect(ambient) { if (ambient) finish() }
    BackHandler(enabled = !closed) { finish() }

    val shown = levels[level]
    val toneTarget = comfortColor(shown)
    val tone by animateColorAsState(toneTarget, if (animate) tween(LEVEL_PICKER_FADE_MILLIS) else snap(), label = "level tone")
    val sweep by animateFloatAsState(
        LevelArc.degreesOf(level) - LevelArc.START_DEGREES,
        if (animate) spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMedium) else snap(),
        label = "level arc",
    )
    val track = MaterialTheme.colorScheme.surfaceContainerHigh
    val idle = MaterialTheme.colorScheme.outlineVariant
    val name = stringResource(comfortLabel(shown))
    val spoken = stringResource(R.string.r38wlevel_picker_spoken, name)
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .onRotaryScrollEvent { event ->
                val (notches, rest) = LevelArc.notches(crownRest[0] + event.verticalScrollPixels)
                crownRest[0] = rest
                if (notches != 0) {
                    moveTo(LevelArc.stepBy(level, notches))
                    picked = false
                    inputs++
                }
                true
            }
            .crownFocus()
            .focusable()
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val w = size.width.toFloat()
                    val h = size.height.toFloat()
                    val start = LevelArc.levelAtTouch(down.position.x, down.position.y, w, h)
                    if (start == null) {
                        // A tap away from the arc (not on "Fertig", which takes its own) closes it.
                        val up = waitForUpOrCancellation()
                        if (up != null) finish()
                        return@awaitEachGesture
                    }
                    down.consume()
                    holding = true
                    moveTo(start)
                    var lifted = false
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            change.consume()
                            if (!change.pressed) {
                                lifted = true
                                break
                            }
                            moveTo(LevelArc.levelWhileDragging(change.position.x, change.position.y, w, h))
                        }
                    } finally {
                        holding = false
                        picked = lifted
                        inputs++
                    }
                }
            },
    ) {
        // TalkBack adjusts the level as a slider (swipe up and down, r38rwatch); it applies on close as any pick.
        Canvas(
            Modifier.fillMaxSize().semantics {
                contentDescription = spoken
                stateDescription = name
                progressBarRangeInfo = ProgressBarRangeInfo(level.toFloat(), 0f..(LevelArc.LEVELS - 1).toFloat(), steps = LevelArc.LEVELS - 2)
                setProgress { target ->
                    if (closed) return@setProgress false
                    moveTo(target.roundToInt().coerceIn(0, LevelArc.LEVELS - 1))
                    picked = false
                    inputs++
                    true
                }
            },
        ) {
            val radius = min(size.width, size.height) * LevelArc.RADIUS_SHARE
            val stroke = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
            val topLeft = Offset(center.x - radius, center.y - radius)
            val box = Size(2 * radius, 2 * radius)
            drawArc(track, LevelArc.START_DEGREES, LevelArc.END_DEGREES - LevelArc.START_DEGREES, false, topLeft, box, style = stroke)
            drawArc(tone, LevelArc.START_DEGREES, sweep, false, topLeft, box, style = stroke)
            for (stop in 0 until LevelArc.LEVELS) {
                val angle = Math.toRadians(LevelArc.degreesOf(stop).toDouble())
                val at = Offset(center.x + radius * cos(angle).toFloat(), center.y + radius * sin(angle).toFloat())
                val dot = if (stop == level) 5.dp else 3.dp
                drawCircle(if (stop <= level) tone else idle, radius = dot.toPx(), center = at)
            }
        }
        Column(Modifier.align(Alignment.Center).fillMaxWidth(0.62f), horizontalAlignment = Alignment.CenterHorizontally) {
            LevelFigure(shown, tone, 48.dp, ambient, playOnAppear = true)
            Text(name, style = MaterialTheme.typography.titleMedium, color = tone, maxLines = 1)
            PrimeText(
                levelHint(shown),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(6.dp))
            CompactButton(
                onClick = finish,
                colors = ButtonDefaults.filledTonalButtonColors(),
                label = { Text(stringResource(R.string.r37wlive_done), maxLines = 1) },
            )
        }
    }
}

/** What a level means for the changes, in one short line under its name. */
@Composable
private fun levelHint(level: TransferComfort): String = when (level) {
    TransferComfort.Relaxed, TransferComfort.Normal -> stringResource(R.string.r38wlevel_hint_buffer, level.minutes)
    TransferComfort.Risky -> stringResource(R.string.r38wlevel_hint_tight)
    TransferComfort.VeryRisky -> stringResource(R.string.r38wlevel_hint_sprint)
}
