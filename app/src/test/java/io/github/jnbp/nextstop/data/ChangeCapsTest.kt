package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r50, the owner's rule: a journey with more changes than the journeys around it need is
 * "Normal" at best; with as many as the fewest it can be relaxed (see ChangeCaps.kt). Made-up
 * stops; every change here has 10 minutes (relaxed by the station rule).
 */
class ChangeCapsTest {
    private val start: OffsetDateTime = OffsetDateTime.parse("2026-01-05T10:00:00+01:00")
    private fun at(minutes: Long) = start.plusMinutes(minutes)
    private fun stop(n: Int) = Stop("9000003%02d".format(n), "Halt $n", 52.0 + n * 0.01, 13.0, null)

    /** A journey of [rides] rides of 10 minutes with 10 minutes at each change, leaving [leaves] minutes after 10:00; [tag] keeps its trips apart. */
    private fun journey(leaves: Long, rides: Int, tag: String, cancelled: Boolean = false, sameTrip: Boolean = false, gap: Long = 10) = Journey(
        (0 until rides).map { k ->
            val from = leaves + k * (10 + gap)
            Leg(
                "L$tag$k", "subway", false, stop(k).name, stop(k + 1).name, at(from), at(from), at(from + 10), at(from + 10), null, null, null, cancelled,
                fromPlace = stop(k), toPlace = stop(k + 1), tripId = if (sameTrip) "trip-$tag" else "trip-$tag-$k",
            )
        },
    )

    @Test
    fun withAsManyChangesAsTheFewestAJourneyCanBeRelaxed() {
        // Every way needs at least five changes, most need seven.
        val five = journey(0, 6, "a")
        val seven = journey(5, 8, "b")
        val sevenLater = journey(30, 8, "c")
        withChangeCaps(listOf(five, seven, sevenLater))
        assertFalse(journeyMoreChanges(five))
        assertEquals(TransferComfort.Relaxed, journeyComfort(five))
        assertTrue(journeyMoreChanges(seven))
        assertEquals(TransferComfort.Normal, journeyComfort(seven))
        assertEquals(TransferComfort.Normal, journeyComfort(sevenLater))
        // Each change keeps its own rating.
        assertTrue(journeyChangeRatings(seven).all { it == Tightness.Comfortable })
        assertEquals(Tightness.Comfortable, tightestChange(seven))
    }

    @Test
    fun ofOneAndTwoChangesSideBySideTheOneWithTwoIsNormalAtBest() {
        val one = journey(0, 2, "a")
        val two = journey(10, 3, "b")
        withChangeCaps(listOf(one, two))
        assertEquals(TransferComfort.Relaxed, journeyComfort(one))
        assertEquals(TransferComfort.Normal, journeyComfort(two))
        // A copy of the journey (the same legs) has the level of its list too.
        assertEquals(TransferComfort.Normal, journeyComfort(two.copy(foundLevel = TransferComfort.Relaxed)))
        // A tighter level is not touched by the cap: only relaxed becomes normal.
        val twoTight = journey(12, 3, "c", gap = 3)
        withChangeCaps(listOf(one, twoTight))
        assertEquals(TransferComfort.Risky, journeyComfort(twoTight))
    }

    @Test
    fun onlyJourneysWithinAnHourThatCanBeDoneCount() {
        val one = journey(0, 2, "a")
        val twoSoon = journey(60, 3, "b")
        val twoLate = journey(61, 3, "c")
        withChangeCaps(listOf(one, twoSoon, twoLate))
        assertTrue(journeyMoreChanges(twoSoon))
        // 61 minutes after the only journey with one change: the two around it need two as well.
        assertFalse(journeyMoreChanges(twoLate))
        // A cancelled journey is no alternative.
        val oneCancelled = journey(0, 2, "d", cancelled = true)
        val two = journey(10, 3, "e")
        withChangeCaps(listOf(oneCancelled, two))
        assertFalse(journeyMoreChanges(two))
        // None within the hour that can be done: the fewest of the whole list.
        assertEquals(listOf(false, true), moreChangesThanNeeded(intArrayOf(1, 2), longArrayOf(0, 7200), booleanArrayOf(true, false)).toList())
        assertEquals(listOf(false, false), moreChangesThanNeeded(intArrayOf(1, 2), longArrayOf(0, 7200), booleanArrayOf(false, false)).toList())
    }

