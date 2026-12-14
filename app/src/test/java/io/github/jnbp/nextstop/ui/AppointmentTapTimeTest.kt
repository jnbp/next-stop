package io.github.jnbp.nextstop.ui

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** rv197: the leave pill searches for arrival on time, a tap elsewhere on the appointment tile from now. */
class AppointmentTapTimeTest {
    private val begin = OffsetDateTime.parse("2026-12-14T19:00:00+01:00")
    private val leave = OffsetDateTime.parse("2026-12-14T18:31:00+01:00")
    private val now = OffsetDateTime.parse("2026-12-14T18:10:00+01:00")

    @Test
    fun theLeavePillSearchesForArrivalByTheStart() {
        assertEquals(TimeChoice(begin, arrival = true), appointmentTapTime(fromNow = false, begin, leave, now))
    }

    @Test
    fun theTileAroundItSearchesFromNow() {
        assertNull(appointmentTapTime(fromNow = true, begin, leave, now))
    }

    @Test
    fun onceTheTimeToLeaveHasPassedThePillSearchesFromNowToo() {
        assertNull(appointmentTapTime(fromNow = false, begin, leave, leave.plusMinutes(1)))
    }

    @Test
    fun withoutAKnownTimeToLeaveThePillStillAimsAtTheStart() {
        assertEquals(TimeChoice(begin, arrival = true), appointmentTapTime(fromNow = false, begin, null, now))
    }
}
