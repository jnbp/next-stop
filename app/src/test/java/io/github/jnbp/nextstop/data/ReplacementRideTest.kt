package io.github.jnbp.nextstop.data

import io.github.jnbp.nextstop.ui.FreshApplied
import io.github.jnbp.nextstop.ui.applyFresh
import java.time.OffsetDateTime
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The followed trip goes on with the run that stands in for its cancelled ride. Made-up
 * stations on a ring: Example West, Example Nord, Example Ost, Example Sued.
 */
class ReplacementRideTest {
    private fun at(clock: String): OffsetDateTime = OffsetDateTime.parse("2026-01-01T${clock}:00+01:00")

    private val west = Stop("900000010", "Example West", 52.50, 13.30, null)
    private val north = Stop("900000011", "Example Nord", 52.55, 13.35, null)
    private val east = Stop("900000012", "Example Ost", 52.50, 13.40, null)
    private val south = Stop("900000013", "Example Sued", 52.45, 13.35, null)
    private val village = Stop("900000020", "Example Dorf", 52.50, 13.60, null)

    private val ring = Leg(
        "S41", "suburban", false, west.name, east.name, at("22:15"), at("22:15"), at("22:35"), at("22:35"), null, "3", "Ring", true,
        path = listOf(west.position!!, north.position!!, east.position!!), fromPlace = west, toPlace = east, tripId = "ring-2215",
    )
    private val bus = Leg(
        "100", "bus", false, east.name, village.name, at("22:45"), at("22:45"), at("23:00"), at("23:00"), null, null, null, false,
        fromPlace = east, toPlace = village, tripId = "bus",
    )
    private val journey = Journey(listOf(ring, bus), refreshToken = "token")

    private fun run(line: String, clock: String, direction: String, additional: Boolean, trip: String, platform: String? = "11", cancelled: Boolean = false) =
        Departure(line, "suburban", direction, at(clock), at(clock), 0, platform, cancelled, tripId = trip, additional = additional)

    private fun calls(vararg stops: Pair<Stop, String>) = stops.mapIndexed { index, (stop, clock) ->
        Stopover(stop.name, at(clock).takeIf { index > 0 }, at(clock).takeIf { index < stops.lastIndex }, stop, delaySeconds = 0, plannedArrival = at(clock).takeIf { index > 0 }, plannedDeparture = at(clock).takeIf { index < stops.lastIndex })
    }

    private val extra = run("S41", "22:16", "Example Ost", additional = true, trip = "extra-2216")
    private val extraCalls = calls(south to "22:06", west to "22:16", north to "22:26", east to "22:36")

    @Test
    fun theCancelledRideToBoardIsTheOneLookedAt() {
        assertEquals(0, cancelledRideAhead(journey, at("22:00")))
        assertEquals(0, cancelledRideAhead(journey, at("22:18")))
        // Long before, long after, or with a ride that goes: nothing to look up.
        assertNull(cancelledRideAhead(journey, at("20:00")))
        assertNull(cancelledRideAhead(journey, at("22:30")))
        assertNull(cancelledRideAhead(Journey(listOf(ring.copy(cancelled = false), bus)), at("22:00")))
        // A cancelled ride after the one in progress counts; one after the next ride to board does not yet.
        val later = Journey(listOf(bus.copy(departure = at("21:40"), plannedDeparture = at("21:40"), arrival = at("22:05"), plannedArrival = at("22:05")), ring))
        assertEquals(1, cancelledRideAhead(later, at("21:50")))
        assertNull(cancelledRideAhead(later, at("21:30")))
    }

    @Test
    fun theExtraRunOfTheLineOnTheBoardIsTheCandidate() {
        val board = listOf(
            run("S42", "22:14", "Ring", additional = false, trip = "other-way"),
            run("S41", "22:15", "Ring", additional = false, trip = "ring-2215", platform = null, cancelled = true),
            extra,
            run("S41", "22:25", "Ring", additional = false, trip = "ring-2225"),
        )
        assertEquals(listOf(extra), replacementCandidates(ring, board))
        // The board that folded the cancelled twin away names the stand-in by itself.
        val merged = mergeReplacements(board)
        assertEquals(3, merged.size)
        assertEquals(listOf("extra-2216"), replacementCandidates(ring, merged).map { it.tripId })
        // Without an extra run there is none: "Fällt aus" stays.
        assertTrue(replacementCandidates(ring, board - extra).isEmpty())
    }

    @Test
    fun aRunBackTheOtherWayOrOnAnotherPlatformIsNoCandidate() {
        val plain = ring.copy(line = "S1", direction = "Example Ost", departurePlatform = "3")
        val back = run("S1", "22:16", "Example Sued", additional = true, trip = "back", platform = null).copy(destination = Stop("x", "Far West", 52.50, 13.10, null))
        assertTrue(replacementCandidates(plain, listOf(back)).isEmpty())
        val otherPlatform = run("S1", "22:16", "Example Ost", additional = true, trip = "p4", platform = "4")
        assertTrue(replacementCandidates(plain, listOf(otherPlatform)).isEmpty())
        assertEquals(1, replacementCandidates(plain, listOf(otherPlatform.copy(platform = "Gleis 3"))).size)
    }

