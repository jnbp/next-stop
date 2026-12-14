package io.github.jnbp.nextstop.ui.companion

/*
 * The live trip opens at the current step (see CurrentStepScroll): which row of the timeline
 * that is, when the list may be brought there, and how far it scrolls. Pure sums, no Compose.
 */

/**
 * The index in [rows] (see journeyRows) of the current step: the first row not yet behind the
 * traveller, i.e. a walk or a change that is not [JourneyRow.Walk.over], or the ride on board
 * or to board next. Rides that are done and changes already made come before it. Null when
 * there are no rows.
 */
fun currentStepIndex(rows: List<JourneyRow>): Int? = rows.indexOfFirst { row ->
    when (row) {
        is JourneyRow.Walk -> !row.over
        is JourneyRow.Change -> !row.over
        is JourneyRow.Ride -> row.phase == JourneyRidePhase.Riding || row.phase == JourneyRidePhase.Next
    }
}.takeIf { it >= 0 }

/** After an own scroll of the list the app leaves it alone this long. */
const val CURRENT_STEP_QUIET_MILLIS = 10_000L

/** How long the gentle scroll to the current step takes (at the animator scale). */
const val CURRENT_STEP_SCROLL_MILLIS = 450

/**
 * How much longer the list has to wait before it may be brought to the current step at
 * [nowMillis], the user's own scroll last seen at [lastUserScrollMillis] (null for never):
 * 0 when it may, else what is left of [CURRENT_STEP_QUIET_MILLIS].
 */
fun currentStepWait(nowMillis: Long, lastUserScrollMillis: Long?): Long {
    if (lastUserScrollMillis == null) return 0L
    val since = nowMillis - lastUserScrollMillis
    if (since < 0L) return CURRENT_STEP_QUIET_MILLIS
    return (CURRENT_STEP_QUIET_MILLIS - since).coerceAtLeast(0L)
}

/**
 * The scroll position that puts a row whose top lies [rowTop] px into the scrolled content
 * just under what covers the top of the list ([topCover] px, the sticky blue box or status
 * line), [gap] clear of it, within 0 to [maxScroll]. The first step stays at the top (0).
 */
fun currentStepScrollTo(rowTop: Int, topCover: Int, gap: Int, maxScroll: Int): Int =
    (rowTop - topCover.coerceAtLeast(0) - gap.coerceAtLeast(0)).coerceIn(0, maxScroll.coerceAtLeast(0))
