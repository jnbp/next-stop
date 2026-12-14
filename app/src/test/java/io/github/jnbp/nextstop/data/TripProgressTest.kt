package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv81: the live trip never takes a ride as ridden while an accurate position has the traveller
 * elsewhere (on foot to its station), and the traveller can say where they are themselves.
 * Made-up places on a straight line east: Example A (0 m), Example B (~1.1 km), Example C
 * (~2.2 km), Example E (~4.4 km); home some 500 m west of A.
 */
class TripProgressTest {
    private fun at(clock: String): OffsetDateTime = OffsetDateTime.parse("2026-01-01T${clock}+01:00")
    private fun millis(clock: String) = at(clock).toInstant().toEpochMilli()

    private val lat = 52.5
    private fun spot(east: Double, north: Double = 0.0) = lat + north to 13.3 + east
    private fun stop(name: String, east: Double) = Stop(name, name, lat, 13.3 + east, null)
    private val home = stop("Example Home", -0.008)
    private val a = stop("Example A", 0.0)
    private val b = stop("Example B", 0.016)
    private val c = stop("Example C", 0.032)
    private val e = stop("Example E", 0.064)

    private fun walk(from: Stop, to: Stop, leaves: String, arrives: String) = Leg(
        null, "walking", true, from.name, to.name, at(leaves), at(leaves), at(arrives), at(arrives), null, null, null, false,
        path = listOf(spot(from.longitude!! - 13.3), spot(to.longitude!! - 13.3)), fromPlace = from, toPlace = to,
    )

    // The regional express from A over B to C, on time by its (lagging) live data.
    private val express = Leg(
        "RE1", "regional", false, "Example A", "Example C", at("10:00:00"), at("10:00:00"), at("10:06:00"), at("10:06:00"), null, null, "Example Z", false,
        realtime = true,
        path = listOf(spot(0.0), spot(0.016), spot(0.032)), fromPlace = a, toPlace = c,
        stopovers = listOf(Stopover("Example A", null, at("10:00:00"), a), Stopover("Example B", at("10:03:00"), at("10:03:00"), b), Stopover("Example C", at("10:06:00"), null, c)),
        tripId = "re1",
    )
    private val sBahn = Leg(
        "S2", "suburban", false, "Example C", "Example E", at("10:10:00"), at("10:10:00"), at("10:16:00"), at("10:16:00"), null, null, "Example Y", false,
        realtime = true,
        path = listOf(spot(0.032), spot(0.064)), fromPlace = c, toPlace = e,
        stopovers = listOf(Stopover("Example C", null, at("10:10:00"), c), Stopover("Example E", at("10:16:00"), null, e)),
        tripId = "s2",
    )
    private val journey = Journey(listOf(walk(home, a, "09:52:00", "10:00:00"), express, walk(c, c, "10:06:00", "10:09:00"), sBahn))

    private fun sample(east: Double, clock: String, speed: Float? = 1.3f, north: Double = 0.0, accuracy: Float = 10f) =
        PositionSample(lat + north, 13.3 + east, accuracy, speed, millis(clock))

    private fun run(vararg samples: Pair<String, PositionSample>): List<PositionFix> {
        var prev: PositionFix? = null
        return samples.map { (clock, sample) -> matchPosition(journey, sample, at(clock), prev).also { prev = it } }
    }

    @Test
    fun onFootToTheStationTheExpressIsNotRiddenWhateverItsTimesSay() {
        // Still walking toward A, 500 to 300 m west of it, while the times have the express leave and arrive.
        val fixes = run(
            "09:59:30" to sample(-0.0075, "09:59:30"),
            "10:00:30" to sample(-0.0070, "10:00:30"),
            "10:01:00" to sample(-0.0066, "10:01:00"),
            "10:01:30" to sample(-0.0063, "10:01:30"),
            "10:02:00" to sample(-0.0060, "10:02:00"),
            "10:03:00" to sample(-0.0055, "10:03:00"),
            "10:04:00" to sample(-0.0052, "10:04:00"),
            "10:05:00" to sample(-0.0049, "10:05:00"),
            "10:06:00" to sample(-0.0047, "10:06:00"),
            "10:07:00" to sample(-0.0045, "10:07:00"),
        )
        // Two such fixes say nothing yet, the third does.
        assertEquals(-1, fixes[2].notOnLeg)
        assertEquals(1, fixes[3].notOnLeg)
        val during = rideState(journey, at("10:02:00"), fixes[4])
        assertNotEquals(RideStage.OnBoard, during.stage)
        assertEquals(1, during.legIndex)
        val after = rideState(journey, at("10:07:00"), fixes.last())
        // Not "ridden, now the S2": still on the way to the express, which is overdue.
        assertEquals(RideStage.Walking, after.stage)
        assertEquals(1, after.legIndex)
        assertTrue(after.overdue)
        assertEquals(0, after.doneBefore)
    }

