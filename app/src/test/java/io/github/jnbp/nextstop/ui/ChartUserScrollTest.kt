package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Only the user's own scroll loads earlier journeys at the start of the chart (see UserScroll). */
class ChartUserScrollTest {
    @Test
    fun aDragAndItsFlingAreTheUsersUntilTheRowRests() {
        val user = UserScroll()
        assertFalse(user.active)
        user.dragStarted()
        assertTrue(user.active)
        user.dragEnded()
        // The fling after the drag is still the user's.
        assertTrue(user.active)
        user.rested()
        assertFalse(user.active)
    }

    @Test
    fun restingWhileTheFingerIsOnTheRowKeepsItTheUsers() {
        val user = UserScroll()
        user.dragStarted()
        user.rested()
        assertTrue(user.active)
    }

    @Test
    fun leavingTheAppEndsTheUsersScroll() {
        val user = UserScroll()
        user.dragStarted()
        user.away()
        assertFalse(user.active)
        user.rested()
        assertFalse(user.active)
    }

    @Test
    fun scrollsTheAppRunsItselfNeverWalkIntoThePast() {
        // Back from the background, a page of earlier journeys came in and the app scrolls on
        // its own after each new page: before, every such scroll counted as scrolling and the
        // start, reached again, loaded the next page, and so on without end.
        val user = UserScroll()
        val earlier = EdgeTrigger(onlyWhileScrolling = true)
        user.dragStarted()
        assertTrue(earlier.edge(at = true, scrolling = user.active, edgeId = "a", primed = true))
        user.away()
        var loads = 0
        for (head in listOf("x", "y", "z")) {
            // A new page in front, then the app's own scroll that shows the new start.
            earlier.edge(at = false, scrolling = false, edgeId = head, primed = true)
            if (earlier.edge(at = true, scrolling = user.active, edgeId = head, primed = true)) loads++
            user.rested()
        }
        assertTrue(loads == 0)
        // A new drag of the user loads again.
        user.dragStarted()
        assertTrue(earlier.edge(at = true, scrolling = user.active, edgeId = "w", primed = true))
    }
}
