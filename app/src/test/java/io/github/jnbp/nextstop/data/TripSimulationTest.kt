package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** rv116: the engine of the simulated live trip (TripSimulation.kt) and its scenarios (SimScenarios.kt). */
class TripSimulationTest {
    private fun min(m: Double): Int = Math.round(m * 60).toInt()
    private fun at(m: Double): OffsetDateTime = SIM_BASE.plusSeconds(min(m).toLong())

    private fun sample(p: SimPosition, s: Int) = PositionSample(p.latitude, p.longitude, 8f, p.speed, SIM_BASE.plusSeconds(s.toLong()).toInstant().toEpochMilli())

    /** The app's own state of the ride at second [s], with the positions of the last minute matched as the companion does. */
    private fun appState(engine: SimEngine, s: Int): RideState {
        val journey = engine.journey(s)
        var fix: PositionFix? = null
        for (back in listOf(60, 45, 30, 15, 0)) {
            val t = s - back
            fix = matchPosition(journey, sample(engine.position(t), t), engine.at(t), fix)
        }
        return rideState(journey, engine.at(s), fix)
    }

    @Test
    fun eventsChangeWhatTheProviderReportsFromTheirSecondOn() {
        val engine = SimEngine(SimScenarios.missed)
        // Before the first event: on time, live.
        val early = engine.journey(min(9.0)).legs[1]
        assertEquals(at(37.0), early.arrival)
        assertTrue(early.realtime)
        // Four minutes late from 09:10, nine from 09:22.
        assertEquals(at(41.0), engine.journey(min(10.0)).legs[1].arrival)
        assertEquals(at(41.0), engine.journey(min(22.0) - 1).legs[1].arrival)
        assertEquals(at(46.0), engine.journey(min(22.0)).legs[1].arrival)
        assertEquals(540, engine.journey(min(22.0)).legs[1].stopovers.last().delaySeconds)
        // The planned times stay, so the journey keeps its id whatever the delays.
        assertEquals(at(37.0), engine.journey(min(22.0)).legs[1].plannedArrival)
        assertEquals(engine.journey(0).id, engine.journey(min(22.0)).id)
        assertEquals(SimEventKind.ChangeBroken, engine.lastEvent(min(25.0))?.kind)
        assertNull(engine.lastEvent(min(5.0)))
    }

    @Test
    fun aWalkAndARideAreInterpolatedByTheirTrueTimes() {
        val engine = SimEngine(SimScenarios.punctual)
        // The walk to the S3 runs 09:00 to 09:04: half way at 09:02.
        val walking = engine.position(min(2.0))
        assertEquals(SimPhase.Walking, walking.phase)
        assertEquals((52.5372 + 52.5345) / 2, walking.latitude, 1e-6)
        assertEquals((13.2052 + 13.1975) / 2, walking.longitude, 1e-6)
        // Waiting at the platform until 09:05.
        val waiting = engine.position(min(4.5))
        assertEquals(SimPhase.Waiting, waiting.phase)
        assertEquals(52.5345, waiting.latitude, 1e-9)
        // On board between Spandau (09:05) and Stresow (09:07): half way at 09:06, at the speed of the hop.
        val riding = engine.position(min(6.0))
        assertEquals(SimPhase.OnBoard, riding.phase)
        assertEquals((52.5345 + 52.5323) / 2, riding.latitude, 1e-6)
        assertTrue(riding.speed > 5f && riding.speed < 15f)
        // At the end: there.
        val end = engine.position(min(70.0))
        assertEquals(SimPhase.Arrived, end.phase)
        assertEquals(52.5136, end.latitude, 1e-9)
    }

    @Test
    fun theTruthLagsWhereTheProviderHasOnlyTheTimetable() {
        val engine = SimEngine(SimScenarios.noLive)
        val s = min(20.0)
        val leg = engine.journey(s).legs[1]
        // The provider: the timetable only (Charlottenburg at 09:20).
        assertFalse(leg.realtime)
        assertNull(leg.stopovers[7].delaySeconds)
        // The vehicle: five minutes late, between Messe Süd (09:21 really) and Heerstraße (09:19 really).
        val p = engine.position(s)
        assertEquals(SimPhase.OnBoard, p.phase)
        assertTrue(p.longitude > 13.2585 && p.longitude < 13.2707)
    }

    @Test
    fun withoutLiveDataTheAppEstimatesTheArrivalByThePosition() {
        val engine = SimEngine(SimScenarios.noLive)
        val state = appState(engine, min(20.0))
        assertEquals(RideStage.OnBoard, state.stage)
        assertTrue(state.byPosition)
        assertTrue(state.estimated)
        val basis = state.basis as EstimateBasis.Position
        assertFalse(basis.realtime)
        assertEquals(OwnEtaReason.NoRealtime, state.ownReason)
        // The own estimate lies after the timetable's 09:37, which the vehicle cannot make.
        assertTrue(state.time!!.isAfter(at(37.0)))
    }

