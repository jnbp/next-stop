package io.github.jnbp.nextstop.data

import io.github.jnbp.nextstop.ui.withTighterJourneys
import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The same bus and the same train, changed at one of two stops: one journey offering the other
 * change point. Made-up stops only.
 */
class AltChangesTest {
    private val start: OffsetDateTime = OffsetDateTime.parse("2026-01-01T19:00:00+01:00")
    private fun at(minutes: Long) = start.plusMinutes(minutes)
    private fun stop(id: String, north: Double) = Stop("90000000$id", "Stop $id", 52.0 + north, 13.0, null)
    private val stops = mapOf("1" to stop("1", 0.0), "2" to stop("2", 0.01), "3" to stop("3", 0.02), "4" to stop("4", 0.05))
    private fun ride(line: String, product: String, from: String, to: String, leaves: Long, arrives: Long, trip: String) = Leg(
        line, product, false, "Stop $from", "Stop $to", at(leaves), at(leaves), at(arrives), at(arrives),
        null, null, null, false, fromPlace = stops.getValue(from), toPlace = stops.getValue(to), tripId = trip,
    )

    // Bus 1 → 2 (19:10) → 3 (19:11); the train 2 (19:14) → 3 (19:16) → 4 (19:25).
    private val atTwo = Journey(listOf(ride("X1", "bus", "1", "2", 0, 10, "bus"), ride("U5", "subway", "2", "4", 14, 25, "train")))
    private val atThree = Journey(listOf(ride("X1", "bus", "1", "3", 0, 11, "bus"), ride("U5", "subway", "3", "4", 16, 25, "train")))

    @Test
    fun theSameRidesChangedElsewhereAreOneJourney() {
        assertTrue(sameRidesOtherChange(atTwo, atThree))
        val merged = withAltChanges(listOf(atTwo, atThree))
        assertEquals(1, merged.size)
        // More time to spare at stop 3 (5 minutes against 4): that change stays, stop 2 is offered.
        assertEquals(journeyKey(atThree), journeyKey(merged.single()))
        val alt = merged.single().altChanges.single()
        assertEquals("Stop 2", alt.at)
        assertEquals(0, alt.changeIndex)
        assertEquals(journeyKey(atTwo), journeyKey(alt.journey))
    }

    @Test
    fun anotherTrainOrAnotherArrivalStaysApart() {
        val laterTrain = Journey(listOf(ride("X1", "bus", "1", "3", 0, 11, "bus"), ride("U5", "subway", "3", "4", 21, 30, "train2")))
        assertFalse(sameRidesOtherChange(atTwo, laterTrain))
        val otherLine = Journey(listOf(ride("X1", "bus", "1", "3", 0, 11, "bus"), ride("U6", "subway", "3", "4", 16, 25, "other")))
        assertFalse(sameRidesOtherChange(atTwo, otherLine))
        assertFalse(sameRidesOtherChange(atTwo, atTwo.copy()))
        assertEquals(2, withAltChanges(listOf(atTwo, laterTrain)).size)
    }

    @Test
    fun switchingKeepsTheOtherOnOfferAndSticks() {
        val merged = withAltChanges(listOf(atTwo, atThree)).single()
        val switched = switchToAltChange(merged, merged.altChanges.single())
        assertEquals(journeyKey(atTwo), journeyKey(switched))
        assertEquals("Stop 3", switched.altChanges.single().at)
        // A later page with the better change again keeps the variant the user picked.
        val again = withAltChanges(listOf(switched, atThree))
        assertEquals(listOf(journeyKey(atTwo)), again.map { journeyKey(it) })
    }

    @Test
    fun pagesMergeTheTwins() {
        val shown = mergeSearchPages(emptyList(), listOf(atTwo))
        val both = mergeSearchPages(shown, listOf(atThree))
        assertEquals(1, both.size)
        assertEquals(1, both.single().altChanges.size)
    }

    @Test
    fun theShownTwinStaysAndOffersTheBetterOne() {
        // Stop 2 is shown first; the better change at stop 3 comes with a later page.
        val shown = mergeSearchPages(emptyList(), listOf(atTwo))
        val both = mergeSearchPages(shown, listOf(atThree))
        assertEquals(listOf(journeyKey(atTwo)), both.map { journeyKey(it) })
        assertEquals("Stop 3", both.single().altChanges.single().at)
        // Without anything shown the better change leads.
        assertEquals(listOf(journeyKey(atThree)), withAltChanges(listOf(atTwo, atThree), emptySet()).map { journeyKey(it) })
        assertEquals(listOf(journeyKey(atTwo)), withAltChanges(listOf(atTwo, atThree), setOf(journeyKey(atTwo))).map { journeyKey(it) })
    }

