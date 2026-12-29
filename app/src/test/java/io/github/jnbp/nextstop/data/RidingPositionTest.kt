package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A traveller on a late long-distance train is put on it by position, so its marker goes with them:
 * also where the feed draws its way with few points, and where the device tells no speed.
 */
class RidingPositionTest {
    private fun at(clock: String): OffsetDateTime = OffsetDateTime.parse("2026-01-01T${clock}:00+01:00")

    private val a = Stop("A", "Example A", 51.0, 13.5, null)
    private val b = Stop("B", "Example B", 51.9, 13.5, null)

    // 100 km north, drawn with a point every 10 km; the rails bow out between them.
    private val train = Leg(
        "FLX 30", "express", false, "Example A", "Example B", at("10:00"), at("10:00"), at("11:00"), at("11:00"), null, null, null, false,
        path = (0..9).map { 51.0 + it * 0.1 to 13.5 }, fromPlace = a, toPlace = b, tripId = "flx",
    )
    private val journey = Journey(listOf(train))

    private fun sample(latitude: Double, east: Double, speed: Float?, clock: String, accuracy: Float = 10f, second: Long = 0) =
        PositionSample(latitude, 13.5 + east, accuracy, speed, at(clock).plusSeconds(second).toInstant().toEpochMilli())

    @Test
    fun ridingBesideACoarseWayIsOnTheTrain() {
        // 900 m beside the straight line between two points 11 km apart, at 40 m/s.
        val fix = matchPosition(journey, sample(51.35, 0.0129, 40f, "10:30"), at("10:30"), null)
        assertEquals(FixKind.OnRide, fix.kind)
        assertEquals(setOf("flx"), onBoardRuns(journey, fix, at("10:30")))
        // Standing at a signal there it stays on it.
        val still = matchPosition(journey, sample(51.351, 0.0129, 0f, "10:31"), at("10:31"), fix)
        assertEquals(FixKind.OnRide, still.kind)
    }

    @Test
    fun onFootBesideACoarseWayIsNotOnTheTrain() {
        assertEquals(FixKind.Off, matchPosition(journey, sample(51.35, 0.0129, 1f, "10:30"), at("10:30"), null).kind)
        // Nor in a car two valleys on.
        assertEquals(FixKind.Off, matchPosition(journey, sample(51.35, 0.05, 40f, "10:30"), at("10:30"), null).kind)
    }

    @Test
    fun anExactWayKeepsItsNarrowReach() {
        val exact = (0..900).map { 51.0 + it * 0.001 to 13.5 }
        assertEquals(0.0, coarseWayReach(exact, 51.35 to 13.51), 0.0)
        val on = journey.copy(legs = listOf(train.copy(path = exact)))
        assertEquals(FixKind.Off, matchPosition(on, sample(51.35, 0.0129, 40f, "10:30"), at("10:30"), null).kind)
    }

    @Test
    fun theWayBetweenTwoPositionsTellsTheSpeed() {
        val before = sample(51.30, 0.0, null, "10:20", accuracy = 80f)
        // 1.1 km in 30 s.
        val told = sample(51.31, 0.0, null, "10:20", accuracy = 80f, second = 30).withImpliedSpeed(before)
        assertEquals(37f, told.speed!!, 1f)
        // Less than both may be off, a jump, or a speed of its own: as it came.
        assertNull(sample(51.302, 0.0, null, "10:20", accuracy = 80f, second = 30).withImpliedSpeed(before).speed)
        assertNull(sample(51.40, 0.0, null, "10:20", accuracy = 80f, second = 30).withImpliedSpeed(before).speed)
        assertEquals(3f, sample(51.31, 0.0, 3f, "10:20", second = 30).withImpliedSpeed(before).speed!!, 0f)
    }

    @Test
    fun aTrainBoardedWithoutAnySpeedIsRidden() {
        // Waited at the stop, then positions of cells only: 100 m off, no speed.
        var last: PositionSample? = null
        var fix: PositionFix? = null
        fun take(sample: PositionSample, now: OffsetDateTime) {
            fix = matchPosition(journey, sample.withImpliedSpeed(last), now, fix)
            last = sample
        }
        take(sample(51.0001, 0.0, null, "09:58", accuracy = 40f), at("09:58"))
        assertEquals(FixKind.AtBoarding, fix!!.kind)
        take(sample(51.10, 0.0, null, "10:10", accuracy = 100f), at("10:10"))
        take(sample(51.112, 0.0, null, "10:10", accuracy = 100f, second = 40), at("10:10").plusSeconds(40))
        assertEquals(FixKind.OnRide, fix!!.kind)
        assertTrue(onBoardRuns(journey, fix!!, at("10:11")).isNotEmpty())
        assertNotEquals(true, fix!!.timesOnly)
    }

    @Test
    fun byTheTimesAloneNobodyIsPutIntoTheVehicle() {
        val fix = PositionFix(journey.id, 0, FixKind.OnRide, 0.0, 1000.0, 1, 0, byTimes = true)
        assertTrue(onBoardRuns(journey, fix, at("10:30")).isEmpty())
        assertTrue(onBoardRuns(journey, fix.copy(byTimes = false, timesOnly = true), at("10:30")).isEmpty())
        assertTrue(onBoardRuns(journey, fix.copy(byTimes = false, kind = FixKind.AtBoarding), at("10:30")).isEmpty())
    }
}
