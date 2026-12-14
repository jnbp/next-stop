package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** "Jede Minute zählt" asks for the live times of the trip more often (see everyMinuteRefreshMillis). */
class EveryMinuteRefreshTest {
    @Test
    fun withoutTheModeTheWaitStays() {
        assertEquals(30_000L, everyMinuteRefreshMillis(30_000L, everyMinute = false))
        assertEquals(20_000L, everyMinuteRefreshMillis(20_000L, everyMinute = false))
    }

    @Test
    fun withTheModeHalfTheWaitButNotBelowFifteenSeconds() {
        assertEquals(15_000L, everyMinuteRefreshMillis(30_000L, everyMinute = true))
        assertEquals(15_000L, everyMinuteRefreshMillis(20_000L, everyMinute = true))
        assertEquals(30_000L, everyMinuteRefreshMillis(60_000L, everyMinute = true))
    }

    @Test
    fun aWaitAlreadyShorterIsNotMadeLonger() {
        assertEquals(10_000L, everyMinuteRefreshMillis(10_000L, everyMinute = true))
    }
}
