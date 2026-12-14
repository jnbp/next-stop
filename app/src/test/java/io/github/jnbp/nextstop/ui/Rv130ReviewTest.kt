package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.Departure
import io.github.jnbp.nextstop.data.TransferComfort
import io.github.jnbp.nextstop.data.Warning
import io.github.jnbp.nextstop.data.berlinOverviewWanted
import io.github.jnbp.nextstop.data.mergeDepartures
import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** rv130 review: warnings stay without the level choice; a board keeps the notices of a twin; the region abroad. */
class Rv130ReviewTest {
    private val mitte = 52.5200 to 13.4050
    private val budapest = 47.4979 to 19.0402
    private val potsdam = 52.3906 to 13.0645

    @Test
    fun withoutTheChoiceOnlyTheWarningsAreNamed() {
        assertFalse(levelWordShown(TransferComfort.Relaxed, levelsShown = false))
        assertFalse(levelWordShown(TransferComfort.Normal, levelsShown = false))
        assertTrue(levelWordShown(TransferComfort.Risky, levelsShown = false))
        assertTrue(levelWordShown(TransferComfort.VeryRisky, levelsShown = false))
        for (level in TransferComfort.entries) assertTrue(levelWordShown(level, levelsShown = true))
    }

    private val base = OffsetDateTime.parse("2026-12-11T14:00:00+01:00")

    private fun ride(tripId: String, warnings: List<Warning> = emptyList()) = Departure(
        line = "S41",
        product = "suburban",
        direction = "Ring S41",
        time = base.plusMinutes(3),
        plannedTime = base.plusMinutes(3),
        delaySeconds = 0,
        platform = "11",
        cancelled = false,
        tripId = tripId,
        warnings = warnings,
    )

    @Test
    fun theBoardKeepsTheNoticesOfTheCopyLeftOut() {
        val notice = Warning("S41: Bauarbeiten", "Zwischen zwei Bahnhoefen fahren Busse statt Bahnen, bitte mehr Zeit einplanen.")
        val other = Warning("S41: Aufzug", "Der Aufzug zum Bahnsteig ist ausser Betrieb, bitte die Rampe nutzen.")
        // Transitous's run first (no remarks), the VBB's copy of the same ride with its notice.
        val board = mergeDepartures(listOf(listOf(ride("tr:1")), listOf(ride("1|1", listOf(notice)))))
        assertEquals(1, board.size)
        assertEquals("tr:1", board[0].tripId)
        assertEquals(listOf(notice), board[0].warnings)
        // A notice both copies have stays once; one only the kept copy has stays.
        val both = mergeDepartures(listOf(listOf(ride("tr:1", listOf(notice, other))), listOf(ride("1|1", listOf(notice)))))
        assertEquals(listOf(notice, other), both[0].warnings)
    }

    @Test
    fun abroadTheRegionIsWhereTheUserIs() {
        assertEquals(listOf(budapest), disruptionRegionAnchors(home = mitte, here = budapest))
        assertFalse(berlinOverviewWanted(disruptionRegionAnchors(home = mitte, here = budapest)))
        // At home, or near it, both count, as before.
        assertEquals(listOf(potsdam, mitte), disruptionRegionAnchors(home = mitte, here = potsdam))
        assertEquals(listOf(mitte), disruptionRegionAnchors(home = mitte, here = null))
        assertEquals(listOf(budapest), disruptionRegionAnchors(home = null, here = budapest))
        assertEquals(emptyList<Pair<Double, Double>>(), disruptionRegionAnchors(home = null, here = null))
    }
}
