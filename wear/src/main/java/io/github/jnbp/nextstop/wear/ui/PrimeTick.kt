package io.github.jnbp.nextstop.wear.ui

/**
 * The upright minute sign of the watch (r39wui, see PrimeText): a straight vertical stroke [width]
 * thick at [x], from [top] to [bottom] (the ends of the line; its round caps reach half the width
 * beyond them).
 */
class PrimeTick(val x: Float, val top: Float, val bottom: Float, val width: Float)

/**
 * The tick in the place of a sign glyph from [left] to [right] on a line with [baseline], for a
 * number [em] pixels high in a font of [weight] (100..900): in the middle of the glyph's place,
 * its top at the cap height of the number, [PRIME_TICK_LENGTH] of the size long, as thick as
 * the strokes of the number roughly are (thicker for bolder text).
 */
fun primeTick(left: Float, right: Float, baseline: Float, em: Float, weight: Int): PrimeTick {
    val width = (em * weight / 1000f * PRIME_STROKE_PER_WEIGHT).coerceIn(em * MIN_PRIME_STROKE, em * MAX_PRIME_STROKE)
    val visibleTop = baseline - em * PRIME_CAP_HEIGHT
    val visibleBottom = visibleTop + em * PRIME_TICK_LENGTH
    return PrimeTick((left + right) / 2f, visibleTop + width / 2f, visibleBottom - width / 2f, width)
}

// The cap height of the watch's sans fonts (Roboto, Google Sans: about 0.71 of the size).
const val PRIME_CAP_HEIGHT = 0.71f

// The tick reaches this share of the size down from the cap height.
const val PRIME_TICK_LENGTH = 0.3f

// The stroke per weight (ExtraBold 800: about 0.11 of the size), within these bounds.
private const val PRIME_STROKE_PER_WEIGHT = 0.14f
private const val MIN_PRIME_STROKE = 0.06f
private const val MAX_PRIME_STROKE = 0.12f
