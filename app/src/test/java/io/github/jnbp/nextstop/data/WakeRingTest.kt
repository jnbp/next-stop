package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The wake-up alarm vibrates first, then rings gently rising, in rounds with a pause. */
class WakeRingTest {
    @Test
    fun firstOnlyVibrates() {
        listOf(0L, 5_000L, 14_999L).forEach {
            val phase = wakeRingPhase(it)
            assertTrue(phase.vibrate)
            assertNull("no sound at $it ms", phase.volume)
        }
    }

    @Test
    fun soundStartsQuietAfterFifteenSecondsAndRisesToFull() {
        val start = wakeRingPhase(WAKE_VIBRATE_ONLY_MS).volume!!
        assertTrue("starts quiet: $start", start < 0.1f)
        var last = start
        var t = WAKE_VIBRATE_ONLY_MS
        while (t <= WAKE_VIBRATE_ONLY_MS + WAKE_RISE_MS) {
            val v = wakeRingPhase(t).volume!!
            assertTrue("never falls: $t", v >= last)
            last = v
            t += 1_000L
        }
        assertEquals(1f, wakeRingPhase(WAKE_VIBRATE_ONLY_MS + WAKE_RISE_MS).volume!!, 0.0001f)
        assertEquals(1f, wakeRingPhase(WAKE_ROUND_MS - 1).volume!!, 0.0001f)
    }

    @Test
    fun aRoundEndsAfterTwoMinutesThenPausesThenRingsAgain() {
        val pause = wakeRingPhase(WAKE_ROUND_MS + 1_000L)
        assertFalse(pause.vibrate)
        assertNull(pause.volume)
        val again = wakeRingPhase(WAKE_ROUND_MS + WAKE_PAUSE_MS)
        assertTrue(again.vibrate)
        assertNull(again.volume)
        assertEquals(wakeRingPhase(20_000L), wakeRingPhase(WAKE_ROUND_MS + WAKE_PAUSE_MS + 20_000L))
    }

    @Test
    fun itNeverRingsForGood() {
        val last = WAKE_RING_MAX_MS - WAKE_ROUND_MS - WAKE_PAUSE_MS
        assertFalse(wakeRingOver(last + 20_000L))
        assertTrue(wakeRingPhase(last + 20_000L).vibrate)
        assertTrue(wakeRingOver(WAKE_RING_MAX_MS))
        listOf(WAKE_RING_MAX_MS, WAKE_RING_MAX_MS + 20_000L, 10 * WAKE_RING_MAX_MS).forEach {
            assertEquals(WakeRingPhase(vibrate = false, volume = null), wakeRingPhase(it))
        }
        assertEquals(15 * 60_000L, WAKE_RING_MAX_MS)
    }

    @Test
    fun theSoundSetting() {
        assertEquals(WakeSoundChoice.DeviceAlarm, WakeSoundChoice.of(null))
        assertEquals(WakeSoundChoice.VibrateOnly, WakeSoundChoice.of(""))
        assertEquals(WakeSoundChoice.Chosen("content://x/1"), WakeSoundChoice.of("content://x/1"))
    }
}
