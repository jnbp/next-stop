package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * Waiting at the station is not "on board": one fast sample (a position that jumps about a
 * station hall comes with a speed) puts nobody on a ride. Made-up places on a straight line
 * east: Example A (0 m), Example B (~1.1 km), Example C (~2.2 km).
 */
class BoardingBySpeedTest {
    private fun at(clock: String): OffsetDateTime = OffsetDateTime.parse("2026-01-01T${clock}+01:00")

    private val lat = 52.5
    private fun spot(east: Double) = lat to 13.3 + east
    private fun stop(name: String, east: Double) = Stop(name, name, lat, 13.3 + east, null)
    private val a = stop("Example A", 0.0)
    private val b = stop("Example B", 0.016)
    private val c = stop("Example C", 0.032)

    private fun train(live: String = "10:00:00") = Leg(
        "S1", "suburban", false, "Example A", "Example C", at(live), at("10:00:00"), at("10:06:00"), at("10:06:00"), null, null, null, false,
        path = listOf(spot(0.0), spot(0.016), spot(0.032)), fromPlace = a, toPlace = c,
        stopovers = listOf(
            Stopover("Example A", null, at(live), a),
            Stopover("Example B", at("10:03:00"), at("10:03:00"), b),
            Stopover("Example C", at("10:06:00"), null, c),
        ),
        tripId = "s1",
    )

    private fun millis(clock: String) = at(clock).toInstant().toEpochMilli()
    private fun sample(east: Double, speed: Float?, clock: String, accuracy: Float = 10f, north: Double = 0.0) =
        PositionSample(lat + north, 13.3 + east, accuracy, speed, millis(clock))

    private fun run(journey: Journey, vararg samples: Pair<String, PositionSample>): List<PositionFix> {
        var prev: PositionFix? = null
        return samples.map { (clock, sample) -> matchPosition(journey, sample, at(clock), prev).also { prev = it } }
    }

    @Test
    fun theRowStartsAgainWithASampleThatDoesNotQualify() {
        assertEquals(1, speedFixes(0, true))
        assertEquals(3, speedFixes(2, true))
        assertEquals(0, speedFixes(2, false))
    }

    @Test
    fun oneFastSampleAtTheStopIsNotOnBoard() {
        val journey = Journey(listOf(train()))
        // 09:58: standing, then one sample with 9 m/s 40 m off, standing again.
        val fixes = run(
            journey,
            "09:58:00" to sample(0.0002, 0f, "09:58:00"),
            "09:58:15" to sample(0.0006, 9f, "09:58:15"),
            "09:58:30" to sample(0.0002, 0.2f, "09:58:30"),
        )
        assertEquals(listOf(FixKind.AtBoarding, FixKind.AtBoarding, FixKind.AtBoarding), fixes.map { it.kind })
    }

    @Test
    fun evenThreeFastSamplesAtTheStopAreNotOnBoardBeforeTheDeparture() {
        val journey = Journey(listOf(train()))
        val fixes = run(
            journey,
            "09:57:00" to sample(0.0002, 0f, "09:57:00"),
            "09:57:15" to sample(0.0006, 8f, "09:57:15"),
            "09:57:30" to sample(0.0010, 8f, "09:57:30"),
            "09:57:45" to sample(0.0014, 8f, "09:57:45"),
            "09:58:00" to sample(0.0018, 8f, "09:58:00"),
        )
        assertEquals(List(5) { FixKind.AtBoarding }, fixes.map { it.kind })
    }

    @Test
    fun theLiveDepartureCountsNotTheTimetable() {
        // Planned 10:00, live 10:05: at 10:01 three fast samples at the stop still are a wait.
        val journey = Journey(listOf(train(live = "10:05:00")))
        val fixes = run(
            journey,
            "10:01:00" to sample(0.0002, 0f, "10:01:00"),
            "10:01:15" to sample(0.0006, 8f, "10:01:15"),
            "10:01:30" to sample(0.0010, 8f, "10:01:30"),
            "10:01:45" to sample(0.0014, 8f, "10:01:45"),
        )
        assertEquals(List(4) { FixKind.AtBoarding }, fixes.map { it.kind })
    }

    @Test
    fun vagueFastSamplesDoNotCount() {
        // The departure passed (the train is late without live times), samples of 80 m accuracy.
        val journey = Journey(listOf(train()))
        val fixes = run(
            journey,
            "10:00:30" to sample(0.0002, 0f, "10:00:30"),
            "10:00:45" to sample(0.0006, 8f, "10:00:45", accuracy = 80f),
            "10:01:00" to sample(0.0010, 8f, "10:01:00", accuracy = 80f),
            "10:01:15" to sample(0.0014, 8f, "10:01:15", accuracy = 80f),
        )
        assertEquals(List(4) { FixKind.AtBoarding }, fixes.map { it.kind })
    }

