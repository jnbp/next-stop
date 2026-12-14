package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** The platform of a stop row never squeezes the name: it goes under the name when both do not fit. */
class NamePlatformFitTest {
    @Test
    fun bothFitOnOneLine() {
        assertEquals(NamePlatformFit.Side, namePlatformFit(300, 120, 60, 8, 8, 40, 100))
    }

    @Test
    fun aLongNameTakesTheWholeWidthAndThePlatformGoesUnder() {
        // "Example Central Station North" next to "Steig 11" in a narrow row: the name would be cut.
        assertEquals(NamePlatformFit.Stacked, namePlatformFit(220, 200, 60, 8, 8, 34, 38))
    }

    @Test
    fun withoutAPlatformTheNameIsAlone() {
        assertEquals(NamePlatformFit.Side, namePlatformFit(100, 400, 0, 8, 8, 20, 38))
    }

    @Test
    fun aRowTooLowForTwoLinesKeepsThemSideBySide() {
        // Very large text in a row of a fixed height: never drawn over the next row.
        assertEquals(NamePlatformFit.Side, namePlatformFit(220, 200, 60, 8, 8, 50, 38))
    }

    @Test
    fun rowsThatGrowAlwaysStack() {
        assertEquals(NamePlatformFit.Stacked, namePlatformFit(220, 200, 60, 8, 8, 500, Int.MAX_VALUE))
    }
}
