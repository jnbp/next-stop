package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A stop the id and the name do not find in the map data is still matched: by its loose name,
 * else as the one stop area right there. A made-up village: Beispieldorf.
 */
class LooseStopAreaTest {
    private fun area(name: String) = OsmStopArea(name, emptyList(), listOf(OsmAreaPosition(52.0, 13.0, bus = true, tram = false, pos = null)))

    @Test
    fun theMunicipalityInFrontPunctuationAndTheStreetWordDoNotCount() {
        assertEquals("post", looseStopKey("Beispieldorf, Post"))
        assertEquals("post", looseStopKey("Post"))
        assertEquals(looseStopKey("Dorfstraße"), looseStopKey("Beispieldorf, Dorfstr."))
        assertEquals(looseStopKey("Dorfstrasse"), looseStopKey("Dorfstr"))
        assertEquals(looseStopKey("Kirche/Schule"), looseStopKey("Musterstadt, Beispieldorf, Kirche-Schule"))
        // A name that is nothing but its municipality part stays what it is.
        assertEquals("beispieldorf", looseStopKey("Beispieldorf,"))
    }

    @Test
    fun aVillageStopNamedWithItsVillageFindsItsShortNamedArea() {
        // "Post" is too short for the name in a name (MIN_PART_KEY): the loose name finds it.
        val post = area("Post")
        val church = area("Kirche")
        val found = looseStopAreas("Beispieldorf, Post", listOf(church to 90.0, post to 210.0))
        assertEquals(listOf(post), found)
        // The other way round: the map names the village, the provider does not.
        val long = area("Beispieldorf Post")
        assertEquals(listOf(long), looseStopAreas("Post", listOf(church to 90.0, long to 210.0)))
        // Not from the other end of the village.
        assertTrue(looseStopAreas("Beispieldorf, Post", listOf(post to 900.0, church to 950.0)).isEmpty())
    }

    @Test
    fun theStreetWrittenOutOrShortIsTheSameStop() {
        val street = area("Dorfstraße")
        assertEquals(listOf(street), looseStopAreas("Beispieldorf, Dorfstr.", listOf(street to 300.0, area("Mühle") to 120.0, area("Teich") to 140.0)))
    }

    @Test
    fun withAnotherNameTheOnlyAreaRightThereIsTaken() {
        // The provider says "Beispieldorf, Ort", the map "Dorfplatz", 60 m away, nothing else near.
        val square = area("Dorfplatz")
        assertEquals(listOf(square), looseStopAreas("Beispieldorf, Ort", listOf(square to 60.0, area("Gut") to 380.0)))
        assertEquals(listOf(square), looseStopAreas(null, listOf(square to 149.0)))
        // Not for a rail station: the bus stop next door is a stop of its own.
        assertTrue(looseStopAreas("Beispieldorf Bahnhof", listOf(square to 60.0), lone = false).isEmpty())
    }

    @Test
    fun twoAreasRightThereOrNoneCloseAreNotGuessed() {
        val square = area("Dorfplatz")
        val mill = area("Mühle")
        assertTrue(looseStopAreas("Beispieldorf, Ort", listOf(square to 60.0, mill to 120.0)).isEmpty())
        assertTrue(looseStopAreas("Beispieldorf, Ort", listOf(square to 151.0)).isEmpty())
        assertTrue(looseStopAreas("Beispieldorf, Ort", emptyList()).isEmpty())
    }

    @Test
    fun ofTwoOfTheNameTheNearerComesFirst() {
        val here = area("Post")
        val there = area("Post")
        assertEquals(listOf(here, there), looseStopAreas("Beispieldorf, Post", listOf(there to 320.0, here to 40.0)))
    }
}
