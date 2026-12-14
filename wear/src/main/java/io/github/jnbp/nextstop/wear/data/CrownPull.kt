package io.github.jnbp.nextstop.wear.data

/*
 * Pulling a list down at its top to load it again (r30wear: "Krone ziehen = aktualisieren";
 * r32wear: the finger too, once per gesture, never while loading), as a pure step function so it
 * can be tested: the page feeds each rotation or drag and gets the new pull and whether it fired. r41wear: the stop board and the start page
 * dropped their button "Aktualisieren" (the owner's wish), the pull and its indicator are the way.
 */

/** How far the crown must be turned past the top of a list to load it again, in pixels of scroll. */
const val CROWN_PULL_PX = 140f

/** How far a finger must pull a list down past its top to load it again, in dp (half the drag counts, see [TOUCH_PULL_RESISTANCE]). */
const val TOUCH_PULL_DP = 56f

/** The share of a finger's drag past the top that counts for the pull: the list gives way slower than the finger. */
const val TOUCH_PULL_RESISTANCE = 0.5f

/** A pause of the crown this long ends its gesture: the pull falls back, and the next turn may load again. */
const val CROWN_GESTURE_GAP_MILLIS = 400L

/**
 * A pull past the top of a list (r32wear: crown and finger alike): how far it is ([pulled]) and
 * whether this gesture has loaded already ([spent]): one load per gesture.
 */
data class PullGesture(val pulled: Float = 0f, val spent: Boolean = false)

/** One step of a pull: the gesture after it, and whether it loads now ([fire]). */
data class PullStep(val gesture: PullGesture, val fire: Boolean)

/**
 * One movement of [delta] (positive: further past the top; negative: back) of a pull at
 * [gesture]: it grows only while the list is [atTop], nothing is loaded while a load is
 * [busy] or this gesture has loaded already, and it fires once on reaching [threshold] (then
 * starts again from nothing, spent until the gesture ends, see [PullGesture]).
 */
fun pullStep(gesture: PullGesture, delta: Float, atTop: Boolean, busy: Boolean, threshold: Float): PullStep {
    if (!atTop) return PullStep(gesture.copy(pulled = 0f), false)
    if (delta <= 0f) return PullStep(gesture.copy(pulled = (gesture.pulled + delta).coerceAtLeast(0f)), false)
    if (gesture.spent || busy) return PullStep(gesture.copy(pulled = 0f), false)
    val next = gesture.pulled + delta
    return if (next >= threshold) PullStep(PullGesture(0f, spent = true), true) else PullStep(gesture.copy(pulled = next), false)
}

/** How far the refresh arrow of the pull indicator has turned (r41wear) when the pull is at [fraction] (0 to 1) of its way, in degrees. */
const val PULL_ARROW_TURN_DEGREES = 270f

/** The turn of the refresh arrow while a list is pulled [fraction] (0 to 1) of the way: it turns with the pull, never back past 0 or on past a full pull. */
fun pullArrowTurn(fraction: Float): Float = fraction.coerceIn(0f, 1f) * PULL_ARROW_TURN_DEGREES

/** Whether a turn of the crown at [nowMillis] begins a new gesture after one at [lastMillis] (0: none yet). */
fun crownGestureOver(lastMillis: Long, nowMillis: Long): Boolean =
    lastMillis <= 0L || nowMillis - lastMillis > CROWN_GESTURE_GAP_MILLIS

/**
 * The letters of the rail beside the crown while the contacts scroll (r30wear, r31wear): at most
 * [size] of the [count] letters, the [current] one as near the middle as the ends allow.
 */
fun letterWindow(count: Int, current: Int, size: Int): IntRange {
    if (count <= 0 || size <= 0) return IntRange.EMPTY
    if (count <= size) return 0 until count
    val start = (current - size / 2).coerceIn(0, count - size)
    return start until start + size
}
