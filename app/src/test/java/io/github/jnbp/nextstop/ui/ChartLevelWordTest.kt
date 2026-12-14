package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.Tightness
import io.github.jnbp.nextstop.data.TransferComfort
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The word that stands with the total time of a column in the connections chart. */
class ChartLevelWordTest {
    @Test
    fun theCategoryWhereEveryConnectionIsShown() {
        for (level in TransferComfort.entries) {
            for (tightest in listOf(null) + Tightness.entries) {
                assertEquals(ChartLevelWord.Level(level), chartLevelWord(level, tightest, cancelled = false))
            }
        }
    }

    @Test
    fun otherwiseOnlyARiskyChangeIsNamed() {
        assertEquals(ChartLevelWord.Warning(Tightness.Risky), chartLevelWord(null, Tightness.Risky, cancelled = false))
        assertEquals(ChartLevelWord.Warning(Tightness.VeryRisky), chartLevelWord(null, Tightness.VeryRisky, cancelled = false))
        assertNull(chartLevelWord(null, Tightness.Tight, cancelled = false))
        assertNull(chartLevelWord(null, Tightness.Comfortable, cancelled = false))
        assertNull(chartLevelWord(null, null, cancelled = false))
    }

    @Test
    fun aCancelledJourneyHasNone() {
        assertNull(chartLevelWord(TransferComfort.VeryRisky, Tightness.VeryRisky, cancelled = true))
        assertNull(chartLevelWord(null, Tightness.Risky, cancelled = true))
    }

    @Test
    fun aMissedJourneySaysTooLateNotItsLevel() {
        assertEquals(ChartLevelWord.Missed, chartLevelWord(TransferComfort.VeryRisky, Tightness.VeryRisky, cancelled = false, missed = true))
        assertEquals(ChartLevelWord.Missed, chartLevelWord(null, Tightness.Comfortable, cancelled = false, missed = true))
        assertNull(chartLevelWord(TransferComfort.VeryRisky, Tightness.VeryRisky, cancelled = true, missed = true))
    }

    @Test
    fun theNoteNamesTheTighterLevelOnlyWhileItsJourneysShow() {
        val shown = JourneySelection(listOf(Journey(emptyList())), emptyList(), emptySet(), null, 0, tighterShown = TransferComfort.Risky)
        assertEquals(TransferComfort.Risky, tighterShownNote(shown))
        assertNull(tighterShownNote(JourneySelection(emptyList(), emptyList(), emptySet(), null, 0, tighterShown = TransferComfort.Risky)))
        assertNull(tighterShownNote(JourneySelection(listOf(Journey(emptyList())), emptyList(), emptySet(), null, 0)))
    }

    // rv98 review: below the chart the notes followed the level word; a column without a word
    // (no level, no warning) set its "sonst 20:42" a line higher than its neighbours'.
    @Test
    fun aColumnWithoutAWordKeepsItsLineBelowTheChart() {
        val none = chartLevelWord(null, Tightness.Tight, cancelled = false)
        assertNull(none)
        assertEquals(true, keepsLevelWordLine(none, cancelled = false))
        assertEquals(false, keepsLevelWordLine(ChartLevelWord.Level(TransferComfort.Normal), cancelled = false))
        // A cancelled column has no notes; its tag keeps the room it had.
        assertEquals(false, keepsLevelWordLine(chartLevelWord(TransferComfort.Normal, null, cancelled = true), cancelled = true))
    }
}
