package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.TransferComfort

/*
 * The small figure at the end of the filled part of the transfer level bar (LevelSelector), as
 * plain arithmetic: whether it walks or runs, where it sits, and whether its ink is light or dark.
 */

/** True when the figure runs: at Knapp and Sprint. At Relaxed and Normal it walks. */
fun levelRuns(level: TransferComfort): Boolean = level.ordinal >= TransferComfort.Risky.ordinal

/**
 * The left edge of the figure, in px from the left of the bar: [inset] before the end of the
 * filled part, which is [fill] of [segments] equal segments of a bar [width] wide. It never
 * leaves the bar: at least [inset] from its left end and from its right end.
 */
fun levelPaceX(fill: Float, segments: Int, width: Float, icon: Float, inset: Float): Float {
    if (segments <= 0 || width <= 0f || fill.isNaN()) return inset.coerceAtLeast(0f)
    val end = width * (fill / segments).coerceIn(0f, 1f)
    val least = inset.coerceAtLeast(0f)
    val most = width - inset - icon
    if (most <= least) return least
    return (end - inset - icon).coerceIn(least, most)
}

// The relative luminance above which dark ink contrasts better than white (WCAG).
private const val DARK_INK_ABOVE = 0.179f

/** True when the figure on a ground of relative [luminance] (0 to 1) is better drawn dark than white. */
fun levelPaceInkDark(luminance: Float): Boolean = luminance > DARK_INK_ABOVE
