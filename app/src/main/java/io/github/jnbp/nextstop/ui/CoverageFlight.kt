package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.MAP_BIG_AREA_SPAN
import io.github.jnbp.nextstop.data.MapArea
import io.github.jnbp.nextstop.data.MapBox
import kotlin.math.PI
import kotlin.math.cos

/*
 * rv95 (the owner: "langsamer, damit man wirklich sieht, wie hoch die Abdeckung ist"): the coverage
 * map holds the whole world for a moment, then flies slowly, eased in and out, to the region.
 * Any finger on the map ends the wait and the flight where they are; with animations off in the
 * system the map is at the region at once. Pure, so the timings are tested (CoverageFlightTest).
 */

/** How long the whole world stays before the flight starts, in milliseconds. */
const val COVERAGE_HOLD_MILLIS = 1_200L

/** How long the flight from the whole world to the region takes. */
const val COVERAGE_FLY_MILLIS = 2_500

/**
 * What is left of the world's hold at [now] when it started at [startedAt] (both in ms of one
 * clock; [startedAt] null: the map did not start on the world here, no hold). A region known only
 * while the world is held (the position came a moment later) waits out the rest of the hold
 * instead of cutting it short (rv95 review).
 */
fun coverageHoldLeft(startedAt: Long?, now: Long): Long =
    if (startedAt == null) 0L else (startedAt + COVERAGE_HOLD_MILLIS - now).coerceIn(0L, COVERAGE_HOLD_MILLIS)

/** "Ansicht zurücksetzen": back to the region, quicker (the user asked for it). */
const val COVERAGE_RESET_MILLIS = 600

/** A double tap zooms in this fast. */
const val COVERAGE_ZOOM_MILLIS = 300

/** The flight's easing: a gentle ease-in-out (sine), 0 at 0, 1 at 1, slow at both ends. */
fun coverageEase(fraction: Float): Float {
    val t = fraction.coerceIn(0f, 1f)
    return ((1.0 - cos(PI * t)) / 2.0).toFloat()
}

/**
 * rv99regions: how much of the map's height must be in the window before the world's hold and
 * the flight start. The setup builds its pages ahead and shows the map below the fold: started
 * when it was composed, the flight was over before anyone saw it.
 */
const val COVERAGE_IN_VIEW_SHARE = 0.75f

/**
 * rv99regions review: a map taller than the window can show (a phone turned to landscape: the
 * map is as wide as the window and 1.25 times less tall) never has [COVERAGE_IN_VIEW_SHARE] of
 * its height in view; this share of the window's height is enough then, or the world stayed forever.
 */
const val COVERAGE_IN_VIEW_WINDOW_SHARE = 0.5f

/**
 * Whether the map is in view enough for its flight: [visibleWidth] x [visibleHeight] of its
 * [width] x [height] lie in the window (clipped by the page around it). Nearly its full width
 * (a page of the pager beside the one shown has none) and [COVERAGE_IN_VIEW_SHARE] of its height,
 * or, where the map is taller than that, [COVERAGE_IN_VIEW_WINDOW_SHARE] of the [windowHeight].
 */
fun coverageInView(visibleWidth: Float, visibleHeight: Float, width: Float, height: Float, windowHeight: Float = Float.MAX_VALUE): Boolean =
    width > 0f && height > 0f && visibleWidth >= width * 0.9f &&
        visibleHeight >= minOf(height * COVERAGE_IN_VIEW_SHARE, windowHeight * COVERAGE_IN_VIEW_WINDOW_SHARE)

/** rv99regions: a tap on an area zooms gently to it (with its neighbours), in this time. */
const val COVERAGE_TAP_MILLIS = 700

/**
 * rv99regions: where a tap on [area] brings the map: the area with a margin of half its size
 * around, at least 2 degrees tall (4 wide), so a city state comes close with its surroundings
 * and a country fills the box; a big country (wider or taller than MAP_BIG_AREA_SPAN) whole.
 */
fun coverageTapBox(area: MapArea): MapBox {
    val big = area.east - area.west > MAP_BIG_AREA_SPAN || area.north - area.south > MAP_BIG_AREA_SPAN
    return MapBox.of(area).grown(if (big) 0.05 else 0.5, 2.0)
}
