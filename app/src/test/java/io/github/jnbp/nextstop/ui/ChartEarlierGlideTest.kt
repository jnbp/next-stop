package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.Leg
import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The one soft glide of the chart to the columns on its left that can still be caught. Made-up stops only. */
class ChartEarlierGlideTest {
    private val now: OffsetDateTime = OffsetDateTime.parse("2026-01-01T23:11:30+01:00")

    private fun allowed(
        timed: Boolean = false,
        touched: Boolean = false,
        done: Boolean = false,
        screenReader: Boolean = false,
        animations: Boolean = true,
        batterySaver: Boolean = false,
        shownMillis: Long = 3_000L,
    ) = chartGlideAllowed(timed, touched, done, screenReader, animations, batterySaver, shownMillis)

    @Test
    fun onlyOnceUntouchedAndWhereThingsMayMove() {
        assertTrue(allowed())
        assertFalse(allowed(timed = true))
        assertFalse(allowed(touched = true))
        assertFalse(allowed(done = true))
        assertFalse(allowed(screenReader = true))
        assertFalse(allowed(animations = false))
        assertFalse(allowed(batterySaver = true))
        assertFalse(allowed(shownMillis = CHART_GLIDE_UNTIL_MILLIS + 1))
    }

    @Test
    fun itGoesToTheColumnThatCanStillBeCaughtAndNotTooFar() {
        // One quick connection left of the first column shown.
        assertEquals(0, chartGlideTarget(listOf(true, true, true), first = 1, cut = false))
        // Those that are gone are no reason to move, and never where it stops.
        assertNull(chartGlideTarget(listOf(false, true, true), first = 1, cut = false))
        assertEquals(1, chartGlideTarget(listOf(false, true, true), first = 2, cut = false))
        // At most two columns.
        assertEquals(3, chartGlideTarget(List(8) { true }, first = 5, cut = false))
        // Nothing on the left; a column cut at the start comes in whole.
        assertNull(chartGlideTarget(listOf(true, true), first = 0, cut = false))
        assertEquals(0, chartGlideTarget(listOf(true, true), first = 0, cut = true))
        assertNull(chartGlideTarget(emptyList(), first = 0, cut = false))
    }

    @Test
    fun whatHasLeftIsNotCaught() {
        fun journey(walk: Long, leaves: Long): Journey {
            fun at(minutes: Long) = now.withSecond(0).plusMinutes(minutes)
            return Journey(
                listOf(
                    Leg(null, "walking", true, "Home", "Stop A", at(leaves - walk), null, at(leaves), null, null, null, null, false),
                    Leg("M5", "bus", false, "Stop A", "Stop B", at(leaves), at(leaves), at(leaves + 10), at(leaves + 10), null, null, null, false),
                ),
            )
        }
        assertTrue(stillCaught(journey(walk = 5, leaves = 6), now))
        // Its walk was due two minutes ago: a brisk pace still makes it.
        assertTrue(stillCaught(journey(walk = 15, leaves = 13), now))
        // The bus is gone, or no pace makes it.
        assertFalse(stillCaught(journey(walk = 1, leaves = -1), now))
        assertFalse(stillCaught(journey(walk = 9, leaves = 2), now))
    }
}
