package io.github.jnbp.nextstop.wear.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The shared phase of the "now" pulse (see WatchNowPulsePhase.kt). */
class WatchNowPulsePhaseTest {
    @Test
    fun opaqueAtTheStartFaintHalfway() {
        assertEquals(1f, watchNowPulseAlpha(0L), 1e-6f)
        assertEquals(WATCH_NOW_PULSE_LOW_ALPHA, watchNowPulseAlpha(WATCH_NOW_PULSE_PERIOD_MILLIS / 2), 1e-6f)
        assertEquals(1f, watchNowPulseAlpha(WATCH_NOW_PULSE_PERIOD_MILLIS), 1e-6f)
    }

    @Test
    fun theSameTimeIsTheSamePhaseWhenEverItemStarted() {
        // Two pills that came into view at different times read the same clock: same alpha.
        val t = 123_456_789L
        assertEquals(watchNowPulseAlpha(t), watchNowPulseAlpha(t + 7 * WATCH_NOW_PULSE_PERIOD_MILLIS), 1e-6f)
    }

    @Test
    fun staysBetweenLowAndOpaque() {
        for (t in -2_000L..4_000L step 37) {
            val a = watchNowPulseAlpha(t)
            assertTrue(a in WATCH_NOW_PULSE_LOW_ALPHA - 1e-6f..1f + 1e-6f)
        }
    }

    @Test
    fun subtlerThanBefore() {
        assertTrue(WATCH_NOW_PULSE_LOW_ALPHA >= 0.7f)
        assertEquals(1f, watchNowPulseAlpha(500L, periodMillis = 0L), 0f)
    }
}
