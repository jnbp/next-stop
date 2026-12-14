package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv79: a name in a row or chip too narrow for it: the shorter wording before the ellipsis.
 * Widths here: 10 px a character, as a phone at 15 sp roughly draws them.
 */
class FitNameToTest {
    private val width: (String) -> Int = { it.length * 10 }

    @Test
    fun theShorterWordingBeforeTheEllipsis() {
        // "Dresden Bahnhof Neustadt" is 240 px; a row with "Gleis 5" leaves 170.
        assertEquals("Dresden Neustadt", fitNameTo("Dresden Bahnhof Neustadt", 170, width))
        assertEquals("Dresden Bahnhof Neustadt", fitNameTo("Dresden Bahnhof Neustadt", 240, width))
        assertEquals("Dresden Hbf", fitNameTo("Dresden Hauptbahnhof", 170, width))
    }

    @Test
    fun onlyTheShortestIsCutAndStillTellsTheStationsApart() {
        val neustadt = fitNameTo("Dresden Bahnhof Neustadt", 140, width)
        val main = fitNameTo("Dresden Hauptbahnhof", 140, width)
        assertEquals("Dresden Neust…", neustadt)
        assertEquals("Dresden Hbf", main)
        assertTrue(neustadt != main)
    }

    @Test
    fun theLiveTripAndDetailRowsFitTheIcCase() {
        // A ride row of the IC: 300 px wide, the platform chip "Gleis 5" 70 px and 8 px gap. Side by
        // side the name has 222 px: the full name (240) does not fit, "Dresden Neustadt" does.
        val room = 300 - 8 - 70
        assertEquals(NamePlatformFit.Stacked, namePlatformFit(300, 240, 70, 8, 0, stackedHeight = 34, maxHeight = 60))
        // In a row of fixed height too low for two lines, the name shares its line: shortened, not cut.
        assertEquals(NamePlatformFit.Side, namePlatformFit(300, 240, 70, 8, 0, stackedHeight = 44, maxHeight = 38))
        assertEquals("Dresden Neustadt", fitNameTo("Dresden Bahnhof Neustadt", room, width))
        assertEquals("Dresden Hbf", fitNameTo("Dresden Hbf", room, width))
    }
}