    @Test
    fun beforeItLeftNothingIsSaidAndAtItsStopTheMarkGoes() {
        val fixes = run(
            "09:59:30" to sample(-0.0075, "09:59:30"),
            "10:00:20" to sample(-0.0070, "10:00:20"),
        )
        // Within the grace after its departure: not yet taken as left without the traveller.
        assertEquals(-1, fixes[1].notOnLeg)
        val later = run(
            "10:01:00" to sample(-0.0060, "10:01:00"),
            "10:01:20" to sample(-0.0058, "10:01:20"),
            "10:01:40" to sample(-0.0056, "10:01:40"),
            "10:03:00" to sample(0.0004, "10:03:00", speed = 0f),
        )
        assertEquals(1, later[2].notOnLeg)
        // At the stop of the express: waiting there, the mark is gone.
        assertEquals(FixKind.AtBoarding, later[3].kind)
        assertEquals(-1, later[3].notOnLeg)
    }

    @Test
    fun onFootBesideTheLineTheTimesAloneDoNotPutAnyoneOnBoard() {
        // 10:01: 150 m north of the line, off every way; 10:01:30: 40 m north of it, on foot.
        val fixes = run(
            "10:01:00" to sample(0.004, "10:01:00", north = 0.00135),
            "10:01:30" to sample(0.0045, "10:01:30", north = 0.00036),
        )
        assertTrue(fixes[0].offWays)
        assertNotEquals(FixKind.OnRide, fixes[1].kind)
    }

    @Test
    fun aVagueOrMovingPositionSaysNothing() {
        val vague = run(*Array(4) { k -> "10:02:${10 + k * 10}" to sample(-0.006, "10:02:${10 + k * 10}", accuracy = 400f) })
        assertEquals(-1, vague.last().notOnLeg)
        val fast = run(*Array(4) { k -> "10:02:${10 + k * 10}" to sample(-0.006 + k * 0.002, "10:02:${10 + k * 10}", speed = 12f) })
        assertEquals(-1, fast.last().notOnLeg)
        // A ride drawn as a straight line between its two ends is never taken as left by a position off it.
        val straight = Journey(journey.legs.map { if (it === express) express.copy(path = emptyList(), stopovers = emptyList()) else it })
        var prev: PositionFix? = null
        val fixes = (0..3).map { k -> matchPosition(straight, sample(-0.006, "10:02:${10 + k * 10}"), at("10:02:${10 + k * 10}"), prev).also { prev = it } }
        assertEquals(-1, fixes.last().notOnLeg)
    }

    @Test
    fun notBoardedYetHoldsUntilThePositionMovesWithTheRide() {
        val pin = ProgressPin(journey.id, 1, ProgressKind.NotBoarded, millis("10:05:00"))
        val pinned = pinnedFix(journey, pin, null, millis("10:07:00"))!!
        assertEquals(ProgressKind.NotBoarded, pinned.pinned)
        val state = rideState(journey, at("10:07:00"), pinned)
        assertEquals(RideStage.Walking, state.stage)
        assertEquals(1, state.legIndex)
        assertEquals(ProgressKind.NotBoarded, state.pinned)
        // A fix by the times alone or off every way confirms nothing ...
        val byTimes = PositionFix(journey.id, 1, FixKind.OnRide, 500.0, 1700.0, 1, millis("10:07:00"), byTimes = true)
        assertFalse(confirmsLater(byTimes, pin))
        // ... one on the express moving with it does: the detection takes over.
        val moving = PositionFix(journey.id, 1, FixKind.OnRide, 500.0, 1700.0, 1, millis("10:08:00"), speed = 15f)
        assertTrue(confirmsLater(moving, pin))
        assertSame(moving, pinnedFix(journey, pin, moving, millis("10:08:00")))
    }

    @Test
    fun onBoardHoldsAgainstTheTimesUntilShortlyAfterTheArrival() {
        val pin = ProgressPin(journey.id, 1, ProgressKind.OnBoard, millis("09:59:00"))
        val state = rideState(journey, at("09:59:30"), pinnedFix(journey, pin, null, millis("09:59:30")))
        assertEquals(RideStage.OnBoard, state.stage)
        assertEquals(1, state.legIndex)
        assertFalse(pinExpired(pin, journey, millis("10:10:00")))
        assertTrue(pinExpired(pin, journey, millis("10:11:30")))
        assertNull(pinnedFix(journey, pin, null, millis("10:11:30")))
    }

