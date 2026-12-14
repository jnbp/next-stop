package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** rv111: each place that estimates a time says why (EstimateBasis); made-up stops and lines. */
class EstimateBasisTest {
    private val base: OffsetDateTime = OffsetDateTime.parse("2026-11-13T16:00:00+01:00")
    private fun at(minutes: Int) = base.plusMinutes(minutes.toLong())

    private fun call(name: String, planned: Int, delay: Int?) = Stopover(
        name = name,
        arrival = at(planned + (delay ?: 0)),
        departure = at(planned + (delay ?: 0)),
        delaySeconds = delay?.let { it * 60 },
        plannedArrival = at(planned),
        plannedDeparture = at(planned),
    )

    private fun ride(stops: List<Stopover>, line: String = "M41", from: Int = 15, to: Int = 43) = Leg(
        line = line, product = "bus", walking = false, from = stops.first().name, to = stops.last().name,
        departure = at(from), plannedDeparture = at(from), arrival = at(to), plannedArrival = at(to),
        departurePlatform = null, arrivalPlatform = null, direction = "Omega", cancelled = false,
        realtime = true, stopovers = stops,
    )

    private fun walk(from: Int, to: Int) = Leg(
        line = null, product = "walking", walking = true, from = "Omega", to = "Home side", departure = at(from), plannedDeparture = at(from),
        arrival = at(to), plannedArrival = at(to), departurePlatform = null, arrivalPlatform = null, direction = null, cancelled = false,
    )

    // A late bus that would catch up faster than it can (as in EstimatedTimesTest).
    private val catchingUp = listOf(
        call("Alpha", 15, 24), call("Beta", 16, 24), call("Gamma", 18, 24), call("Delta", 19, 24),
        call("Epsilon", 21, 22), call("Zeta", 22, 21), call("Eta", 24, 19), call("Omega", 26, 17),
    )

    @Test
    fun anImplausibleCatchUpNamesTheStopBeforeAndTheDelays() {
        val shown = plausibleStops(catchingUp)
        val epsilon = shown[4]
        assertTrue(epsilon.estimated)
        val basis = epsilon.basis as EstimateBasis.Implausible
        assertEquals("Delta", basis.fromStop)
        assertEquals(24 * 60L, basis.fromDelaySeconds)
        assertEquals(22 * 60L, basis.providerDelaySeconds)
        assertEquals(120L, basis.runSeconds)
        // Carried on, shrinking by 30 % of the run at most: 24′ less 36 s.
        assertEquals(24 * 60L - 36, basis.keptDelaySeconds)
        assertEquals(at(21), basis.planned)
        assertEquals(false, basis.tooSoon)
        // Stops the provider got right keep no basis.
        assertNull(shown[3].basis)
        assertTrue(shown.all { it.estimated == (it.basis != null) })
    }

    @Test
    fun anImplausibleCallAfterAnEstimatedOneSaysTheDelayBeforeWasAnEstimate() {
        val shown = plausibleStops(catchingUp)
        // Epsilon follows a call of the provider (Delta), Zeta one the app estimated (Epsilon).
        assertEquals(false, (shown[4].basis as EstimateBasis.Implausible).fromEstimated)
        val zeta = shown[5].basis as EstimateBasis.Implausible
        assertEquals("Epsilon", zeta.fromStop)
        assertEquals(true, zeta.fromEstimated)
        assertEquals(WhyLine.ImplausibleFromEstimate, estimateExplanation(zeta, live = false, nowMillis = 0).body[0].line)
    }

    @Test
    fun theRideTakesTheBasisOfItsLastStopWhenItsArrivalIsEstimated() {
        val leg = ride(catchingUp).plausible()
        assertTrue(leg.arrivalEstimated)
        assertEquals(leg.stopovers.last().basis, leg.arrivalBasis)
        assertTrue(leg.arrivalBasis is EstimateBasis.Implausible)
    }

