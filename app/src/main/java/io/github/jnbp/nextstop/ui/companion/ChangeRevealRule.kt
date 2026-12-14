package io.github.jnbp.nextstop.ui.companion

import kotlin.math.abs
import kotlin.math.exp

/*
 * The bar of the Live-Fahrt opens the choice under a change ("Plan B > Anschluss verpasst",
 * "Ändern > Anderen Anschluss wählen", "Ändern > Andere Wege ab Umstieg"); the list then scrolls
 * the change's chips and their open section into view (see ChangeReveal.kt). Before, the section
 * opened far above or below what was shown, and nothing seemed to happen. The plain numbers of
 * that scroll, here.
 */

/**
 * How far to scroll the list (px, positive: further down) so a section from [top] to [bottom]
 * (relative to the top of the list's viewport, [viewport] high) shows between what covers the
 * list's top ([topCover], the blue box or the status line) and what covers its foot
 * ([bottomCover], the bar of actions), with [gap] to both. Zero where it shows already. Where it
 * is taller than the room, its top (the chips) goes just under the cover.
 */
internal fun revealScrollDelta(top: Float, bottom: Float, viewport: Float, topCover: Float, bottomCover: Float, gap: Float): Float {
    val roomTop = topCover + gap
    val roomBottom = viewport - bottomCover - gap
    return when {
        top < roomTop -> top - roomTop
        roomBottom <= roomTop -> top - roomTop
        bottom > roomBottom -> minOf(bottom - roomBottom, top - roomTop)
        else -> 0f
    }
}

/** One frame of the glide: how far to scroll ([move], px) and the speed after it ([velocity], px/ms). */
internal data class RevealGlide(val move: Float, val velocity: Float)

/**
 * One frame of the glide to a target that may still move (the section unfolds while the list
 * scrolls): a critically damped spring, so it starts softly from rest, follows a moving target
 * and settles without overshooting. [remaining] is the way still to go (px), [velocity] the speed
 * so far (px/ms), [frameMillis] the time of this frame, [omega] the spring's pace per ms (lower at
 * a larger animator scale). Zero or less: at once.
 */
internal fun revealGlide(remaining: Float, velocity: Float, frameMillis: Float, omega: Float): RevealGlide {
    if (omega <= 0f || (abs(remaining) < REVEAL_SNAP_PX && abs(velocity) < REVEAL_SNAP_SPEED)) return RevealGlide(remaining, 0f)
    // The offset from the target, exactly as the spring moves it over the frame.
    val t = frameMillis.coerceIn(0f, REVEAL_FRAME_CAP_MILLIS)
    val y0 = -remaining
    val c = velocity + omega * y0
    val fall = exp(-omega * t)
    val y = (y0 + c * t) * fall
    val v = (velocity - omega * c * t) * fall
    return RevealGlide(move = y - y0, velocity = v)
}

/** The spring's pace for the animator [scale]: at 1, nearly there after about a third of a second. */
internal fun revealOmega(scale: Float): Float = if (scale <= 0f) 0f else REVEAL_OMEGA / scale.coerceIn(0.25f, 10f)

/**
 * Whether the scroll to the section is over: its size has not changed for [stableFrames] frames
 * (it unfolded) and the list is there ([remaining] below a pixel) or at its end ([atEdge]); or it
 * took longer than [REVEAL_MAX_MILLIS] ([elapsedMillis]).
 */
internal fun revealDone(remaining: Float, stableFrames: Int, atEdge: Boolean, elapsedMillis: Long): Boolean =
    elapsedMillis >= REVEAL_MAX_MILLIS || (stableFrames >= REVEAL_STABLE_FRAMES && (abs(remaining) < 1f || atEdge))

// Below this (and nearly at rest) the rest of the way is scrolled at once.
private const val REVEAL_SNAP_PX = 0.75f
private const val REVEAL_SNAP_SPEED = 0.05f

// A frame counts at most this long (a hitch does not throw the list).
private const val REVEAL_FRAME_CAP_MILLIS = 48f

// The spring's pace per ms at the animator scale 1 (about 270 ms to within 1 %).
private const val REVEAL_OMEGA = 0.025f

/** The section counts as unfolded once its size stayed this many frames. */
internal const val REVEAL_STABLE_FRAMES = 4

/** The scroll never takes longer than this (a section that keeps changing, a list that never lays it out). */
internal const val REVEAL_MAX_MILLIS = 1800L
