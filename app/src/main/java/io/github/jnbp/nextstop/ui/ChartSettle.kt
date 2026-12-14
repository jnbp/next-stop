package io.github.jnbp.nextstop.ui

/*
 * The first moments of the chart of a search (r40): the journeys found come, then within a
 * moment what is loaded with them (the page of earlier journeys asked up front, the journeys
 * made in the app, the first live times), and the first layout puts the window and the scale
 * where the columns in view are. All of that is one opening: the chart takes each of it at once,
 * with no glide of the window, the scale or the columns, so it stands as it ends up from the
 * start instead of shifting while it fills. Only what comes after (a delay, a refresh, a page
 * the user scrolls to) moves softly again.
 */

/** How long the journeys of a new chart must stay the same for the opening to be over. */
const val CHART_SETTLE_QUIET_MILLIS = 700L

/** The opening is over after this long in any case, whatever still comes. */
const val CHART_SETTLE_MAX_MILLIS = 4_000L

/**
 * How many milliseconds from now the opening of the chart ends, [elapsedMillis] after it was
 * first shown, unless its journeys change again first (that starts the wait anew): a quiet
 * moment, or while a page loaded up front is on its way ([pageOnWay]) until it comes, never past
 * CHART_SETTLE_MAX_MILLIS; 0 when that has passed.
 */
fun chartSettleWait(elapsedMillis: Long, pageOnWay: Boolean): Long {
    val left = (CHART_SETTLE_MAX_MILLIS - elapsedMillis).coerceAtLeast(0L)
    return if (pageOnWay) left else minOf(CHART_SETTLE_QUIET_MILLIS, left)
}
