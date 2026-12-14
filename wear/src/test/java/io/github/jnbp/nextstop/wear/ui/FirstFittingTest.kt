package io.github.jnbp.nextstop.wear.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** The wording of a line that fits its width, the fullest first (r31wear, the change page). */
class FirstFittingTest {
    @Test
    fun theFullWordingWhereItFits() {
        assertEquals(0, firstFitting(listOf(120f, 80f), 130f))
    }

    @Test
    fun theShorterWordingWhereTheFullOneIsTooWide() {
        assertEquals(1, firstFitting(listOf(140f, 80f), 130f))
    }

    @Test
    fun theShortestWhereNoneFits() {
        assertEquals(1, firstFitting(listOf(160f, 140f), 130f))
    }

    @Test
    fun unknownWidthTakesTheFirstAndNothingGivesNone() {
        assertEquals(0, firstFitting(listOf(160f, 140f), 0f))
        assertEquals(-1, firstFitting(emptyList(), 130f))
    }
}
