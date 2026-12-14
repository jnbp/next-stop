package io.github.jnbp.nextstop.wear.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** The short stop names for a line too narrow for the name as shown (r37wear). */
class CompactStopNameTest {
    @Test
    fun signsTheTownAndLongWordsGo() {
        assertEquals("Berlin Hbf", compactStopName("S+U Berlin Hauptbahnhof", "Berlin"))
        assertEquals("Warschauer Str.", compactStopName("S+U Warschauer Str.", "Berlin"))
        assertEquals("Ostbahnhof", compactStopName("S Ostbahnhof (Berlin)", "Berlin"))
        assertEquals("Potsdam Hbf", compactStopName("S Potsdam Hauptbahnhof", "Berlin"))
        assertEquals("Krumme Lanke", compactStopName("U Krumme Lanke", "Berlin"))
        assertEquals("Friedrichstr.", compactStopName("S+U Friedrichstraße", "Berlin"))
        assertEquals("Alexanderplatz", compactStopName("S+U Alexanderplatz (Bln) [U2]", "Berlin"))
        assertEquals("Lindenweg Str.", compactStopName("Lindenweg Straße", "Berlin"))
    }

    @Test
    fun aNameIsNeverEmptyNorABareWord() {
        // A sign alone, or a sign before a bare station word: never nothing, never "Hbf" alone.
        assertEquals("S", compactStopName("S", "Berlin"))
        assertEquals("Berlin Hbf", compactStopName("Berlin Hauptbahnhof", "Berlin"))
        // A town in front that is not the town the watch is used in stays.
        assertEquals("Potsdam Rathaus", compactStopName("Potsdam Rathaus", "Berlin"))
        // A word that only starts like the town stays whole.
        assertEquals("Berliner Tor", compactStopName("Berliner Tor", "Berlin"))
    }

    @Test
    fun theFullNameFirstThenTheShortOne() {
        assertEquals(listOf("S+U Berlin Hauptbahnhof", "Berlin Hbf"), stopNameWordings("S+U Berlin Hauptbahnhof", "Berlin"))
        // Nothing shorter: one wording.
        assertEquals(listOf("Karlshorst"), stopNameWordings("Karlshorst", "Berlin"))
    }

    @Test
    fun theGenericMiddleWordGoesNotTheEnd() {
        // rv79: "Dresden Bahnh…" could be either station; the end that tells them apart stays.
        assertEquals("Dresden Neustadt", compactStopName("Dresden Bahnhof Neustadt", "Berlin"))
        assertEquals("Dresden Hbf", compactStopName("Dresden Hauptbahnhof", "Berlin"))
        assertEquals("Neustadt", compactStopName("Dresden Bahnhof Neustadt", "Dresden"))
        assertEquals("Dresden Hbf", compactStopName("Dresden Hauptbahnhof", "Dresden"))
        assertEquals("Berlin Ostbahnhof", compactStopName("S Berlin Ostbahnhof", "Potsdam"))
        assertEquals("Bahnhof Zoo", compactStopName("Bahnhof Zoo", "Berlin"))
    }
}
