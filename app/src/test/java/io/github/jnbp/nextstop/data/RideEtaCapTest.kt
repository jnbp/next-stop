package io.github.jnbp.nextstop.data

import java.time.Duration
import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The cap of the arrival on board (cappedArrival, RideState.kt) without live times: a ride more
 * than ten minutes late, its timetable arrival past, was capped to the timetable time + 10 min,
 * no earlier than now: "ca. jetzt" with kilometres left (live-eta-accuracy.md). The cap never
 * lies before the way left at the ride's own speed while that is more than AT_END_METERS; shown
 * on board, more than 400 m left are a minute at least.
 */
class RideEtaCapTest {
    private val now = OffsetDateTime.parse("2026-01-01T10:15:00+01:00")

    private fun seconds(to: OffsetDateTime) = Duration.between(now, to).seconds

    @Test
    fun longPastTheTimetableWithWayLeftIsNeverNow() {
        // No live times: the timetable arrival 15 min ago, 3 km left at 8 m/s.
        val eta = blendedArrival(3_000.0, 8.0, now.minusMinutes(15), rideSpeed = 8.0, now = now)
        assertTrue("${seconds(eta.arrival)}", seconds(eta.arrival) in 330..420)
    }

    @Test
    fun justPastTheTimetableTheCapNoLongerShortensTheWay() {
        // 5 min past: the cap was 10:20 (5 min) for 6 km at 8 m/s (12.5 min).
        val eta = blendedArrival(6_000.0, 8.0, now.minusMinutes(5), rideSpeed = 8.0, now = now)
        assertTrue("${seconds(eta.arrival)}", seconds(eta.arrival) in 700..800)
    }

    @Test
    fun standingLongPastTheTimetableCountsTheWayAtTheRideSpeed() {
        val eta = blendedArrival(1_200.0, 0.0, now.minusMinutes(20), rideSpeed = 8.0, now = now)
        assertTrue(eta.standing)
        assertEquals(150L, seconds(eta.arrival))
    }

    @Test
    fun aShortWayLeftMaySayNowKilometresNever() {
        // 200 m at the ride's speed are 25 s: the cap counts them.
        val capped = cappedArrival(now.plusMinutes(10), now.minusMinutes(30), now, 200.0, 8.0)
        assertEquals(25L, seconds(capped))
        // A few hundred metres may say "now": the stop point can lie that far from where the
        // vehicle halts (long platform, station centroid, bus stop across the square).
        assertEquals(now, earliestOnBoard(now, 200.0))
        assertEquals(now, earliestOnBoard(now, 400.0))
        assertEquals(now, earliestOnBoard(now, AT_END_METERS))
        // Farther it is a minute at least.
        assertEquals(60L, seconds(earliestOnBoard(now, 401.0)))
        assertEquals(60L, seconds(earliestOnBoard(now, 3_000.0)))
        assertEquals(now, earliestOnBoard(now, Double.NaN))
    }

    @Test
    fun noSpeedOrABrokenWayNeverThrows() {
        // Standing at a signal (speed 0), no ride speed: no division by zero, a finite time.
        val standing = blendedArrival(2_000.0, 0.0, now.minusMinutes(20), rideSpeed = null, now = now)
        assertTrue(standing.standing)
        assertEquals(250L, seconds(standing.arrival))
        for (speed in listOf(0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY)) {
            val capped = cappedArrival(now.plusMinutes(10), now.minusMinutes(30), now, 3_000.0, speed)
            assertTrue("$speed ${seconds(capped)}", seconds(capped) in 0..600)
        }
        val huge = cappedArrival(now.plusYears(1), now.minusMinutes(30), now, Double.POSITIVE_INFINITY, 8.0)
        assertTrue("${seconds(huge)}", seconds(huge) in 1..2 * 86_400)
    }

