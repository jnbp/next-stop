package io.github.jnbp.nextstop.wear.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The level of each journey of the results (r42wear): its tightest change, as the phone's journeyComfort. */
class JourneyLevelTest {
    private val minute = 60_000L

    private fun ride(line: String, from: String, to: String, dep: Long, arr: Long, rating: ChangeRating? = null) =
        Leg(line, "subway", false, from, to, dep * minute, arr * minute, 0, 0, null, "Towards", false, changeRating = rating)

    private fun walk(from: String, to: String, dep: Long, arr: Long) =
        Leg(null, "walk", true, from, to, dep * minute, arr * minute, 0, 0, null, null, false)

    private fun twoRides(gap: Long, rating: ChangeRating? = null) = Journey(
        listOf(
            ride("U6", "U Stop A", "U Stop B", 1000, 1010),
            ride("U8", "U Stop B", "U Stop C", 1010 + gap, 1030, rating = rating),
        ),
        "two",
    )

    @Test
    fun aJourneyWithoutAChangeIsRelaxed() {
        val direct = Journey(listOf(walk("Somewhere", "U Stop A", 990, 1000), ride("U6", "U Stop A", "U Stop C", 1000, 1030)), "direct")
        assertEquals(TransferComfort.Relaxed, journeyLevel(direct))
    }

    @Test
    fun theEstimateRatesEachLevel() {
        // A change needs 3 minutes: 5 to spare relaxed, 1 normal, just its 3 minutes knapp, less sprint.
        assertEquals(TransferComfort.Relaxed, journeyLevel(twoRides(8)))
        assertEquals(TransferComfort.Normal, journeyLevel(twoRides(4)))
        assertEquals(TransferComfort.Risky, journeyLevel(twoRides(3)))
        assertEquals(TransferComfort.VeryRisky, journeyLevel(twoRides(0)))
    }

    @Test
    fun thePhonesRatingWins() {
        assertEquals(TransferComfort.Risky, journeyLevel(twoRides(8, ChangeRating.Risky)))
    }

    @Test
    fun theTightestChangeCounts() {
        val journey = Journey(
            listOf(
                ride("U6", "U Stop A", "U Stop B", 1000, 1010),
                ride("U8", "U Stop B", "U Stop C", 1020, 1030),
                ride("U2", "U Stop C", "U Stop D", 1030, 1040),
            ),
            "three",
        )
        assertEquals(TransferComfort.VeryRisky, journeyLevel(journey))
    }

    // r50: more changes than the journeys around need make a journey "Normal" at best.
    private fun rides(count: Int, dep: Long, token: String) = Journey(
        (0 until count).map { k -> ride("U$k", "U Stop $k", "U Stop ${k + 1}", dep + k * 20, dep + k * 20 + 10) },
        token,
    )

    @Test
    fun withMoreChangesThanNeededAJourneyIsNormalAtBest() {
        val list = withChangeCaps(listOf(rides(2, 1000, "one"), rides(3, 1010, "two"), rides(3, 1061, "late")))
        assertEquals(listOf(TransferComfort.Relaxed, TransferComfort.Normal, TransferComfort.Relaxed), list.map { journeyLevel(it) })
        // The filter of the levels agrees: at "relaxed" the one with two changes is left out.
        assertEquals(listOf("one", "late"), journeysWithin(list, TransferComfort.Relaxed).map { it.refreshToken })
        // Where every way needs five changes, the one with five can be relaxed; a single change is never too many.
        val many = withChangeCaps(listOf(rides(6, 1000, "five"), rides(8, 1005, "seven")))
        assertEquals(listOf(TransferComfort.Relaxed, TransferComfort.Normal), many.map { journeyLevel(it) })
        val direct = Journey(listOf(ride("U6", "U Stop A", "U Stop C", 1000, 1030)), "direct")
        assertEquals(TransferComfort.Relaxed, journeyLevel(withChangeCaps(listOf(direct, rides(2, 1000, "one")))[1]))
        // What the phone says of its own list is taken as it is (a journey alone is never capped here).
        assertEquals(TransferComfort.Normal, journeyLevel(rides(3, 1000, "sent").copy(moreChanges = true)))
        assertEquals(TransferComfort.Relaxed, journeyLevel(rides(3, 1000, "alone")))
    }

    @Test
    fun itAgreesWithTheFilterOfTheLevels() {
        // A journey shown at a level is never tagged tighter than it.
        val found = listOf(twoRides(8), twoRides(4), twoRides(3), twoRides(0))
        for (level in TransferComfort.entries) {
            journeysWithin(found, level).forEach { assertTrue(journeyLevel(it).ordinal <= level.ordinal) }
        }
    }
}
