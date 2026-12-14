package io.github.jnbp.nextstop.wear.ui

import io.github.jnbp.nextstop.wear.data.ChangeRating
import io.github.jnbp.nextstop.wear.data.TransferComfort
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The stick figure of the transfer level on the watch (ported from the phone): its gaits, poses, rest pose and plays. */
class LevelGaitTest {
    private fun legAngle(pose: FloatArray, base: Int): Double =
        atan2((pose[base + 2] - pose[base]).toDouble(), (pose[base + 3] - pose[base + 1]).toDouble()) * 180 / PI

    @Test
    fun eachLevelHasItsGait() {
        assertTrue(levelGait(TransferComfort.Relaxed).cup)
        assertFalse(levelGait(TransferComfort.Normal).cup)
        assertTrue(levelGait(TransferComfort.VeryRisky).windLines)
        assertFalse(levelGait(TransferComfort.Risky).windLines)
        // Faster and wider from level to level.
        val gaits = TransferComfort.entries.map { levelGait(it) }
        gaits.zipWithNext().forEach { (a, b) ->
            assertTrue(b.hz > a.hz)
            assertTrue(b.leg > a.leg)
        }
    }

    @Test
    fun restPoseIsACalmSmallStep() {
        for (level in TransferComfort.entries) {
            val gait = levelGait(level)
            val rest = levelGaitRest(gait)
            val spread = abs(legAngle(rest, POSE_FRONT_LEG) - legAngle(rest, POSE_BACK_LEG))
            // Clearly a step, not standing still ...
            assertTrue("$level spread $spread", spread >= 2 * 12.0)
            // ... but calm: no wider than the old 52 degrees minus a third, and the same at every level.
            assertTrue("$level spread $spread", spread <= 2 * 18.0)
            assertEquals(2 * REST_LEG.toDouble(), spread, 0.01)
            // The feet a small step apart, both below the hip.
            val feet = abs(rest[POSE_FRONT_LEG + 4] - rest[POSE_BACK_LEG + 4])
            assertTrue("$level feet $feet", feet in 0.1f..0.25f)
        }
    }

    @Test
    fun poseIsInsideTheFigure() {
        for (level in TransferComfort.entries) {
            val gait = levelGait(level)
            var phase = 0f
            repeat(64) {
                val pose = levelGaitPose(gait, phase)
                assertEquals(POSE_SIZE, pose.size)
                for (index in 0 until POSE_SIZE) assertTrue("$level $index ${pose[index]}", pose[index] in -0.1f..1.05f)
                // The head above the hip, the feet below it.
                assertTrue(pose[POSE_HEAD + 1] < pose[POSE_SPINE + 1])
                assertTrue(pose[POSE_FRONT_LEG + 5] > pose[POSE_SPINE + 1])
                assertTrue(pose[POSE_BACK_LEG + 5] > pose[POSE_SPINE + 1])
                phase += 0.1f
            }
        }
    }

    @Test
    fun cupHandStaysInFront() {
        val gait = levelGait(TransferComfort.Relaxed)
        val a = levelGaitPose(gait, 0f)
        val b = levelGaitPose(gait, 2f)
        assertTrue(a[POSE_HAND] > a[POSE_SPINE])
        // The cup hand does not swing; it only bobs with the body.
        assertEquals(a[POSE_HAND], b[POSE_HAND], 1e-4f)
    }

    @Test
    fun blendGoesFromOneToTheOther() {
        val gait = levelGait(TransferComfort.Normal)
        val rest = levelGaitRest(gait)
        val live = levelGaitPose(gait, 1.3f)
        val zero = levelGaitBlend(rest, live, 0f)
        val one = levelGaitBlend(rest, live, 1f)
        val half = levelGaitBlend(rest, live, 0.5f)
        for (index in 0 until POSE_SIZE) {
            assertEquals(rest[index], zero[index], 1e-6f)
            assertEquals(live[index], one[index], 1e-6f)
            assertEquals((rest[index] + live[index]) / 2, half[index], 1e-6f)
        }
    }

    @Test
    fun envelopeEasesInAndOutAndRestsOutside() {
        val d = GAIT_CHANGE_SECONDS
        assertEquals(0f, levelGaitEnvelope(-0.1f, d), 0f)
        assertEquals(0f, levelGaitEnvelope(0f, d), 1e-6f)
        assertEquals(1f, levelGaitEnvelope(GAIT_EASE_IN, d), 1e-6f)
        assertEquals(1f, levelGaitEnvelope(1f, d), 1e-6f)
        assertTrue(levelGaitEnvelope(d - 0.1f, d) < 0.2f)
        assertEquals(0f, levelGaitEnvelope(d, d), 0f)
        assertEquals(0f, levelGaitEnvelope(0.5f, 0f), 0f)
        // Smooth: no step between two frames of 60 Hz larger than a quarter.
        var t = 0f
        var last = 0f
        while (t < d) {
            val k = levelGaitEnvelope(t, d)
            assertTrue(abs(k - last) < 0.25f)
            last = k
            t += 1f / 60f
        }
        // The shorter play on opening also eases in and out.
        assertEquals(1f, levelGaitEnvelope(0.6f, GAIT_ENTER_SECONDS), 1e-6f)
    }

