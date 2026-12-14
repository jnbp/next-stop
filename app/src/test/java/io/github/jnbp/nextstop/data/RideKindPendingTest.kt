package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * rv108: a long-distance search showed a train as "ICE" first and as "RJ 172" a few seconds
 * later, when HAFAS had named the run (#271). The first answer never shows a kind that may jump:
 * a kind made up from the mode is none, and while HAFAS is asked the train shows its number
 * alone; the answer refines it in place. Neutral examples in the shapes Transitous sends.
 */
class RideKindPendingTest {
    private val planned: OffsetDateTime = OffsetDateTime.parse("2026-12-11T10:08:00+01:00")
    private val leipzig = Stop("tr:de-DELFI_leipzig", "Leipzig Hbf", 51.3455, 12.3821, null)
    private val erfurt = Stop("tr:de-DELFI_erfurt", "Erfurt Hbf", 50.9725, 11.0380, null)
    private val tripId = "tr:20261211_10:08_de-DELFI_172"

    private fun ride(line: String?, product: String = "express") = Leg(
        line = line, product = product, walking = false, from = leipzig.name, to = erfurt.name,
        departure = planned, plannedDeparture = planned, arrival = planned.plusMinutes(43), plannedArrival = planned.plusMinutes(43),
        departurePlatform = "11", arrivalPlatform = null, direction = "Frankfurt(Main)Hbf", cancelled = false,
        fromPlace = leipzig, toPlace = erfurt, tripId = tripId, providerColor = 0xFFEC0016.toInt(), providerTextColor = -1,
    )

    private fun journey(line: String?) = Journey(listOf(ride(line)))

    private fun hafas(line: String) = Departure(
        line = line, product = "express", direction = "Frankfurt(Main)Hbf", time = planned, plannedTime = planned,
        delaySeconds = 0, platform = "11", cancelled = false, tripId = "1|172|0|86|11122026",
    )

    @Before
    fun clean() = RideKindFixes.clear()

    @After
    fun cleanAfter() = RideKindFixes.clear()

    /** The leg of a /plan answer: mode, routeShortName, tripShortName, displayName, category, routeLongName, agencyName. */
    private fun motis(mode: String, route: String?, trip: String?, display: String?, agency: String?, category: String? = null) =
        composeLineName(mode, route, trip, display, category, null, agency)

    @Test
    fun aKindIsNeverMadeUpFromTheMode() {
        // Only the product class (HIGHSPEED_RAIL) and the operator: the train number alone, never "ICE".
        assertEquals("172", motis("HIGHSPEED_RAIL", "27", "172", "172", "DB Fernverkehr AG"))
        assertEquals("172", motis("HIGHSPEED_RAIL", "", "172", "", null))
        assertEquals("2433", motis("LONG_DISTANCE", "", "2433", null, "DB Fernverkehr AG"))
        // Where a field names the kind, the best name of the first answer wins.
        assertEquals("RJ 172", motis("HIGHSPEED_RAIL", "27", "172", "RJ 172", "DB Fernverkehr AG"))
        assertEquals("EC 178", motis("LONG_DISTANCE", "EC", "178", "EC 178", "DB Fernverkehr AG"))
        assertEquals("NJ 456", motis("NIGHT_RAIL", "", "456", "NJ 456", "ÖBB"))
        assertEquals("FLX 1234", motis("LONG_DISTANCE", "", "1234", "FLX 1234", "FlixTrain"))
        assertEquals("FLX 1234", motis("LONG_DISTANCE", "", "1234", "1234", "FlixTrain"))
        assertEquals("ICE 314", motis("HIGHSPEED_RAIL", "79", "ICE 314", "ICE 314", "DB Fernverkehr AG"))
        assertEquals("IC 2433", motis("LONG_DISTANCE", null, "2433", null, null, category = "IC"))
        // Regional trains and coaches as before: their line, the FlixBus by its code.
        assertEquals("RE 1", motis("REGIONAL_RAIL", "1", "3809", null, "DB Regio", category = "RE"))
        assertEquals("FlixBus N1334", motis("COACH", "N1334", "", "N1334", "FlixBus"))
    }

    @Test
    fun aBareTrainNumberIsAskedForItsKind() {
        assertTrue(wantsKindCheck(ride("172")))
        assertFalse(wantsKindCheck(ride("172", product = "bus")))
        assertTrue(hafasNameWins("172", "RJ 172"))
        assertFalse(hafasNameWins("172", "RJ 173"))
        assertEquals("RJ 172", matchingRun("172", planned, listOf(hafas("RJ 172")))?.line)
    }

    @Test
    fun whileAskedTheTrainShowsItsNumberAlone() {
        val first = withPendingKinds(journey("ICE 172")) { it == tripId }
        assertEquals("172", first.legs[0].line)
        assertEquals("ICE 172", first.legs[0].timetableLine)
        assertTrue(isPendingKindLeg(first.legs[0]))
        // The journey keeps its id while it waits.
        assertEquals(journey("ICE 172").id, first.id)
        // Nothing asked: the same journey.
        val calm = journey("ICE 172")
        assertSame(calm, withPendingKinds(calm) { false })
        // Never on a train without a number, nor twice.
        assertSame(first, withPendingKinds(first) { true })
    }

    /** The regression: the shown names of one ride from the first answer to HAFAS's never jump from one kind to another. */
    @Test
    fun theAnswerRefinesWithoutACategoryJump() {
        assertTrue(RideKindFixes.claim(tripId))
        val shown = withPendingKinds(journey("ICE 172")) { RideKindFixes.isPending(it) }
        val names = mutableListOf(shown.legs[0].line)
        // HAFAS names the run "RJ 172": taken in place, with the train's own colour.
        RideKindFixes.put(tripId, kindFixOf("ICE 172", hafas("RJ 172"))!!)
        val before = RideKindFixes.version.value
        RideKindFixes.release(tripId)
        assertTrue(RideKindFixes.version.value > before)
        val fixed = withKnownKinds(shown)
        names += fixed.legs[0].line
        assertEquals(listOf("172", "RJ 172"), names)
        assertNull(fixed.legs[0].providerColor)
        assertEquals(shown.id, fixed.id)
        // No kind ever shown before the right one.
        assertEquals(1, names.mapNotNull { it?.let(::lineKind) }.distinct().size)
    }

    @Test
    fun aConfirmedOrFailedLookupGivesTheTimetableNameBack() {
        assertTrue(RideKindFixes.claim(tripId))
        val shown = withPendingKinds(journey("ICE 172")) { RideKindFixes.isPending(it) }
        // Still asked: stays neutral.
        assertSame(shown, withKnownKinds(shown))
        RideKindFixes.markChecked(tripId)
        RideKindFixes.release(tripId)
        val settled = withKnownKinds(shown)
        assertEquals("ICE 172", settled.legs[0].line)
        assertNull(settled.legs[0].timetableLine)
        assertEquals(shown.id, settled.id)
        assertSame(settled, withKnownKinds(settled))
    }

    @Test
    fun aRestoredTripNeverKeepsTheNumberAlone() {
        val known = withPendingKinds(journey("ICE 172")) { true }
        val fresh = journey("ICE 172")
        assertSame(fresh, keptKinds(fresh, known))
    }

    /** rv108 review: a followed trip refreshed again and again never flickers to its number alone on each new lookup. */
    @Test
    fun aRunAskedAgainKeepsTheNameItShows() {
        assertTrue(RideKindFixes.claim(tripId))
        assertTrue(RideKindFixes.isPending(tripId))
        // The lookup failed (no answer, no fix): asked again on the next refresh.
        RideKindFixes.release(tripId)
        assertTrue(RideKindFixes.wanted(tripId))
        assertTrue(RideKindFixes.claim(tripId))
        assertFalse(RideKindFixes.isPending(tripId))
        val calm = journey("ICE 172")
        assertSame(calm, withPendingKinds(calm) { RideKindFixes.isPending(it) })
        // A list that still showed the number from the first lookup takes the timetable's name now.
        val waiting = withPendingKinds(journey("ICE 172")) { true }
        assertEquals("ICE 172", withKnownKinds(waiting).legs[0].line)
        RideKindFixes.release(tripId)
    }

    /** rv108 review: a trip kept (followed, saved, the last search) while its kind was asked for keeps the timetable's name. */
    @Test
    fun aKeptTripNeverStoresTheNumberAlone() {
        val waiting = withPendingKinds(journey("ICE 172")) { true }
        val restored = keptJourneyOf(keptJourneyJson(waiting))!!
        assertEquals("ICE 172", restored.legs[0].line)
        assertNull(restored.legs[0].timetableLine)
        assertEquals(waiting.id, restored.id)
        // A name HAFAS gave stays kept with its timetable's name.
        val fixed = withKindFixes(journey("ICE 172")) { RideKindFix("RJ 172", "express", null, null) }
        val back = keptJourneyOf(keptJourneyJson(fixed))!!
        assertEquals("RJ 172", back.legs[0].line)
        assertEquals("ICE 172", back.legs[0].timetableLine)
    }
}
