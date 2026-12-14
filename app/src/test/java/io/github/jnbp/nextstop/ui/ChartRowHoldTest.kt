package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** When the row of the chart takes new journeys while it scrolls (see ChartRowHold.kt). */
class ChartRowHoldTest {
    private val shown = listOf("a", "b", "c", "d", "e")

    @Test
    fun atRestAlwaysAtOnce() {
        assertTrue(rowTakesNow(shown, listOf("x"), scrolling = false, first = 1, last = 3))
    }

    @Test
    fun aPageBehindOrInFrontComesInDuringAFling() {
        assertTrue(rowTakesNow(shown, shown + listOf("f", "g"), scrolling = true, first = 2, last = 4))
        assertTrue(rowTakesNow(shown, listOf("y", "z") + shown, scrolling = true, first = 1, last = 3))
        // Changed behind the columns in view (one there dropped, another added): still fine.
        assertTrue(rowTakesNow(shown, listOf("a", "b", "c", "x"), scrolling = true, first = 0, last = 2))
    }

    @Test
    fun aChangeAmongTheColumnsInViewWaitsForRest() {
        // A journey put among them: they would slide apart under the finger.
        assertFalse(rowTakesNow(shown, listOf("a", "b", "x", "c", "d", "e"), scrolling = true, first = 1, last = 3))
        // One of them taken out (a twin of a new one, say).
        assertFalse(rowTakesNow(shown, listOf("a", "b", "d", "e"), scrolling = true, first = 1, last = 3))
        // The first in view gone: the row would lose its place.
        assertFalse(rowTakesNow(shown, listOf("a", "c", "d", "e"), scrolling = true, first = 1, last = 3))
    }

    @Test
    fun nothingInViewYetIsTakenAtOnce() {
        assertTrue(rowTakesNow(shown, listOf("x"), scrolling = true, first = -1, last = -1))
        assertTrue(rowTakesNow(emptyList(), listOf("x"), scrolling = true, first = 0, last = 0))
    }
}
