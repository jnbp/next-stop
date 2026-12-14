package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv115: the selection check of 11 Dec typed "Frankfurt (Oder)" and the search listed the town's
 * stops "Rosengarten Bhf" and "Neuberesinchen Bhf" next to the field, its main station only in
 * "Long distance" above them (long-distance trains stop there). A town typed alone gives its main
 * station first among its stops; a town named only in a street ("Leipziger Str.") changes nothing.
 * The list as the search screen builds it: mergeSearch, longDistanceBlocks, searchSections.
 */
class TownMainStationTest {
    private val berlin = 52.520 to 13.405

    private fun stop(id: String, name: String, at: Pair<Double, Double>, products: Set<String>) =
        Stop(id, name, at.first, at.second, null, products = products)

    private fun sections(query: String, found: List<Stop>, far: List<Stop> = emptyList()): SearchSections {
        val listed = mergeSearch(query, listOf(DataSource.Bvg to Result.success(found)), Result.success(emptyList()), 10, null, berlin, covered = { _, _ -> true })
        val blocks = longDistanceBlocks(query, listed, far, berlin)
        return searchSections(instant = emptyList(), found = blocks.local, far = blocks.far, query = query)
    }

    private val ffoMain = stop("900360000", "Frankfurt (Oder), Bahnhof", 52.336708 to 14.547144, setOf("express", "regional", "tram", "bus"))
    private val rosengarten = stop("900360101", "Frankfurt (Oder), Rosengarten Bhf", 52.3247 to 14.4914, setOf("regional", "bus"))
    private val neuberesinchen = stop("900360102", "Frankfurt (Oder), Neuberesinchen Bhf", 52.3175 to 14.5378, setOf("regional", "bus"))
    private val kantstr = stop("900360103", "Frankfurt (Oder), Kantstr.", 52.3500 to 14.5400, setOf("tram", "bus"))

    @Test
    fun frankfurtOderTypedGivesItsMainStationFirstWhateverTheOrderOfTheAnswer() {
        for (order in listOf(listOf(rosengarten, neuberesinchen, ffoMain, kantstr), listOf(kantstr, rosengarten, neuberesinchen, ffoMain), listOf(ffoMain, rosengarten, kantstr))) {
            val s = sections("Frankfurt (Oder)", order)
            // Drawn from below: the first row of the first section sits next to the field.
            assertEquals(order.map { it.name }.toString(), "Frankfurt (Oder), Bahnhof", s.local.first().name)
            assertFalse(s.longDistance.any { it.id == ffoMain.id })
            assertEquals(order.size, s.local.size)
        }
    }

    @Test
    fun aTownOutsideTheRegionKeepsItsMainStationWithItsStops() {
        // Cottbus lies outside the region: its main station was moved into "Long distance" below its stops.
        val main = stop("900045102", "Cottbus, Hauptbahnhof", 51.7529 to 14.3262, setOf("express", "regional", "tram", "bus"))
        val stadthalle = stop("900045103", "Cottbus, Stadthalle", 51.7600 to 14.3340, setOf("tram", "bus"))
        val sandow = stop("900045104", "Cottbus, Sandow Bhf", 51.7640 to 14.3510, setOf("regional", "bus"))
        val s = sections("Cottbus", listOf(stadthalle, sandow, main))
        assertEquals("Cottbus, Hauptbahnhof", s.local.first().name)
        assertTrue(s.longDistance.none { it.name.startsWith("Cottbus, Hauptbahnhof") })
    }

    @Test
    fun aLocalStopListedBeforeTheTownKeepsItsPlace() {
        // rv114: "Cottbus" typed in Berlin lists Berlin's "U Cottbusser Platz" first; the main station leads Cottbus's own stops after it.
        val platz = stop("900175004", "U Cottbusser Platz (Berlin)", 52.5339 to 13.6045, setOf("subway", "bus"))
        val main = stop("900045102", "Cottbus, Hauptbahnhof", 51.7529 to 14.3262, setOf("express", "regional", "tram", "bus"))
        val stadthalle = stop("900045103", "Cottbus, Stadthalle", 51.7600 to 14.3340, setOf("tram", "bus"))
        val s = searchSections(instant = emptyList(), found = listOf(platz, stadthalle, main), query = "Cottbus")
        assertEquals(listOf("U Cottbusser Platz (Berlin)", "Cottbus, Hauptbahnhof", "Cottbus, Stadthalle"), s.local.map { it.name })
        assertTrue(s.longDistance.isEmpty())
    }

    @Test
    fun aStationOfTheTownThatIsNotItsMainOneIsNoMainStation() {
        val tokens = searchTokens("Frankfurt (Oder)")
        assertTrue(isTownMainStation(tokens, ffoMain))
        assertFalse(isTownMainStation(tokens, rosengarten))
        assertTrue(isTownMainStation(searchTokens("Bernau"), stop("900350160", "S Bernau Bhf", 52.6750 to 13.5920, setOf("suburban", "regional"))))
        assertTrue(isTownMainStation(searchTokens("Leipzig"), stop("tr:leipzig-hbf", "Leipzig Hbf", 51.3450 to 12.3820, setOf("express", "regional"))))
        assertFalse(isTownMainStation(searchTokens("Frankfurt"), ffoMain))
    }

    @Test
    fun aTownNamedOnlyInAStreetOfTheRegionKeepsItsStationInLongDistance() {
        // "Leipzig" typed in Berlin: the local "Leipziger Str." is no stop of Leipzig; Leipzig Hbf stays in its block (rv99).
        val street = stop("900100045", "Leipziger Str./Wilhelmstr.", 52.5100 to 13.3830, setOf("bus"))
        val leipzig = stop("tr:leipzig-hbf", "Leipzig Hbf", 51.3450 to 12.3820, setOf("express", "regional"))
        val s = sections("Leipzig", listOf(street), far = listOf(leipzig))
        assertTrue(townMainStations("Leipzig", listOf(street, leipzig)).isEmpty())
        assertEquals(listOf("Leipzig Hbf"), s.longDistance.map { it.name })
    }

    @Test
    fun withoutAnotherStopOfTheTownNothingMoves() {
        // Berlin's long-distance station typed alone stays in its section, as before (#208).
        val station = stop("900058101", "S+U Südkreuz", 52.4753 to 13.3650, setOf("express", "suburban", "regional", "bus"))
        val bus = stop("900058102", "S Südkreuz/Ostseite", 52.4760 to 13.3670, setOf("bus"))
        val s = searchSections(instant = emptyList(), found = listOf(bus, station), query = "Südkreuz")
        assertEquals(listOf("S+U Südkreuz"), s.longDistance.map { it.name })
    }
}
