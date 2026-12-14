package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A train on a diversion: on board, far off the planned way for a while. Made-up places on a
 * straight line east, Example A (0 km) to Example C (~22 km); the diversion runs 5 km north of it.
 */
class RideDiversionTest {
    // The watch is off in the app for now (see diversionWatch); its rule is still held here.
    init { diversionWatch = true }

    @Test
    fun `off, a ride far off its way is not taken for a diversion`() {
        diversionWatch = false
        try {
            val prev = PositionFix(journey.id, 0, FixKind.OnRide, 4_000.0, 18_000.0, 1, at("10:05:00").toInstant().toEpochMilli(), 20f)
            val fix = matchPosition(journey, sample(0.08, 0.045, 20f, "10:10:00"), at("10:10:00"), prev)
            assertNull(fix.diversion)
        } finally {
            diversionWatch = true
        }
    }

    private fun at(clock: String): OffsetDateTime = OffsetDateTime.parse("2026-01-01T${clock}+01:00")

    private val lat = 52.5
    private fun stop(name: String, east: Double) = Stop(name, name, lat, 13.0 + east, null)
    private val a = stop("Example A", 0.0)
    private val b = stop("Example B", 0.16)
    private val c = stop("Example C", 0.32)

    private val train = Leg(
        "RE1", "regional", false, a.name, c.name, at("10:00:00"), at("10:00:00"), at("10:30:00"), at("10:30:00"), null, null, null, false,
        path = listOf(a.position!!, b.position!!, c.position!!), fromPlace = a, toPlace = c,
        stopovers = listOf(
            Stopover(a.name, null, at("10:00:00"), a),
            Stopover(b.name, at("10:15:00"), at("10:15:00"), b),
            Stopover(c.name, at("10:30:00"), null, c),
        ),
        tripId = "re1",
    )
    private val journey = Journey(listOf(train))

    // 0.045 degrees north are about 5 km.
    private fun sample(east: Double, north: Double, speed: Float?, clock: String, accuracy: Float = 10f) =
        PositionSample(lat + north, 13.0 + east, accuracy, speed, at(clock).toInstant().toEpochMilli())

    private fun run(vararg samples: PositionSample): List<PositionFix> {
        var prev: PositionFix? = null
        return samples.map { sample ->
            val now = OffsetDateTime.ofInstant(java.time.Instant.ofEpochMilli(sample.atMillis), at("10:00:00").offset)
            matchPosition(journey, sample, now, prev).also { prev = it }
        }
    }

    private val minute = 60_000L

    @Test
    fun farOffAtTheSpeedOfAVehicleForOverThreeMinutesIsADiversion() {
        val first = diversionStep(null, 0, 4_000.0, 2_500.0, 20f, 0)
        assertEquals(DiversionState(0, 4_000.0, 0), first)
        val second = diversionStep(first, 0, 0.0, 3_000.0, 20f, 2 * minute)
        assertEquals(false, second!!.diverted)
        // Three minutes exactly are not "longer than"; a moment later they are.
        assertEquals(false, diversionStep(second, 0, 0.0, 3_000.0, 20f, 3 * minute)!!.diverted)
        val third = diversionStep(second, 0, 0.0, 3_000.0, 20f, 3 * minute + 1_000)!!
        assertTrue(third.diverted)
        assertEquals(4_000.0, third.leftAlongMeters, 0.0)
    }

    @Test
    fun onFootOrCloseToTheWayNothingIsWatched() {
        // Far off but slow from the start (got off and walks, or a jumping position): no watch.
        assertNull(diversionStep(null, 0, 0.0, 2_500.0, 1.2f, 0))
        assertNull(diversionStep(null, 0, 0.0, 2_500.0, null, 0))
        // Within 2 km a fast fix is a curve of the line or a vague way.
        assertNull(diversionStep(null, 0, 0.0, 1_900.0, 30f, 0))
        // Back within 2 km before the three minutes are over: the watch ends.
        val watched = diversionStep(null, 0, 0.0, 2_500.0, 20f, 0)
        assertNull(diversionStep(watched, 0, 0.0, 800.0, 20f, minute))
        // The watch of another ride does not count for this one.
        assertEquals(DiversionState(1, 0.0, 4 * minute), diversionStep(watched, 1, 0.0, 2_500.0, 20f, 4 * minute))
    }

    @Test
    fun standingOnTheDiversionKeepsTheWatchButOnlyAFastFixDecides() {
        val watched = diversionStep(null, 0, 0.0, 2_500.0, 20f, 0)
        val standing = diversionStep(watched, 0, 0.0, 2_600.0, 0f, 4 * minute)!!
        assertEquals(false, standing.diverted)
        assertEquals(0L, standing.offSinceMillis)
        assertTrue(diversionStep(standing, 0, 0.0, 2_700.0, 15f, 5 * minute)!!.diverted)
    }

    @Test
    fun backWithinThreeHundredMetresForAMinuteItIsOver() {
        val diverted = DiversionState(0, 4_000.0, 0, diverted = true)
        // Still off (even within 2 km): on the diversion.
        assertEquals(diverted, diversionStep(diverted, 0, 0.0, 900.0, 20f, 10 * minute))
        val back = diversionStep(diverted, 0, 0.0, 250.0, 20f, 11 * minute)!!
        assertTrue(back.diverted)
        assertEquals(11 * minute, back.backSinceMillis)
        // Away again: the minute starts anew.
        val away = diversionStep(back, 0, 0.0, 450.0, 20f, 11 * minute + 30_000)!!
        assertNull(away.backSinceMillis)
        assertTrue(diversionStep(back, 0, 0.0, 100.0, 20f, 11 * minute + 59_000)!!.diverted)
        assertNull(diversionStep(back, 0, 0.0, 100.0, 20f, 12 * minute))
    }

