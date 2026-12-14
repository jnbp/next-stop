package io.github.jnbp.nextstop.wear.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** r58watch: where a ride to board goes, on one line of the watch and in a line of text. */
class TowardsTest {
    @Test
    fun theFullNameFirstThenTheShortOne() {
        assertEquals(listOf("S+U Wittenau", "Wittenau"), towardsWordings("S+U Wittenau", home = null))
        assertEquals(listOf("U Paracelsus-Bad", "Paracelsus-Bad"), towardsWordings(" U Paracelsus-Bad ", home = null))
        assertEquals(listOf("S+U Berlin Hauptbahnhof", "Berlin Hbf"), towardsWordings("S+U Berlin Hauptbahnhof", home = "Berlin"))
    }

    @Test
    fun forANarrowLineTheEndAloneWithoutRouteOnwardRideOrReplacementWord() {
        assertEquals(listOf("Betriebshof Nord via Stop East", "Betriebshof Nord"), towardsWordings("Betriebshof Nord via Stop East", home = null))
        assertEquals(listOf("S+U Stop North via S Stop South", "Stop North via S Stop South", "Stop North"), towardsWordings("S+U Stop North via S Stop South", home = null))
        assertEquals("U Stop West", directionEnd("U Stop West -> M43 Richtung Stop East"))
        assertEquals("Stop West", directionEnd("Stop West ->Bus"))
        assertEquals("S+U Stop North", directionEnd("Ersatzverkehr Richtung S+U Stop North"))
        assertEquals("S Stop South", directionEnd("Ersatzverkehr bis S Stop South"))
        assertEquals("U Stop West", directionEnd("Ersatzverkehr U Stop West"))
        // Nothing left: the name as it is.
        assertEquals("Ersatzverkehr", directionEnd("Ersatzverkehr"))
        assertEquals("Viaduktstr.", directionEnd("Viaduktstr."))
    }

    @Test
    fun aNameThatIsShortAlreadyIsOneWording() {
        assertEquals(listOf("Wittenau"), towardsWordings("Wittenau", home = null))
    }

    @Test
    fun noDirectionIsNoLine() {
        assertEquals(emptyList<String>(), towardsWordings(null, home = null))
        assertEquals(emptyList<String>(), towardsWordings("  ", home = null))
    }

    @Test
    fun theLineWithWhereItGoes() {
        assertEquals("U8 → Wittenau", lineTowards("U8", "→ Wittenau"))
        assertEquals("U8", lineTowards("U8", null))
        assertEquals("U8", lineTowards(" U8 ", " "))
        assertEquals("→ Wittenau", lineTowards(null, "→ Wittenau"))
        assertEquals("", lineTowards(null, null))
    }
}
