package io.github.jnbp.nextstop.ui.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The scroll of the list to the choice under a change, opened from the bar of the Live-Fahrt. */
class ChangeRevealRuleTest {
    // A list 1000 px high, the blue box covering its top 300 px, the bar its foot 200 px, gaps of 10.
    private fun delta(top: Float, bottom: Float) = revealScrollDelta(top, bottom, viewport = 1000f, topCover = 300f, bottomCover = 200f, gap = 10f)

    @Test
    fun aSectionAlreadyInViewStays() {
        assertEquals(0f, delta(400f, 700f), 0.001f)
        assertEquals(0f, delta(310f, 790f), 0.001f)
    }

    @Test
    fun aSectionFarBelowComesUpUntilItsFootClearsTheBar() {
        // Seen: "Anschluss verpasst" opened the picker 2000 px below; nothing moved.
        assertEquals(2400f - 790f, delta(2200f, 2400f), 0.001f)
    }

    @Test
    fun aSectionFarAboveComesDownUnderTheBlueBox() {
        assertEquals(-1500f - 310f, delta(-1500f, -1200f), 0.001f)
        // Half hidden under the blue box: just under it.
        assertEquals(-60f, delta(250f, 500f), 0.001f)
    }

    @Test
    fun aSectionTallerThanTheRoomShowsItsTop() {
        // 900 px of other ways in a room of 480 px: the chips go just under the box.
        assertEquals(900f - 310f, delta(900f, 1800f), 0.001f)
        assertEquals(500f - 310f, delta(500f, 1400f), 0.001f)
    }

    @Test
    fun noRoomAtAllStillBringsTheTopUnderTheCover() {
        assertEquals(500f - 310f, revealScrollDelta(500f, 600f, viewport = 400f, topCover = 300f, bottomCover = 200f, gap = 10f), 0.001f)
    }

    @Test
    fun theGlideStartsSoftlyNeverOvershootsAndArrivesInAThirdOfASecond() {
        val omega = revealOmega(1f)
        var remaining = 2000f
        var velocity = 0f
        var frames = 0
        val first = revealGlide(remaining, velocity, 16f, omega)
        // Soft start: far less than the eased-out jump of a third of the way.
        assertTrue("first ${first.move}", first.move > 0f && first.move < 150f)
        while ((kotlin.math.abs(remaining) >= 1f || kotlin.math.abs(velocity) > 0.05f) && frames < 200) {
            val glide = revealGlide(remaining, velocity, 16f, omega)
            remaining -= glide.move
            velocity = glide.velocity
            assertTrue("overshoot $remaining", remaining > -1f)
            frames++
        }
        assertTrue("frames $frames", frames in 12..30)
    }

    @Test
    fun theGlideFollowsATargetThatMovesOn() {
        val omega = revealOmega(1f)
        var remaining = 300f
        var velocity = 0f
        repeat(60) { frame ->
            // The section unfolds for the first 20 frames: the target moves 10 px further each frame.
            if (frame < 20) remaining += 10f
            val glide = revealGlide(remaining, velocity, 16f, omega)
            remaining -= glide.move
            velocity = glide.velocity
        }
        assertEquals(0f, remaining, 1f)
    }

    @Test
    fun animationsOffOrALargerScale() {
        assertEquals(0f, revealOmega(0f), 0f)
        assertEquals(RevealGlide(500f, 0f), revealGlide(500f, 0f, 16f, revealOmega(0f)))
        assertTrue(revealOmega(2f) < revealOmega(1f))
        assertEquals(RevealGlide(0.5f, 0f), revealGlide(0.5f, 0f, 16f, revealOmega(1f)))
    }

    @Test
    fun itEndsOnceTheSectionUnfoldedAndTheListIsThere() {
        assertFalse(revealDone(0f, stableFrames = 1, atEdge = false, elapsedMillis = 100))
        assertFalse(revealDone(40f, stableFrames = REVEAL_STABLE_FRAMES, atEdge = false, elapsedMillis = 100))
        assertTrue(revealDone(0.4f, stableFrames = REVEAL_STABLE_FRAMES, atEdge = false, elapsedMillis = 100))
        // At the end of the list it cannot go further.
        assertTrue(revealDone(40f, stableFrames = REVEAL_STABLE_FRAMES, atEdge = true, elapsedMillis = 100))
        // Still unfolding at the end of the list: not over yet (the list grows with it).
        assertFalse(revealDone(40f, stableFrames = 0, atEdge = true, elapsedMillis = 100))
        assertTrue(revealDone(40f, stableFrames = 0, atEdge = false, elapsedMillis = REVEAL_MAX_MILLIS))
    }
}