    @Test
    fun smoothInverseUndoesSmooth() {
        for (i in 0..20) {
            val x = i / 20f
            assertEquals(x, gaitSmoothInverse(gaitSmooth(x)), 1e-3f)
        }
        assertEquals(0f, levelGaitResume(0f), 1e-4f)
        assertEquals(GAIT_EASE_IN, levelGaitResume(1f), 1e-4f)
        assertEquals(0.6f, levelGaitEnvelope(levelGaitResume(0.6f), GAIT_CHANGE_SECONDS), 1e-3f)
    }

    @Test
    fun stepAdvancesByPaceAndWraps() {
        val one = levelGaitStep(0f, 1f, 0.01f, 1f)
        assertEquals((2 * PI * 0.01).toFloat(), one, 1e-5f)
        // Slower while easing, never below a quarter.
        assertEquals(one / 4, levelGaitStep(0f, 1f, 0.01f, 0f), 1e-5f)
        // A late frame does not jump.
        assertEquals(levelGaitStep(0f, 1f, 0.05f, 1f), levelGaitStep(0f, 1f, 2f, 1f), 1e-6f)
        val wrapped = levelGaitStep(6.27f, 2.3f, 0.05f, 1f)
        assertTrue(wrapped >= 0f && wrapped < (2 * PI).toFloat())
    }

    @Test
    fun playsOnChangeAndEachTimeItComesIntoView() {
        assertEquals(GAIT_ENTER_SECONDS, levelGaitPlay(null, TransferComfort.Normal, entering = true)!!, 0f)
        assertNull(levelGaitPlay(null, TransferComfort.Normal, entering = false))
        assertEquals(GAIT_CHANGE_SECONDS, levelGaitPlay(TransferComfort.Normal, TransferComfort.Risky, entering = false)!!, 0f)
        assertNull(levelGaitPlay(TransferComfort.Risky, TransferComfort.Risky, entering = false))
        // Scrolled back into view with the same level: it plays again, the shorter play.
        assertEquals(GAIT_ENTER_SECONDS, levelGaitPlay(TransferComfort.Risky, TransferComfort.Risky, entering = true)!!, 0f)
        // A new level wins over coming into view.
        assertEquals(GAIT_CHANGE_SECONDS, levelGaitPlay(TransferComfort.Normal, TransferComfort.Risky, entering = true)!!, 0f)
    }

    @Test
    fun windLinesSteadyAtRest() {
        assertEquals(1f, levelGaitWindAlpha(0.3f, 0f), 0f)
        val moving = levelGaitWindAlpha(0.1f, 1f)
        assertTrue(moving in 0.55f..1f)
    }
    @Test
    fun inViewNeedsHalfOfTheFigure() {
        assertTrue(levelGaitInView(20f, 20f))
        assertTrue(levelGaitInView(10f, 20f))
        assertFalse(levelGaitInView(9f, 20f))
        assertFalse(levelGaitInView(0f, 20f))
        // Not laid out yet.
        assertFalse(levelGaitInView(0f, 0f))
    }

    @Test
    fun playsOnlyWhenItComesIntoView() {
        assertTrue(levelGaitEntered(wasShown = false, shown = true))
        assertFalse(levelGaitEntered(wasShown = true, shown = true))
        assertFalse(levelGaitEntered(wasShown = true, shown = false))
        assertFalse(levelGaitEntered(wasShown = false, shown = false))
        // Scrolled out and back in: a play each time.
        var shown = false
        var plays = 0
        for (now in listOf(true, true, false, false, true, true, false, true)) {
            if (levelGaitEntered(shown, now)) plays++
            shown = now
        }
        assertEquals(3, plays)
        // Coming into view plays the short play once; nothing while it stays.
        assertEquals(GAIT_ENTER_SECONDS, levelGaitPlay(TransferComfort.Normal, TransferComfort.Normal, entering = true))
        assertNull(levelGaitPlay(TransferComfort.Normal, TransferComfort.Normal, entering = false))
    }

    @Test
    fun aChangeWalksInTheGaitOfItsRating() {
        assertEquals(TransferComfort.Relaxed, ratingComfort(ChangeRating.Comfortable))
        assertEquals(TransferComfort.Normal, ratingComfort(ChangeRating.Tight))
        assertEquals(TransferComfort.Risky, ratingComfort(ChangeRating.Risky))
        assertEquals(TransferComfort.VeryRisky, ratingComfort(ChangeRating.VeryRisky))
        assertTrue(levelGait(ratingComfort(ChangeRating.Comfortable)).cup)
        assertTrue(levelGait(ratingComfort(ChangeRating.VeryRisky)).windLines)
    }
}
