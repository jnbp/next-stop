package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv146: a change of tier of the vehicles (dots and badges) is a clean pop, never half
 * transparent. rv163: the station signs fade by the zoom instead (ZoomTiersTest).
 */
class TierPopTest {
    private fun shares() = (0..100).map { it / 100f }

    @Test
    fun whatComesGrowsFromSmallPastItsSizeAndSettles() {
        assertEquals(TIER_POP_FROM_SCALE, tierPopInScale(0f), 1e-5f)
        assertEquals(1f, tierPopInScale(1f), 1e-6f)
        val peak = shares().maxOf { tierPopInScale(it) }
        assertEquals(TIER_POP_PEAK, peak, 0.005f)
        assertEquals(0.6f, TIER_POP_FROM_SCALE, 0f)
        assertEquals(200L, TIER_POP_MILLIS)
    }

    @Test
    fun whatGoesIsSolidWhileItShrinksThenGoneNeverHalfSeen() {
        for (share in shares()) {
            val (opacity, scale) = tierPopOutSide(share)
            assertTrue("share $share: opacity $opacity", opacity == 0f || opacity == 1f)
            assertTrue("share $share: scale $scale", scale <= 1f && scale >= TIER_POP_TO_SCALE - 1e-6f)
        }
        assertEquals(1f to 1f, tierPopOutSide(0f))
        assertEquals(0f, tierPopOutSide(TIER_POP_OUT_AT).first, 0f)
        assertEquals(TIER_POP_TO_SCALE, tierPopOutSide(TIER_POP_OUT_AT).second, 1e-6f)
        // Back at rest at the end, out of its zoom range by then.
        assertEquals(1f to 1f, tierPopOutSide(1f))
        val scales = (0..50).map { tierPopOutScale(it / 100f) }
        assertTrue(scales.zipWithNext().all { (a, b) -> b <= a })
    }
}
