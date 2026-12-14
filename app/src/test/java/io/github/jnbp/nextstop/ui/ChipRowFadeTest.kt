package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** rv102: the single scrolling chip row fades only where chips are hidden. */
class ChipRowFadeTest {
    @Test
    fun noFadeWhenEverythingFits() {
        assertEquals(0f to 0f, chipRowFadeDepths(0, 0, 80f))
    }

    @Test
    fun atRestOnlyTheEndFades() {
        assertEquals(0f to 1f, chipRowFadeDepths(0, 200, 80f))
        // Only a little hidden: a shallow fade, never a pop.
        assertEquals(0f to 0.25f, chipRowFadeDepths(0, 20, 80f))
    }

    @Test
    fun scrolledToTheEndOnlyTheStartFades() {
        assertEquals(1f to 0f, chipRowFadeDepths(200, 200, 80f))
        assertEquals(0.5f to 1f, chipRowFadeDepths(40, 200, 80f))
    }
}