    @Test
    fun theRideGoesOnWithTheRunThatCallsAtTheStopToGetOff() {
        val ride = replacementRide(ring, extra, extraCalls)
        assertNotNull(ride)
        ride!!
        assertEquals(false, ride.cancelled)
        assertEquals("S41", ride.line)
        assertEquals("S41", ride.replaces)
        assertEquals("extra-2216", ride.tripId)
        assertEquals(at("22:16"), ride.departure)
        assertEquals(at("22:36"), ride.arrival)
        assertEquals("11", ride.departurePlatform)
        assertEquals(listOf(west.name, north.name, east.name), ride.stopovers.map { it.name })
        assertEquals(west, ride.fromPlace)
        assertEquals(east, ride.toPlace)
        assertEquals(ring.path, ride.path)
        val swapped = withReplacementRide(journey, 0, ride)
        // The trip stays the trip it was, with its handle; the bus is still caught.
        assertEquals(journey.id, swapped.id)
        assertEquals("token", swapped.refreshToken)
        assertEquals(false, swapped.legs.any { it.cancelled })
        assertNull(cancelledRideAhead(swapped, at("22:00")))
    }

    @Test
    fun aRunThatEndsBeforeTheStopToGetOffIsNoWayOn() {
        val short = calls(south to "22:06", west to "22:16", north to "22:26")
        assertNull(replacementRide(ring, extra, short))
        // Nor one that calls there before the boarding stop only.
        assertNull(replacementRide(ring, extra, calls(east to "21:56", south to "22:06", west to "22:16", north to "22:26")))
        assertNull(replacementRide(ring, extra, emptyList()))
    }

    @Test
    fun onARingTheCallNearestToTheBoardCounts() {
        // The run goes round twice: boarded 22:16, not 21:16.
        val twice = calls(west to "21:16", north to "21:26", east to "21:36", south to "21:46", west to "22:16", north to "22:26", east to "22:36")
        val ride = replacementRide(ring, extra, twice)!!
        assertEquals(at("22:16"), ride.departure)
        assertEquals(at("22:36"), ride.arrival)
    }

    @Test
    fun aRefreshOfTheJourneyKeepsTheStandIn() {
        val ride = replacementRide(ring, extra, extraCalls)!!
        val held = HeldReplacement(journey.id, 0, replacedRideKey(ring), ride)
        // The provider sends the journey again, its ride cancelled as before, the bus two minutes late.
        val fresh = Journey(listOf(ring, bus.copy(departure = at("22:47"))), refreshToken = "token")
        val again = withHeldReplacement(fresh, held)
        assertEquals("extra-2216", again.legs[0].tripId)
        assertEquals(at("22:47"), again.legs[1].departure)
        assertEquals(journey.id, again.id)
        assertTrue(holdsFor(again, held))
        // The ride goes again after all, or another trip is followed: nothing is swapped.
        val goes = Journey(listOf(ring.copy(cancelled = false), bus), refreshToken = "token")
        assertEquals(goes, withHeldReplacement(goes, held))
        val other = Journey(listOf(bus))
        assertEquals(other, withHeldReplacement(other, held))
        assertEquals(fresh, withHeldReplacement(fresh, null))
    }

    @Test
    fun aFreshAnswerUnderWayKeepsAStandInFoundMeanwhile() {
        val ride = replacementRide(ring, extra, extraCalls)!!
        val held = HeldReplacement(journey.id, 0, replacedRideKey(ring), ride)
        // The refresh asked with the journey as it was (nothing held yet), so its answer still has the ride cancelled.
        val known = journey
        val refined = Journey(listOf(ring, bus.copy(departure = at("22:47"))), refreshToken = "token")
        // Meanwhile the stand-in was found and put in (same trip id).
        val state = MutableStateFlow<Journey?>(withReplacementRide(known, 0, ride))
        assertEquals(known.id, state.value!!.id)
        val applied = applyFresh(state, known, refined, sameTrip = { a, b -> a.id == b.id }, overlay = { withHeldReplacement(it, held) })
        assertEquals(FreshApplied.Applied, applied)
        // The fresh times are in, and the trip still goes on with the stand-in, not "cancelled" again.
        assertEquals("extra-2216", state.value!!.legs[0].tripId)
        assertEquals(at("22:47"), state.value!!.legs[1].departure)
        assertEquals(known.id, state.value!!.id)
    }

    @Test
    fun theStandInFollowsTheLiveTimesOfItsRun() {
        val ride = replacementRide(ring, extra, extraCalls)!!
        val late = extraCalls.map { it.copy(arrival = it.arrival?.plusMinutes(3), departure = it.departure?.plusMinutes(3), delaySeconds = 180) }
        val fresh = replacementRideFresh(ride, late)
        assertEquals(at("22:19"), fresh.departure)
        assertEquals(at("22:39"), fresh.arrival)
        assertEquals(at("22:16"), fresh.plannedDeparture)
        assertEquals(3, fresh.stopovers.size)
        // A run that lost the stops keeps the known times.
        assertEquals(ride, replacementRideFresh(ride, late.take(1)))
    }

    @Test
    fun theRideAfterAStandInIsAChangeAlsoWhereItWentOnInTheCancelledVehicle() {
        // The provider said the bus is the cancelled train's vehicle going on (made up): with
        // another run standing in for the train, getting into it is a change again.
        val cancelled = ring.copy(cancelled = true)
        val on = bus.copy(stayOnBoard = true)
        val before = Journey(listOf(cancelled, on), refreshToken = "token")
        val standIn = ring.copy(tripId = "extra-2216", departure = at("22:16"), arrival = at("22:36"), replaces = "S41")
        val swapped = withReplacementRide(before, 0, standIn)
        assertEquals(false, swapped.legs[1].stayOnBoard)
        assertEquals(1, journeyChangesOf(swapped).size)
        // The same vehicle standing in for itself (the handle of the next ride) stays one.
        val same = withReplacementRide(before, 0, standIn.copy(tripId = "bus"))
        assertTrue(same.legs[1].stayOnBoard)
    }
}