    // As the app makes a tighter change (see TightJourneys.kt): the bus of the search, then a train found from its stop.
    private fun appMade(journey: Journey, line: String = "U5", product: String = "subway") = spliceJourney(Journey(listOf(journey.legs[0], ride(line, product, "4", "4", 60, 70, "later"))), 1, Journey(listOf(journey.legs[1])))

    @Test
    fun aTwinTheAppMadeIsTheSameTrip() {
        val made = appMade(atTwo)
        assertTrue(made.split != null)
        assertTrue(sameRidesOtherChange(made, atThree))
        // Joined as the chart does it: one column, the easier change (stop 3) on it, the other on offer.
        for (list in listOf(withTighterJourneys(listOf(atThree), listOf(made)), withTighterJourneys(listOf(made), listOf(atThree)), withTighterJourneys(emptyList(), listOf(made, appMade(atThree))))) {
            assertEquals(listOf(journeyKey(atThree)), list.map { journeyKey(it) })
            assertEquals(listOf("Stop 2"), list.single().altChanges.map { it.at })
            // Found once more it is no new journey.
            assertTrue(withTighterJourneys(list, listOf(made)) === list)
        }
        // The rest the user swapped is a choice of its own.
        assertFalse(sameRidesOtherChange(made.copy(userSwap = true), atThree))
    }

    @Test
    fun anotherRunOfTheSameLinesIsAnotherTrip() {
        val laterTrain = Journey(listOf(ride("X1", "bus", "1", "3", 0, 11, "bus"), ride("U5", "subway", "3", "4", 21, 30, "train2")))
        assertEquals(2, withTighterJourneys(listOf(laterTrain), listOf(appMade(atTwo))).size)
        val laterBus = Journey(listOf(ride("X1", "bus", "1", "3", 3, 14, "bus2"), ride("U5", "subway", "3", "4", 16, 25, "train")))
        assertEquals(2, withTighterJourneys(listOf(laterBus), listOf(appMade(atTwo))).size)
    }

    @Test
    fun aPickedOrShownTwinNeverTakesAMoreRelaxedOneOffTheChart() {
        // No minute at stop 2, nine at stop 3: another level.
        val tight = appMade(Journey(listOf(ride("X1", "bus", "1", "2", 0, 10, "bus"), ride("U5", "subway", "2", "4", 10, 25, "train"))))
        val easy = Journey(listOf(ride("X1", "bus", "1", "3", 0, 11, "bus"), ride("U5", "subway", "3", "4", 20, 25, "train")))
        assertEquals(listOf(journeyKey(easy)), withTighterJourneys(listOf(tight), listOf(easy)).map { journeyKey(it) })
        assertEquals(2, withTighterJourneys(listOf(tight), listOf(easy), keep = setOf(tight.id)).size)
        assertEquals(2, mergeSearchPages(listOf(tight), listOf(easy)).size)
        // Picked and no worse: it stays the shown one.
        assertEquals(listOf(journeyKey(easy)), withTighterJourneys(listOf(easy), listOf(tight), keep = setOf(easy.id)).map { journeyKey(it) })
    }

    @Test
    fun theSecondsOfOneSourceDoNotMakeAnotherTrip() {
        val otherSource = Journey(
            atTwo.legs.map { leg ->
                leg.copy(tripId = "x" + leg.tripId, plannedDeparture = leg.plannedDeparture!!.plusSeconds(30), plannedArrival = leg.plannedArrival!!.plusSeconds(30))
            },
        )
        assertTrue(sameRidesOtherChange(otherSource, atThree))
        assertEquals(1, withAltChanges(listOf(otherSource, atThree)).size)
    }

    @Test
    fun theUBahnAndTheTramWithTwoLevelsAreOneJourney() {
        // One U9 and one M13: changed at one stop with four minutes ("Normal"), at another with none ("Sprint").
        val easy = Journey(listOf(ride("U9", "subway", "1", "2", 0, 10, "u9"), ride("M13", "tram", "2", "4", 14, 30, "m13")))
        val none = Journey(listOf(ride("U9", "subway", "1", "3", 0, 12, "u9"), ride("M13", "tram", "3", "4", 12, 30, "m13")))
        // Whether the search or the app found either of them, and whichever came first.
        for (tight in listOf(none, appMade(none, "M13", "tram"))) {
            for (list in listOf(withTighterJourneys(listOf(easy), listOf(tight)), withTighterJourneys(listOf(tight), listOf(easy)), withAltChanges(listOf(tight, easy)))) {
                assertEquals(listOf(journeyKey(easy)), list.map { journeyKey(it) })
                assertEquals(listOf("Stop 3"), list.single().altChanges.map { it.at })
            }
        }
    }
}
