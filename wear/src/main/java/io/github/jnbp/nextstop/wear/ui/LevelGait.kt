package io.github.jnbp.nextstop.wear.ui

import io.github.jnbp.nextstop.wear.data.ChangeRating
import io.github.jnbp.nextstop.wear.data.TransferComfort
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/*
 * The stick figure of the transfer level (r38wlevel), ported from the phone (ui/LevelGait.kt
 * there, keep the two alike): how it moves at each level (its gait), where its joints are at a
 * phase of the stride (a pose), the rest pose it shows while it does not move, and how a short
 * play eases in and out of that rest pose. Coordinates are shares of the figure's size, x to
 * the right and y down.
 */

/**
 * How the figure moves at a level: [hz] strides per second, the swing of the legs [leg] and of
 * the arms [arm], the bend of the knees [knee] and of the elbows [elbow], how far it leans
 * forward [lean] (all in degrees), and how much it bobs [bob] (a share of its size). With [cup]
 * the front hand holds a coffee cup; with [windLines] three short lines fly behind it.
 */
class LevelGait(
    val hz: Float,
    val leg: Float,
    val knee: Float,
    val arm: Float,
    val elbow: Float,
    val lean: Float,
    val bob: Float,
    val cup: Boolean = false,
    val windLines: Boolean = false,
)

private val GAIT_RELAXED = LevelGait(0.5f, 14f, 9f, 8f, 12f, -1f, 0.01f, cup = true)
private val GAIT_NORMAL = LevelGait(0.95f, 22f, 18f, 18f, 20f, 3f, 0.016f)
private val GAIT_TIGHT = LevelGait(1.55f, 32f, 45f, 30f, 75f, 9f, 0.03f)
private val GAIT_SPRINT = LevelGait(2.3f, 44f, 70f, 42f, 90f, 16f, 0.04f, windLines = true)

/** The gait of [level]: a stroll with a coffee at Relaxed, a walk at Normal, a jog at Knapp, a run at Sprint. */
fun levelGait(level: TransferComfort): LevelGait = when (level) {
    TransferComfort.Relaxed -> GAIT_RELAXED
    TransferComfort.Normal -> GAIT_NORMAL
    TransferComfort.Risky -> GAIT_TIGHT
    TransferComfort.VeryRisky -> GAIT_SPRINT
}

/** The phase of the stride the rest pose stands at: the legs at their widest. */
const val GAIT_REST_PHASE = (PI / 2).toFloat()

// The rest pose, at every level the same calm, small step: each leg this far from upright and
// the knees bent this much. Clearly a step, so the figure never looks as if it stood still, but
// narrower than any stride (it used to spread at least 26 degrees per leg, wider than a walk).
const val REST_LEG = 15f
const val REST_KNEE = 10f

/*
 * A pose is a FloatArray of POSE_SIZE: x and y of the hip and the neck (the spine), of the hip,
 * knee and foot of the front leg and of the back leg, of the shoulder, elbow and hand of the
 * front arm and of the back arm, and of the centre of the head.
 */
const val POSE_SIZE = 30
const val POSE_SPINE = 0
const val POSE_FRONT_LEG = 4
const val POSE_BACK_LEG = 10
const val POSE_FRONT_ARM = 16
const val POSE_BACK_ARM = 22
const val POSE_HEAD = 28

/** Where the front hand is, which holds the cup at Relaxed: the last point of the front arm. */
const val POSE_HAND = POSE_FRONT_ARM + 4

private fun rad(degrees: Float): Double = degrees * PI / 180.0

/**
 * The pose of [gait] at [phase] (radians) of its stride into [out]; with [rest] the legs spread
 * and the knees bend as the calm step of the rest pose wants (see [levelGaitRest]).
 */
