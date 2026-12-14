package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertSame
import org.junit.Test

/** With a fixed level, a more relaxed journey shows only while it arrives close to the best one of that level. Made-up stops only. */
class RelaxedBufferTest {
    private val start: OffsetDateTime = OffsetDateTime.parse("2026-01-01T16:30:00+01:00")
    private fun at(minutes: Long) = start.plusMinutes(minutes)
    private fun stop(id: String) = Stop("90000000$id", "Stop $id", 52.0, 13.0, null)
    private fun ride(tag: String, from: String, to: String, leaves: Long, arrives: Long, trip: String = "t$tag$from", stayOnBoard: Boolean = false) = Leg(
        "U$tag", "subway", false, "Stop $from", "Stop $to", at(leaves), at(leaves), at(arrives), at(arrives),
        null, null, null, false, fromPlace = stop(from), toPlace = stop(to), tripId = trip, stayOnBoard = stayOnBoard,
    )

    // Two rides with a change, arriving at 16:30 + [arrives] minutes; [tag] tells the journeys apart.
    private fun journey(tag: String, arrives: Long) = Journey(
        listOf(ride(tag, "1", "5", arrives - 30, arrives - 15), ride(tag + "b", "5", "9", arrives - 10, arrives)),
    )

    private val knapp1701 = journey("1", 31)
    private val relaxed1711 = journey("2", 41)
    private val relaxed1720 = journey("3", 50)
    private val normal1725 = journey("4", 55)
    private val levels = mapOf(
        knapp1701.id to TransferComfort.Risky,
        relaxed1711.id to TransferComfort.Relaxed,
        relaxed1720.id to TransferComfort.Relaxed,
        normal1725.id to TransferComfort.Normal,
    )
    private val levelOf: (Journey) -> TransferComfort = { levels.getValue(it.id) }

    @Test
    fun aRelaxedJourneyWithinTenMinutesOfTheBestKnappOneStaysOneLaterGoes() {
        // r47: only a knapp journey that leaves no earlier counts (one the traveller can take
        // instead). The knapp one leaves 16:41 and arrives 17:01.
        val knapp = trip("k", 11, 31)
        val relaxed1711 = trip("a", 5, 41)
        val relaxed1720 = trip("b", 8, 50)
        val normal1725 = trip("c", 11, 55)
        // Leaving 16:45, after the knapp one: nothing of the level beats it from there on.
        val relaxedAfter = trip("d", 15, 60)
        val level = mapOf(knapp.id to TransferComfort.Risky, normal1725.id to TransferComfort.Normal)
        val all = listOf(knapp, relaxed1711, relaxed1720, normal1725, relaxedAfter)
        val shown = withinRelaxedBuffer(all, TransferComfort.Risky, 10, levelOf = { level[it.id] ?: TransferComfort.Relaxed })
        assertEquals(listOf(knapp, relaxed1711, relaxedAfter), shown)
    }

    @Test
    fun aJourneyOfTheLevelThatLeftBeforeHidesNothingLater() {
        // r47, Sprint chosen: Sprint journeys leaving 16:30 (arriving 17:05) and 17:30 (18:05);
        // knapp ones every 10 minutes from 16:40 to 17:20, arriving 30 minutes later. Before, the
        // Sprint one of 16:30 was "still under way" for all of them and every knapp one arriving
        // after 17:15 went: no column between 16:40 and 17:30. Now none of them goes.
        val sprint = listOf(trip("s1", 0, 35), trip("s2", 60, 95))
        val knapp = (1..5).map { trip("k$it", 10L * it, 10L * it + 30) }
        val level = (sprint.map { it.id to TransferComfort.VeryRisky } + knapp.map { it.id to TransferComfort.Risky }).toMap()
        val all = sprint + knapp
        assertSame(all, withinRelaxedBuffer(all, TransferComfort.VeryRisky, 10, levelOf = { level.getValue(it.id) }))
    }

    @Test
    fun withoutAJourneyAtTheChosenLevelAllRelaxedOnesShow() {
        val all = listOf(relaxed1711, relaxed1720, normal1725)
        assertSame(all, withinRelaxedBuffer(all, TransferComfort.Risky, 10, levelOf = levelOf))
    }

    @Test
    fun theOpenJourneyIsNeverHidden() {
        val all = listOf(knapp1701, relaxed1711, relaxed1720)
        assertEquals(all, withinRelaxedBuffer(all, TransferComfort.Risky, 10, keep = setOf(relaxed1720.id), levelOf = levelOf))
    }

