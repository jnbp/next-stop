package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** rv135: the findings of the walkthroughs of 11.12. (start page, import tip). */
class Rv135PolishTest {
    /**
     * 42-planned-countdown: the planned trip and the import tip above the cards; the middle stage
     * of the sheet ended through the tip, its buttons under the row "Jetzt / A → B". With the tip
     * among the spans the stage ends just below its top edge instead (only its slice shows).
     */
    @Test
    fun middleStageNeverEndsThroughTheImportTip() {
        val planned = 0f to 90f
        val tip = 100f to 300f
        // Without the tip as a span nothing is cut: the stage ended at 260, through the tip.
        assertEquals(260f, halfStageFit(260f, listOf(planned), 14f, 56f))
        assertEquals(114f, halfStageFit(260f, listOf(planned, tip), 14f, 56f))
        // A stage that holds the whole tip stays as it is.
        assertEquals(320f, halfStageFit(320f, listOf(planned, tip), 14f, 56f))
        assertNotEquals(PLANNED_CARDS_SPAN, IMPORT_TIP_SPAN)
        assertTrue(PLANNED_CARDS_SPAN > 100 && IMPORT_TIP_SPAN > 100)
    }

    /** 02/42/78: the tip retires once the import was used (see TripImportHost), not only by its own buttons. */
    @Test
    fun importTipIsDoneOnceMarked() {
        TripImportTip.markDone()
        assertEquals(true, TripImportTip.done)
    }

    /** 14-plan, 28-live-trip: the veil under the status bar has the ground of the map style shown, and fades out below it. */
    @Test
    fun statusBarVeilFollowsTheMapStyle() {
        fun luminance(argb: Long): Int = ((argb shr 16 and 0xFF) + (argb shr 8 and 0xFF) + (argb and 0xFF)).toInt() / 3
        assertTrue(luminance(mapStatusScrimArgb(dark = false)) > 200)
        assertTrue(luminance(mapStatusScrimArgb(dark = true)) < 60)
        assertTrue(MAP_STATUS_SCRIM_ALPHA in 0.5f..0.85f)
        assertTrue(MAP_STATUS_SCRIM_FADE.value > 0f)
    }
}
