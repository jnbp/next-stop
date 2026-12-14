package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv155: a shared trip whose connection the sheet found could not be taken at all when it was
 * over already (only "another connection" was left, 12.12.). Each state now has a way on.
 * Made-up trains, stations and times.
 */
class ImportTakeStateTest {
    private val base: OffsetDateTime = OffsetDateTime.parse("2026-01-05T12:00:00+01:00")

    private fun leg(line: String, trip: String, leaves: Long, minutes: Long, from: String = "A", to: String = "B") = Leg(
        line, "nationalExpress", false, from, to,
        base.plusMinutes(leaves), base.plusMinutes(leaves), base.plusMinutes(leaves + minutes), base.plusMinutes(leaves + minutes),
        null, null, null, false,
        tripId = trip,
    )

    private val shared = Journey(listOf(leg("ICE 1", "t1", 0, 120), leg("IC 2", "t2", 140, 60, "B", "C")))

    private fun planned(journey: Journey, id: String = "p1") = PlannedTrip(
        id = id, journey = journey, fromName = "A", toName = "C",
        leaveAt = journey.departure, leadMinutes = 15,
    )

    @Test
    fun anArrivedConnectionOffersALaterOne() {
        assertEquals(ImportTakeState.Over, importTakeState(shared, emptyList(), base.plusMinutes(200)))
        assertEquals(ImportTakeState.Over, importTakeState(shared, emptyList(), base.plusHours(9)))
    }

    @Test
    fun aFreeConnectionCanBePlannedAndIsLiveHalfAnHourBefore() {
        assertEquals(ImportTakeState.Free(live = false), importTakeState(shared, emptyList(), base.minusHours(2)))
        assertEquals(ImportTakeState.Free(live = true), importTakeState(shared, emptyList(), base.minusMinutes(20)))
        // Under way: still live until it arrives.
        assertEquals(ImportTakeState.Free(live = true), importTakeState(shared, emptyList(), base.plusMinutes(60)))
    }

    @Test
    fun theSameRidesPlannedAlreadyOpenThatTrip() {
        val mine = planned(shared)
        val state = importTakeState(shared, listOf(mine), base.minusHours(3))
        assertTrue(state is ImportTakeState.Planned)
        assertSame(mine, (state as ImportTakeState.Planned).trip)
    }

    @Test
    fun theSameRidesFoundByAnotherSearchCountAsPlanned() {
        // Another search: the walk at the start differs, so the id does, the rides do not.
        val walk = Leg("", "walk", true, "Home", "A", base.minusMinutes(9), base.minusMinutes(9), base, base, null, null, null, false)
        val again = Journey(listOf(walk) + shared.legs)
        assertTrue(again.id != shared.id)
        assertTrue(importTakeState(again, listOf(planned(shared)), base.minusHours(3)) is ImportTakeState.Planned)
    }

    @Test
    fun anotherTripAtTheSameTimeIsNamed() {
        val other = Journey(listOf(leg("RE 7", "t9", 30, 40, "X", "Y")))
        val theirs = planned(other)
        val state = importTakeState(shared, listOf(theirs), base.minusHours(3))
        assertEquals(ImportTakeState.Overlaps(theirs, live = false), state)
    }

    @Test
    fun tripsThatOnlyTouchDoNotOverlap() {
        // Arrives exactly when the shared one leaves, and one that leaves when it arrives.
        val before = planned(Journey(listOf(leg("RE 7", "t8", -60, 60, "X", "A"))), "p2")
        val after = planned(Journey(listOf(leg("RE 8", "t9", 200, 30, "C", "Y"))), "p3")
        assertEquals(ImportTakeState.Free(live = false), importTakeState(shared, listOf(before, after), base.minusHours(3)))
    }

    @Test
    fun aLaterWeekIsFree() {
        val nextWeek = Journey(shared.legs.map { it.copy(departure = it.departure.plusDays(7), plannedDeparture = it.plannedDeparture?.plusDays(7), arrival = it.arrival.plusDays(7), plannedArrival = it.plannedArrival?.plusDays(7)) })
        assertEquals(ImportTakeState.Free(live = false), importTakeState(nextWeek, listOf(planned(shared)), base.minusHours(3)))
    }
}
