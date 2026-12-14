package io.github.jnbp.nextstop.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The hint "Daten: Transitous" is a short note when the answering backend changes, not a lasting state. */
class SourceHintGateTest {
    private val gate = SourceHintGate(quietMillis = 600_000L)

    @Test
    fun nothingWhileTheFirstChoiceAnswers() {
        assertFalse(gate.due(null, 1_000L))
    }

    @Test
    fun shownOnceWhenAStandInStartsToAnswer() {
        assertTrue(gate.due(Backend.Transitous, 1_000L))
        // The same stand-in still answers: not announced again.
        assertFalse(gate.due(Backend.Transitous, 2_000L))
        assertFalse(gate.due(Backend.Transitous, 500_000L))
    }

    @Test
    fun anotherBackendIsAnnouncedAtOnce() {
        assertTrue(gate.due(Backend.Transitous, 1_000L))
        assertTrue(gate.due(Backend.Bvg, 2_000L))
        assertTrue(gate.due(Backend.Transitous, 3_000L))
    }

    @Test
    fun aFirstChoiceThatComesAndGoesDoesNotBringTheHintBackEachTime() {
        assertTrue(gate.due(Backend.Transitous, 1_000L))
        assertFalse(gate.due(null, 5_000L))
        assertFalse(gate.due(Backend.Transitous, 9_000L))
        assertFalse(gate.due(null, 12_000L))
        assertFalse(gate.due(Backend.Transitous, 300_000L))
    }

    @Test
    fun announcedAgainAfterTheQuietTime() {
        assertTrue(gate.due(Backend.Transitous, 1_000L))
        assertFalse(gate.due(null, 5_000L))
        assertTrue(gate.due(Backend.Transitous, 601_000L))
    }
}
