package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The sheet "Alle in der Verbindungsübersicht" of Plan B shows the ways of the block under the
 * same change, not first of all the long-distance train to the next city and back hours later.
 */
class PlanBSheetTest {
    private val start: OffsetDateTime = OffsetDateTime.parse("2026-01-01T11:32:00+01:00")

    private fun way(key: String, delta: Long, on: Boolean = false, level: TransferComfort = TransferComfort.Risky): PlanBOption {
        val leg = Leg(key, "express", false, "Stop A", "Stop Z", start, start, start.plusMinutes(31 + delta), start.plusMinutes(31 + delta), null, null, null, false, tripId = key)
        val journey = Journey(listOf(leg))
        val exit = ReplanPoint(Stop("x", "Stop X", 52.0, 13.0, null), start, listOf(leg), true, if (on) "later0@3" else "ride0@1")
        return PlanBOption(key, journey, journey, 1, if (on) exit else null, if (on) PlanBSource.LaterExit else PlanBSource.OtherWay, delta, level)
    }

    private fun keys(ways: List<PlanBOption>) = ways.map { it.key }

    @Test
    fun theSheetOffersTheWaysOfTheBlockFirstAndNoRideToTheNextCityAndBack() {
        val options = listOf(way("S2", -14), way("S25", -9), way("M46", 0), way("bus", 13)) +
            listOf(241L, 245L, 248L, 255L, 285L).map { way("back$it", it, on = true) }
        val inline = planBShown(options)
        assertEquals(listOf("S2", "S25", "M46", "bus"), keys(inline))
        assertEquals(listOf("S2", "S25", "M46", "bus"), keys(planBSheetWays(options, inline)))
    }

    @Test
    fun stayingOnComesAfterTheWaysFromTheStopAndOnlyWhereItIsSooner() {
        val options = listOf(way("on-", -5, on = true), way("S2", -3), way("on0", 0, on = true), way("late", 90), way("on+", 100, on = true))
        assertEquals(listOf("S2", "late", "on-"), keys(planBSheetWays(options, emptyList())))
        // What the block shows is in the sheet too.
        val relaxed = way("on+4", 4, on = true, level = TransferComfort.Relaxed)
        val more = listOf(way("S7", -1), relaxed)
        val inline = planBShown(more)
        assertEquals(listOf("S7", "on+4"), keys(inline))
        assertEquals(listOf("S7", "on+4"), keys(planBSheetWays(more, inline)))
    }

    @Test
    fun withNothingFoundYetTheRideToTheNextCityIsNoPlanBUnlessThePlanIsBroken() {
        val only = listOf(way("back241", 241, on = true), way("back245", 245, on = true))
        assertTrue(planBShown(only).isEmpty())
        assertTrue(planBSheetWays(only, planBShown(only)).isEmpty())
        // The last connection gone: staying on is better than nothing.
        assertEquals(listOf("back241"), keys(planBShown(only, planBroken = true)))
        assertEquals(listOf("back241", "back245"), keys(planBSheetWays(only, planBShown(only, planBroken = true), planBroken = true)))
        // A way from the stop itself, however late (at night), still shows when nothing else is there.
        assertEquals(listOf("night"), keys(planBShown(listOf(way("night", 200)))))
    }
}
