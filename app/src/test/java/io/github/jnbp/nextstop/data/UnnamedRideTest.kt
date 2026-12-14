package io.github.jnbp.nextstop.data

import io.github.jnbp.nextstop.ui.rideBadge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * rv161 (Berlin Hbf to Stuttgart Hbf, 12.12., 23:11): the first column was a grey ride of eight
 * hours whose badge read "?": a MOTIS leg whose fields named no line (no route short name, no
 * trip number, no shown name). It goes by its kind, else its operator's brand, else the word for
 * its product; never a bare "?".
 */
class UnnamedRideTest {
    // A MOTIS leg as the source reads it: mode, route, trip, display, category, long name, agency.
    private fun leg(mode: String, agency: String?, category: String? = null, display: String? = null) =
        composeLineName(mode, null, null, display, category, null, agency)

    @Test
    fun aNightTrainWithoutNumberGoesByItsKind() {
        assertEquals("NJ", leg("NIGHT_RAIL", "ÖBB", category = "NJ"))
        assertEquals("EN", leg("NIGHT_RAIL", null, display = "EN"))
    }

    @Test
    fun aRideWithoutNameOrKindGoesByItsOperatorsBrand() {
        assertEquals("BlaBla", leg("COACH", "BlaBlaCar Bus"))
        assertEquals("NJ", leg("NIGHT_RAIL", "Nightjet"))
        assertEquals("ES", leg("NIGHT_RAIL", "European Sleeper"))
        assertEquals("ÖBB", leg("NIGHT_RAIL", "ÖBB"))
        assertEquals("RegioJet", leg("COACH", "RegioJet a.s."))
        assertEquals("Arriva", leg("BUS", "Arriva Personenvervoer Nederland"))
    }

    @Test
    fun aFeedsInternalRunNumberIsStillNoName() {
        // An internal number of a run is no name; the brand stands in for it.
        assertEquals("BlaBla", composeLineName("COACH", null, "10513664", null, null, null, "BlaBlaCar Bus"))
    }

    @Test
    fun withoutAnythingTheBadgeSaysTheProduct() {
        assertEquals(null, leg("OTHER", null))
        assertEquals("Zug", rideWord("express", german = true))
        assertEquals("Fernbus", rideWord("coach", german = true))
        assertEquals("Coach", rideWord("coach", german = false))
        assertEquals("Fahrt", rideWord("", german = true))
        assertEquals("Ride", rideWord("", german = false))
    }

    @Test
    fun aBadgeNeverShowsABareQuestionMark() {
        for (product in PRODUCT_KEYS + "") {
            val badge = rideBadge(null, product)
            assertNotEquals("?", badge)
            assert(badge.isNotBlank())
            assert(badge.length <= 10) { badge }
        }
        assertEquals("ICE 591", rideBadge("ICE 591", "express"))
    }

    @Test
    fun namedLinesStayAsTheyWere() {
        assertEquals("62N", composeLineName("BUS", "62N", null, null, null, null, "Some Operator"))
        assertEquals("FlixBus N34", composeLineName("COACH", "N34", null, null, null, null, "FlixBus"))
    }

    @Test
    fun brandsAreShortOrNone() {
        assertEquals(null, agencyBrand(null))
        assertEquals(null, agencyBrand("  "))
        assertEquals(null, agencyBrand("Bus"))
        assertEquals("Flix", agencyBrand("FlixTrain GmbH"))
        assertEquals("SNCF", agencyBrand("SNCF VOYAGEURS"))
    }
}
