package io.github.jnbp.nextstop.wear.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Where to board, as the boarding pages show it (r37wear: every ride with a hint shows its train). */
class BoardPartTest {
    private fun board(hint: String?, part: Int = -1, estimated: Boolean = false) =
        TripSnapshot(active = true, kind = StepKind.Board, hint = hint, boardPart = part, boardEstimated = estimated)

    @Test
    fun thePhonesThirdComesFirst() {
        assertEquals(1 to true, boardPartOf(board("Vorne einsteigen – kurzer Weg zur U2", part = 1, estimated = true)))
    }

    @Test
    fun theLastRideToAPlaceReadsFromItsHint() {
        // The hint of the last ride (the shortest way out) without a third from an older phone app.
        assertEquals(2 to false, boardPartOf(board("Vorne einsteigen – kurzer Weg zum Ausgang")))
        assertEquals(0 to true, boardPartOf(board("Eher hinten einsteigen – kurzer Weg zum Ausgang")))
        // The exit named after the dash does not count.
        assertEquals(0 to false, boardPartOf(board("Hinten einsteigen – kurzer Weg zum Ausgang Mitte")))
        assertEquals(1 to true, boardPartOf(board("Board around the middle – short way out")))
    }

    @Test
    fun nothingWithoutAHintOrOnBoard() {
        assertNull(boardPartOf(board(null)))
        assertNull(boardPartOf(board("Gleicher Bahnsteig")))
        assertNull(boardPartOf(TripSnapshot(active = true, kind = StepKind.GetOff, hint = "Vorne einsteigen", boardPart = 2)))
    }
}