    @Test
    fun zeroIsOffAndTheMostRelaxedLevelHasNothingMoreRelaxed() {
        val all = listOf(knapp1701, relaxed1711, relaxed1720)
        assertSame(all, withinRelaxedBuffer(all, TransferComfort.Risky, 0, levelOf = levelOf))
        assertSame(all, withinRelaxedBuffer(all, TransferComfort.Relaxed, 10, levelOf = levelOf))
    }

    @Test
    fun tighterJourneysAlwaysStayAndTheBufferCountsFromTheEarliestOfTheLevel() {
        // r47: all leave by 16:41; the knapp ones leave 16:41 (17:01) and 16:40 (17:15).
        val knapp1701 = trip("k", 11, 31)
        val relaxed1711 = trip("a", 5, 41)
        val relaxed1720 = trip("b", 8, 50)
        val sprint1740 = trip("s", 2, 70)
        val knapp1715 = trip("l", 10, 45)
        val all = listOf(knapp1701, relaxed1711, relaxed1720, sprint1740, knapp1715)
        val level = mapOf(knapp1701.id to TransferComfort.Risky, knapp1715.id to TransferComfort.Risky, sprint1740.id to TransferComfort.VeryRisky)
        val levelOf: (Journey) -> TransferComfort = { level[it.id] ?: TransferComfort.Relaxed }
        // 17:15 is knapp too, but the best knapp arrives 17:01: 17:20 is still too late at 10, fine at 20.
        assertEquals(listOf(knapp1701, relaxed1711, sprint1740, knapp1715), withinRelaxedBuffer(all, TransferComfort.Risky, 10, levelOf = levelOf))
        assertSame(all, withinRelaxedBuffer(all, TransferComfort.Risky, 20, levelOf = levelOf))
    }

    @Test
    fun directJourneysAreNeverHiddenStayingOnBoardIncluded() {
        // Both arrive 17:30, far beyond 17:01 + 10, and count as relaxed: no change, so they stay.
        // r47: they leave 16:20, before the knapp one of 16:31, so it would count for them.
        val direct1730 = Journey(listOf(ride("7", "1", "9", -10, 60)))
        val onBoard1730 = Journey(listOf(ride("8", "1", "5", -10, 45, trip = "x"), ride("8", "5", "9", 45, 60, trip = "x", stayOnBoard = true)))
        val relaxed1720 = trip("r", 0, 50)
        val all = listOf(knapp1701, relaxed1720, direct1730, onBoard1730)
        val withDirect = levels + (direct1730.id to TransferComfort.Relaxed) + (onBoard1730.id to TransferComfort.Relaxed) + (relaxed1720.id to TransferComfort.Relaxed)
        assertEquals(listOf(knapp1701, direct1730, onBoard1730), withinRelaxedBuffer(all, TransferComfort.Risky, 10, levelOf = { withDirect.getValue(it.id) }))
    }

    @Test
    fun aJourneyOfTheLevelHoursEarlierHidesNoneOfTheLaterOnes() {
        // Hours of pages leafed through (r40): the knapp journey of 17:01 counts for those under
        // way around it, not for the relaxed and normal ones of the afternoon after, which have no
        // knapp one beside them and all stay (before, only the direct ones of the level stayed).
        val relaxed2011 = journey("7", 221)
        val normal2020 = journey("8", 230)
        val later = levels + (relaxed2011.id to TransferComfort.Relaxed) + (normal2020.id to TransferComfort.Normal)
        val all = listOf(knapp1701, relaxed1711, relaxed1720, relaxed2011, normal2020)
        // r47: 17:20 leaves after the knapp one (16:50, it 16:31) and stays as well.
        assertEquals(listOf(knapp1701, relaxed1711, relaxed1720, relaxed2011, normal2020), withinRelaxedBuffer(all, TransferComfort.Risky, 10, levelOf = { later.getValue(it.id) }))
        // A knapp one in the afternoon counts there again: 20:20 is more than 10 minutes after
        // 20:05 (r47: it leaves 19:50 with the 20:20 one; the 20:11 one left before it and stays).
        val knapp2005 = trip("9", 200, 215)
        val withKnapp = later + (knapp2005.id to TransferComfort.Risky)
        assertEquals(
            listOf(knapp1701, relaxed1711, relaxed1720, knapp2005, relaxed2011),
            withinRelaxedBuffer(all + knapp2005, TransferComfort.Risky, 10, levelOf = { withKnapp.getValue(it.id) }).sortedBy { it.arrival },
        )
    }

