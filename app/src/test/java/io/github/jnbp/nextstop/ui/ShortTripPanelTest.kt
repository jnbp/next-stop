package io.github.jnbp.nextstop.ui

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The panel of the trip view on a phone held sideways scrolls and has the page to itself. */
class ShortTripPanelTest {
    @Test
    fun heldSidewaysThePanelScrollsAndTheTabBarGivesWay() {
        val layout = tripPanelLayout(short = true, pageHeight = 360.dp, navInset = 98.dp)
        assertTrue(layout.scrolls)
        assertTrue(layout.hidesTabBar)
        // No room kept for a tab bar that is not there.
        assertEquals(SHORT_PANEL_BOTTOM, layout.bottomInset)
        // The timeline is as high as the window of the panel: scrolled to, it fills it.
        assertEquals(352.dp, layout.timelineHeight)
    }

    @Test
    fun aVeryLowPageStillShowsSomeOfTheTimeline() {
        assertEquals(SHORT_TIMELINE_MIN, tripPanelLayout(short = true, pageHeight = 180.dp, navInset = 98.dp).timelineHeight)
    }

    @Test
    fun uprightAndOnATabletNothingChanges() {
        val layout = tripPanelLayout(short = false, pageHeight = 800.dp, navInset = 98.dp)
        assertEquals(false, layout.scrolls)
        assertEquals(false, layout.hidesTabBar)
        assertNull(layout.timelineHeight)
        assertEquals(98.dp, layout.bottomInset)
    }
}
