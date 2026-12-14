package io.github.jnbp.nextstop.wear.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DepartShowTest {
    private val coming = WatchWaitPhase.Coming

    @Test
    fun theBigLineFollowsTheTimeLeft() {
        assertEquals(DepartShow.Minutes, departShow(4 * 60_000L, coming, seconds = true, clockShown = false, leave = false))
        assertEquals(DepartShow.Clock, departShow(90 * 60_000L, coming, seconds = true, clockShown = true, leave = false))
        assertEquals(DepartShow.Seconds, departShow(45_000L, coming, seconds = true, clockShown = false, leave = false))
        // The last minute without seconds (ambient) and the moment itself: board now.
        assertEquals(DepartShow.BoardNow, departShow(45_000L, coming, seconds = false, clockShown = false, leave = false))
        assertEquals(DepartShow.BoardNow, departShow(0L, coming, seconds = true, clockShown = false, leave = false))
        assertEquals(DepartShow.LeaveNow, departShow(-5_000L, coming, seconds = true, clockShown = false, leave = true))
    }

    @Test
    fun waitingAtTheStopWins() {
        assertEquals(DepartShow.AnyMoment, departShow(0L, WatchWaitPhase.AnyMoment, true, false, false))
        assertEquals(DepartShow.Overdue, departShow(-180_000L, WatchWaitPhase.Overdue, true, false, false))
    }

    @Test
    fun theLineColourFillsTheWatchOnlyWhenBoarding() {
        assertTrue(boardingMoment(DepartShow.BoardNow, ambient = false))
        assertFalse(boardingMoment(DepartShow.BoardNow, ambient = true))
        assertFalse(boardingMoment(DepartShow.LeaveNow, ambient = false))
        assertFalse(boardingMoment(DepartShow.Minutes, ambient = false))
    }
}
