package io.github.jnbp.nextstop.ui

import kotlin.math.PI
import kotlin.math.cos

/** The faintest the "now" of a list gets in its pulse; it comes back to fully opaque. */
const val NOW_PULSE_LOW_ALPHA = 0.7f

/** One whole pulse of "now" (opaque, faint, opaque again), in milliseconds. */
const val NOW_PULSE_PERIOD_MILLIS = 1_600L

/**
 * The alpha of every "now" at the frame time [frameMillis]: the phase comes from the clock alone
 * (time modulo [periodMillis]), so all "now"s on screen breathe together, and one that scrolls
 * in later joins the same phase instead of starting its own cycle. A cosine: 1 at the start of a
 * period, [low] halfway, eased in and out both ways.
 */
fun nowPulseAlpha(frameMillis: Long, low: Float = NOW_PULSE_LOW_ALPHA, periodMillis: Long = NOW_PULSE_PERIOD_MILLIS): Float {
    if (periodMillis <= 0L) return 1f
    val phase = Math.floorMod(frameMillis, periodMillis).toDouble() / periodMillis
    return (low + (1.0 - low) * (1.0 + cos(2.0 * PI * phase)) / 2.0).toFloat()
}