    @Test
    fun anImplausibleCatchUpOfTheProviderIsEstimatedByTheApp() {
        val engine = SimEngine(SimScenarios.noLive)
        val leg = engine.journey(min(26.0)).legs[1]
        assertTrue(leg.realtime)
        val shown = leg.plausible()
        // From Hauptbahnhof (5 minutes late) to Friedrichstraße (1 minute) in two minutes: no train makes that up.
        val friedrichstr = shown.stopovers[13]
        assertTrue(friedrichstr.estimated)
        val basis = friedrichstr.basis as EstimateBasis.Implausible
        assertEquals("S+U Hauptbahnhof", basis.fromStop)
        assertEquals(300L, basis.fromDelaySeconds)
        assertEquals(60L, basis.providerDelaySeconds)
        assertTrue(shown.arrivalEstimated)
    }

    @Test
    fun theProvidersArrivalPassesWhileTheVehicleStillRuns() {
        val engine = SimEngine(SimScenarios.noLive)
        // 09:39: the provider says the S3 arrived at 09:37 (on time after its catch-up), it really comes at 09:42.
        val s = min(39.0)
        assertEquals(SimPhase.OnBoard, engine.position(s).phase)
        val state = appState(engine, s)
        assertEquals(RideStage.OnBoard, state.stage)
        assertTrue(state.estimated)
        assertNotNull(state.basis)
        assertTrue(state.time!!.isAfter(engine.at(s)))
    }

    @Test
    fun aBrokenChangeLeavesTheTravellerBehindAndPlanBFindsTheWaysOn() {
        val engine = SimEngine(SimScenarios.missed)
        val s = min(25.0)
        val journey = engine.journey(s)
        // By the provider: the S3 at 09:46, four minutes on foot, the U5 left at 09:45.
        assertTrue(journey.legs[2].arrival.isAfter(journey.legs[3].departure))
        // By the truth: at the U5's platform after it left.
        assertEquals(SimPhase.Missed, engine.position(min(51.0)).phase)
        // Plan B from the S-Bahn's platform: the next U5 (on foot over), and the S3 on to Ostkreuz with the Ring.
        val alex = journey.legs[1].toPlace!!
        val goal = journey.legs.last().toPlace!!
        val ways = engine.answer(alex, goal, journey.legs[1].arrival, s)
        assertTrue(ways.isNotEmpty())
        assertTrue(ways.any { way -> way.rides.first().line == "U5" && way.legs.first().walking })
        assertTrue(ways.any { way -> way.rides.map { it.line } == listOf("S3", "S41") })
        assertTrue(ways.all { !it.departure.isBefore(journey.legs[1].arrival) })
        // The U5 of 09:55 is cancelled from 09:30: no longer offered.
        assertTrue(ways.any { it.rides.first().tripId!!.endsWith("u5#2") })
        val later = engine.answer(alex, goal, journey.legs[1].arrival, min(31.0))
        assertFalse(later.any { it.rides.first().tripId!!.endsWith("u5#2") })
    }

    @Test
    fun aWayTakenOnTheTripBecomesThePlan() {
        val engine = SimEngine(SimScenarios.missed)
        val s = min(25.0)
        val journey = engine.journey(s)
        val option = engine.answer(journey.legs[1].toPlace!!, journey.legs.last().toPlace!!, journey.legs[1].arrival, s)
            .first { it.rides.first().line == "U5" }
        // As the app splices it: the legs kept up to the change, then the way on.
        assertTrue(engine.adopt(Journey(journey.legs.take(2) + option.legs)))
        assertEquals(1, engine.planVersion)
        // Now the traveller rides the later U5.
        val ride = option.rides.first()
        val onIt = engine.secondOf(ride.departure) + 60
        assertEquals(SimPhase.OnBoard, engine.position(onIt).phase)
        assertEquals(SimPhase.Arrived, engine.position(engine.secondOf(ride.arrival) + 60).phase)
        // Another id for the other plan.
        assertFalse(engine.journey(s).id == journey.id)
        // A journey of another source is no plan of the scenario.
        val foreign = journey.legs[1].copy(tripId = "real:123")
        assertFalse(engine.adopt(Journey(listOf(foreign))))
    }

    @Test
    fun theLastRunLeavesNoWayOn() {
        val engine = SimEngine(SimScenarios.night)
        val s = min(30.0)
        val journey = engine.journey(s)
        assertEquals(SimPhase.Missed, engine.position(min(52.0)).phase)
        assertTrue(engine.answer(journey.legs[1].toPlace!!, journey.legs.last().toPlace!!, journey.legs[1].arrival, s).isEmpty())
    }

    @Test
    fun aPlatformChangeAndTheFormationOfTheLongDistanceTrain() {
        val engine = SimEngine(SimScenarios.longDistance)
        val before = engine.journey(0).legs[1]
        assertEquals("5", before.departurePlatform)
        val after = engine.journey(min(2.0)).legs[1]
        assertEquals("6", after.departurePlatform)
        assertEquals("5", after.plannedDeparturePlatform)
        val formation = engine.formation("Berlin-Spandau")
        assertNotNull(formation)
        assertEquals(10, formation!!.cars.size)
        assertNull(SimEngine(SimScenarios.punctual).formation("S+U Spandau"))
        assertNull(engine.formation("Somewhere else"))
        // The request the app builds for the ICE is answered by name.
        assertEquals("ICE", TrainFormations.requestOf(after)?.category)
    }

