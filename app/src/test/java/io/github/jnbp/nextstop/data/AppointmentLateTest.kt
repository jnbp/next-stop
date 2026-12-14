package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import java.time.ZoneOffset
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppointmentLateTest {
    private val minute = 60_000L
    private val begin = 1_000_000_000_000L
    private val leave = begin - 52 * minute

    @Test
    fun onTimeArrivesByTheStart() {
        assertFalse(appointmentLate(begin, leave, leave - 10 * minute))
    }

    @Test
    fun exactlyAtTheLeaveTimeIsStillOnTime() {
        assertFalse(appointmentLate(begin, leave, leave))
    }

    @Test
    fun afterTheLeaveTimeLeavesNow() {
        assertTrue(appointmentLate(begin, leave, leave + 1))
        // The case seen: leave 17:08 for 18:00, looked at 18:44.
        assertTrue(appointmentLate(begin, leave, begin + 44 * minute))
    }

    @Test
    fun lateBeforeTheStartWhenTheLeaveTimePassed() {
        assertTrue(appointmentLate(begin, leave, begin - 10 * minute))
    }

    @Test
    fun withoutALeaveTimeTheStartCounts() {
        assertFalse(appointmentLate(begin, null, begin - minute))
        assertFalse(appointmentLate(begin, null, begin))
        assertTrue(appointmentLate(begin, null, begin + minute))
    }

    @Test
    fun phoneTimesAgree() {
        val start = OffsetDateTime.of(2026, 11, 20, 18, 0, 0, 0, ZoneOffset.ofHours(1))
        val leaveAt = start.minusMinutes(52)
        assertFalse(appointmentLate(start, leaveAt, leaveAt))
        assertTrue(appointmentLate(start, leaveAt, start.plusMinutes(44)))
    }
}
