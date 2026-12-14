package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** The floating "centre on me" button at the start of the app: after the map, with a position. */
class LocateStartWaitTest {
    @Test
    fun waitsAPauseAfterTheMapEvenWithAPosition() {
        assertEquals(400L, locateStartWait(0L, ownKnown = true, noFix = false, scale = 1f))
        assertEquals(100L, locateStartWait(300L, ownKnown = true, noFix = false, scale = 1f))
        assertEquals(0L, locateStartWait(400L, ownKnown = true, noFix = false, scale = 1f))
    }

    @Test
    fun waitsForAPositionUpToALimit() {
        assertEquals(3_500L, locateStartWait(500L, ownKnown = false, noFix = false, scale = 1f))
        assertEquals(0L, locateStartWait(4_000L, ownKnown = false, noFix = false, scale = 1f))
        assertEquals(0L, locateStartWait(9_000L, ownKnown = false, noFix = false, scale = 1f))
    }

    @Test
    fun withoutAnyChanceOfAPositionOnlyThePause() {
        // No permission or location off: the button comes, it is the way to ask for a position.
        assertEquals(150L, locateStartWait(250L, ownKnown = false, noFix = true, scale = 1f))
        assertEquals(0L, locateStartWait(500L, ownKnown = false, noFix = true, scale = 1f))
    }

    @Test
    fun thePauseFollowsTheAnimatorScale() {
        assertEquals(800L, locateStartWait(0L, ownKnown = true, noFix = false, scale = 2f))
        assertEquals(0L, locateStartWait(0L, ownKnown = true, noFix = false, scale = 0f))
        // Without animations the wait for a position stays: it is not an animation.
        assertEquals(4_000L, locateStartWait(0L, ownKnown = false, noFix = false, scale = 0f))
    }

    @Test
    fun aClockGoingBackDoesNotWaitLonger() {
        assertEquals(400L, locateStartWait(-50L, ownKnown = true, noFix = false, scale = 1f))
    }
}
