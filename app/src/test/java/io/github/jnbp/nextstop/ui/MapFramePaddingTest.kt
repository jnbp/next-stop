package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv132 (the walkthrough of 11.12., the simulated live trip on the map with the sheet half up: the
 * route lay under the blue box and only peeked out at its edges). The room left between the blue box
 * and the sheet (with the room of the "centre on me" button) was less than 120 dp, so the framing fell
 * back to fixed paddings of 230 and 340 dp and framed the trip under the box.
 */
class MapFramePaddingTest {
    // The screen of the walkthrough: 2400 px high at 2.625 px per dp; the blue box ends at 740 px,
    // the sheet begins at 1318 px.
    private val density = 2.625f
    private fun pad(coverTop: Float, coverBottom: Float, locate: Boolean = true, height: Float = 2400f) =
        mapFramePadding(height, coverTop, coverBottom, topDp = 230, bottomDp = 340, marginDp = 28f, locateRoomDp = if (locate) 60f else 0f, density = density)

    @Test
    fun aTightRoomStillKeepsTheFramedTripBelowTheBlueBox() {
        val (top, bottom) = pad(740f, 1318f)
        assertTrue("top $top must clear the blue box at 740", top >= 740)
        // Something of the map is framed: at least the least room between the paddings.
        assertTrue("room ${2400 - top - bottom}", 2400 - top - bottom >= (MAP_FRAME_MIN_ROOM_DP * density).toInt() - 1)
    }

    @Test
    fun withRoomEnoughTheCoversAndMarginsAreKeptAsBefore() {
        val (top, bottom) = pad(400f, 1800f)
        assertEquals((400f + 28f * density).toInt(), top, 1)
        assertEquals((2400f - 1800f + 28f * density + 60f * density).toInt(), bottom, 1)
    }

    @Test
    fun theButtonsRoomAndThenTheMarginsGiveWayBeforeTheSheetDoes() {
        // 550 px between the covers: with the margins and the button's room 245 px are left (< 120 dp):
        // without the button's room it fits.
        val (top, bottom) = pad(900f, 1450f)
        assertEquals((900f + 28f * density).toInt(), top, 1)
        assertEquals((2400f - 1450f + 28f * density).toInt(), bottom, 1)
    }

    @Test
    fun unknownCoversTakeTheDesignedRoom() {
        val (top, bottom) = pad(Float.NaN, Float.NaN, locate = false)
        assertEquals((230 * density).toInt(), top, 1)
        assertEquals((340 * density).toInt(), bottom, 1)
    }

    @Test
    fun aBlueBoxSoLowThatNothingIsLeftBelowItTakesTheDesignedRoom() {
        val (top, bottom) = pad(2200f, 2300f)
        assertEquals((230 * density).toInt(), top, 1)
        assertEquals((340 * density).toInt(), bottom, 1)
    }

    private fun assertEquals(expected: Int, actual: Int, slack: Int) =
        assertTrue("expected $expected, was $actual", kotlin.math.abs(expected - actual) <= slack)
}