    @Test
    fun onBoardTheRideStaysOnBoardOnItsDiversion() {
        val fixes = run(
            sample(0.03, 0.0, 25f, "10:03:00"),
            sample(0.06, 0.0, 25f, "10:05:00"),
            // Leaves the line to the north.
            sample(0.08, 0.045, 25f, "10:07:00"),
            sample(0.10, 0.045, 25f, "10:08:30"),
            sample(0.12, 0.045, 25f, "10:10:00"),
            sample(0.14, 0.045, 25f, "10:10:30"),
        )
        assertEquals(FixKind.OnRide, fixes[1].kind)
        assertNull(fixes[1].diversion)
        // Watched, not yet a diversion: the times stand meanwhile, as before.
        assertEquals(FixKind.Off, fixes[2].kind)
        assertNotNull(fixes[2].diversion)
        assertEquals(false, fixes[3].diverted)
        assertEquals(false, fixes[4].diverted)
        // Over three minutes: on board, on a diversion.
        val diverted = fixes[5]
        assertEquals(FixKind.OnRide, diverted.kind)
        assertEquals(0, diverted.legIndex)
        assertTrue(diverted.diverted)
        assertEquals(-1, diverted.nextStop)
        // Where it left the line (about 4 km along it), and the straight way to Example C.
        assertEquals(fixes[1].alongMeters, diverted.alongMeters, 1.0)
        assertEquals(PathJoin.meters(c.position!!, lat + 0.045 to 13.14), diverted.metersToEnd, 1.0)
    }

    private fun diverted(): PositionFix = run(
        sample(0.06, 0.0, 25f, "10:05:00"),
        sample(0.08, 0.045, 25f, "10:07:00"),
        sample(0.14, 0.045, 25f, "10:10:30"),
    ).last()

    @Test
    fun theArrivalOnADiversionIsAGuess() {
        val fix = diverted()
        assertTrue(fix.diverted)
        val state = rideState(journey, at("10:10:30"), fix)
        assertEquals(RideStage.OnBoard, state.stage)
        assertTrue(state.diverted)
        assertTrue(state.estimated)
        assertEquals(at("10:30:00"), state.time)
        // Past the arrival by the times: still on board, the time never behind the clock, and
        // with way left beyond AT_END_METERS never "now" either (earliestOnBoard): a minute.
        val late = rideState(journey, at("10:40:00"), fix.copy(atMillis = at("10:40:00").toInstant().toEpochMilli()))
        assertEquals(RideStage.OnBoard, late.stage)
        assertTrue(fix.metersToEnd > AT_END_METERS)
        assertEquals(at("10:41:00"), late.time)
        // On the way nothing of this: the ride state says no diversion.
        val onWay = run(sample(0.06, 0.0, 25f, "10:05:00")).last()
        assertEquals(false, rideState(journey, at("10:05:00"), onWay).diverted)
    }

    @Test
    fun gettingOffStillComesByTheDistanceToTheStop() {
        var prev: PositionFix? = diverted()
        fun next(east: Double, north: Double, speed: Float, clock: String): PositionFix =
            matchPosition(journey, sample(east, north, speed, clock), at(clock), prev).also { prev = it }
        // Far from Example C the reminder the times call due waits.
        val far = next(0.20, 0.045, 25f, "10:31:00")
        assertTrue(far.diverted)
        val events = alightEvents(journey)
        val arriving = events.first { !it.early }
        val held = alightEventsByPosition(events, journey, far, at("10:31:00")).first { it.key == arriving.key }
        assertTrue(held.at.isAfter(at("10:31:00")))
        // 500 m before the stop, coming in from the north: "Arriving" now.
        val near = next(0.32, 0.0045, 15f, "10:40:00")
        assertTrue(near.diverted)
        assertTrue(near.metersToEnd < ALIGHT_APPROACH_METERS)
        val due = alightEventsByPosition(events, journey, near, at("10:40:00")).first { it.key == arriving.key }
        assertEquals(false, due.at.isAfter(at("10:40:00")))
        // At the stop it is time to get off.
        assertEquals(FixKind.AtEnd, next(0.32, 0.0005, 3f, "10:41:00").kind)
    }

    @Test
    fun backOnTheLineForAMinuteTheRideGoesOnAsPlanned() {
        var prev: PositionFix? = diverted()
        fun next(east: Double, north: Double, clock: String): PositionFix =
            matchPosition(journey, sample(east, north, 25f, clock), at(clock), prev).also { prev = it }
        val joining = next(0.20, 0.001, "10:14:00")
        assertTrue(joining.diverted)
        assertTrue(next(0.22, 0.0, "10:14:30").diverted)
        val back = next(0.24, 0.0, "10:15:00")
        assertEquals(FixKind.OnRide, back.kind)
        assertEquals(false, back.diverted)
        assertNull(back.diversion)
        assertEquals(2, back.nextStop)
        assertEquals(false, rideState(journey, at("10:15:00"), back).diverted)
    }

    @Test
    fun aVaguePositionLeavesTheDiversionAsItStands() {
        val fix = diverted()
        val vague = matchPosition(journey, sample(0.0, 0.0, 0f, "10:11:00", accuracy = 400f), at("10:11:00"), fix)
        assertEquals(fix, vague)
    }
}
