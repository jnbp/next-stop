package io.github.jnbp.nextstop.wear.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The figure of a journey's level beside its times only where both fit (r42wear). */
class JourneyLevelSlotTest {
    @Test
    fun besideTheTimesWhereBothFit() {
        assertTrue(levelBesideTimes(row = 120, figure = 14, gap = 4, max = 150))
        assertTrue(levelBesideTimes(row = 132, figure = 14, gap = 4, max = 150))
    }

    @Test
    fun underThemWhereTheTimesWouldBeCut() {
        assertFalse(levelBesideTimes(row = 133, figure = 14, gap = 4, max = 150))
        assertFalse(levelBesideTimes(row = 160, figure = 14, gap = 4, max = 150))
    }
}
