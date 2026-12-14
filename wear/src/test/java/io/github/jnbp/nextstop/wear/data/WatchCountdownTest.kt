package io.github.jnbp.nextstop.wear.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** r38wlist: every countdown of the watch shows the clock time from an hour on ("820'" in a disc). */
class WatchCountdownTest {
    private val minute = 60_000L
    private val now = 1_700_000_000_000L
    private fun text(left: Long) = watchCountdownText(now + left, now, "Jetzt", { "CLOCK" }) { "$it'" }

    @Test
    fun minutesUnderAnHourClockFromAnHourOn() {
        assertEquals("Jetzt", text(30_000))
        assertEquals("Jetzt", text(0))
        assertEquals("1'", text(minute))
        assertEquals("59'", text(59 * minute + 59_000))
        assertEquals("CLOCK", text(60 * minute))
        assertEquals("CLOCK", text(820 * minute))
    }

    @Test
    fun theMinutesAreNullFromAnHourOn() {
        assertEquals(59L, watchCountdownMinutes(now + 59 * minute, now))
        assertNull(watchCountdownMinutes(now + 60 * minute, now))
        assertEquals(0L, watchCountdownMinutes(now - 5 * minute, now))
    }
}
