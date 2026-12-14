package io.github.jnbp.nextstop.wear.data

import io.github.jnbp.nextstop.wear.ui.lineWidth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardHintTest {
    @Test
    fun aSurePartHasOneShortWord() {
        assertEquals(listOf(BoardWord.Rear), boardHintWords(0, estimated = false))
        assertEquals(listOf(BoardWord.Middle), boardHintWords(1, estimated = false))
        assertEquals(listOf(BoardWord.Front), boardHintWords(2, estimated = false))
    }

    @Test
    fun anEstimatedPartFallsBackToThePlainWordNeverToEherAlone() {
        assertEquals(listOf(BoardWord.RearEstimated, BoardWord.Rear), boardHintWords(0, estimated = true))
        assertEquals(listOf(BoardWord.MiddleEstimated, BoardWord.Middle), boardHintWords(1, estimated = true))
        assertEquals(listOf(BoardWord.FrontEstimated, BoardWord.Front), boardHintWords(2, estimated = true))
    }

    @Test
    fun theLongestPlainWordFitsBesideStripAndSunOnSmallAndLargeWatches() {
        // The lowest place the row can stand on a page: right above the page indicator (22 dp, or
        // Wear's 10 % padding), 18 dp high, 14 dp inside the round edge, 24 dp in from the sides.
        for (screen in listOf(192f, 227f)) {
            val bottom = maxOf(22f, kotlin.math.ceil(screen * 0.1f))
            val line = lineWidth(screen - bottom - 18f, screen - bottom, screen, screen, round = true, edge = 14f, maxWidth = screen - 48f)
            val room = boardHintRoom(line, sun = true)
            // "Hinten" (the longest of Hinten/Mitte/Vorne) in labelMedium (15 sp) at the 0.7 the line may shrink to,
            // at a generous 0.6 em a letter.
            val hinten = 6 * 0.6f * 15f * BOARD_HINT_MIN_SCALE
            assertTrue("room $room on $screen dp for $hinten", room >= hinten)
            // The sun never takes the room of the words: without it there is more.
            assertTrue(boardHintRoom(line, sun = false) > room)
        }
    }
}
