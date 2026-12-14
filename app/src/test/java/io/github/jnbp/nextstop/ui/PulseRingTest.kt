package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv146 (the owner's Pixel, dark map, zoomed in: a soft green blob of over 100 dp round an "S7"
 * and a "U7" badge): the pulse ring of a live train must stay about as large as the live dot and
 * share its middle, for every label, offset beside a stop, pop and density. Drawn as MapLibre
 * Native 11.8 draws icons (see MapLibreIconModel), the badge plain and fitted around its text,
 * the ring a distance field.
 */
class PulseRingTest {
    private fun assertEquals(message: String, expected: Float, actual: Float, delta: Float) =
        org.junit.Assert.assertEquals(message, expected.toDouble(), actual.toDouble(), delta.toDouble())

    private fun assertEquals(expected: Float, actual: Float, delta: Float) = assertEquals("", expected, actual, delta)

    private val densities = listOf(1f, 1.5f, 2f, 2.625f, 2.75f, 3f, 3.5f, 4f)
    private val labels = listOf("S7", "U7", "S41", "M10", "RE1", "ICE 697", "IC 2431", "FEX", "S", "X11", "N7")
    private val offsets = listOf(0f to 0f, 14f to -9f, -30f to 18.5f)
    private val scales = listOf(0.45f, 0.8f, 1f, 1.12f)

    private val dotDiameter = 2 * (LIVE_DOT_RADIUS_DP + LIVE_DOT_OUTLINE_DP)
    private val ringOuterDp = LIVE_DOT_RADIUS_DP + LIVE_DOT_OUTLINE_DP + LIVE_PULSE_REACH_DP

    /** The box MapLibre fits the badge of [label] into (shaping + fitIconToText), in dp: left, top, right, bottom. */
    private fun fittedBox(label: String, dx: Float, dy: Float, scale: Float): FloatArray {
        val half = badgeTextWidthDp(label) / 2f * scale
        val halfHeight = badgeTextHalfHeightDp() * scale
        return floatArrayOf(
            dx * scale - half - BADGE_FIT_LEFT_DP,
            dy * scale - halfHeight - BADGE_FIT_TOP_DP,
            dx * scale + half + BADGE_FIT_RIGHT_DP,
            dy * scale + halfHeight + BADGE_FIT_BOTTOM_DP,
        )
    }

    /** Where the map draws the middle of the badge's live dot, in dp. */
    private fun badgeDot(label: String, dx: Float, dy: Float, scale: Float, density: Float): Pair<Float, Float> {
        val at = badgeImageLayout(density, live = true)
        val box = fittedBox(label, dx, dy, scale)
        val x = MapLibreIconModel.place(at.dotX, at.width, density, at.stretchLeft to at.stretchRight, at.bodyLeft to at.bodyRight, true, false, box[0], box[2])
        val y = MapLibreIconModel.place(at.dotY, at.height, density, at.stretchTop to at.stretchBottom, at.bodyTop to at.bodyBottom, true, false, box[1], box[3])
        return x to y
    }

    /** The pulse offset the layer's expression gives at [scale]: the line through its two stops. */
    private fun pulseOffset(label: String, dx: Float, dy: Float, scale: Float): FloatArray {
        val far = pulseOffsetAtScale(label, dx, dy)
        return FloatArray(2) { i -> PULSE_OFFSET_AT_NO_TEXT[i] + (far[i] - PULSE_OFFSET_AT_NO_TEXT[i]) * scale / PULSE_OFFSET_SCALE }
    }

    @Test
    fun theRingAtItsWidestStaysAboutAsLargeAsTheDot() {
        for (density in densities) {
            val size = pulseImageSizePx(density)
            val middle = size / 2f
            val outer = ringOuterDp * density
            // The pulse image as the app gives it to the map: square, a distance field, not text-fitted.
            fun x(px: Float) = MapLibreIconModel.place(px, size, density, null, null, textFit = false, sdf = true, offset = 0f)
            val diameter = x(middle + outer) - x(middle - outer)
            assertTrue("density $density: ring $diameter dp vs dot $dotDiameter dp", diameter <= 3 * dotDiameter)
            assertTrue("density $density: the whole ring fits its image", 2 * outer <= size)
            assertEquals("density $density: middle", 0f, x(middle), 0.001f)
        }
    }

    @Test
    fun anSdfImageWithStretchZonesWouldBeDrawnFarTooLarge() {
        // Why the ring is not fitted around the text (rv137): the same image laid out with
        // stretch zones beside the ring, as an SDF, lands its fixed parts 16 times too far out.
        val density = 2.625f
        val size = 64
        val ringX = 40f
        val outer = ringOuterDp * density
        fun x(px: Float, sdf: Boolean) = MapLibreIconModel.place(px, size, density, 3f to 21f, 1f to 52f, true, sdf, -12f, 12f)
        val plain = x(ringX + outer, false) - x(ringX - outer, false)
        val sdf = x(ringX + outer, true) - x(ringX - outer, true)
        assertEquals(2 * ringOuterDp, plain, 0.01f)
        assertTrue("sdf $sdf dp", sdf > 10 * dotDiameter)
    }

    @Test
    fun ringAndDotShareTheirMiddleForEveryLabelOffsetPopAndDensity() {
        for (density in densities) for (label in labels) for ((dx, dy) in offsets) for (scale in scales) {
            val dot = badgeDot(label, dx, dy, scale, density)
            val ring = pulseOffset(label, dx, dy, scale)
            val what = "density $density, $label at ($dx, $dy), scale $scale"
            assertEquals("$what: x", dot.first, ring[0], 0.02f)
            assertEquals("$what: y", dot.second, ring[1], 0.02f)
        }
    }

    @Test
    fun theWidthIsMeasuredFromTheGlyphsNotEstimatedPerCharacter() {
        // Narrow glyphs make a narrow badge: "ICE 697" is 85 px at 24 px, 38.96 dp at 11 sp (the
        // old estimate, 6.6 dp a character, gave 46.2 dp: the ring sat 3.6 dp right of the dot).
        assertEquals(85f * 11f / 24f, badgeTextWidthDp("ICE 697"), 0.001f)
        assertEquals((13 + 14) * 11f / 24f, badgeTextWidthDp("S7"), 0.001f)
        assertTrue(badgeTextWidthDp("III") < badgeTextWidthDp("WWW") / 2)
        // Unknown characters count as a digit.
        assertEquals(badgeTextWidthDp("0"), badgeTextWidthDp("Ж"), 0f)
    }

    @Test
    fun theAdvanceTableCoversItsCharacters() {
        // Every listed character has its own advance (the table and its characters line up).
        assertEquals(6, badgeGlyphAdvance(' '))
        assertEquals(14, badgeGlyphAdvance('0'))
        assertEquals(17, badgeGlyphAdvance('A'))
        assertEquals(14, badgeGlyphAdvance('~'))
        assertEquals(17, badgeGlyphAdvance('Ä'))
        assertEquals(7, badgeGlyphAdvance('·'))
    }
}
