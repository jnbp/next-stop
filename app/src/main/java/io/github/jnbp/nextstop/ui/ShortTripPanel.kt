package io.github.jnbp.nextstop.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * How the panel of the trip view (the classic companion) is laid out for the room it has. On a
 * phone held sideways ([short], see isShortWide) the bar on top, the blue box, the row of
 * actions and the timeline do not fit below each other: the panel then scrolls as a whole
 * ([scrolls]), the tab bar at the foot gives its room to it ([hidesTabBar]; "Back" stays in
 * the bar on top), and the timeline, which scrolls in itself, gets a height of its own
 * ([timelineHeight]: the window of the panel, so it fills it once scrolled to). Everywhere
 * else the panel is as high as the page, the timeline takes what the rest leaves (null), and
 * the foot keeps clear of the tab bar ([bottomInset]).
 */
data class TripPanelLayout(val scrolls: Boolean, val hidesTabBar: Boolean, val timelineHeight: Dp?, val bottomInset: Dp)

/** The gap below the panel where no tab bar stands under it. */
val SHORT_PANEL_BOTTOM: Dp = 8.dp

/** The timeline of a panel that scrolls as a whole is never lower than this. */
val SHORT_TIMELINE_MIN: Dp = 200.dp

/** The [TripPanelLayout] of a page [pageHeight] high whose tab bar takes [navInset] at the foot. */
fun tripPanelLayout(short: Boolean, pageHeight: Dp, navInset: Dp): TripPanelLayout =
    if (short) {
        val window = pageHeight - SHORT_PANEL_BOTTOM
        TripPanelLayout(scrolls = true, hidesTabBar = true, timelineHeight = if (window > SHORT_TIMELINE_MIN) window else SHORT_TIMELINE_MIN, bottomInset = SHORT_PANEL_BOTTOM)
    } else {
        TripPanelLayout(scrolls = false, hidesTabBar = false, timelineHeight = null, bottomInset = navInset)
    }
