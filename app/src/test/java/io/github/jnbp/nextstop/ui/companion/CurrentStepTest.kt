package io.github.jnbp.nextstop.ui.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The live trip opens at its current step. Made-up journeys only. */
class CurrentStepTest {
    // Walk, ride, walk between, ride, walk between, ride, walk at the end: three rides, two changes.
    private val walking = listOf(true, false, true, false, true, false, true)
    private val minutes = listOf(4L, 0L, 3L, 0L, 2L, 0L, 5L)
    private val changes = setOf(2, 4)

    private fun rows(focus: Int?, onBoard: Boolean) = journeyRows(walking, minutes, changes, focus, onBoard)

    private fun keyOfCurrent(focus: Int?, onBoard: Boolean): String? {
        val rows = rows(focus, onBoard)
        return currentStepIndex(rows)?.let { rows[it].key }
    }

    @Test
    fun beforeTheFirstRideTheFirstWalkIsCurrent() {
        assertEquals("walk0", keyOfCurrent(focus = 1, onBoard = false))
        assertEquals(0, currentStepIndex(rows(focus = 1, onBoard = false)))
    }

    @Test
    fun onBoardTheRideIsCurrent() {
        assertEquals("ride1", keyOfCurrent(focus = 1, onBoard = true))
        assertEquals("ride3", keyOfCurrent(focus = 3, onBoard = true))
    }

    @Test
    fun afterTwoRidesTheChangeIsCurrent() {
        // Two rides done, the third to board next: the change to it, not the first walk.
        assertEquals("change4", keyOfCurrent(focus = 5, onBoard = false))
        assertEquals("change2", keyOfCurrent(focus = 3, onBoard = false))
    }

    @Test
    fun afterTheLastRideTheWalkAtTheEndIsCurrent() {
        assertEquals("walk6", keyOfCurrent(focus = null, onBoard = false))
    }

    @Test
    fun noRowsNoStep() {
        assertNull(currentStepIndex(emptyList()))
        assertNull(currentStepIndex(listOf(JourneyRow.Ride(0, JourneyRidePhase.Done))))
    }

    @Test
    fun aWalkOnlyTripStartsAtItsWalk() {
        val rows = journeyRows(listOf(true), listOf(12L), emptySet(), null, false)
        assertEquals(0, currentStepIndex(rows))
    }

    @Test
    fun waitsAfterAnOwnScroll() {
        assertEquals(0L, currentStepWait(50_000L, null))
        assertEquals(7_000L, currentStepWait(50_000L, 47_000L))
        assertEquals(0L, currentStepWait(57_000L, 47_000L))
        assertEquals(0L, currentStepWait(90_000L, 47_000L))
        // A clock that went back: the full quiet time.
        assertEquals(CURRENT_STEP_QUIET_MILLIS, currentStepWait(40_000L, 47_000L))
    }

    @Test
    fun scrollsTheStepJustUnderTheStickyBox() {
        assertEquals(1200 - 300 - 10, currentStepScrollTo(1200, 300, 10, 5000))
        // Never past the end, never above the top.
        assertEquals(800, currentStepScrollTo(1200, 300, 10, 800))
        assertEquals(0, currentStepScrollTo(200, 300, 10, 5000))
        assertEquals(0, currentStepScrollTo(1200, 300, 10, -5))
    }
}
