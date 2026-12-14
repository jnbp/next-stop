package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv96: Plan B compares on the same basis as the shortcut suggestions (SuggestionRule.onPlanBasis):
 * a timetable-only later run of a line the plan rides late is taken to be as late; the own
 * vehicle and live runs keep their times. Made-up stops only.
 */
class PlanBBasisTest {
    private val start: OffsetDateTime = OffsetDateTime.parse("2026-01-01T10:00:00+01:00")
    private fun at(minutes: Long) = start.plusMinutes(minutes)
    private fun stop(name: String) = Stop("id$name", "Stop $name", 52.0 + name.length * 0.001 + name.hashCode() % 7 * 0.01, 13.0, null)

    private fun ride(line: String, from: String, to: String, leaves: Long, arrives: Long, trip: String, late: Long = 0, live: Boolean = true) =
        Leg(
            line, "suburban", false, "Stop $from", "Stop $to", at(leaves), at(leaves), at(arrives + late), at(arrives),
            null, null, "Stop Z", false, fromPlace = stop(from), toPlace = stop(to), tripId = trip, realtime = live,
        )

    // The U1 from A to D (the change), the S1 from D to Z, ten minutes late by its live data (arrives 10:40).
    private val plan = Journey(listOf(ride("U1", "A", "D", 0, 10, "t1"), ride("S1", "D", "Z", 15, 30, "t2", late = 10)))

    private fun options(ways: List<Journey>) = planBOptions(plan, keepLegs = 1, connections = emptyList(), ways = ways, exits = emptyList())

    @Test
    fun aTimetableOnlyRunOfTheLateLineIsAsLate() {
        // The next S1 by the timetable alone: 10:20 → 10:35 would look 5′ sooner; on one basis it is 5′ later.
        val next = Journey(listOf(ride("S1", "D", "Z", 20, 35, "t3", live = false)))
        val option = options(listOf(next)).single()
        assertEquals(5L, option.deltaMinutes)
        assertEquals(at(45), option.arrival)
        // The journey taken stays as found: only the comparison moves.
        assertEquals(at(35), option.whole.arrival)
        // Folded row and filtering count it as later, not as "5′ früher".
        assertEquals(5L, planBSummary(planBShown(listOf(option)))!!.bestDeltaMinutes)
    }

    @Test
    fun liveRunsAndOtherLinesKeepTheirTimes() {
        val live = Journey(listOf(ride("S1", "D", "Z", 20, 35, "t3", late = 1)))
        assertEquals(-4L, options(listOf(live)).single().deltaMinutes)
        val other = Journey(listOf(ride("S5", "D", "Z", 18, 33, "t5", live = false)))
        val option = options(listOf(other)).single()
        assertEquals(-7L, option.deltaMinutes)
        assertEquals(option.whole.arrival, option.arrival)
    }

    @Test
    fun theSoonerOnesOnlyAreShownAsSooner() {
        val next = Journey(listOf(ride("S1", "D", "Z", 20, 35, "t3", live = false)))
        val other = Journey(listOf(ride("S5", "D", "Z", 18, 33, "t5", live = false)))
        val all = options(listOf(next, other))
        // Sorted by the arrival on one basis: the S5 (10:33) before the next S1 (10:45 on one basis).
        assertEquals(listOf("S5", "S1"), all.map { it.rest.rides.first().line })
        val shown = planBShown(all)
        assertTrue(shown.first().deltaMinutes < 0)
        assertEquals(-7L, planBSummary(shown)!!.bestDeltaMinutes)
        assertNull(planBSummary(emptyList()))
    }
}
