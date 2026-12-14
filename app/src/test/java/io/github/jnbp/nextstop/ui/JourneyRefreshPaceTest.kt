package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** rv138: the pace of the refresh rounds the walkthrough may ask for (debug builds only, never below 15 s). */
class JourneyRefreshPaceTest {
    @Test
    fun theAppKeepsItsPaceUnlessADebugBuildIsAsked() {
        assertEquals(30_000L, paceOf(30_000L, null, debug = true))
        assertEquals(30_000L, paceOf(30_000L, 15_000L, debug = false))
        assertEquals(15_000L, paceOf(30_000L, 15_000L, debug = true))
        assertEquals("never below the shortest pace", JourneyRefreshPace.WALKTHROUGH_MIN_MILLIS, paceOf(30_000L, 1_000L, debug = true))
    }

    @Test
    fun roundsCount() {
        val before = JourneyRefreshPace.rounds
        JourneyRefreshPace.roundDone()
        assertEquals(before + 1, JourneyRefreshPace.rounds)
    }
}
