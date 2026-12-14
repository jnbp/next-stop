package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/** The pure rule of withoutOutrunTighter, with the levels given. Made-up stops only. */
class OutrunTighterTest {
    private val start: OffsetDateTime = OffsetDateTime.parse("2026-01-01T14:00:00+01:00")
    private fun at(minutes: Long) = start.plusMinutes(minutes)
    private val a = Stop("900000001", "Stop 1", 52.0, 13.0, null)
    private val b = Stop("900000002", "Stop 2", 52.0, 13.0, null)
    private fun journey(tag: String, leaves: Long, arrives: Long, cancelled: Boolean = false, line: String = "U$tag") = Journey(
        listOf(Leg(line, "subway", false, a.name, b.name, at(leaves), at(leaves), at(arrives), at(arrives), null, null, null, cancelled, fromPlace = a, toPlace = b, tripId = "t$tag")),
    )
    private val levels = HashMap<String, TransferComfort>()
    private fun level(journey: Journey, level: TransferComfort) = journey.also { levels[it.id] = level }
    private fun run(list: List<Journey>, keep: Set<String> = emptySet()) =
        withoutOutrunTighter(list, keep, levelOf = { levels.getValue(it.id) }, direct = { false })

    @Test
    fun atEveryLevelAJourneyGoesForOneNoTighter() {
        val relaxed = level(journey("r", 3, 39), TransferComfort.Relaxed)
        val knapp = level(journey("k", 3, 49), TransferComfort.Risky)
        val normalSlow = level(journey("n", 2, 50), TransferComfort.Normal)
        val sprint = level(journey("s", 3, 30), TransferComfort.VeryRisky)
        // r43: one rule for every level. The knapp one and the normal one go (the relaxed one leaves
        // no earlier, arrives earlier, is no tighter); the sprint one outruns both but never takes a
        // more relaxed one away.
        assertEquals(listOf(relaxed, sprint), run(listOf(relaxed, knapp, normalSlow, sprint)))
        // A relaxed one arriving later than another relaxed one of the same departure goes too.
        val relaxedSlow = level(journey("r2", 3, 45), TransferComfort.Relaxed)
        assertEquals(listOf(relaxed), run(listOf(relaxedSlow, relaxed)))
    }

    @Test
    fun departuresSecondsApartCountAsTheSame() {
        // r43: the walks of two searches to the same bus began some seconds apart.
        val knapp = level(journey("k", 3, 40).let { j -> Journey(j.legs.map { it.copy(departure = it.departure.minusSeconds(20)) }) }, TransferComfort.Risky)
        val sprint = level(journey("s", 3, 45), TransferComfort.VeryRisky)
        assertEquals(listOf(knapp), run(listOf(knapp, sprint)))
        // A whole minute earlier is earlier.
        val knappEarly = level(journey("k2", 2, 40), TransferComfort.Risky)
        assertEquals(listOf(knappEarly, sprint), run(listOf(knappEarly, sprint)))
    }

    @Test
    fun aJourneyThatCannotBeDoneIsNobodysRival() {
        val missed = level(journey("m", 3, 30), TransferComfort.VeryRisky)
        val sprint = level(journey("s", 3, 45), TransferComfort.VeryRisky)
        val list = listOf(missed, sprint)
        assertSame(list, withoutOutrunTighter(list, levelOf = { levels.getValue(it.id) }, direct = { false }, reachable = { it !== missed }))
    }

    @Test
    fun aSprintExtraGoesForAnotherExtraOrAKnappOne() {
        val knapp = level(journey("k", 5, 40), TransferComfort.Risky)
        val sprintSlower = level(journey("s1", 4, 41), TransferComfort.VeryRisky)
        val sprintEarlierStart = level(journey("s2", 4, 38), TransferComfort.VeryRisky)
        // 14:04 to 14:41 goes for the sprint 14:04 to 14:38; that one stays (it arrives before the knapp one).
        assertEquals(listOf(knapp, sprintEarlierStart), run(listOf(knapp, sprintSlower, sprintEarlierStart)))
        // A sprint one leaving earlier but arriving with a knapp one that leaves later: the knapp one is better.
        val sprintSame = level(journey("s3", 4, 40), TransferComfort.VeryRisky)
        assertEquals(listOf(knapp), run(listOf(knapp, sprintSame)))
    }

    @Test
    fun ofTwinsInTimeTheFirstOrTheMoreRelaxedStays() {
        val first = level(journey("1", 3, 40, line = "L1"), TransferComfort.Risky)
        val second = level(journey("2", 3, 40, line = "L1"), TransferComfort.Risky)
        assertEquals(listOf(first), run(listOf(first, second)))
        val sprint = level(journey("3", 3, 40), TransferComfort.VeryRisky)
        assertEquals(listOf(first), run(listOf(sprint, first)))
    }

    @Test
    fun twinsInTimeAndLevelOnOtherLinesBothStay() {
        val one = level(journey("1", 3, 40, line = "L1"), TransferComfort.Risky)
        val other = level(journey("2", 3, 40, line = "L2"), TransferComfort.Risky)
        val list = listOf(one, other)
        assertSame(list, run(list))
        // Still: a twin in time at a tighter level goes for a more relaxed one on other lines.
        val sprint = level(journey("3", 3, 40, line = "L3"), TransferComfort.VeryRisky)
        assertEquals(listOf(one, other), run(listOf(one, other, sprint)))
    }

    @Test
    fun keptCancelledAndUnbeatenStay() {
        val knapp = level(journey("k", 3, 49), TransferComfort.Risky)
        val cancelled = level(journey("c", 3, 39, cancelled = true), TransferComfort.Relaxed)
        val list = listOf(knapp, cancelled)
        assertSame(list, run(list))
        val relaxed = level(journey("r", 3, 39), TransferComfort.Relaxed)
        assertEquals(listOf(knapp, relaxed), run(listOf(knapp, relaxed), keep = setOf(knapp.id)))
        // One that leaves earlier does not outrun it, however early it arrives.
        val early = level(journey("e", 2, 30), TransferComfort.Relaxed)
        assertEquals(listOf(knapp, early), run(listOf(knapp, early)))
    }
}
