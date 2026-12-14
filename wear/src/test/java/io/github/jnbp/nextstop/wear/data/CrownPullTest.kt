package io.github.jnbp.nextstop.wear.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CrownPullTest {
    private fun step(g: PullGesture, delta: Float, atTop: Boolean = true, busy: Boolean = false) =
        pullStep(g, delta, atTop, busy, CROWN_PULL_PX)

    @Test
    fun pullingPastTheTopLoadsOncePerGesture() {
        var gesture = PullGesture()
        var fired = 0
        repeat(12) {
            val result = step(gesture, 30f)
            gesture = result.gesture
            if (result.fire) fired++
        }
        // 140 px: the fifth step fires; the same gesture goes on without loading again.
        assertEquals(1, fired)
        assertTrue(gesture.spent)
        assertEquals(0f, gesture.pulled, 0.01f)
        // A new gesture may load again.
        assertTrue(step(PullGesture(130f), 20f).fire)
    }

    @Test
    fun scrollingTheListOrPushingBackIsNoPull() {
        assertEquals(PullGesture(0f), step(PullGesture(100f), 30f, atTop = false).gesture)
        assertEquals(PullGesture(60f), step(PullGesture(100f), -40f).gesture)
        assertEquals(PullGesture(0f), step(PullGesture(10f), -40f).gesture)
        val first = step(PullGesture(), 50f)
        assertEquals(50f, first.gesture.pulled, 0.01f)
        assertFalse(first.fire)
        assertTrue(step(PullGesture(100f), 40f).fire)
    }

    @Test
    fun nothingLoadsWhileALoadRuns() {
        val result = step(PullGesture(130f), 50f, busy = true)
        assertFalse(result.fire)
        assertEquals(0f, result.gesture.pulled, 0.01f)
        assertFalse(result.gesture.spent)
    }

    @Test
    fun aPauseOfTheCrownEndsItsGesture() {
        assertTrue(crownGestureOver(0L, 1_000L))
        assertFalse(crownGestureOver(1_000L, 1_000L + CROWN_GESTURE_GAP_MILLIS))
        assertTrue(crownGestureOver(1_000L, 1_001L + CROWN_GESTURE_GAP_MILLIS))
    }

    @Test
    fun theRefreshArrowTurnsWithThePullOnly() {
        assertEquals(0f, pullArrowTurn(0f), 0.001f)
        assertEquals(PULL_ARROW_TURN_DEGREES / 2, pullArrowTurn(0.5f), 0.001f)
        assertEquals(PULL_ARROW_TURN_DEGREES, pullArrowTurn(1f), 0.001f)
        // Never back past nothing or on past a full pull.
        assertEquals(0f, pullArrowTurn(-0.3f), 0.001f)
        assertEquals(PULL_ARROW_TURN_DEGREES, pullArrowTurn(1.7f), 0.001f)
        assertTrue(pullArrowTurn(0.3f) < pullArrowTurn(0.6f))
    }
}