    @Test
    fun aSingleChangeIsNeverTooManyAndStayingOnBoardIsNone() {
        val direct = journey(0, 1, "a")
        val one = journey(5, 2, "b")
        // Two rides of one trip: staying on board, no change.
        val seated = journey(10, 2, "c", sameTrip = true)
        val two = journey(15, 3, "d")
        withChangeCaps(listOf(direct, one, seated, two))
        assertFalse(journeyMoreChanges(one))
        assertFalse(journeyMoreChanges(seated))
        assertEquals(TransferComfort.Relaxed, journeyComfort(one))
        assertTrue(journeyMoreChanges(two))
    }

    @Test
    fun outsideASearchAJourneyKeepsWhatItHadAndTheSameListGivesTheSameAnswer() {
        val one = journey(0, 2, "a")
        val two = journey(10, 3, "b")
        val list = listOf(one, two)
        withChangeCaps(list)
        // A list of one (the followed trip alone) changes nothing.
        withChangeCaps(listOf(two))
        assertTrue(journeyMoreChanges(two))
        withChangeCaps(list)
        assertTrue(journeyMoreChanges(two))
        // The journey alone, never seen in a list: no cap.
        assertFalse(journeyMoreChanges(journey(200, 3, "z")))
        // Journeys stay the very objects, equal to themselves: nothing of a Journey changes.
        assertTrue(withChangeCaps(list) === list)
    }

    /** [journey] as fresh live data brings it: a new object, its first ride [late] minutes late (the planned times stay). */
    private fun refreshed(journey: Journey, late: Long = 1) = Journey(
        journey.legs.mapIndexed { k, leg -> if (k == 0) leg.copy(departure = leg.departure.plusMinutes(late)) else leg },
    )

    @Test
    fun aJourneyRatedAnewOrOpenedAloneKeepsTheLevelOfItsList() {
        ChangeCapMemory.clear()
        val one = journey(300, 2, "m")
        val two = journey(310, 3, "n")
        withChangeCaps(listOf(one, two))
        assertEquals(TransferComfort.Normal, journeyComfort(two))
        // Fresh live data for the journey alone (the details, the followed trip): a new object,
        // rated anew, never seen in a list. The same level as in the chart.
        val alone = refreshed(two)
        assertFalse(alone === two)
        assertTrue(journeyMoreChanges(alone))
        assertEquals(TransferComfort.Normal, journeyComfort(alone))
        // Opened on its own page (a list of one) it stays so.
        withChangeCaps(listOf(alone))
        assertEquals(TransferComfort.Normal, journeyComfort(alone))
        // Every journey rated again (the cache dropped, as with other rating settings): still the level of its list.
        ChangeRatings.clear()
        assertEquals(TransferComfort.Normal, journeyComfort(two))
        assertEquals(TransferComfort.Normal, journeyComfort(refreshed(two, late = 2)))
        // Each change keeps its own rating, and a journey with one change is never capped.
        assertEquals(Tightness.Comfortable, tightestChange(alone))
        assertEquals(TransferComfort.Relaxed, journeyComfort(refreshed(one)))
        // Its list says otherwise now (the journey with one change is gone): forgotten, for the copies to come too.
        withChangeCaps(listOf(two, journey(320, 3, "o")))
        assertEquals(TransferComfort.Relaxed, journeyComfort(two))
        assertEquals(TransferComfort.Relaxed, journeyComfort(refreshed(two, late = 3)))
        // A journey no list has seen has no cap.
        assertEquals(TransferComfort.Relaxed, journeyComfort(journey(400, 3, "p")))
    }
}
