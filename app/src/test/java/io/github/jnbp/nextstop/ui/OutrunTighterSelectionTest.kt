package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.Stop
import io.github.jnbp.nextstop.data.Tightness
import io.github.jnbp.nextstop.data.TransferComfort
import io.github.jnbp.nextstop.data.journeyChangesOf
import io.github.jnbp.nextstop.data.journeyComfort
import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r41: a knapp journey of 14:03 to 14:49 (bus, S-Bahn, 14 minutes of waiting, U-Bahn) showed at
 * "Knapp" beside one of the same departure arriving 14:39; and "+N" counted journeys that had
 * left already. Made-up stops only.
 */
class OutrunTighterSelectionTest {
    private val start: OffsetDateTime = OffsetDateTime.parse("2026-01-01T14:00:00+01:00")
    private fun at(minutes: Long) = start.plusMinutes(minutes)
    private fun stop(id: String, lat: Double) = Stop("90000000$id", "Stop $id", lat, 13.0, null)
    private fun ride(line: String, product: String, from: Stop, to: Stop, leaves: Long, arrives: Long) = Leg(
        line, product, false, from.name, to.name, at(leaves), at(leaves), at(arrives), at(arrives),
        null, null, null, false, fromPlace = from, toPlace = to, tripId = "$line-$leaves",
    )

    private val s1 = stop("1", 52.00)
    private val s2 = stop("2", 52.01)
    private val s3 = stop("3", 52.02)
    private val s4 = stop("4", 52.03)
    private val s5 = stop("5", 52.04)
    private val s9 = stop("9", 52.05)

    // Bus 14:03, S-Bahn 3 minutes after it (the knapp change), 14 minutes to wait, U-Bahn to 14:49.
    private val knapp1449 = Journey(
        listOf(ride("X1", "bus", s1, s2, 3, 10), ride("S9", "suburban", s2, s3, 13, 25), ride("U9", "subway", s3, s9, 39, 49)),
    )
    // The same bus, one change more but every change roomy: there at 14:39.
    private val roomy1439 = Journey(
        listOf(
            ride("X1", "bus", s1, s2, 3, 10), ride("S8", "suburban", s2, s4, 17, 22),
            ride("U8", "subway", s4, s5, 28, 31), ride("U7", "subway", s5, s9, 37, 39),
        ),
    )
    // A knapp one that is faster than every other: worth its risk.
    private val knapp1436 = Journey(
        listOf(ride("X1", "bus", s1, s2, 3, 10), ride("S7", "suburban", s2, s3, 13, 25), ride("U6", "subway", s3, s9, 29, 36)),
    )

    @Test
    fun theKnappLabelComesFromTheTightChangeNotFromTheWait() {
        val changes = journeyChangesOf(knapp1449)
        assertEquals(2, changes.size)
        assertTrue("bus to S-Bahn is the tight one: ${changes[0].tightness}", changes[0].tightness.ordinal >= Tightness.Risky.ordinal)
        assertEquals(Tightness.Comfortable, changes[1].tightness)
        assertEquals(TransferComfort.Risky, journeyComfort(knapp1449))
        assertTrue(journeyComfort(roomy1439).ordinal <= TransferComfort.Normal.ordinal)
    }

    @Test
    fun aKnappJourneyOutrunByOneOfTheSameDepartureGoes() {
        val shown = journeySelection(listOf(knapp1449, roomy1439), TransferComfort.Risky).shown!!
        assertEquals(listOf(roomy1439), shown)
        // Kept when it is the open one.
        assertEquals(listOf(knapp1449, roomy1439), journeySelection(listOf(knapp1449, roomy1439), TransferComfort.Risky, keep = setOf(knapp1449.id)).shown)
    }

    @Test
    fun aKnappJourneyFasterThanEveryOtherStays() {
        val shown = journeySelection(listOf(knapp1449, roomy1439, knapp1436), TransferComfort.Risky).shown!!
        assertTrue(knapp1436 in shown)
        // r44 rule 4: the roomy one has one change more and no less walking: no reason to show it beside the faster knapp one.
        assertFalse(roomy1439 in shown)
        assertFalse(knapp1449 in shown)
    }

    @Test
    fun plusNCountsNeitherJourneysThatLeftNorOutrunOnes() {
        // At "Normal": the knapp 14:36 is offered, the knapp 14:49 not (outrun by the roomy one).
        val all = listOf(knapp1449, roomy1439, knapp1436)
        val normal = journeySelection(all, TransferComfort.Normal)
        assertEquals(listOf(roomy1439), normal.shown)
        assertEquals(TransferComfort.Risky, normal.nextLevel)
        assertEquals(1, normal.nextCount)
        // Once 14:03 has passed it has left: nothing to add any more, though still loaded.
        assertEquals(1, journeySelection(all, TransferComfort.Normal, now = at(3)).nextCount)
        assertEquals(0, journeySelection(all, TransferComfort.Normal, now = at(4)).nextCount)
        assertEquals(TransferComfort.Risky, journeySelection(all, TransferComfort.Normal, now = at(4)).nextLevel)
    }

    @Test
    fun aKnappJourneyThatLeftLaterStillCounts() {
        // A second knapp one leaving 14:20: of the two only that one is still to come at 14:05.
        val later = Journey(
            listOf(ride("X2", "bus", s1, s2, 20, 27), ride("S6", "suburban", s2, s3, 30, 42), ride("U5", "subway", s3, s9, 46, 53)),
        )
        val all = listOf(roomy1439, knapp1436, later)
        assertEquals(2, journeySelection(all, TransferComfort.Normal).nextCount)
        assertEquals(1, journeySelection(all, TransferComfort.Normal, now = at(5)).nextCount)
    }
}
