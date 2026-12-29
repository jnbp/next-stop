package io.github.jnbp.nextstop.wear.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The watch offers "Schlummern" only as long as the phone says it can be snoozed. */
class WakeSnoozeOfferTest {
    @Test
    fun offeredUntilThePhoneSaysSo() {
        val info = WakeInfo("wake|x", "Example B", "03:11", 1, snoozeBy = 1_000L)
        assertTrue(info.snoozable(999L))
        assertTrue(info.snoozable(1_000L))
        assertFalse(info.snoozable(1_001L))
        // A phone that knows no snooze sends no time: never offered.
        assertFalse(WakeInfo("wake|x", "Example B", "03:11", 1).snoozable(1L))
    }
}
