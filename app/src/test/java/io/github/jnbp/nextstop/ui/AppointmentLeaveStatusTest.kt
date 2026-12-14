package io.github.jnbp.nextstop.ui

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

/** rv79: the appointment tile always shows something on its right (for one far away it showed nothing). */
class AppointmentLeaveStatusTest {
    private val leave = OffsetDateTime.parse("2026-12-09T15:42:00+01:00")

    @Test
    fun aKnownTimeToLeaveIsShown() {
        assertEquals(LeaveStatus.Found, appointmentLeaveStatus(leave, searched = true, canSearch = true))
    }

    @Test
    fun whileTheSearchRunsItSaysSo() {
        assertEquals(LeaveStatus.Searching, appointmentLeaveStatus(null, searched = false, canSearch = true))
    }

    @Test
    fun noJourneyInTimeOrAFailedSearchOffersTheConnections() {
        // A far appointment: no journey there by its start, or the search failed or took too long.
        assertEquals(LeaveStatus.Open, appointmentLeaveStatus(null, searched = true, canSearch = true))
    }

    @Test
    fun withoutAStartTheTileOffersTheConnectionsInsteadOfSearchingForever() {
        assertEquals(LeaveStatus.Open, appointmentLeaveStatus(null, searched = false, canSearch = false))
    }

    @Test
    fun theStateDefaultsFollowTheTime() {
        val state = AppointmentTileState(granted = true, denied = false, appointments = emptyList(), shown = null, leaveAt = leave)
        assertEquals(LeaveStatus.Found, state.leaveStatus)
        assertEquals(LeaveStatus.Searching, state.copy(leaveAt = null, leaveStatus = LeaveStatus.Searching).leaveStatus)
    }

    @Test
    fun aPlaceWhoseSearchFailedIsAskedAgainNotKeptAsMissing() {
        // rv79 review: a network error at the place search was kept as "place not found" on the retry.
        assertEquals(false, appointmentPlaceReused(sameAppointment = true, placeKnown = false, failed = true))
        // A place found before, and one found missing, are used again (no request each time).
        assertEquals(true, appointmentPlaceReused(sameAppointment = true, placeKnown = true, failed = true))
        assertEquals(true, appointmentPlaceReused(sameAppointment = true, placeKnown = false, failed = false))
        assertEquals(false, appointmentPlaceReused(sameAppointment = false, placeKnown = true, failed = false))
    }
}
