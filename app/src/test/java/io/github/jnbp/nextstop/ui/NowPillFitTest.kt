package io.github.jnbp.nextstop.ui

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv98: the pill of "now" (and of "now above") on the chart's axis was cut on a narrow screen
 * ("10:"). It now shrinks down to [NOW_PILL_MIN_SP] and follows the font scale only up to
 * [NOW_PILL_MAX_FONT_SCALE], so the widest time fits the axis (46 dp) at any font scale.
 */
class NowPillFitTest {
    // The axis column of the chart (AXIS_WIDTH in Connections.kt).
    private val axis = 46.dp

    // "23:59" in bold, generously: four digits of 0.62 em and a colon of 0.32 em, per sp of size.
    private val widest = (4 * 0.62f + 0.32f).dp

    @Test
    fun theSmallestSizeFitsTheAxisAtAnyFontScale() {
        for (scale in listOf(1f, 1.3f, 1.5f, 2f, 3f)) {
            val width = nowPillWidth(widest, NOW_PILL_MIN_SP, scale)
            assertTrue("at font scale $scale the pill is $width wide", width <= axis)
        }
    }

    @Test
    fun atTheUsualSizeItKeepsItsFullSize() {
        // Font scale 1: 11 sp, as before, with room to spare.
        assertTrue(nowPillWidth(widest, 11f, 1f) <= axis)
    }

    @Test
    fun aLargeFontScaleIsCapped() {
        assertTrue(nowPillWidth(widest, NOW_PILL_MIN_SP, 3f) == nowPillWidth(widest, NOW_PILL_MIN_SP, NOW_PILL_MAX_FONT_SCALE))
    }
}