    @Test
    fun aLiveTimeRightAfterATimetableStopThatComesTooSoon() {
        val stops = listOf(call("Alpha", 0, null), call("Beta", 5, -5), call("Gamma", 8, -5))
        val beta = plausibleStops(stops)[1]
        assertTrue(beta.estimated)
        val basis = beta.basis as EstimateBasis.AfterTimetableStop
        assertEquals("Alpha", basis.fromStop)
        assertEquals(300L, basis.runSeconds)
        assertEquals(-300L, basis.providerDelaySeconds)
    }

    @Test
    fun aWalkAfterAnEstimatedArrivalSaysWhichRide() {
        val journey = Journey(listOf(ride(catchingUp), walk(43, 48))).plausible()
        val after = journey.legs[1]
        assertTrue(after.arrivalEstimated)
        assertEquals(EstimateBasis.WalkAfterRide("M41"), after.arrivalBasis)
    }

    @Test
    fun plausibleTimesGiveNoBasisAndStayTheSameObject() {
        val steady = listOf(call("Alpha", 15, 2), call("Beta", 18, 2), call("Omega", 30, 2))
        assertTrue(plausibleStops(steady) === steady)
        val leg = ride(steady, to = 32)
        assertTrue(leg.plausible() === leg)
    }

    @Test
    fun stayingSeatedTakesTheTimesOfTheVehicleBehind() {
        val first = ride(listOf(call("Alpha", 0, 10), call("Beta", 10, 10)), line = "66", from = 10, to = 20)
        val second = ride(listOf(call("Beta", 22, 2), call("Gamma", 30, 2), call("Omega", 40, 2)), line = "66", from = 24, to = 42)
        val joined = staySeated(first, emptyList(), second)
        val expected = EstimateBasis.StaySeated("66", "Beta", at(24))
        assertEquals(expected, joined.arrivalBasis)
        assertTrue(joined.arrivalEstimated)
        // The stops from the change on, not those before it.
        assertEquals(listOf(null, null, expected, expected), joined.stopovers.map { it.basis })
    }

    @Test
    fun anEstimateCappedAtTheNextRideNamesIt() {
        val first = ride(listOf(call("Alpha", 0, 10), call("Beta", 10, 10)), line = "66", from = 10, to = 20)
        val second = ride(listOf(call("Beta", 22, 2), call("Omega", 40, 2)), line = "66", from = 24, to = 42)
        val joined = staySeated(first, emptyList(), second)
        val next = ride(listOf(call("Omega", 35, 0), call("Psi", 50, 0)), line = "X9", from = 35, to = 50)
        val fixed = withSeatingInBounds(Journey(listOf(joined, next)))
        assertEquals(at(35), fixed.legs[0].arrival)
        assertEquals(EstimateBasis.BeforeNextRide("X9", at(35), reported = at(42)), fixed.legs[0].arrivalBasis)
    }

    private val u5 = ride(listOf(call("Alpha", 0, 0), call("Beta", 10, 0), call("Gamma", 20, 0)), line = "U5", from = 0, to = 20)
    private val u8 = ride(listOf(call("Delta", 25, 0), call("Omega", 40, 0)), line = "U8", from = 25, to = 40)
    private val trip = Journey(listOf(u5, walk(20, 24), u8))

    @Test
    fun onBoardByPositionTheRideTakesTheStateBasisAndTheWalkAfterSaysSo() {
        val position = EstimateBasis.Position(1_000L, "Alpha", "Beta", 900, at(20), realtime = true, reason = OwnEtaReason.Discarded)
        val state = RideState(trip.id, RideStage.OnBoard, 0, 0, at(23), byPosition = true, estimated = true, basis = position, ownReason = OwnEtaReason.Discarded, providerTime = at(20))
        val ridden = trip.byRide(state, at(5))
        assertEquals(position, ridden.legs[0].arrivalBasis)
        assertEquals(EstimateBasis.WalkAfterRide("U5"), ridden.legs[1].arrivalBasis)
        // The shown state keeps its own estimate here (a reason), with its basis.
        assertEquals(position, state.shown().basis)
    }

