package io.github.jnbp.nextstop.wear.ui

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

/*
 * The arithmetic of the transfer level picker (r38wlevel): an arc along the right edge of the
 * round screen with one stop per level, from Relaxed at the top to Sprint at the bottom, as the
 * crown turns down. Angles are in degrees from the middle of the screen, 0 to the right and
 * growing clockwise (y down), as Compose draws arcs. The picker closes by itself shortly after a
 * level is picked by touch, or after a while without any input.
 */
object LevelArc {
    /** How many levels the arc has (TransferComfort.entries). */
    const val LEVELS = 4

    /** Where the arc starts (the first level) and ends (the last), in degrees. */
    const val START_DEGREES = -55f
    const val END_DEGREES = 55f

    /** The radius of the arc as a share of the screen's width. */
    const val RADIUS_SHARE = 170f / 384f

    // A touch counts as on the arc this far beyond its ends and from this share of the width
    // from the middle outwards: a finger is wide, and the arc runs right along the edge.
    const val TOUCH_SLACK_DEGREES = 20f
    const val TOUCH_INNER_SHARE = 0.28f

    /** Crown scroll pixels per level (a turn of a usual crown gives a few levels). */
    const val PIXELS_PER_LEVEL = 60f

    /** How long the picker stays open without any input, in milliseconds. */
    const val IDLE_CLOSE_MILLIS = 2_500L

    /** How long it stays after a level was picked by touch, so the pick can be seen, in milliseconds. */
    const val PICK_CLOSE_MILLIS = 450L

    /** The angle of the stop of [level] (clamped to the levels). */
    fun degreesOf(level: Int): Float {
        val l = level.coerceIn(0, LEVELS - 1)
        return START_DEGREES + (END_DEGREES - START_DEGREES) * l / (LEVELS - 1)
    }

    /** The level whose stop is nearest to [degrees]; before the start the first, past the end the last. */
    fun levelAt(degrees: Float): Int {
        val share = (degrees - START_DEGREES) / (END_DEGREES - START_DEGREES)
        return (share * (LEVELS - 1)).roundToInt().coerceIn(0, LEVELS - 1)
    }

    /** The angle of the point ([x], [y]) seen from the middle of a screen [width] by [height]. */
    fun touchDegrees(x: Float, y: Float, width: Float, height: Float): Float =
        Math.toDegrees(atan2((y - height / 2f).toDouble(), (x - width / 2f).toDouble())).toFloat()

    /**
     * The level a touch at ([x], [y]) on a screen [width] by [height] points at, or null when it
     * is not on the arc: too near the middle, or beyond its ends by more than [TOUCH_SLACK_DEGREES].
     */
    fun levelAtTouch(x: Float, y: Float, width: Float, height: Float): Int? {
        if (width <= 0f || height <= 0f) return null
        val distance = hypot(x - width / 2f, y - height / 2f)
        if (distance < width * TOUCH_INNER_SHARE) return null
        val degrees = touchDegrees(x, y, width, height)
        if (degrees < START_DEGREES - TOUCH_SLACK_DEGREES || degrees > END_DEGREES + TOUCH_SLACK_DEGREES) return null
        return levelAt(degrees)
    }

    /** While a drag that started on the arc goes on: the level it points at, the ends past the arc. */
    fun levelWhileDragging(x: Float, y: Float, width: Float, height: Float): Int =
        levelAt(touchDegrees(x, y, width, height))

    /**
     * The whole levels in [pixels] of crown scrolling gathered so far (down: towards Sprint), and
     * what is left over for the next event, so slow turns add up and a fast one moves several.
     */
    fun notches(pixels: Float): Pair<Int, Float> {
        val whole = (pixels / PIXELS_PER_LEVEL).toInt()
        return whole to (pixels - whole * PIXELS_PER_LEVEL)
    }

    /** The level [delta] steps from [level], kept on the arc. */
    fun stepBy(level: Int, delta: Int): Int = (level + delta).coerceIn(0, LEVELS - 1)

    /**
     * How long after the last input the picker closes: shortly after a pick by touch ([picked]),
     * else after [IDLE_CLOSE_MILLIS] (just opened, or the crown turned); never while a finger is
     * still on the arc ([holding], null), nor with TalkBack's touch exploration on ([explore]):
     * there it closes with "Fertig", a tap away or back only, so no time runs out while listening.
     */
    fun closeDelayMillis(picked: Boolean, holding: Boolean, explore: Boolean = false): Long? = when {
        holding || explore -> null
        picked -> PICK_CLOSE_MILLIS
        else -> IDLE_CLOSE_MILLIS
    }

    /** The pause between the haptic ticks when one input crosses several levels, in milliseconds. */
    const val TICK_SPACING_MILLIS = 40L

    /** How many ticks a move from [from] to [to] gives: one per level crossed, at most all of them. */
    fun ticksBetween(from: Int, to: Int): Int = abs(to - from).coerceAtMost(LEVELS - 1)

    /** Whether the picker is due to close at [now], the last input at [lastInput] (milliseconds). */
    fun closeDue(lastInput: Long, now: Long, picked: Boolean, holding: Boolean): Boolean {
        val delay = closeDelayMillis(picked, holding) ?: return false
        return now - lastInput >= delay
    }
}