    @Test
    fun aSlowSampleInBetweenStartsTheRowAgain() {
        val journey = Journey(listOf(train()))
        val fixes = run(
            journey,
            "10:00:30" to sample(0.0002, 0f, "10:00:30"),
            "10:00:40" to sample(0.0006, 8f, "10:00:40"),
            "10:00:50" to sample(0.0010, 8f, "10:00:50"),
            "10:01:00" to sample(0.0010, 0.5f, "10:01:00"),
            "10:01:10" to sample(0.0014, 8f, "10:01:10"),
        )
        assertEquals(List(5) { FixKind.AtBoarding }, fixes.map { it.kind })
    }

    @Test
    fun threeFastAccurateSamplesAtTheStopOnceItLeavesAreOnBoard() {
        val journey = Journey(listOf(train()))
        val fixes = run(
            journey,
            "09:59:30" to sample(0.0002, 0f, "09:59:30"),
            "09:59:40" to sample(0.0004, 4f, "09:59:40"),
            "09:59:50" to sample(0.0010, 4f, "09:59:50"),
            "10:00:00" to sample(0.0016, 4f, "10:00:00"),
        )
        assertEquals(listOf(FixKind.AtBoarding, FixKind.AtBoarding, FixKind.AtBoarding, FixKind.OnRide), fixes.map { it.kind })
    }

    @Test
    fun aTrainThatLeavesIsOnBoardWithTheFirstSampleDownTheLine() {
        // Standing until 10:00:10, then 250 m down the line at 12 m/s: on board at once.
        val journey = Journey(listOf(train()))
        val fixes = run(
            journey,
            "10:00:10" to sample(0.0002, 0f, "10:00:10"),
            "10:00:30" to sample(0.0037, 12f, "10:00:30"),
        )
        assertEquals(listOf(FixKind.AtBoarding, FixKind.OnRide), fixes.map { it.kind })
        // A little early by its times as well (within half a minute of the departure).
        val early = run(
            journey,
            "09:59:20" to sample(0.0002, 0f, "09:59:20"),
            "09:59:40" to sample(0.0037, 12f, "09:59:40"),
        )
        assertEquals(FixKind.OnRide, early.last().kind)
    }

    @Test
    fun whoWaitedIsNotCarriedDownTheLineByOneSampleBeforeTheDeparture() {
        // 09:58:30, a minute and a half before the train: one sample 250 m down the line with a speed.
        val journey = Journey(listOf(train()))
        val fixes = run(
            journey,
            "09:58:15" to sample(0.0002, 0f, "09:58:15"),
            "09:58:30" to sample(0.0037, 9f, "09:58:30"),
            "09:58:45" to sample(0.0002, 0f, "09:58:45"),
        )
        assertNotEquals(FixKind.OnRide, fixes[1].kind)
        assertEquals(FixKind.AtBoarding, fixes[2].kind)
    }

    @Test
    fun whoWaitedAtTheStopDidNotBoardEarlier() {
        // Waiting at Example A; then the position jumps 400 m north of the line and comes back
        // toward the stop with the speed of a vehicle, sample after sample: still no ride.
        val journey = Journey(listOf(train()))
        val fixes = run(
            journey,
            "09:55:00" to sample(0.0002, 0f, "09:55:00"),
            "09:55:10" to sample(0.0, 9f, "09:55:10", north = 0.0045),
            "09:55:20" to sample(0.0, 9f, "09:55:20", north = 0.0037),
            "09:55:30" to sample(0.0, 9f, "09:55:30", north = 0.0029),
            "09:55:40" to sample(0.0, 9f, "09:55:40", north = 0.0021),
        )
        assertEquals(FixKind.AtBoarding, fixes[0].kind)
        fixes.drop(1).forEach { assertNotEquals(FixKind.OnBoardEarly, it.kind) }
    }

    @Test
    fun vagueSamplesTowardTheStopAreNotBoardedEarlier() {
        val journey = Journey(listOf(train()))
        val fixes = run(
            journey,
            "09:55:00" to sample(-0.060, 20f, "09:55:00", accuracy = 90f),
            "09:55:10" to sample(-0.057, 20f, "09:55:10", accuracy = 90f),
            "09:55:20" to sample(-0.054, 20f, "09:55:20", accuracy = 90f),
            "09:55:30" to sample(-0.051, 20f, "09:55:30", accuracy = 90f),
        )
        fixes.forEach { assertEquals(FixKind.Off, it.kind) }
    }

    @Test
    fun boardedEarlierStaysSoWithEverySampleAfter() {
        val journey = Journey(listOf(train()))
        val fixes = run(
            journey,
            "09:55:00" to sample(-0.060, 20f, "09:55:00"),
            "09:55:10" to sample(-0.057, 20f, "09:55:10"),
            "09:55:20" to sample(-0.054, 20f, "09:55:20"),
            "09:55:30" to sample(-0.051, 20f, "09:55:30"),
            "09:55:40" to sample(-0.048, 18f, "09:55:40", accuracy = 70f),
        )
        assertEquals(listOf(FixKind.Off, FixKind.Off, FixKind.Off, FixKind.OnBoardEarly, FixKind.OnBoardEarly), fixes.map { it.kind })
    }
}