    @Test
    fun theShownProviderTimeDropsTheBasis() {
        val position = EstimateBasis.Position(1_000L, null, "Beta", 900, at(20), realtime = true, reason = null)
        val state = RideState(trip.id, RideStage.OnBoard, 0, 0, at(23), byPosition = true, estimated = true, basis = position, providerTime = at(20))
        val shown = state.shown()
        assertNull(shown.basis)
        assertEquals(false, shown.estimated)
    }

    @Test
    fun aRideWaitedForPastItsTimeIsOverdueAndRidesLeftAreOver() {
        val state = RideState(trip.id, RideStage.Waiting, 2, 2, at(27).plusSeconds(OVERDUE_HOLD_SECONDS), byPosition = true, overdue = true, estimated = true)
        val ridden = trip.byRide(state, at(27))
        assertEquals(EstimateBasis.Overdue("U8", at(25), at(25), realtime = true), ridden.legs[2].arrivalBasis)
        // On board the u8 ride while the u5 still "arrives" later: it ended before.
        val late = Journey(listOf(u5.copy(arrival = at(30)), walk(30, 34), u8))
        val onSecond = RideState(late.id, RideStage.OnBoard, 2, 2, at(40), byPosition = true)
        val fixed = late.byRide(onSecond, at(26))
        assertEquals(EstimateBasis.EndedBeforeNext("U8", at(30), at(20), realtime = true), fixed.legs[0].arrivalBasis)
        // Got off the u5 ride by position before its live arrival: it ended now.
        val alighting = RideState(trip.id, RideStage.Alighting, 0, 0, at(15), byPosition = true)
        assertEquals(EstimateBasis.Left(at(20), at(20), realtime = true), trip.byRide(alighting, at(15)).legs[0].arrivalBasis)
    }

    @Test
    fun thePositionBasisNamesTheStopsAroundNotThePlace() {
        val fix = PositionFix(trip.id, 0, FixKind.OnRide, 1_500.0, 1_234.4, 2, 42_000L, 9f)
        val basis = positionBasis(u5, fix, OwnEtaReason.NoRealtime)
        assertEquals("Beta", basis.behindStop)
        assertEquals("Gamma", basis.aheadStop)
        assertEquals(1234, basis.metersToEnd)
        assertEquals(42_000L, basis.fixAtMillis)
        assertEquals(OwnEtaReason.NoRealtime, basis.reason)
        // Before the u5 stop ahead is known: none behind.
        assertNull(positionBasis(u5, fix.copy(nextStop = 0), null).behindStop)
    }

    @Test
    fun onBoardPastTheTimetableTheStateCarriesThePositionBasis() {
        // No live data, still 900 m to go five minutes after the timetable's arrival.
        val plain = Journey(listOf(u5.copy(realtime = false), walk(20, 24), u8))
        val now = at(25)
        val fix = PositionFix(plain.id, 0, FixKind.OnRide, 2_000.0, 900.0, 2, now.toInstant().toEpochMilli(), 8f)
        val state = rideState(plain, now, fix)
        assertEquals(RideStage.OnBoard, state.stage)
        assertTrue(state.estimated)
        val basis = state.basis as EstimateBasis.Position
        assertEquals("Beta", basis.behindStop)
        assertEquals("Gamma", basis.aheadStop)
        assertEquals(900, basis.metersToEnd)
        assertEquals(false, basis.realtime)
        assertEquals(OwnEtaReason.NoRealtime, basis.reason)
        assertEquals(at(20), basis.providerTime)
        assertEquals(at(20), basis.planned)
        // The trip shows the own estimate here (a reason), so the arrival on board says why.
        assertEquals(basis, plain.byRide(state.shown(), now).legs[0].arrivalBasis)
    }
}
