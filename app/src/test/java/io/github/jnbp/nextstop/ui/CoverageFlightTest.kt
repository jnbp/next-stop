package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** rv95: the coverage map holds the world, then flies slowly and gently to the region. */
class CoverageFlightTest {
    @Test
    fun theWorldIsHeldAboutASecondThenTheFlightTakesAboutTwoAndAHalf() {
        assertEquals(1_200L, COVERAGE_HOLD_MILLIS)
        assertEquals(2_500, COVERAGE_FLY_MILLIS)
        // Resetting the view and a double tap stay quick: the user asked for them.
        assertTrue(COVERAGE_RESET_MILLIS < COVERAGE_FLY_MILLIS)
        assertTrue(COVERAGE_ZOOM_MILLIS <= COVERAGE_RESET_MILLIS)
    }

    @Test
    fun theEasingIsAGentleEaseInOut() {
        assertEquals(0f, coverageEase(0f), 1e-6f)
        assertEquals(1f, coverageEase(1f), 1e-6f)
        assertEquals(0.5f, coverageEase(0.5f), 1e-6f)
        // Symmetric, rising throughout, slow at both ends.
        var last = 0f
        for (i in 1..100) {
            val t = i / 100f
            val v = coverageEase(t)
            assertTrue(v >= last)
            assertEquals(1f - coverageEase(1f - t), v, 1e-5f)
            last = v
        }
        assertTrue(coverageEase(0.05f) < 0.05f)
        assertTrue(coverageEase(0.95f) > 0.95f)
        // Out of range is clamped.
        assertEquals(0f, coverageEase(-1f), 1e-6f)
        assertEquals(1f, coverageEase(2f), 1e-6f)
    }

    @Test
    fun aRegionFoundDuringTheHoldWaitsOutOnlyItsRest() {
        // Started on the world at 1000: the whole hold first.
        assertEquals(COVERAGE_HOLD_MILLIS, coverageHoldLeft(1_000L, 1_000L))
        // The position came 400 ms later: the rest of the hold, not a flight at once.
        assertEquals(COVERAGE_HOLD_MILLIS - 400L, coverageHoldLeft(1_000L, 1_400L))
        // After the hold, or without a start on the world (a rotation): no hold.
        assertEquals(0L, coverageHoldLeft(1_000L, 1_000L + COVERAGE_HOLD_MILLIS + 5L))
        assertEquals(0L, coverageHoldLeft(null, 5_000L))
        // Never more than the hold, even if the clock seems to go back.
        assertEquals(COVERAGE_HOLD_MILLIS, coverageHoldLeft(1_000L, 900L))
    }
}