    @Test
    fun gotOffWalksOnToTheNextRide() {
        val pin = ProgressPin(journey.id, 1, ProgressKind.GotOff, millis("10:04:00"))
        val state = rideState(journey, at("10:04:00"), pinnedFix(journey, pin, null, millis("10:04:00")))
        assertEquals(RideStage.Walking, state.stage)
        assertEquals(3, state.legIndex)
    }

    @Test
    fun gotOffHoldsOnlyUntilTheNextRideHasLeft() {
        // "Ausgestiegen" from the express; then the S2 is boarded underground, without positions:
        // once the S2 has left a while, the times have the traveller on it again, not "missed".
        val pin = ProgressPin(journey.id, 1, ProgressKind.GotOff, millis("10:04:00"))
        assertFalse(pinExpired(pin, journey, millis("10:10:30")))
        assertTrue(pinExpired(pin, journey, millis("10:12:30")))
        val state = rideState(journey, at("10:12:30"), pinnedFix(journey, pin, null, millis("10:12:30")))
        assertEquals(RideStage.OnBoard, state.stage)
        assertEquals(3, state.legIndex)
    }

    @Test
    fun notBoardedGoesOnceAnAccuratePositionIsAStopFurtherOnTheRide() {
        // "Noch nicht eingestiegen", then boarded after all; underground the positions come
        // without a speed, at the stations. One at B (the next stop) after the express left there.
        val pin = ProgressPin(journey.id, 1, ProgressKind.NotBoarded, millis("09:58:00"))
        val fixes = run(
            "09:58:00" to sample(-0.001, "09:58:00"),
            "10:03:30" to sample(0.016, "10:03:30", speed = null, accuracy = 30f),
        )
        assertTrue(confirmsLater(fixes[1], pin))
    }

    @Test
    fun aPinRunsOutAndBelongsToItsJourney() {
        val pin = ProgressPin(journey.id, 1, ProgressKind.NotBoarded, millis("10:00:00"))
        assertTrue(pinExpired(pin, journey, millis("10:46:00")))
        assertTrue(pinExpired(pin.copy(journeyId = "another"), journey, millis("10:01:00")))
    }

    @Test
    fun whereAmIOffersTheRideBeforeAndTheNextOne() {
        // The times: the express done, walking to the S2.
        val state = rideState(journey, at("10:07:00"), null)
        assertEquals(RideStage.Walking, state.stage)
        val choices = progressChoices(journey, state)
        assertEquals(
            listOf(ProgressChoice(3, ProgressKind.OnBoard), ProgressChoice(1, ProgressKind.NotBoarded), ProgressChoice(1, ProgressKind.OnBoard)),
            choices,
        )
        // On board the express: not boarded yet, got off, and nothing before it to stay on.
        val onBoard = rideState(journey, at("10:02:00"), null)
        assertEquals(listOf(ProgressChoice(1, ProgressKind.NotBoarded), ProgressChoice(1, ProgressKind.GotOff)), progressChoices(journey, onBoard))
    }

    @Test
    fun onBoardByTheTimesAloneTheMapPutsNobodyIntoTheTrain() {
        // On foot, 40 m from the way of the express under way by its times, nothing seen before.
        val fix = matchPosition(journey, sample(0.0045, "10:01:30", north = 0.00036), at("10:01:30"), null)
        assertEquals(FixKind.OnRide, fix.kind)
        assertTrue(fix.timesOnly)
        RideTracker.take(journey, fix, at("10:01:30"))
        assertNull(RideTracker.onBoardTripId)
        // Moving with it: in the train.
        val riding = matchPosition(journey, sample(0.006, "10:02:00", speed = 14f), at("10:02:00"), fix)
        assertEquals(FixKind.OnRide, riding.kind)
        RideTracker.take(journey, riding, at("10:02:00"))
        assertEquals("re1", RideTracker.onBoardTripId)
        RideTracker.clear()
    }

    @Test
    fun onFootToTheExpressTheWalkIsUnderWayAndTheExpressAhead() {
        val state = notBoardedAt("10:07:00")
        assertEquals(io.github.jnbp.nextstop.ui.RoutePhase.Riding, io.github.jnbp.nextstop.ui.routePhase(0, journey.legs[0], at("10:07:00"), state))
        assertEquals(io.github.jnbp.nextstop.ui.RoutePhase.Ahead, io.github.jnbp.nextstop.ui.routePhase(1, journey.legs[1], at("10:07:00"), state))
        assertEquals(io.github.jnbp.nextstop.ui.RoutePhase.Ahead, io.github.jnbp.nextstop.ui.routePhase(3, journey.legs[3], at("10:07:00"), state))
    }

    private fun notBoardedAt(clock: String): RideState {
        val pin = ProgressPin(journey.id, 1, ProgressKind.NotBoarded, millis(clock))
        return rideState(journey, at(clock), pinnedFix(journey, pin, null, millis(clock)))
    }
}