fun levelGaitPose(gait: LevelGait, phase: Float, rest: Boolean = false, out: FloatArray = FloatArray(POSE_SIZE)): FloatArray {
    val leg = if (rest) REST_LEG else gait.leg
    val knee = if (rest) REST_KNEE else gait.knee
    val ph = phase.toDouble()
    val s = sin(ph)
    val bob = gait.bob * abs(cos(ph))
    val hipX = 0.48
    val hipY = 0.56 - bob
    val lean = rad(gait.lean)
    val neckX = hipX + 0.27 * sin(lean)
    val neckY = hipY - 0.27 * cos(lean)
    val shoulderX = neckX - 0.02 * sin(lean)
    val shoulderY = neckY + 0.03
    fun put(index: Int, x: Double, y: Double) {
        out[index] = x.toFloat()
        out[index + 1] = y.toFloat()
    }
    put(POSE_SPINE, hipX, hipY)
    put(POSE_SPINE + 2, neckX, neckY)
    put(POSE_HEAD, neckX + 0.13 * sin(lean), neckY - 0.13 * cos(lean))
    for (side in intArrayOf(1, -1)) {
        val base = if (side > 0) POSE_FRONT_LEG else POSE_BACK_LEG
        val swing = rad(leg) * s * side
        val bend = rad(knee) * max(0.0, sin(ph * side + (if (side > 0) 0.0 else PI) + 1.2)) + rad(4f)
        val kneeX = hipX + 0.2 * sin(swing)
        val kneeY = hipY + 0.2 * cos(swing)
        put(base, hipX, hipY)
        put(base + 2, kneeX, kneeY)
        put(base + 4, kneeX + 0.2 * sin(swing - bend), kneeY + 0.2 * cos(swing - bend))
    }
    for (side in intArrayOf(1, -1)) {
        val base = if (side > 0) POSE_FRONT_ARM else POSE_BACK_ARM
        put(base, shoulderX, shoulderY)
        if (side > 0 && gait.cup) {
            // The front arm holds the cup out in front, elbow down: it does not swing.
            val elbowX = shoulderX + 0.025
            val elbowY = shoulderY + 0.14
            put(base + 2, elbowX, elbowY)
            put(base + 4, elbowX + 0.125, elbowY - 0.035)
            continue
        }
        val swing = -rad(gait.arm) * s * side + lean * 0.5
        val elbowX = shoulderX + 0.15 * sin(swing)
        val elbowY = shoulderY + 0.15 * cos(swing)
        val forearm = swing + rad(gait.elbow)
        put(base + 2, elbowX, elbowY)
        put(base + 4, elbowX + 0.13 * sin(forearm), elbowY + 0.13 * cos(forearm))
    }
    return out
}

/** The rest pose of [gait]: a calm, small step (see [REST_LEG]), as if caught mid-stride. */
fun levelGaitRest(gait: LevelGait, out: FloatArray = FloatArray(POSE_SIZE)): FloatArray =
    levelGaitPose(gait, GAIT_REST_PHASE, rest = true, out = out)

/** The pose [t] of the way from [from] (at 0) to [to] (at 1), point by point, into [out]. */
fun levelGaitBlend(from: FloatArray, to: FloatArray, t: Float, out: FloatArray = FloatArray(POSE_SIZE)): FloatArray {
    for (index in 0 until POSE_SIZE) out[index] = from[index] + (to[index] - from[index]) * t
    return out
}

/** How long the figure moves after a new level is picked, in seconds. */
const val GAIT_CHANGE_SECONDS = 2f

/** How long it moves each time it comes into view, in seconds. */
const val GAIT_ENTER_SECONDS = 1.5f

/** How long it takes to ease from the rest pose into its gait, and back at the end, in seconds. */
const val GAIT_EASE_IN = 0.35f
const val GAIT_EASE_OUT = 0.45f

// The longest step between two frames that still moves the stride: a frame that came late
// does not make the figure jump.
private const val GAIT_MAX_STEP = 0.05f

