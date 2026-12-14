package io.github.jnbp.nextstop.wear.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RoundScreenTest {
    @Test
    fun chordAndBottomAgree() {
        // A round screen of 192 dp: 14 dp above its lowest point it is about 100 dp wide.
        assertEquals(99.8f, RoundScreen.chord(192f, 14f), 0.1f)
        assertEquals(14f, RoundScreen.bottomFor(192f, RoundScreen.chord(192f, 14f)), 0.01f)
        assertEquals(192f, RoundScreen.chord(192f, 96f), 0.001f)
        assertEquals(0f, RoundScreen.chord(192f, 0f), 0.001f)
    }

    @Test
    fun detailsFitsInHalfTheRowOnTheSmallestScreen() {
        // 192 dp: 10 dp list padding each side, 12 dp card padding, half of the row less the 4 dp
        // gap, 2 x 12 dp button padding leave 48 dp for "Details" (12 sp, about 46 dp).
        assertEquals(48f, RoundScreen.journeyCardLabelRoom(192f), 0.001f)
        val details = "Details".length * 0.55f * 12f
        assertTrue(RoundScreen.journeyCardLabelRoom(192f) >= details)
        // The start button keeps the 48 dp of a touch target in its width as well.
        assertTrue(RoundScreen.journeyCardLabelRoom(192f) + 2 * 12f >= 48f)
        // Larger screens only have more room.
        assertTrue(RoundScreen.journeyCardLabelRoom(225f) > RoundScreen.journeyCardLabelRoom(192f))
    }

    @Test
    fun tripCardCornersStayInsideTheCircle() {
        // 192 dp (a 41 mm Pixel Watch, 384 px): a 172 dp wide card with 26 dp corners must start
        // about 34 dp below the top of the screen; at that top its corner circles touch the edge.
        val width = RoundScreen.listItemWidth(192f)
        assertEquals(172f, width, 0.001f)
        val top = RoundScreen.roundedCardTop(192f, width, 26f, 0f)
        assertEquals(33.9f, top, 0.1f)
        val cornerX = width / 2 - 26f
        val cornerY = 96f - (top + 26f)
        assertEquals(96f - 26f, kotlin.math.sqrt(cornerX * cornerX + cornerY * cornerY), 0.01f)
        // A margin from the edge pushes it lower; a smaller (1.2 inch class) screen needs less.
        assertTrue(RoundScreen.roundedCardTop(192f, width, 26f, 2f) > top)
        val small = RoundScreen.roundedCardTop(170f, RoundScreen.listItemWidth(170f), 26f, 2f)
        assertTrue(small in 20f..top + 2f)
        // Square corners need the most room, a card as wide as the screen does not fit above the middle.
        assertTrue(RoundScreen.roundedCardTop(192f, width, 0f, 0f) > top)
        assertEquals(96f, RoundScreen.roundedCardTop(192f, 192f, 0f, 0f), 0.001f)
    }
}