    @Test
    fun haltedAtALongPlatformFarFromTheStopPointSaysNow() {
        // The traveller at the end of a long train, 250 m from the stop point, standing: the
        // provider's arrival is past. Shown "now", not a minute that never runs out.
        val journey = Journey(listOf(bus))
        val fix = PositionFix(journey.id, 0, FixKind.OnRide, 6_900.0, 250.0, -1, now.toInstant().toEpochMilli(), speed = 0f)
        val state = rideState(journey, now, fix)
        assertEquals(RideStage.OnBoard, state.stage)
        assertTrue("${seconds(state.time!!)}", seconds(state.time!!) < 60)
    }

    @Test
    fun onBoardByTheTimesTheLastMinuteIsTheTimes() {
        // #224 underground: the way left is the whole hop by the times, not a position; the
        // provider's arrival in 30 s stands, as on rel030 (the alarm and reminders go by it).
        val due = bus.copy(departure = now.minusMinutes(10), plannedDeparture = now.minusMinutes(10), arrival = now.plusSeconds(30), plannedArrival = now.plusSeconds(30))
        val journey = Journey(listOf(due))
        val fix = PositionFix(journey.id, 0, FixKind.OnRide, 0.0, 6_900.0, -1, now.minusMinutes(12).toInstant().toEpochMilli(), byTimes = true)
        val state = rideState(journey, now, fix)
        assertEquals(30L, seconds(state.time!!))
    }

    @Test
    fun withinTheRadiusTheCapIsAsBefore() {
        val capped = cappedArrival(now.plusMinutes(10), now.minusMinutes(30), now, AT_END_METERS - 10, 8.0)
        assertEquals(-20L * 60, seconds(capped))
    }

    @Test
    fun anEstimateBelowTheCapStays() {
        // A fast position (GPS) earlier than the way at the ride's speed: not made later.
        val capped = cappedArrival(now.plusSeconds(120), now.minusMinutes(30), now, 3_000.0, 8.0)
        assertEquals(120L, seconds(capped))
        // A live time ahead: the cap as before (live + time left), the way at the ride's speed is shorter.
        val live = cappedArrival(now.plusMinutes(90), now.plusMinutes(20), now, 3_000.0, 8.0)
        assertEquals(40L * 60, seconds(live))
    }

    // The whole chain: a bus without live times, 15 min past its timetable arrival, about 2.9 km
    // before the end and moving: the shown arrival (rideState, nextRideEta) is minutes away.
    private val from = Stop("t:1", "Testweg", 50.10, 8.60, null, setOf("bus"))
    private val to = Stop("t:2", "Testplatz", 50.10, 8.70, null, setOf("bus"))
    private val bus = Leg(
        "X1", "bus", false, from.name, to.name, now.minusMinutes(35), now.minusMinutes(35), now.minusMinutes(15), now.minusMinutes(15),
        null, null, null, false, realtime = false, path = listOf(50.10 to 8.60, 50.10 to 8.65, 50.10 to 8.70),
        fromPlace = from, toPlace = to, tripId = "x1",
    )

    @Test
    fun aLateRideWithoutLiveTimesShowsTheWayLeft() {
        val journey = Journey(listOf(bus))
        val at0 = now.minusSeconds(15)
        val first = matchPosition(journey, PositionSample(50.10, 8.658, 15f, 8f, at0.toInstant().toEpochMilli()), at0, null)
        val fix = matchPosition(journey, PositionSample(50.10, 8.66, 15f, 8f, now.toInstant().toEpochMilli()), now, first)
        assertEquals(FixKind.OnRide, fix.kind)
        assertTrue("${fix.metersToEnd}", fix.metersToEnd > 2_500)
        val state = rideState(journey, now, fix)
        val shown = seconds(state.time!!)
        assertTrue("$shown", shown >= 5 * 60)
        assertTrue(state.estimated)
        val eta = nextRideEta(nextRideEta(null, bus, first, at0), bus, fix, now)
        assertTrue("${seconds(eta.arrival)}", seconds(eta.arrival) >= 3 * 60)
        assertFalse(eta.arrival.isBefore(now.plusMinutes(1)))
    }
}
