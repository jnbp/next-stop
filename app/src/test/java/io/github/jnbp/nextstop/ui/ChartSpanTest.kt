package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import androidx.compose.ui.unit.dp

/**
 * rv87: where the chart's time axis starts (ChartSpan.kt). Minutes of the chart, counted from a
 * full hour: 3f is 20:03 when the chart counts from 20:00. The first start is that of the
 * journey in view leaving first, its walk to the stop included (Journey.departure).
 */
class ChartSpanTest {
    /** The start as the chart works it out for the columns in view, carrying whether "now" joined. */
    private class Window(val timed: Boolean = false) {
        var joined = false
        fun start(firstStarts: List<Float>, now: Float): Float {
            val first = firstStarts.min()
            joined = chartStartJoinsNow(first, now, timed, joined)
            return chartWindowStart(first, now, joined)
        }
    }

    @Test
    fun aLongWaitIsNotDrawnAsEmptyGrid() {
        // Searched at 20:03, the first journey leaves at 20:36: the axis starts at 20:32, "now" sits above.
        assertFalse(chartStartJoinsNow(36f, 3f, timed = false))
        assertEquals(32f, chartWindowStart(36f, 3f, joinsNow = false))
        assertTrue(nowAboveChart(3f, 32f, timed = false))
    }

    @Test
    fun aShortWaitStartsAtNowWithItsLine() {
        assertTrue(chartStartJoinsNow(3f + CHART_NOW_JOIN_MINUTES, 3f, timed = false))
        assertEquals(3f, chartWindowStart(15f, 3f, joinsNow = true))
        assertFalse(nowAboveChart(3f, 3f, timed = false))
        assertTrue(nowInWindow(3f, 3f, 40f))
        // Just past the threshold the margin wins.
        assertFalse(chartStartJoinsNow(3f + CHART_NOW_JOIN_MINUTES + 0.5f, 3f, timed = false))
    }

    @Test
    fun nowInsideTheMarginKeepsTheMarginAndShowsItsLine() {
        // Leaves at 20:05, now is 20:03: the axis starts at 20:01, the line of now lies inside.
        assertFalse(chartStartJoinsNow(5f, 3f, timed = false))
        val start = chartWindowStart(5f, 3f, joinsNow = false)
        assertEquals(1f, start)
        assertTrue(nowInWindow(3f, start, 40f))
        assertFalse(nowAboveChart(3f, start, timed = false))
    }

    @Test
    fun departedColumnsStartAboveTheirOwnFirstDeparture() {
        // A column that left at 19:50 (minute -10) while it is 20:03: the axis starts at 19:46, now is a line inside.
        assertFalse(chartStartJoinsNow(-10f, 3f, timed = false))
        val start = chartWindowStart(-10f, 3f, joinsNow = false)
        assertEquals(-14f, start)
        assertTrue(nowInWindow(3f, start, 30f))
        assertFalse(nowAboveChart(3f, start, timed = false))
    }

    @Test
    fun aSearchAtAPickedTimeNeverSlidesToNow() {
        // Departure or arrival time picked: even a short wait does not pull the axis up to now.
        assertFalse(chartStartJoinsNow(10f, 3f, timed = true))
        assertEquals(6f, chartWindowStart(10f, 3f, joinsNow = false))
        // Now shows above while it is not hours away; for a search tomorrow it does not.
        assertTrue(nowAboveChart(3f, 6f, timed = true))
        assertTrue(nowAboveChart(3f, 3f + CHART_NOW_ABOVE_TIMED_MAX, timed = true))
        assertFalse(nowAboveChart(3f, 3f + CHART_NOW_ABOVE_TIMED_MAX + 1f, timed = true))
        // An arrival search whose journeys all lie before now: now lies below, no pill above.
        assertFalse(nowAboveChart(120f, -40f, timed = true))
        // A search from now paged far later still shows where now is.
        assertTrue(nowAboveChart(3f, 300f, timed = false))
    }

    @Test
    fun laterPagesNeverMoveTheStartAndEarlierOnesOnlyEarlier() {
        val window = Window()
        val shown = mutableListOf(36f, 41f, 48f)
        val first = window.start(shown, now = 3f)
        assertEquals(32f, first)
        // Batches of later journeys: the start stays put.
        for (batch in listOf(listOf(55f, 61f), listOf(70f), listOf(84f, 90f, 97f))) {
            shown += batch
            assertEquals(first, window.start(shown, now = 3f))
        }
        // An earlier journey appears: the start moves earlier, never later.
        shown += 30f
        val earlier = window.start(shown, now = 3f)
        assertEquals(26f, earlier)
        assertTrue(earlier < first)
        shown += 99f
        assertEquals(earlier, window.start(shown, now = 3f))
    }

    @Test
    fun theStartDoesNotFollowTheClockWhileTheWaitIsLong() {
        val window = Window()
        for (now in 3..20) assertEquals(32f, window.start(listOf(36f, 44f), now.toFloat()))
    }

    @Test
    fun aJoinedNowHoldsAgainstADelayOfAMinute() {
        val window = Window()
        // 12 min of wait: joined.
        assertEquals(3f, window.start(listOf(15f), now = 3f))
        // The journey is a minute late, then two: still joined (hold), no jump to the margin.
        assertEquals(3f, window.start(listOf(16f), now = 3f))
        assertEquals(3f, window.start(listOf(17f), now = 3f))
        // A wait well past the hold lets go.
        assertEquals(26f, window.start(listOf(30f), now = 3f))
        // And it does not join again until the wait is within the threshold itself.
        assertEquals(14f, window.start(listOf(18f), now = 3f))
        assertFalse(window.joined)
        assertEquals(3f, window.start(listOf(15f), now = 3f))
    }

    @Test
    fun aTickLabelAtTheTopGivesWayToThePillOfNowAbove() {
        // rv87 review: the axis starts 4 min above the first departure, often on a round time; the
        // label of that tick sits right under the pill's break mark (ending at 36 dp here).
        assertTrue(givesWayToNowAbove(34.dp, 36.dp))
        assertTrue(givesWayToNowAbove(37.dp, 36.dp))
        // A larger font makes the pill taller: its mark ends lower and covers more of the top.
        assertTrue(givesWayToNowAbove(44.dp, 43.dp))
        // Labels further down, and all of them while no pill shows, stay.
        assertFalse(givesWayToNowAbove(40.dp, 36.dp))
        assertFalse(givesWayToNowAbove(34.dp, null))
    }
}
