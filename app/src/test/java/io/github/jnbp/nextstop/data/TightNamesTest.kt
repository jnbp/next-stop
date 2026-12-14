package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv79: shortened station names keep what tells a station from the others of its town (a row
 * read "Dresden Bahnh… Gleis 5": Dresden Bahnhof Neustadt or Dresden Hbf?).
 */
class TightNamesTest {
    @Test
    fun theGenericMiddleWordGoesNotTheEnd() {
        assertEquals(listOf("Dresden Bahnhof Neustadt", "Dresden Neustadt"), tightNameWordings("Dresden Bahnhof Neustadt"))
        assertEquals("Dresden Neustadt", tightestName("Dresden Bahnhof Neustadt"))
        assertEquals("Dresden Mitte", tightestName("Dresden Bahnhof Mitte"))
        assertEquals(listOf("Dresden Hauptbahnhof", "Dresden Hbf"), tightNameWordings("Dresden Hauptbahnhof"))
        assertEquals(listOf("Dresden Hbf"), tightNameWordings("Dresden Hbf"))
    }

    @Test
    fun pairsOfOneTownStayApartAtEveryStep() {
        val pairs = listOf(
            "Dresden Hbf" to "Dresden Bahnhof Neustadt",
            "Dresden Hauptbahnhof" to "Dresden-Neustadt",
            "S+U Berlin Hauptbahnhof" to "S Berlin Ostbahnhof",
            "Berlin Hbf" to "Berlin Ostbahnhof",
            "Berlin Hbf (tief)" to "Berlin Hbf",
            "Berlin Südkreuz" to "Berlin Ostkreuz",
            "Hamburg Hbf" to "Hamburg Dammtor",
            "München Hbf" to "München Ost",
            "Leipzig Hbf" to "Leipzig Messe",
            "Frankfurt (Main) Hbf" to "Frankfurt (Main) Süd",
            "Frankfurt (Oder)" to "Frankfurt (Main) Hbf",
        )
        for ((a, b) in pairs) {
            val first = tightNameWordings(a)
            val second = tightNameWordings(b)
            assertTrue("$a and $b share a wording: $first / $second", first.none { it in second })
            assertNotEquals(tightestName(a), tightestName(b))
        }
    }

    @Test
    fun theDistinguishingEndAlwaysStays() {
        assertEquals("Berlin Hbf", tightestName("S+U Berlin Hauptbahnhof"))
        assertEquals("Berlin Ostbahnhof", tightestName("S Berlin Ostbahnhof"))
        assertEquals("Frankfurt Hbf", tightestName("Frankfurt (Main) Hbf"))
        assertEquals("Frankfurt (Oder)", tightestName("Frankfurt (Oder)"))
        assertEquals("Erkner", tightestName("S Erkner Bhf"))
        assertEquals("Friedrichstr.", tightestName("S+U Friedrichstraße"))
        assertEquals("Leipzig Hbf (tief)", tightestName("Leipzig Hauptbahnhof (tief)"))
    }

    @Test
    fun neverABareGenericWordOrNothing() {
        assertEquals("Hauptbahnhof", tightestName("Hauptbahnhof"))
        assertEquals("Bahnhof Zoo", tightestName("Bahnhof Zoo"))
        assertEquals("S Bahnhof", tightestName("S Bahnhof"))
        assertEquals("U", tightestName("U"))
        assertEquals("", tightestName("  ").trim())
    }

    @Test
    fun railwayStyleOfTheIcRowShortensTheSameWay() {
        // The IC row names its stations railway style (#93); the VVO's name keeps "Bahnhof" in the middle.
        val shown = railwayStationName("Dresden Bahnhof Neustadt")
        assertEquals("Dresden Neustadt", tightestName(shown))
        assertEquals("Dresden Hbf", tightestName(railwayStationName("Dresden Hauptbahnhof")))
    }
}
