package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The way out of the full-screen journey preview: a fade with a small shrink. */
class PreviewExitTest {
    @Test
    fun startsAsShownAndEndsGone() {
        assertEquals(1f, previewExitAlpha(0f), 0f)
        assertEquals(1f, previewExitScale(0f), 0f)
        assertEquals(0f, previewExitAlpha(1f), 0f)
        assertEquals(PREVIEW_EXIT_SCALE, previewExitScale(1f), 1e-6f)
    }

    @Test
    fun movesSteadilyAndStaysInRange() {
        var lastAlpha = 2f
        var lastScale = 2f
        for (i in -2..22) {
            val t = i / 20f
            val alpha = previewExitAlpha(t)
            val scale = previewExitScale(t)
            assertTrue(alpha in 0f..1f)
            assertTrue(scale in PREVIEW_EXIT_SCALE..1f)
            assertTrue(alpha <= lastAlpha && scale <= lastScale)
            lastAlpha = alpha
            lastScale = scale
        }
        // A small shrink, not a zoom away; short, as a closing should be.
        assertTrue(PREVIEW_EXIT_SCALE in 0.9f..0.98f)
        assertTrue(PREVIEW_EXIT_MILLIS in 100..250)
    }
}
