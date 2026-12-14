package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv106: the search for places worldwide stays local first. "Wäre dumm, wenn ich in Berlin etwas
 * suche und Ergebnisse für Japan bekomme": a namesake on another continent is dropped while the
 * region has places for the text; a text that names a far place finds it; and the region of the
 * search is where the user is, or the other end of a trip planned far away.
 */
class WorldSearchTest {
    private val berlin = 52.520 to 13.405
    private val newYork = 40.750 to -73.993
    private val tokyo = 35.681 to 139.767
    private val munich = 48.140 to 11.558
    private val lisbon = 38.714 to -9.140

    private fun stop(id: String, name: String, at: Pair<Double, Double>, products: Set<String> = setOf("subway"), areas: List<String> = emptyList()) =
        Stop(id, name, at.first, at.second, null, products = products, areas = areas)

    private fun merged(query: String, transitous: List<Stop>, region: Pair<Double, Double>, near: Pair<Double, Double>? = region, osm: List<Stop> = emptyList()): List<String> =
        mergeSearch(query, listOf(DataSource.Transitous to Result.success(transitous)), Result.success(osm), 8, near, region, covered = { _, _ -> true }).map { it.name }

    @Test
    fun aCommonNameTypedInBerlinGivesBerlinNotANamesakeAbroad() {
        val museumsinsel = stop("tr:de-museumsinsel", "Museumsinsel", 52.5169 to 13.4019)
        val torontoMuseum = stop("tr:ca-museum", "Museum", 43.6670 to -79.3935, areas = listOf("Toronto", "Canada"))
        assertEquals(listOf("Museumsinsel"), merged("Museum", listOf(torontoMuseum, museumsinsel), berlin))
        val oper = stop("tr:de-oper", "Deutsche Oper", 52.5118 to 13.3105)
        val sydneyOpera = stop("tr:au-opera", "Opera House", -33.8568 to 151.2153, products = setOf("ferry"), areas = listOf("Sydney", "Australia"))
        assertEquals(listOf("Deutsche Oper"), merged("Oper", listOf(sydneyOpera, oper), berlin))
    }

    @Test
    fun tokyoStationTypedInBerlinGivesTokyo() {
        val tokyoStation = stop("tr:jp-tokyo", "Tokyo Station", tokyo, products = setOf("express", "regional", "subway"), areas = listOf("Chiyoda", "Tokyo", "Japan"))
        // A Berlin place with one of the words only: it does not answer the text, Tokyo leads.
        val bar = Stop("osm:tokyo-bar", "Tokyo Bar", 52.5300, 13.4100, null, kind = PlaceKind.Poi)
        val list = merged("Tokyo Station", listOf(tokyoStation), berlin, osm = listOf(bar))
        assertEquals("Tokyo Station", list.first())
        // "Tokyo" alone: a Berlin place holding the word does not hide the city typed when no Berlin place answers better.
        val stationOnly = merged("Tokyo", listOf(tokyoStation), berlin)
        assertEquals(listOf("Tokyo Station"), stationOnly)
    }

    @Test
    fun aFarPlaceNamedByAWordTheRegionLacksStays() {
        // "Museum Shinjuku" typed in Berlin: Berlin has a museum but nothing called Shinjuku, so Tokyo's stays.
        val museumsinsel = stop("tr:de-museumsinsel", "Museumsinsel", 52.5169 to 13.4019)
        val shinjuku = stop("tr:jp-shinjuku-museum", "Shinjuku Museum", 35.6900 to 139.7000, areas = listOf("Tokyo", "Japan"))
        val berlinMuseumShinjuku = merged("Museum Shinjuku", listOf(museumsinsel, shinjuku), berlin)
        assertTrue(berlinMuseumShinjuku.toString(), "Shinjuku Museum" in berlinMuseumShinjuku)
    }

    @Test
    fun beingInNewYorkGivesNewYorkStopsFirst() {
        val baltimore = stop("tr:us-bal-penn", "Baltimore Penn Station", 39.3074 to -76.6156, products = setOf("express", "regional"))
        val newark = stop("tr:us-nwk-penn", "Newark Penn Station", 40.7347 to -74.1644, products = setOf("express", "regional"))
        val penn = stop("tr:us-nyp", "New York Penn Station", newYork, products = setOf("express", "regional", "subway"))
        val list = merged("Penn Station", listOf(baltimore, newark, penn), newYork)
        // rv114: Baltimore's lies outside the region and the text does not name Baltimore: left out.
        assertEquals(listOf("New York Penn Station", "Newark Penn Station"), list)
        assertEquals("Baltimore Penn Station", merged("Baltimore Penn Station", listOf(baltimore, newark, penn), newYork).first())
        // A Berlin namesake of a stop New York has is left out there, the other way round too.
        val alex = stop("tr:de-alex", "Alexanderplatz", 52.5219 to 13.4132, products = setOf("suburban", "subway", "regional"))
        val nycAlex = stop("tr:us-alex", "Alexander Avenue", 40.8080 to -73.9290)
        assertEquals(listOf("Alexander Avenue"), merged("Alexander", listOf(alex, nycAlex), newYork))
        // Nothing local for the text: the far place is the answer ("Alexanderplatz" typed in New York).
        assertEquals(listOf("Alexanderplatz"), merged("Alexanderplatz", listOf(alex), newYork))
    }

