package io.github.jnbp.nextstop.ui

/*
 * Where the time axis of the chart starts (rv87). The window covers the columns in view, each
 * whole from its first departure (a walk in front included) to its arrival. Above the earliest
 * of them it keeps a small margin, so the first departure time is not glued to the top edge.
 *
 * "Now" joins the window only when it lies just above that (a wait of a few minutes, which is
 * worth seeing); a larger wait is not drawn as empty grid. Then the axis starts at the margin
 * and "now" shows as a small outlined pill at the top of the axis with a break mark under it
 * (see nowAboveChart). Where "now" lies inside the window anyway (departed columns, a journey
 * that leaves within the margin), its line shows as before.
 *
 * The start depends on the columns in view and on "now" only: a page that brings journeys out of
 * view does not move it, a page of later ones never, and an earlier journey coming into view can
 * only move it earlier. Once "now" has joined, it stays joined for a few more minutes of wait
 * (CHART_NOW_JOIN_HOLD), so a live delay of a minute does not make the axis jump to and fro.
 */

/** A wait from "now" to the first departure in view up to this many minutes is drawn. */
const val CHART_NOW_JOIN_MINUTES = 12f

/** Once joined, "now" stays joined until the wait is this much longer than CHART_NOW_JOIN_MINUTES. */
const val CHART_NOW_JOIN_HOLD = 3f

/** The minutes above the first departure in view where the axis starts when "now" does not join. */
const val CHART_START_MARGIN = 4f

/** A search at a picked time shows "now" above it only while that is at most this many minutes up. */
const val CHART_NOW_ABOVE_TIMED_MAX = 180f

/**
 * Whether the window starts at [now] rather than above [firstStart] (the earliest departure in
 * view, in minutes of the chart): only for a search from now ([timed] false), with "now" above
 * the margin and the wait short. [joinedBefore]: it started at "now" the time before.
 */
fun chartStartJoinsNow(firstStart: Float, now: Float, timed: Boolean, joinedBefore: Boolean = false): Boolean {
    if (timed || now >= firstStart - CHART_START_MARGIN) return false
    val limit = CHART_NOW_JOIN_MINUTES + if (joinedBefore) CHART_NOW_JOIN_HOLD else 0f
    return firstStart - now <= limit
}

/** The minute the window starts at (see chartStartJoinsNow for [joinsNow]). */
fun chartWindowStart(firstStart: Float, now: Float, joinsNow: Boolean): Float =
    if (joinsNow) now else firstStart - CHART_START_MARGIN

/**
 * Whether "now" shows as the pill at the top of the axis: it lies above the window starting at
 * [windowStart] (the line of "now" is not drawn then), for a search at a picked time ([timed])
 * only while it is not hours away.
 */
fun nowAboveChart(now: Float, windowStart: Float, timed: Boolean): Boolean =
    now < windowStart - 0.5f && (!timed || windowStart - now <= CHART_NOW_ABOVE_TIMED_MAX)
