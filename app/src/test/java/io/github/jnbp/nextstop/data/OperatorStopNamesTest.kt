package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Stops an operator's own feed names with its brand in front and the town in English. */
class OperatorStopNamesTest {
    @Test
    fun theBrandInFrontGoes() {
        assertEquals("Dresden-Neustadt", withoutOperatorPrefix("FlixTrain Dresden-Neustadt"))
        assertEquals("Berlin Südkreuz", withoutOperatorPrefix("FlixTrain Berlin Südkreuz"))
        assertEquals("Cologne Hbf", withoutOperatorPrefix("Flixbus: Cologne Hbf"))
        assertEquals("Paris Bercy Seine", withoutOperatorPrefix("BlaBlaCar Bus Paris Bercy Seine"))
        assertEquals("Praha hl.n.", withoutOperatorPrefix("RegioJet Praha hl.n."))
    }

    @Test
    fun aNameThatIsOnlyTheBrandOrAKindOfStopStays() {
        for (name in listOf("FlixBus", "FlixBus Haltestelle", "Flixbus Station", "Flixbus bus stop", "Leo Express", "Flixbusallee 3", "Berlin Hbf", "")) {
            assertEquals(name, withoutOperatorPrefix(name))
        }
    }

    @Test
    fun theTownTakesTheNameOfTheStationThere() {
        assertEquals("Köln Hbf", ownTownName("Cologne Hbf", listOf("Köln Dom/Hauptbahnhof", "Köln Hauptbahnhof")))
        assertEquals("Praha Smíchov", ownTownName("Prague Smíchov", listOf("Praha Smíchov")))
        // The same name already, another station beside it, or a name of one word: nothing to take.
        assertNull(ownTownName("Berlin Südkreuz", listOf("Berlin Südkreuz")))
        assertNull(ownTownName("Cologne Hbf", listOf("Köln Messe/Deutz")))
        assertNull(ownTownName("Cologne", listOf("Köln Hauptbahnhof")))
        assertNull(ownTownName("Cologne Hbf", emptyList()))
    }

    @Test
    fun withoutStationDataTheGermanNameOfTheTown() {
        assertEquals("Köln Hbf", localStopTerms("FlixTrain Cologne Hbf", "de"))
        assertEquals("München Hbf", localStopTerms("FlixTrain Munich Hbf", "de", 48.1402, 11.5600))
        assertEquals("Cologne Hbf", localStopTerms("FlixTrain Cologne Hbf", "en"))
        // Another Hanover: no place known and nothing German about it, or known to lie elsewhere.
        assertEquals("Hanover Main Street", localStopTerms("FlixBus Hanover Main Street", "de"))
        assertEquals("Hanover Main Street", localStopTerms("FlixBus Hanover Main Street", "de", 43.70, -72.29))
        // Only a stop with a brand in front is touched: other names stay as their railway has them.
        assertEquals("Cologne Hbf", localStopTerms("Cologne Hbf", "de"))
    }
}
