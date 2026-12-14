package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The shared phase of the "now" pulse (see NowPulsePhase.kt). */
class NowPulsePhaseTest {
    @Test
    fun opaqueAtTheStartFaintHalfway() {
        assertEquals(1f, nowPulseAlpha(0L), 1e-6f)
        assertEquals(NOW_PULSE_LOW_ALPHA, nowPulseAlpha(NOW_PULSE_PERIOD_MILLIS / 2), 1e-6f)
        assertEquals(1f, nowPulseAlpha(NOW_PULSE_PERIOD_MILLIS), 1e-6f)
    }

    @Test
    fun theSameTimeIsTheSamePhaseWhenEverItemStarted() {
        // Two pills that came into view at different times read the same clock: same alpha.
        val t = 123_456_789L
        assertEquals(nowPulseAlpha(t), nowPulseAlpha(t + 7 * NOW_PULSE_PERIOD_MILLIS), 1e-6f)
    }

    @Test
    fun staysBetweenLowAndOpaque() {
        for (t in -2_000L..4_000L step 37) {
            val a = nowPulseAlpha(t)
            assertTrue(a in NOW_PULSE_LOW_ALPHA - 1e-6f..1f + 1e-6f)
        }
    }

    @Test
    fun subtlerThanBefore() {
        assertTrue(NOW_PULSE_LOW_ALPHA >= 0.7f)
        assertEquals(1f, nowPulseAlpha(500L, periodMillis = 0L), 0f)
    }
}
