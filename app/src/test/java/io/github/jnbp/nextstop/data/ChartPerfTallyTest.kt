package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The counts of the chart's on-device measurement (ChartPerf). */
class ChartPerfTallyTest {
    @Test
    fun countsPassesPartsAndSlowFrames() {
        val tally = ChartPerfTally()
        assertFalse(tally.busy)
        tally.pass(120)
        tally.pass(130)
        repeat(5) { tally.column() }
        tally.time(ChartPerfPart.Selection, 2_000_000L)
        tally.time(ChartPerfPart.Selection, 4_000_000L)
        tally.time(ChartPerfPart.Layout, 500_000L)
        tally.frame(16_000_000L)
        tally.frame(33_000_000L)
        tally.frame(32_000_000L)
        assertTrue(tally.busy)
        assertEquals(2L, tally.passes)
        assertEquals(130, tally.journeysLast)
        assertEquals(5L, tally.columns)
        assertEquals(2L, tally.calls(ChartPerfPart.Selection))
        assertEquals(6.0, tally.millis(ChartPerfPart.Selection), 1e-9)
        assertEquals(3L, tally.frames)
        // Only beyond 32 ms.
        assertEquals(1L, tally.slowFrames)
        val line = tally.line(2.0)
        assertTrue(line, line.contains("2 passes, journeys 130 (most 130), 5 columns"))
        assertTrue(line, line.contains("selection 2 x 6.0 ms (3.00 each, longest 4.0)"))
        assertTrue(line, line.contains("layout 1 x 0.5 ms"))
        assertFalse(line, line.contains("merge"))
        assertTrue(line, line.contains("frames 3, slow (>32 ms) 1 (33.3 %), longest 33.0 ms"))
    }

    @Test
    fun windowsAddUpIntoTheTotals() {
        val total = ChartPerfTally()
        val window = ChartPerfTally()
        window.pass(40)
        window.time(ChartPerfPart.Merge, 3_000_000L)
        window.frame(50_000_000L)
        total.add(window)
        window.reset()
        assertFalse(window.busy)
        window.pass(20)
        window.frame(10_000_000L)
        total.add(window)
        assertEquals(2L, total.passes)
        assertEquals(20, total.journeysLast)
        assertEquals(40, total.journeysMost)
        assertEquals(2L, total.frames)
        assertEquals(1L, total.slowFrames)
        assertEquals(50_000_000L, total.longestFrameNanos)
        assertEquals(1L, total.calls(ChartPerfPart.Merge))
    }

    @Test
    fun countsTheSelectionsTheirJourneysAndRatings() {
        val tally = ChartPerfTally()
        tally.selection(49, 49, onMain = false)
        tally.selection(300, 0, onMain = false)
        tally.selection(251, 3, onMain = true)
        assertTrue(tally.busy)
        assertEquals(3L, tally.selections)
        assertEquals(1L, tally.selectionsOnMain)
        assertEquals(300, tally.selectionJourneysMost)
        assertEquals(52L, tally.ratingsComputed)
        val line = tally.line(2.0)
        assertTrue(line, line.contains("selections 3 (1 on main), journeys 200 each (most 300), ratings computed 52"))
        val total = ChartPerfTally()
        total.add(tally)
        total.add(tally)
        assertEquals(6L, total.selections)
        assertEquals(104L, total.ratingsComputed)
        tally.reset()
        assertFalse(tally.busy)
    }

    @Test
    fun aSummaryWithoutCountsSaysThatNothingWasRecorded() {
        val tally = ChartPerfTally()
        val empty = tally.summary(12.4)
        assertTrue(empty, empty.startsWith("12.4 s: 0 passes"))
        assertTrue(empty, empty.contains("\nNothing recorded: no connections chart was shown in the 12 s since"))
        tally.pass(4)
        tally.column()
        tally.frame(8_000_000L)
        val counted = tally.summary(3.0)
        assertFalse(counted, counted.contains("Nothing recorded"))
        assertTrue(counted, counted.contains("1 passes, journeys 4 (most 4), 1 columns"))
        assertTrue(counted, counted.contains("frames 1"))
    }
}
