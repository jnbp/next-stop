package io.github.jnbp.nextstop.wear.ui

import kotlin.math.PI
import kotlin.math.cos

/** The faintest "now" of a list gets in its pulse ("Atmen", as on the phone). */
const val WATCH_NOW_PULSE_LOW_ALPHA = 0.7f

/** One whole pulse (opaque, faint, opaque again), in milliseconds. */
const val WATCH_NOW_PULSE_PERIOD_MILLIS = 1_600L

/**
 * The alpha of every "now" of the watch at the frame time [frameMillis]: the phase comes from the
 * clock alone (time modulo [periodMillis]), so all "now"s breathe together and one that scrolls
 * in later joins the same phase. A cosine: 1 at the start of a period, [low] halfway.
 */
fun watchNowPulseAlpha(frameMillis: Long, low: Float = WATCH_NOW_PULSE_LOW_ALPHA, periodMillis: Long = WATCH_NOW_PULSE_PERIOD_MILLIS): Float {
    if (periodMillis <= 0L) return 1f
    val phase = Math.floorMod(frameMillis, periodMillis).toDouble() / periodMillis
    return (low + (1.0 - low) * (1.0 + cos(2.0 * PI * phase)) / 2.0).toFloat()
}