    @Test
    fun insideEuropeAFarNamesakeStaysOnlyWhereItsTownIsTyped() {
        // rv114 (local first, within Europe too): Lisbon's zoo is a namesake of "Zoo" far outside
        // Berlin's region and goes while Berlin has one; "Zoo Lisboa" names its town and finds it.
        val berlinZoo = stop("tr:de-zoo", "Zoologischer Garten", 52.5070 to 13.3320, products = setOf("suburban", "subway", "regional"))
        val lisbonZoo = stop("tr:pt-zoo", "Jardim Zoológico", lisbon, areas = listOf("Lisboa"))
        val list = merged("Zoo", listOf(lisbonZoo, berlinZoo), berlin)
        assertEquals(listOf("Zoologischer Garten"), list)
        assertEquals("Jardim Zoológico", merged("Zoo Lisboa", listOf(lisbonZoo, berlinZoo), berlin).first())
        assertFalse(farAbroad(berlin, lisbon))
        assertTrue(farAbroad(berlin, tokyo))
        assertTrue(farAbroad(newYork, berlin))
        assertFalse(farAbroad(berlin, munich))
    }

    @Test
    fun theRegionFollowsATripPlannedFarAway() {
        assertEquals(tokyo, searchRegionWith(berlin, tokyo))
        // Munich and Lisbon are no reason to leave the user's region (as before rv106).
        assertEquals(berlin, searchRegionWith(berlin, munich))
        assertEquals(berlin, searchRegionWith(berlin, lisbon))
        assertEquals(berlin, searchRegionWith(berlin, null))
        assertEquals(tokyo, searchRegionWith(null, tokyo))
        assertNull(searchRegionWith(null, null))
        // Planning in Tokyo from Berlin: "Shibuya" finds Tokyo's, not a Berlin bar of that name.
        val shibuya = stop("tr:jp-shibuya", "Shibuya", 35.6580 to 139.7016, products = setOf("subway", "regional"))
        val bar = Stop("osm:shibuya-bar", "Shibuya Ramen", 52.5000, 13.4200, null, kind = PlaceKind.Poi)
        val region = searchRegionWith(berlin, tokyo)!!
        assertEquals("Shibuya", merged("Shibuya", listOf(shibuya), region, near = berlin, osm = listOf(bar)).first())
    }

    @Test
    fun theFarBlockOnAnotherContinentOnlyHoldsTheTownTyped() {
        val sydneyCentral = stop("tr:au-central", "Central Station", -33.8830 to 151.2065, products = setOf("regional", "express"))
        assertEquals(emptyList<Stop>(), longDistanceStations("Central", listOf(sydneyCentral), emptyList(), berlin))
        val tokyoTown = stop("tr:jp-tokyo-town", "Tokyo", tokyo, products = setOf("express", "regional"))
        assertEquals(listOf("Tokyo"), longDistanceStations("Tokyo", listOf(tokyoTown), emptyList(), berlin).map { it.name })
        val penn = stop("tr:us-nyp", "New York Penn Station", newYork, products = setOf("express", "regional"))
        assertEquals(listOf("New York Penn Station"), longDistanceStations("New York Penn Station", listOf(penn), emptyList(), berlin).map { it.name })
        // Inside Europe as before: "Madrid" in Berlin keeps Madrid's stations of every name.
        val chamartin = stop("tr:es-chamartin", "Madrid Chamartín", 40.4722 to -3.6825, products = setOf("express", "regional"))
        assertEquals(listOf("Madrid Chamartín"), longDistanceStations("Madrid", listOf(chamartin), emptyList(), berlin).map { it.name })
    }

    @Test
    fun aTownTypedInFullFindsItThoughALocalPlaceHasItsName() {
        // A restaurant "Tokyo" in Berlin answers "Tokyo" too; the stations of Tokyo, whose town is
        // the word typed, stay (after Berlin's places), as "Washington" keeps Washington's
        // besides Berlin's Washingtonplatz.
        val bar = Stop("osm:tokyo", "Tokyo", 52.5300, 13.4100, null, kind = PlaceKind.Poi)
        val shinagawa = stop("tr:jp-shinagawa", "Shinagawa", 35.6285 to 139.7388, products = setOf("express", "regional"), areas = listOf("Japan", "Tokyo", "Minato"))
        val list = merged("Tokyo", listOf(shinagawa), berlin, osm = listOf(bar))
        assertEquals(listOf("Tokyo", "Shinagawa"), list)
        val platz = stop("tr:de-washingtonplatz", "Washingtonplatz", 52.5240 to 13.3700, products = setOf("bus"))
        val union = stop("tr:us-union", "Union Station", 38.8973 to -77.0063, products = setOf("express", "regional", "subway"), areas = listOf("United States", "District of Columbia", "Washington"))
        assertEquals(listOf("Washingtonplatz", "Union Station"), merged("Washington", listOf(union, platz), berlin))
        // A part of a town's name is no reason: "New" typed keeps no place of New York.
        val nyc = stop("tr:us-nyc", "Times Sq-42 St", 40.7553 to -73.9870, areas = listOf("United States", "New York"))
        val neu = stop("tr:de-new", "Newtonstr.", 52.4300 to 13.5300, products = setOf("bus"))
        assertEquals(listOf("Newtonstr."), merged("New", listOf(nyc, neu), berlin))
    }
}
