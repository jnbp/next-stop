package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.EtaExtra
import io.github.jnbp.nextstop.data.EtaExtraKind
import io.github.jnbp.nextstop.data.FixKind
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.PositionSample
import io.github.jnbp.nextstop.data.RideStage
import io.github.jnbp.nextstop.data.RideTracker
import io.github.jnbp.nextstop.data.Stop
import io.github.jnbp.nextstop.data.byRide
import io.github.jnbp.nextstop.data.etaExtra
import io.github.jnbp.nextstop.data.matchPosition
import io.github.jnbp.nextstop.data.nextRideEta
import io.github.jnbp.nextstop.data.OwnEtaReason
import io.github.jnbp.nextstop.data.Stopover
import io.github.jnbp.nextstop.data.plausible
import io.github.jnbp.nextstop.data.rideState
import io.github.jnbp.nextstop.data.shown
import java.time.Duration
import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Variant A end to end on a made-up straight ride of 5 km (Example A to Example B), halfway at
 * 16:50, moving faster than its live times say: the step shows the provider's time, the own
 * estimate stays for the reminders (rideJourney).
 */
class LiveEtaShownTest {
    private fun at(clock: String): OffsetDateTime = OffsetDateTime.parse("2026-01-01T$clock+01:00")
    private val lat = 50.7
    private fun stop(name: String, east: Double) = Stop(name, name, lat, 7.1 + east, null)
    private val a = stop("Example A", 0.0)
    private val b = stop("Example B", 0.0705)

    private fun ride(realtime: Boolean) = Leg(
        "S9", "suburban", false, "Example A", "Example B", at("16:40:00"), at("16:40:00"), at("17:00:00"), at("17:00:00"), null, null, null, false,
        realtime = realtime,
        path = listOf(lat to 7.1, lat to 7.135, lat to 7.1705),
        fromPlace = a, toPlace = b, tripId = "s9",
    )

    private fun halfway(journey: Journey, now: OffsetDateTime) =
        matchPosition(journey, PositionSample(lat, 7.135, 10f, 10f, now.toInstant().toEpochMilli()), now, null)

    @Test
    fun goodLiveTimesAreShownAndTheOwnEstimateFeedsTheReminders() {
        RideTracker.clear()
        val journey = Journey(listOf(ride(realtime = true)))
        val now = at("16:50:00")
        val fix = halfway(journey, now)
        assertEquals(FixKind.OnRide, fix.kind)
        val state = rideState(journey, now, fix)
        assertEquals(RideStage.OnBoard, state.stage)
        // The own estimate is minutes earlier than the live time ...
        val own = state.time!!
        assertTrue(Duration.between(own, at("17:00:00")).seconds >= 120)
        assertNull(state.ownReason)
        // ... the step shows the live time without "ca." ...
        val step = tripStep(journey, now, fix)
        assertEquals(StepKind.GetOff, step.kind)
        assertEquals(at("17:00:00"), step.time)
        assertFalse(step.estimated)
        // ... with "laut GPS ca." as the extra line on the phone ...
        assertEquals(EtaExtraKind.ByGps, etaExtra(state)?.kind)
        assertEquals(own, etaExtra(state)?.time)
        // ... and the reminders still go by the own estimate, exactly as before.
        assertEquals(own, journey.plausible().byRide(state, now).legs[0].arrival)
    }

    @Test
    fun withoutLiveTimesTheOwnEstimateIsTheMainTimeWithApprox() {
        RideTracker.clear()
        val journey = Journey(listOf(ride(realtime = false)))
        val now = at("16:50:00")
        val fix = halfway(journey, now)
        val state = rideState(journey, now, fix)
        val step = tripStep(journey, now, fix)
        assertEquals(state.time, step.time)
        assertTrue(step.estimated)
        val extra = etaExtra(state)
        assertNotNull(extra)
        assertEquals(EtaExtraKind.Timetable, extra!!.kind)
        assertEquals(at("17:00:00"), extra.time)
    }

