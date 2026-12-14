package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.TransferComfort
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The walking or running figure on the transfer level bar. */
class LevelPaceTest {
    @Test
    fun walksWhenRelaxedOrNormalAndRunsWhenTight() {
        assertFalse(levelRuns(TransferComfort.Relaxed))
        assertFalse(levelRuns(TransferComfort.Normal))
        assertTrue(levelRuns(TransferComfort.Risky))
        assertTrue(levelRuns(TransferComfort.VeryRisky))
    }

    @Test
    fun sitsJustBeforeTheEndOfTheFill() {
        // 400 px in 4 segments; Normal fills 2 of them: the end at 200, the icon 30 wide, 10 inset.
        assertEquals(160f, levelPaceX(2f, 4, 400f, 30f, 10f), 0.001f)
        assertEquals(60f, levelPaceX(1f, 4, 400f, 30f, 10f), 0.001f)
        assertEquals(360f, levelPaceX(4f, 4, 400f, 30f, 10f), 0.001f)
    }

    @Test
    fun followsTheSweepBetweenLevels() {
        assertEquals(110f, levelPaceX(1.5f, 4, 400f, 30f, 10f), 0.001f)
    }

    @Test
    fun neverLeavesTheBar() {
        assertEquals(10f, levelPaceX(0f, 4, 400f, 30f, 10f), 0.001f)
        assertEquals(360f, levelPaceX(9f, 4, 400f, 30f, 10f), 0.001f)
        // Too narrow for the icon: it keeps to the left inset.
        assertEquals(10f, levelPaceX(4f, 4, 40f, 30f, 10f), 0.001f)
        assertEquals(10f, levelPaceX(2f, 0, 400f, 30f, 10f), 0.001f)
        assertEquals(10f, levelPaceX(Float.NaN, 4, 400f, 30f, 10f), 0.001f)
        assertEquals(10f, levelPaceX(2f, 4, 0f, 30f, 10f), 0.001f)
    }

    @Test
    fun darkInkOnlyOnLightGrounds() {
        assertFalse(levelPaceInkDark(0.05f))
        assertFalse(levelPaceInkDark(0.15f))
        assertTrue(levelPaceInkDark(0.4f))
        assertTrue(levelPaceInkDark(1f))
    }
}
