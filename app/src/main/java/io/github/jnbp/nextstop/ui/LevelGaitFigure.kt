package io.github.jnbp.nextstop.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Dp
import io.github.jnbp.nextstop.data.TransferComfort
import kotlin.math.sin

/*
 * The stick figure at the end of the fill of the transfer level bar, drawn in one Canvas (the
 * arithmetic is in LevelGait.kt). It stands in its rest pose, legs apart. When a new level is
 * picked it moves in the gait of that level for GAIT_CHANGE_SECONDS, easing in from the rest
 * pose and back into it; shorter each time it comes into view (on a page newly opened, back from
 * a detail, or scrolled back into the list). Frames are only asked for during such a play; with
 * animations off or the battery saver on it rests.
 */

/** The play of the figure now: seconds into it, its length (0 while it rests), the phase of its stride. */
private class LevelGaitClock {
    var seconds by mutableFloatStateOf(0f)
    var duration by mutableFloatStateOf(0f)
    var phase by mutableFloatStateOf(GAIT_REST_PHASE)

    /** How far it is in its gait (see levelGaitEnvelope). */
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
 * The figure of [level] in [ink], [size] square. With [playInView] it plays each time it comes
 * into view (at least half of it on screen, see levelGaitInView); without it (the settings) it
 * plays only when the level changes.
 */
@Composable
internal fun LevelGaitFigure(
    level: TransferComfort,
    ink: Color,
    size: Dp,
    playInView: Boolean,
    modifier: Modifier = Modifier,
) {
    // A small delight, so it rests with the battery saver too, not only with animations off.
    val moving = rememberIdleAnimationsOn()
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
        val entering = viewCount != seenViews[0]
        seenViews[0] = viewCount
        val seconds = levelGaitPlay(previous, level, entering)
        if (seconds == null || !moving) {
            clock.rest()
            return@LaunchedEffect
        }
        val gait = levelGait(level)
        // A pick while it still moves goes on from where the figure is, not from the rest pose.
        val start = if (clock.duration > 0f) levelGaitResume(clock.envelope) else 0f
        if (clock.duration <= 0f) clock.phase = GAIT_REST_PHASE
        clock.duration = seconds
        clock.seconds = start
        var elapsed = start
        var last = withFrameNanos { it }
        while (elapsed < seconds) {
            val now = withFrameNanos { it }
            val scale = SystemAnimation.now
            if (scale <= 0f) break
            val step = (now - last) / 1_000_000_000f / scale
            last = now
            elapsed += step
            clock.phase = levelGaitStep(clock.phase, gait.hz, step, levelGaitEnvelope(elapsed, seconds))
            clock.seconds = elapsed
        }
        clock.rest()
    }
    val gait = levelGait(level)
    val rest = remember { FloatArray(POSE_SIZE) }
    val live = remember { FloatArray(POSE_SIZE) }
    val pose = remember { FloatArray(POSE_SIZE) }
    val body = remember { Path() }
    val cup = remember { Path() }
    val steam = remember { Path() }
    val watch = if (!playInView) {
        Modifier
    } else {
        Modifier.onGloballyPositioned { coordinates ->
            // The bounds clipped by every parent (the viewport of a list included).
            val shown = levelGaitInView(coordinates.boundsInWindow().height, coordinates.size.height.toFloat())
            if (shown && !inView[0]) views.intValue += 1
            inView[0] = shown
        }
    }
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

/**
 * Draws the figure of [gait] in [pose]: the strokes as wide as those of Glyph.Walk, the head as
 * big; at Sprint the wind lines behind it (steady at rest), at Relaxed the cup with its steam
 * (still at rest). [envelope] and [seconds] move the flicker of the lines and the steam.
 */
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
        // A wisp of steam in two bends, swaying a little while the figure moves.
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
