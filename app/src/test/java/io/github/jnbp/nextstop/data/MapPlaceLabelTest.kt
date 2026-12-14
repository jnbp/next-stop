package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** rv161: a searched place on the map by its name alone, short (see mapPlaceLabel). */
class MapPlaceLabelTest {
    @Test
    fun aBusinessWithItsAddressShowsItsNameAlone() {
        // As a search answered it on a route map (12.12.): it ran across the whole map.
        assertEquals(
            "ALDI International…",
            mapPlaceLabel("ALDI International Services GmbH & Co. oHG 36-40 Mintarder Straße, Mülheim an der Ruhr"),
        )
        assertEquals("Café Einstein", mapPlaceLabel("Café Einstein Kurfürstenstraße 58, Berlin"))
        assertEquals("Muster Markt", mapPlaceLabel("Muster Markt Mintarder Straße 36-40"))
        assertEquals("Deutsche Bahn", mapPlaceLabel("Deutsche Bahn AG, Potsdamer Platz 2, Berlin"))
    }

    @Test
    fun anAddressAloneStaysAnAddress() {
        assertEquals("Hauptstr. 5", mapPlaceLabel("Hauptstraße 5, Potsdam"))
        assertEquals("Unter den Linden 42", mapPlaceLabel("Unter den Linden 42, Berlin"))
        assertEquals("Alexanderplatz", mapPlaceLabel("Alexanderplatz"))
    }

    @Test
    fun legalFormsGo() {
        assertEquals("Muster Logistik", mapPlaceLabel("Muster Logistik GmbH & Co. KG"))
        assertEquals("Beispiel", mapPlaceLabel("Beispiel AG"))
        assertEquals("AG", mapPlaceLabel("AG"))
    }

    @Test
    fun neverLongerThanTheLimitNorEmpty() {
        val names = listOf(
            "Internationales Congress Centrum und Messegelände Nord",
            "Donaudampfschifffahrtsgesellschaftskapitänswitwe",
            "A",
            "",
            "Aktueller Standort",
        )
        for (name in names) {
            val label = mapPlaceLabel(name)
            assertTrue(label, label.length <= MAP_PLACE_LABEL_MAX)
            if (name.isNotEmpty()) assertTrue(label.isNotEmpty())
        }
        assertEquals("Aktueller Standort", mapPlaceLabel("Aktueller Standort"))
        assertEquals("Internationales…", mapPlaceLabel("Internationales Congress Centrum und Messegelände Nord"))
    }
}
