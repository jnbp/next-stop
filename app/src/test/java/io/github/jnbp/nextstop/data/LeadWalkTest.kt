package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * The walk before the first ride follows that ride's live departure (see [withLeadWalkOnTime]):
 * a train 42 minutes late moves the time to set off, and so the start of the journey, by 42
 * minutes, whatever provider sent it and wherever it is shown. Made-up stops only.
 */
class LeadWalkTest {
    private val start: OffsetDateTime = OffsetDateTime.parse("2026-01-01T07:00:00+01:00")
    private fun at(minutes: Long) = start.plusMinutes(minutes)
    private fun ride(line: String, leaves: Long, arrives: Long, delay: Long = 0, cancelled: Boolean = false, planned: Boolean = true) = Leg(
        line, "regional", false, "Stop B", "Stop C", at(leaves + delay), if (planned) at(leaves) else null, at(arrives + delay), if (planned) at(arrives) else null,
        null, null, null, cancelled, tripId = "$line-$leaves",
    )
    private fun walk(leaves: Long, arrives: Long, plannedLeaves: Long? = leaves, plannedArrives: Long? = arrives, meters: Int? = 600) = Leg(
        null, "walking", true, "Stop A", "Stop B", at(leaves), plannedLeaves?.let { at(it) }, at(arrives), plannedArrives?.let { at(it) },
        null, null, null, false, walkMeters = meters,
    )

    @Test
    fun aLateFirstRideMovesTheWalkBeforeIt() {
        val journey = Journey(listOf(walk(36, 46), ride("RJ1", 50, 162, delay = 42)))
        val shown = journey.withLeadWalkOnTime()
        assertEquals(at(78), shown.legs[0].departure)
        assertEquals(at(88), shown.legs[0].arrival)
        assertEquals(at(36), shown.legs[0].plannedDeparture)
        assertEquals(at(78), shown.departure)
        // The journey keeps its id: the planned times stay.
        assertEquals(journey.id, shown.id)
    }

    @Test
    fun itIsTheSameAppliedTwice() {
        val journey = Journey(listOf(walk(36, 46), ride("RJ1", 50, 162, delay = 42)))
        val once = journey.withLeadWalkOnTime()
        assertSame(once, once.withLeadWalkOnTime())
        // A walk without planned times keeps the one it got the first time.
        val bare = Journey(listOf(walk(36, 46, null, null), ride("RJ1", 50, 162, delay = 10)))
        val first = bare.withLeadWalkOnTime()
        assertEquals(at(46), first.legs[0].departure)
        assertEquals(at(46), first.withLeadWalkOnTime().legs[0].departure)
    }

    @Test
    fun theDelayChangingMovesItAgain() {
        val shown = Journey(listOf(walk(36, 46), ride("RJ1", 50, 162, delay = 42))).withLeadWalkOnTime()
        val later = shown.copy(legs = listOf(shown.legs[0], ride("RJ1", 50, 162, delay = 20))).withLeadWalkOnTime()
        assertEquals(at(56), later.legs[0].departure)
    }

    @Test
    fun aWalkTheProviderAlreadyMovedStays() {
        val journey = Journey(listOf(walk(78, 88, 36, 46), ride("RJ1", 50, 162, delay = 42)))
        assertSame(journey, journey.withLeadWalkOnTime())
    }

    @Test
    fun anEarlyRideMovesItEarlier() {
        val shown = Journey(listOf(walk(36, 46), ride("RJ1", 50, 162, delay = -2))).withLeadWalkOnTime()
        assertEquals(at(34), shown.legs[0].departure)
    }

    @Test
    fun severalWalksBeforeTheRideMoveTogether() {
        val shown = Journey(listOf(walk(30, 36), walk(36, 46, meters = 0), ride("RJ1", 50, 162, delay = 5))).withLeadWalkOnTime()
        assertEquals(listOf(at(35), at(41)), shown.legs.take(2).map { it.departure })
    }

    @Test
    fun nothingMovesWithoutAReason() {
        for (journey in listOf(
            Journey(listOf(walk(36, 46), ride("RJ1", 50, 162))),
            Journey(listOf(walk(36, 46), ride("RJ1", 50, 162, delay = 42, cancelled = true))),
            Journey(listOf(walk(36, 46), ride("RJ1", 50, 162, delay = 42, planned = false))),
            Journey(listOf(ride("RJ1", 50, 162, delay = 42))),
            // A walk ending after the ride's planned departure is no walk of the plan.
            Journey(listOf(walk(45, 55), ride("RJ1", 50, 162, delay = 42))),
        )) assertSame(journey, journey.withLeadWalkOnTime())
    }

    @Test
    fun theShownTimesHaveItToo() {
        val journey = Journey(listOf(walk(36, 46), ride("RJ1", 50, 162, delay = 42)))
        assertEquals(at(78), journey.plausible().departure)
    }
}
