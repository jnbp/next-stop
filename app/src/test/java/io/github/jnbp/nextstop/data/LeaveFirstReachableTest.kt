package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

/** Where "Wann los?" starts its list (see firstReachableLeave). */
class LeaveFirstReachableTest {
    private val now = OffsetDateTime.parse("2026-11-20T10:00:00+01:00")

    private fun leave(secondsFromNow: Long?, cancelled: Boolean = false) = LeaveTime(
        departure = Departure(
            line = "100", product = "bus", direction = "Somewhere",
            time = now.plusMinutes(10), plannedTime = now.plusMinutes(10),
            delaySeconds = 0, platform = null, cancelled = cancelled,
            stop = Stop("a", "a", 52.52, 13.41, null),
        ),
        leaveAt = secondsFromNow?.let { now.plusSeconds(it) },
        walkSeconds = secondsFromNow?.let { 300 },
    )

    @Test
    fun missedOnesStayAboveTheFirstReachable() {
        assertEquals(2, firstReachableLeave(listOf(leave(-100), leave(-1), leave(30), leave(400)), now))
    }

    @Test
    fun setOffNowCountsAsReachable() {
        assertEquals(1, firstReachableLeave(listOf(leave(-5), leave(0)), now))
    }

    @Test
    fun alreadyAtTheTopWhenNothingIsMissed() {
        assertEquals(0, firstReachableLeave(listOf(leave(60), leave(120)), now))
    }

    @Test
    fun cancelledRunsAreNotTheTarget() {
        assertEquals(2, firstReachableLeave(listOf(leave(-30), leave(60, cancelled = true), leave(120)), now))
    }

    @Test
    fun noneWhenAllAreMissedOrWithoutTime() {
        assertEquals(-1, firstReachableLeave(listOf(leave(-30), leave(null)), now))
        assertEquals(-1, firstReachableLeave(emptyList(), now))
    }
}
