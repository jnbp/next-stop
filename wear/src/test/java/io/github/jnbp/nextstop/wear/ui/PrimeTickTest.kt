package io.github.jnbp.nextstop.wear.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The upright minute sign drawn in place of the leaning prime glyph (r39wui). */
class PrimeTickTest {
    @Test
    fun standsInTheMiddleOfTheGlyphsPlace() {
        val tick = primeTick(left = 40f, right = 50f, baseline = 100f, em = 40f, weight = 400)
        assertEquals(45f, tick.x, 0.001f)
    }

    @Test
    fun itsVisibleTopIsTheCapHeightOfTheNumber() {
        val tick = primeTick(0f, 10f, baseline = 100f, em = 40f, weight = 800)
        // The round cap reaches half the stroke beyond the end of the line.
        assertEquals(100f - 40f * PRIME_CAP_HEIGHT, tick.top - tick.width / 2, 0.001f)
        assertEquals(100f - 40f * PRIME_CAP_HEIGHT + 40f * PRIME_TICK_LENGTH, tick.bottom + tick.width / 2, 0.001f)
        assertTrue("short, high up: never down to the baseline", tick.bottom < 100f - 40f * 0.3f)
    }

    @Test
    fun boldNumbersGetAThickerTickWithinBounds() {
        val regular = primeTick(0f, 10f, 100f, 40f, 400)
        val bold = primeTick(0f, 10f, 100f, 40f, 800)
        assertTrue(bold.width > regular.width)
        assertTrue(primeTick(0f, 10f, 100f, 40f, 100).width >= 40f * 0.06f - 0.001f)
        assertTrue(primeTick(0f, 10f, 100f, 40f, 900).width <= 40f * 0.12f + 0.001f)
    }

    @Test
    fun theLineRunsDownwards() {
        val tick = primeTick(0f, 4f, 30f, 12f, 700)
        assertTrue(tick.top < tick.bottom)
    }
}
