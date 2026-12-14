package io.github.jnbp.nextstop.wear.ui

/*
 * Where the small figure of a journey's level sits on its card of the results (r42wear): at the
 * right end of the row of countdown and times where both fit, else on a line of its own under
 * them at the right, so the times are never cut (41 mm round screens, delays shown in full).
 */

/** True when the figure ([figure] wide) fits beside the times row ([row] wide) with [gap] between, in [max]. */
fun levelBesideTimes(row: Int, figure: Int, gap: Int, max: Int): Boolean = row + gap + figure <= max