    @Test
    fun theClockRunsFasterHoldsAndJumps() {
        val clock = SimClock(-60, 1_000_000L, speed = 10)
        assertEquals(-60, clock.seconds(1_000_000L))
        assertEquals(-50, clock.seconds(1_001_000L))
        clock.pause(1_002_000L)
        assertEquals(-40, clock.seconds(1_060_000L))
        clock.resume(1_060_000L)
        clock.setSpeed(60, 1_060_000L)
        assertEquals(20, clock.seconds(1_061_000L))
        clock.jump(600, 1_070_000L)
        assertEquals(600, clock.seconds(1_070_000L))
        // The shift puts scenario time onto the clock of the phone.
        val real = 1_070_000L
        assertEquals(real / 1000, SIM_BASE.toEpochSecond() + clock.seconds(real) + clock.shift(real))
    }

    @Test
    fun aShiftedJourneyKeepsItsIdAndIsMarkedAsSimulated() {
        val engine = SimEngine(SimScenarios.wobbly)
        val journey = engine.journey(min(21.0))
        val shifted = shiftedJourney(journey, 12_345L)
        assertEquals(journey.id, shifted.id)
        assertEquals(journey.legs[1].departure.plusSeconds(12_345L), shifted.legs[1].departure)
        assertEquals(journey.legs[1].stopovers[3].plannedArrival!!.plusSeconds(12_345L), shifted.legs[1].stopovers[3].plannedArrival)
        assertEquals(journey, shiftedJourney(shifted, -12_345L))
        assertTrue(simulatedJourney(shifted))
        // No handle: never refreshed from a provider.
        assertFalse(shifted.refreshable)
        assertFalse(simulatedJourney(Journey(listOf(journey.legs[1].copy(tripId = "x", fromPlace = null, toPlace = null)))))
    }

    @Test
    fun theWobblyChangeIsTightButHolds() {
        val engine = SimEngine(SimScenarios.wobbly)
        val journey = engine.journey(min(32.0))
        // S3 at 09:41, four minutes on foot, the U5 waits until 09:47.
        assertEquals(at(41.0), journey.legs[1].arrival)
        assertEquals(at(47.0), journey.legs[3].departure)
        assertEquals(SimPhase.OnBoard, engine.position(min(49.0)).phase)
        assertEquals(SimPhase.Arrived, engine.position(min(60.0)).phase)
    }

    @Test
    fun everyScenarioRunsThroughWithoutGaps() {
        for (scenario in SimScenarios.all) {
            val engine = SimEngine(scenario)
            var s = scenario.startSeconds
            var last = SimPhase.Before
            while (s < engine.endSeconds() + 300) {
                val journey = engine.journey(s)
                assertTrue(scenario.id, journey.legs.isNotEmpty())
                assertTrue(scenario.id, simulatedJourney(journey))
                last = engine.position(s).phase
                s += 30
            }
            val expected = if (scenario.id == "missed" || scenario.id == "night") SimPhase.Missed else SimPhase.Arrived
            assertEquals(scenario.id, expected, last)
            val marks = engine.marks(scenario.startSeconds)
            assertEquals(scenario.id, marks.sorted(), marks)
            assertTrue(scenario.id, marks.isNotEmpty())
            assertNull(scenario.id, engine.nextMark(marks.last()))
        }
    }

    @Test
    fun theRunsOfASimulatedRideAreAnswered() {
        val engine = SimEngine(SimScenarios.punctual)
        val leg = engine.journey(0).legs[1]
        val course = engine.course(leg.tripId!!, 0)
        assertNotNull(course)
        assertEquals(20, course!!.stops.size)
        assertEquals(course.stops.size, course.path.size)
        assertNull(engine.course("sim:other:s3", 0))
    }

    @Test
    fun theScenarioOfTheWatchWalkthroughChangesAtOstkreuz() {
        // The id the watch walkthrough sends (wear: PairedContract, TripSimulationReceiver).
        val scenario = SimScenarios.byId(io.github.jnbp.nextstop.ui.DEFAULT_SIM_SCENARIO)
        assertNotNull(scenario)
        val engine = SimEngine(scenario!!)
        val journey = engine.journey(min(10.0))
        assertEquals(listOf("S5", "S9"), journey.rides.map { it.line })
        assertEquals("S Ostkreuz", journey.rides[0].to)
        assertEquals("S Adlershof", journey.legs.last().to)
        // Three minutes late into Ostkreuz, two on foot: the S9 of 09:19 is reached just so.
        assertEquals(at(17.0), journey.rides[0].arrival)
        assertEquals(SimPhase.OnBoard, engine.position(min(20.0)).phase)
        assertFalse(engine.journey(min(18.0)).rides[1].realtime)
        assertEquals(SimPhase.Arrived, engine.position(min(40.0)).phase)
    }
}