    // A journey with a change, leaving [leaves] and arriving [arrives] minutes after 16:30.
    private fun trip(tag: String, leaves: Long, arrives: Long) = Journey(
        listOf(ride(tag, "1", "5", leaves, leaves + 20), ride(tag + "b", "5", "9", leaves + 24, arrives)),
    )

    @Test
    fun aJourneyOfTheLevelThatHasLeftHidesNothingSoTheOpeningStaysAsItIs() {
        // r42, Sprint chosen: the first page has a knapp journey leaving 16:41 and arriving 17:29
        // and three relaxed ones leaving with it, arriving 17:36, 17:38 and 17:41. No Sprint
        // journey: all show. Seconds later the page of earlier journeys loaded up front brings a
        // Sprint journey that left at 16:28, before the search (now 16:35), arriving 17:24:
        // it took every relaxed one away (17:36 is more than 10 minutes after 17:24).
        val knapp = trip("1", 11, 59)
        val relaxed = listOf(trip("2", 11, 66), trip("3", 11, 68), trip("4", 11, 71))
        val gone = trip("5", -2, 54)
        val now = at(5)
        val level = (listOf(knapp.id to TransferComfort.Risky, gone.id to TransferComfort.VeryRisky) + relaxed.map { it.id to TransferComfort.Relaxed }).toMap()
        val levelOf: (Journey) -> TransferComfort = { level.getValue(it.id) }
        val first = listOf(knapp) + relaxed
        val opening = withinRelaxedBuffer(first, TransferComfort.VeryRisky, 10, levelOf = levelOf, now = now)
        assertEquals(first, opening)
        val afterPage = withinRelaxedBuffer(listOf(gone) + first, TransferComfort.VeryRisky, 10, levelOf = levelOf, now = now)
        assertEquals(listOf(gone) + first, afterPage)
        // Without the clock it does not count either (r47): it leaves before them.
        assertEquals(listOf(gone) + first, withinRelaxedBuffer(listOf(gone) + first, TransferComfort.VeryRisky, 10, levelOf = levelOf))
        // A Sprint journey still to come leaving with them and arriving 17:24 does count: 17:36
        // and later go then (r47: one leaving 16:36, before them, does not).
        val before = trip("7", 6, 54)
        val withBefore = level + (before.id to TransferComfort.VeryRisky)
        assertEquals(listOf(before) + first, withinRelaxedBuffer(listOf(before) + first, TransferComfort.VeryRisky, 10, levelOf = { withBefore.getValue(it.id) }, now = now))
        val coming = trip("6", 11, 54)
        val withComing = level + (coming.id to TransferComfort.VeryRisky)
        assertEquals(listOf(coming, knapp), withinRelaxedBuffer(listOf(coming) + first, TransferComfort.VeryRisky, 10, levelOf = { withComing.getValue(it.id) }, now = now))
    }

    @Test
    fun theSettingTakesEveryMinuteFromZeroToSixty() {
        assertEquals(7, relaxedBufferOf(7))
        assertEquals(0, relaxedBufferOf(0))
        assertEquals(37, relaxedBufferOf(37))
        assertEquals(60, relaxedBufferOf(60))
        assertEquals(60, relaxedBufferOf(90))
        assertEquals(0, relaxedBufferOf(-5))
    }

    @Test
    fun theExampleOfTheSettingFollowsTheFilter() {
        // 17:07, 17:11 and 17:20 against the best at 17:01, as the setting draws them.
        assertEquals(listOf(true, false, false), listOf(6, 10, 19).map { relaxedShown(it, 6) })
        assertEquals(listOf(true, true, false), listOf(6, 10, 19).map { relaxedShown(it, 10) })
        assertEquals(listOf(true, true, true), listOf(6, 10, 19).map { relaxedShown(it, 0) })
        assertEquals(listOf(true, true, true), listOf(6, 10, 19).map { relaxedShown(it, 19) })
    }

    @Test
    fun resetShowsOnlyAwayFromTheDefault() {
        assertFalse(relaxedBufferResetShown(RELAXED_BUFFER_DEFAULT_MINUTES))
        assertTrue(relaxedBufferResetShown(0))
        assertTrue(relaxedBufferResetShown(25))
        assertTrue(relaxedBufferResetShown(RELAXED_BUFFER_MAX_MINUTES))
    }
}