/** Smoothstep of [x] clamped to 0 to 1. */
fun gaitSmooth(x: Float): Float {
    val t = x.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** The x (0 to 1) whose [gaitSmooth] is [y]. */
fun gaitSmoothInverse(y: Float): Float {
    val v = y.coerceIn(0f, 1f)
    return (0.5 - sin(asin(1.0 - 2.0 * v) / 3.0)).toFloat().coerceIn(0f, 1f)
}

/**
 * How far the figure is in its gait (1) rather than in the rest pose (0), [seconds] into a play
 * [duration] long: eases in over [GAIT_EASE_IN] and out over [GAIT_EASE_OUT]; 0 outside the play.
 */
fun levelGaitEnvelope(seconds: Float, duration: Float): Float {
    if (duration <= 0f || seconds < 0f || seconds >= duration) return 0f
    val easeIn = gaitSmooth(seconds / GAIT_EASE_IN)
    val easeOut = 1f - gaitSmooth((seconds - (duration - GAIT_EASE_OUT)) / GAIT_EASE_OUT)
    return min(easeIn, easeOut)
}

/**
 * The phase of the stride [step] seconds after [phase], at [hz] strides per second and
 * [envelope] (see [levelGaitEnvelope]): slower while it eases in and out, never below a quarter
 * of the pace; wrapped to 0 to 2 pi.
 */
fun levelGaitStep(phase: Float, hz: Float, step: Float, envelope: Float): Float {
    val dt = step.coerceIn(0f, GAIT_MAX_STEP)
    val next = phase + (2.0 * PI * hz * dt * max(0.25f, envelope)).toFloat()
    val turn = (2.0 * PI).toFloat()
    return ((next % turn) + turn) % turn
}

/**
 * How long the figure plays now that [level] is shown, after [previous] (null when it has just
 * appeared): [GAIT_CHANGE_SECONDS] for a new level; [GAIT_ENTER_SECONDS] when it has just come
 * into view ([entering]), again each time; null for no play.
 */
fun levelGaitPlay(previous: TransferComfort?, level: TransferComfort, entering: Boolean): Float? = when {
    previous != null && previous != level -> GAIT_CHANGE_SECONDS
    entering -> GAIT_ENTER_SECONDS
    else -> null
}

/**
 * Whether the figure counts as in view: at least half of its [height] (px) is left of it once
 * every parent has clipped it ([visibleHeight]), so a sliver at the edge of a list does not play
 * (the phone's rule, levelGaitInView there).
 */
fun levelGaitInView(visibleHeight: Float, height: Float): Boolean = height > 0f && visibleHeight >= height * 0.5f

/**
 * Whether the figure has just come into view: it is in view now ([shown]) and was not before
 * ([wasShown]); each such moment plays it once (see levelGaitPlay).
 */
fun levelGaitEntered(wasShown: Boolean, shown: Boolean): Boolean = shown && !wasShown

/**
 * The level whose gait the figure of a change rated [rating] walks in (the phone's
 * transferComfort of a tightness): relaxed with a coffee, normal walking, knapp jogging,
 * Sprint running.
 */
fun ratingComfort(rating: ChangeRating): TransferComfort = when (rating) {
    ChangeRating.Comfortable -> TransferComfort.Relaxed
    ChangeRating.Tight -> TransferComfort.Normal
    ChangeRating.Risky -> TransferComfort.Risky
    ChangeRating.VeryRisky -> TransferComfort.VeryRisky
}

/**
 * Where a play that starts while another stands at [envelope] begins, in seconds: as far into
 * its ease-in as that envelope, so the figure does not jump back to the rest pose.
 */
fun levelGaitResume(envelope: Float): Float = GAIT_EASE_IN * gaitSmoothInverse(envelope)

/** How opaque the wind lines are: steady in the rest pose, flickering by [envelope] while it runs [seconds] in. */
fun levelGaitWindAlpha(seconds: Float, envelope: Float): Float =
    1f - envelope.coerceIn(0f, 1f) * 0.45f * (1f - abs(sin(seconds * 14f)))