    @Test
    fun aVehicleBehindItsFrozenLiveTimesMakesTheOwnEstimateTheMainTime() {
        RideTracker.clear()
        // With its two stops, so the live times say where the vehicle should be: halfway at 16:50.
        val leg = ride(realtime = true).copy(
            stopovers = listOf(
                Stopover("Example A", null, at("16:40:00"), a),
                Stopover("Example B", at("17:00:00"), null, b),
            ),
        )
        val journey = Journey(listOf(leg))
        val now = at("16:52:00")
        // Halfway two minutes late and slow: the live 17:00 has not moved (frozen).
        val fix = matchPosition(journey, PositionSample(lat, 7.135, 10f, 3f, now.toInstant().toEpochMilli()), now, null)
        val eta = nextRideEta(null, journey.plausible().legs[0], fix, now)
        assertTrue(Duration.between(at("17:00:00"), eta.arrival).seconds > 60)
        // About two minutes behind (the way is matched to the stops in metres, not exactly halfway).
        assertTrue(eta.liveLagSeconds!! in 110L..140L)
        val state = rideState(journey, now, fix, eta)
        assertEquals(OwnEtaReason.Discarded, state.ownReason)
        // The step shows the own estimate with "ca.", the extra line names the live time that does not fit.
        val shown = state.shown()
        assertEquals(eta.arrival, shown.time)
        assertTrue(shown.estimated)
        assertEquals(EtaExtraKind.LiveOff, etaExtra(state)?.kind)
    }

    private val c = stop("Example C", 0.12)

    private val onward = Leg(
        "S1", "suburban", false, "Example B", "Example C", at("17:06:00"), at("17:06:00"), at("17:15:00"), at("17:15:00"), null, null, null, false,
        realtime = true,
        path = listOf(lat to 7.1705, lat to 7.22),
        fromPlace = b, toPlace = c, tripId = "s1",
    )

    @Test
    fun aLaterGpsArrivalAtTheChangeOffersToRecalculateFromThere() {
        RideTracker.clear()
        val journey = Journey(listOf(ride(realtime = true), onward))
        val now = at("16:50:00")
        // Slower than the live times say: the own arrival is minutes after 17:00.
        val fix = matchPosition(journey, PositionSample(lat, 7.135, 10f, 2.5f, now.toInstant().toEpochMilli()), now, null)
        val state = rideState(journey, now, fix)
        val own = state.time!!
        assertTrue(Duration.between(at("17:00:00"), own).seconds >= 120)
        val plain = journey.plausible()
        val shown = plain.byRide(state.shown(), now)
        // Shown: the live 17:00, so the change to the S1 at 17:06 works.
        assertEquals(at("17:00:00"), shown.legs[0].arrival)
        val offer = gpsReplanAt(plain, state, shown, now)
        assertNotNull(offer)
        assertEquals(1, offer!!.change.keepLegs)
        assertEquals(own, offer.from)
        assertEquals("Example B", offer.change.stop.name)
        // On the last ride there is no change to recalculate.
        val last = Journey(listOf(ride(realtime = true)))
        val lastFix = matchPosition(last, PositionSample(lat, 7.135, 10f, 2.5f, now.toInstant().toEpochMilli()), now, null)
        val lastState = rideState(last, now, lastFix)
        assertNull(gpsReplanAt(last.plausible(), lastState, last.plausible().byRide(lastState.shown(), now), now))
    }

    @Test
    fun theExtraLineGoesWithTheStepOfGettingOffInEveryView() {
        // The blue box of the new views and the banner of "Klassisch" take it through stepEtaExtra.
        val extra = EtaExtra(EtaExtraKind.ByGps, at("17:06:00"))
        val leg = ride(realtime = true)
        assertEquals(extra, stepEtaExtra(TripStep(StepKind.GetOff, at("17:00:00"), leg, "Example B"), extra))
        assertNull(stepEtaExtra(TripStep(StepKind.Board, at("16:40:00"), leg, "Example A"), extra))
        assertNull(stepEtaExtra(TripStep(StepKind.WalkToEnd, at("17:05:00"), null, "Example B"), extra))
        assertNull(stepEtaExtra(TripStep(StepKind.GetOff, at("17:00:00"), leg, "Example B"), null))
    }
}
