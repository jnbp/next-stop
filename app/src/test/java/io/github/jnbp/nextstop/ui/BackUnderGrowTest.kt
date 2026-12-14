package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackUnderGrowTest {
    @Test
    fun startsSmallAndHiddenAndEndsWhole() {
        assertEquals(BACK_UNDER_START_SCALE, backUnderScale(0f), 1e-6f)
        assertEquals(1f, backUnderScale(1f), 1e-6f)
        assertEquals(0f, backUnderAlpha(0f), 1e-6f)
        assertEquals(0f, backUnderAlpha(BACK_UNDER_FADE_FROM), 1e-6f)
        assertEquals(1f, backUnderAlpha(1f), 1e-6f)
        assertEquals(0.5f, backUnderAlpha((1f + BACK_UNDER_FADE_FROM) / 2f), 1e-6f)
    }

    @Test
    fun curvesNeverGoBackwards() {
        var scale = 0f
        var alpha = -1f
        for (i in 0..100) {
            val t = i / 100f
            assertTrue("scale at $t", backUnderScale(t) >= scale)
            assertTrue("alpha at $t", backUnderAlpha(t) >= alpha)
            scale = backUnderScale(t)
            alpha = backUnderAlpha(t)
        }
    }

    @Test
    fun followsTheGestureAndSettlesWithTheFade() {
        // Held: the progress alone.
        assertEquals(0.4f, backUnderShown(0.4f, 1f), 1e-6f)
        // Let go at 0.4: whole once the page in front has faded.
        assertEquals(0.7f, backUnderShown(0.4f, 0.5f), 1e-6f)
        assertEquals(1f, backUnderShown(0.4f, 0f), 1e-6f)
        // Called off: back to nothing with the progress.
        assertEquals(0f, backUnderShown(0f, 1f), 1e-6f)
    }

    @Test
    fun pivotLiesAtTheCardCentre() {
        assertEquals(3f, backUnderPivot(300f, 100f), 1e-6f)
        assertEquals(0.5f, backUnderPivot(300f, 0f), 1e-6f)
    }
    @Test
    fun pageLeftByBackStaysHiddenUntilGone() {
        // The gesture runs: seen, shown with the gesture's own look.
        var seen = backLeftSeen(active = true, closed = false, seenBefore = false)
        assertTrue(seen)
        assertEquals(false, backLeftHidden(active = true, seen = seen))
        // Let go: the page is closed while the fade runs.
        seen = backLeftSeen(active = true, closed = true, seenBefore = seen)
        assertEquals(false, backLeftHidden(active = true, seen = seen))
        // The fade is over before the transition took the page away: it stays hidden.
        seen = backLeftSeen(active = false, closed = true, seenBefore = seen)
        assertTrue(backLeftHidden(active = false, seen = seen))
        seen = backLeftSeen(active = false, closed = true, seenBefore = seen)
        assertTrue(backLeftHidden(active = false, seen = seen))
    }

    @Test
    fun calledOffGestureOrPlainCloseNeverHides() {
        // Called off: the page stays open, so the end of the gesture shows it as it was.
        var seen = backLeftSeen(active = true, closed = false, seenBefore = false)
        seen = backLeftSeen(active = false, closed = false, seenBefore = seen)
        assertEquals(false, seen)
        assertEquals(false, backLeftHidden(active = false, seen = seen))
        // Closed without a gesture (the back arrow): it shrinks into its column as before.
        seen = backLeftSeen(active = false, closed = true, seenBefore = seen)
        assertEquals(false, backLeftHidden(active = false, seen = seen))
    }

    @Test
    fun pageLetGoOfIsNeverDrawnWholeOnceItsFadeIsOver() {
        // Let go, the fade runs: the shrinking look shows it at its fade.
        assertEquals(false, backLeftGone(leftByBack = true, open = false, active = true))
        // The fade is over: whatever look is still composed, nothing is drawn.
        assertTrue(backLeftGone(leftByBack = true, open = false, active = false))
        assertEquals(0f, backPageAlpha(BackPageLook.Front, fade = 1f, gone = true), 0f)
        assertEquals(0f, backPageAlpha(BackPageLook.Plain, fade = 1f, gone = true), 0f)
        // Without that check the look composed under the gesture with the fade already reset was whole.
        assertEquals(1f, backPageAlpha(BackPageLook.Front, fade = 1f, gone = false), 0f)
    }

    @Test
    fun arrowCalledOffOrOpenAgainIsLeftAlone() {
        // Closed by the arrow: no gesture let go of it.
        assertEquals(false, backLeftGone(leftByBack = false, open = false, active = false))
        // Called off: the page stays open.
        assertEquals(false, backLeftGone(leftByBack = true, open = true, active = false))
    }

    @Test
    fun flashCountSeesAFrameThatComesBack() {
        val count = BackFlashCount()
        // The fade after letting go, then gone: no flash.
        for (alpha in listOf(1f, 0.7f, 0.4f, 0.1f, 0f, 0f)) assertEquals(false, count.frame(alpha))
        // One frame whole again (the bug), then gone.
        assertTrue(count.frame(1f))
        assertEquals(false, count.frame(0f))
        assertEquals(1, count.flashes)
    }
}
