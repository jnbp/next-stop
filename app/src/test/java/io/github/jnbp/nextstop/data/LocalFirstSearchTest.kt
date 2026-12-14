package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv114: findings of the UI walkthrough of 11 Dec. The search is local first: the exact local
 * station leads, a namesake outside the region (also within Europe) shows only where the text
 * names its town or country in full, and a far town named in full brings its stations, not
 * namesakes of the words elsewhere.
 */
class LocalFirstSearchTest {
    private val berlin = 52.520 to 13.405

    private fun stop(id: String, name: String, at: Pair<Double, Double>, products: Set<String> = setOf("bus"), areas: List<String> = emptyList()) =
        Stop(id, name, at.first, at.second, null, products = products, areas = areas)

    private fun place(id: String, name: String, at: Pair<Double, Double>, kind: PlaceKind = PlaceKind.Poi, detail: String? = null, areas: List<String> = emptyList(), postcode: String? = null) =
        Stop(id, name, at.first, at.second, null, kind = kind, detail = detail, areas = areas, postcode = postcode)

    private fun merged(query: String, transitous: List<Stop>, osm: List<Stop> = emptyList(), near: Pair<Double, Double>? = berlin): List<Stop> =
        mergeSearch(query, listOf(DataSource.Transitous to Result.success(transitous)), Result.success(osm), 10, near, berlin, covered = { _, _ -> true })

    // As the walkthrough saw it: two namesakes outside the region (one abroad in Europe, one in
    // Germany) and three addresses besides the station itself.
    private val chur = stop("tr:ch-chur-alex", "Chur, Alexanderplatz", 46.8530 to 9.5300, areas = listOf("Chur", "Graubünden", "Schweiz"))
    private val essel = stop("tr:de-essel-alex", "Alexanderplatz, Essel", 52.6900 to 9.7000, areas = listOf("Essel", "Niedersachsen", "Deutschland"))
    private val station = stop("tr:de-alex", "S+U Alexanderplatz", 52.5219 to 13.4132, products = setOf("suburban", "subway", "regional", "tram", "bus"), areas = listOf("Berlin"))
    private val square = place("osm:alex-square", "Alexanderplatz", 52.5215 to 13.4120, kind = PlaceKind.Address, detail = "Berlin, Mitte", areas = listOf("Berlin", "Mitte"))
    private val square2 = place("tr:alex-addr", "Alexanderplatz", 52.5222 to 13.4140, kind = PlaceKind.Address, postcode = "10178", detail = "10178 Berlin-Mitte", areas = listOf("Berlin"))

    @Test
    fun alexanderplatzTypedInBerlinGivesBerlinsStationFirstAndNoFarNamesakes() {
        val list = merged("Alexanderplatz", listOf(chur, essel, square2, station), osm = listOf(square))
        val names = list.map { it.name }
        assertEquals(names.toString(), "S+U Alexanderplatz", names.first())
        assertFalse(names.toString(), "Chur, Alexanderplatz" in names)
        assertFalse(names.toString(), "Alexanderplatz, Essel" in names)
        // Drawn from below, the stations of the list come in the order given: the local section starts with it.
        val sections = searchSections(instant = emptyList(), found = list, query = "Alexanderplatz")
        assertEquals("S+U Alexanderplatz", sections.local.first().name)
        assertTrue(sections.local.none { it.name.contains("Chur") || it.name.contains("Essel") })
    }

    @Test
    fun aNamesakeInEuropeStaysWhereTheTextNamesItsTown() {
        val names = merged("Alexanderplatz Chur", listOf(chur, essel, station)).map { it.name }
        assertEquals(names.toString(), "Chur, Alexanderplatz", names.first())
        assertFalse(names.toString(), "Alexanderplatz, Essel" in names)
    }

    @Test
    fun aTownTypedInFullStaysThoughALocalStreetBeginsWithIt() {
        // "Dresden" typed in Berlin: Berlin's "Dresdener Str." answers it, the town Dresden stays after it.
        val street = stop("tr:de-dresdener", "Dresdener Str.", 52.5000 to 13.4200, areas = listOf("Berlin"))
        val town = place("tr:de-dresden", "Dresden", 51.0500 to 13.7400, detail = "Dresden", areas = listOf("Dresden", "Sachsen", "Deutschland"))
        val elsewhere = stop("tr:de-leipzig-dresdner", "Dresdner Str., Leipzig", 51.3400 to 12.4000, areas = listOf("Leipzig", "Sachsen"))
        val names = merged("Dresden", listOf(elsewhere, town, street)).map { it.name }
        assertEquals(listOf("Dresdener Str.", "Dresden"), names)
    }

    @Test
    fun tokyoStationTypedInBerlinGivesTokyosStationNotNamesakesOfTheWords() {
        val tokyo = 35.681 to 139.767
        val tokyoStop = stop("tr:jp-tokyo", "Tokyo", tokyo, products = setOf("express", "regional", "subway"), areas = listOf("Chiyoda", "Tokyo", "Japan"))
        val disney = stop("tr:jp-disney", "TOKYO DISNEYLAND STATION", 35.6340 to 139.8830, products = setOf("regional"), areas = listOf("Urayasu", "Chiba", "Japan"))
        val poi = place("tr:jp-tokyo-poi", "Tokyo Station, Chiyoda", 35.6812 to 139.7671, detail = "Chiyoda", areas = listOf("Chiyoda", "Tokyo", "Japan"))
        val hotel = place("tr:jp-hotel", "Tokyo Station Hotel", 35.6800 to 139.7660, detail = "Hotel · 9 1, Chiyoda", areas = listOf("Chiyoda", "Tokyo", "Japan"))
        val bremen = place("tr:de-bremen-tokyo", "Tokyo Station, Bremen", 53.0790 to 8.8020, detail = "Bremen", areas = listOf("Bremen", "Deutschland"))
        val legowo = place("tr:pl-legowo-tokyo", "Tokyo Station, Łęgowo", 54.2300 to 18.6400, detail = "Łęgowo", areas = listOf("Łęgowo", "Polska"))
        val doner = place("osm:berlin-doner", "Station Döner", 52.5100 to 13.3900, detail = "Berlin", areas = listOf("Berlin"))
        val list = merged("Tokyo Station", listOf(disney, legowo, bremen, poi, hotel, tokyoStop), osm = listOf(doner))
        val names = list.map { it.name }
        assertEquals(names.toString(), "Tokyo", names.first())
        assertFalse(names.toString(), "Tokyo Station, Bremen" in names)
        assertFalse(names.toString(), "Tokyo Station, Łęgowo" in names)
        // Tokyo's places come before a local place that holds only one of the words.
        assertTrue(names.toString(), names.indexOf("Tokyo Station, Chiyoda") < names.indexOf("Station Döner").let { if (it < 0) Int.MAX_VALUE else it })
        assertTrue(names.toString(), "TOKYO DISNEYLAND STATION" in names)
        // The block "Long distance" takes the station named as the town with "Station" typed after it.
        assertEquals(listOf("Tokyo"), longDistanceStations("Tokyo Station", listOf(disney, tokyoStop), emptyList(), berlin).map { it.name })
    }

    /**
     * rv135 (walkthrough 11.12., 80-search-station-abroad): "Tokyo Station" typed in Berlin listed
     * under "Nahverkehr" the local stops "Feuerwache" and "…, Gaspumpstation" (found by the word
     * "station" alone) and a "Döner Station", but not Tokyo's station, which Transitous names in
     * Japanese ("東京"). Now the station leads by its English name and the local matches of the
     * word "station" alone are gone; Disneyland's station stays after it.
     */
    @Test
    fun tokyoStationTypedInBerlinFindsTheStationByItsJapaneseNameAndDropsLocalStationWordMatches() {
        val tokyo = 35.681 to 139.767
        val japanese = stop("tr:jp-tokyo-ja", "東京", tokyo, products = setOf("express", "regional", "subway"), areas = listOf("千代田区", "東京都", "日本"))
        val disney = stop("tr:jp-disney", "TOKYO DISNEYLAND STATION", 35.6340 to 139.8830, products = setOf("regional"), areas = listOf("Urayasu", "Chiba", "Japan"))
        val hotel = place("tr:jp-hotel", "Tokyo Station Hotel", 35.6800 to 139.7660, detail = "Hotel · 9 1, Chiyoda", areas = listOf("Chiyoda", "Tokyo", "Japan"))
        val gallery = place("tr:jp-gallery", "Tokyo Station Gallery", 35.6810 to 139.7660, detail = "Museum", areas = listOf("Chiyoda", "Tokyo", "Japan"))
        val fire = stop("vbb:fire", "Feuerwache", 52.4000 to 13.6000, areas = listOf("Berlin"))
        val pump = stop("vbb:pump", "Waltersdorf (bei Berlin), Gaspumpstation", 52.3700 to 13.5900)
        val doner = place("osm:berlin-doner", "Topals Döner Station", 52.5900 to 13.2900, detail = "13507 Berlin-Tegel", areas = listOf("Berlin"))
        val found = listOf(
            DataSource.Bvg to Result.success(listOf(pump, fire)),
            DataSource.Transitous to Result.success(listOf(disney, gallery, hotel, japanese)),
        )
        val list = mergeSearch("Tokyo Station", found, Result.success(listOf(doner)), 10, berlin, berlin, covered = { _, _ -> true })
        val names = list.map { it.name }
        assertEquals(names.toString(), "東京", names.first())
        assertFalse(names.toString(), "Feuerwache" in names)
        assertFalse(names.toString(), "Waltersdorf (bei Berlin), Gaspumpstation" in names)
        assertFalse(names.toString(), "Topals Döner Station" in names)
        assertTrue(names.toString(), names.indexOf("東京") < names.indexOf("TOKYO DISNEYLAND STATION"))
        // With its long-distance trains under "Fernverkehr", first there; nothing local of the word "station" alone.
        val sections = searchSections(instant = emptyList(), found = list, query = "Tokyo Station")
        assertEquals("東京", sections.longDistance.first().name)
        assertEquals(listOf("TOKYO DISNEYLAND STATION"), sections.local.map { it.name })
    }

    @Test
    fun stationNamesInCjkScriptHaveTheirEnglishWords() {
        assertEquals(listOf("tokyo"), searchTokens("東京"))
        assertEquals(listOf("tokyo", "station"), searchTokens("東京駅"))
        assertEquals(listOf("shin", "osaka"), searchTokens("新大阪"))
        assertEquals(listOf("seoul", "station"), searchTokens("서울역"))
        // Only whole names: Disneyland's station in Japanese is not "Tokyo".
        assertEquals(emptyList<String>(), searchTokens("東京ディズニーランド"))
        assertEquals(listOf("tokyo"), searchTokens("Tokyo"))
    }

    @Test
    fun aQueryWithoutAStationWordKeepsWhatTheProvidersFound() {
        // "Prag" brings "Praha hl.n." (another name of it) and nothing is taken away.
        val praha = stop("tr:cz-praha", "Praha hl.n.", 50.0830 to 14.4350, areas = listOf("Praha"))
        val local = stop("vbb:prager", "Prager Platz", 52.4960 to 13.3280, areas = listOf("Berlin"))
        assertEquals(listOf(local, praha), withoutStationWordOnlyMatches("Prag", listOf(local, praha), berlin))
        // "Bahnhof" alone: nothing but the station word, everything stays.
        assertEquals(listOf(local), withoutStationWordOnlyMatches("Bahnhof", listOf(local), berlin))
    }

    @Test
    fun aStationWordTypedAfterTheNameFindsTheStopWithoutIt() {
        val westkreuz = stop("tr:de-westkreuz", "S Westkreuz", 52.5010 to 13.2830, products = setOf("suburban"), areas = listOf("Berlin"))
        val street = place("osm:westkreuz-str", "Westkreuzer Weg", 52.5050 to 13.2900, kind = PlaceKind.Address, areas = listOf("Berlin"))
        assertTrue(placeScore(searchTokens("Westkreuz Bahnhof"), westkreuz, null) >= 0)
        assertEquals("S Westkreuz", merged("Westkreuz Bahnhof", listOf(westkreuz), osm = listOf(street)).first().name)
        // "Bahnhof" alone is no reason to call every stop a hit.
        assertTrue(placeScore(searchTokens("Bahnhof"), westkreuz, null) < 0)
    }

    // rv114 review: probes typed in Berlin that the first version of the local-first rule lost.

    @Test
    fun aTownOfTheLocalNetworkKeepsItsStopsThoughABerlinStreetBeginsWithItsName() {
        // The VBB names stops in Brandenburg "Town, Stop" and gives no areas; Cottbus lies 100 km out.
        val platz = stop("900175004", "U Cottbusser Platz (Berlin)", 52.5339 to 13.6045, products = setOf("subway", "bus"))
        val hbf = stop("900045001", "Cottbus, Hauptbahnhof", 51.7535 to 14.3262, products = setOf("regional", "express", "tram", "bus"))
        val stadthalle = stop("900045002", "Cottbus, Stadthalle", 51.7590 to 14.3330, products = setOf("tram", "bus"))
        val names = mergeSearch(
            "Cottbus", listOf(DataSource.Bvg to Result.success(listOf(platz, hbf, stadthalle))), Result.success(emptyList()), 10, berlin, berlin, covered = { _, _ -> true },
        ).map { it.name }
        assertEquals(names.toString(), "U Cottbusser Platz (Berlin)", names.first())
        assertTrue(names.toString(), "Cottbus, Stadthalle" in names && "Cottbus, Hauptbahnhof" in names)
    }

    @Test
    fun gareDeLyonTypedInBerlinKeepsTheParisStationNotLyons() {
        // "Lyon" in the text is part of the station's name, not the town the query names.
        val gareDeLyon = stop("tr:fr-pgl", "Paris Gare de Lyon", 48.8443 to 2.3730, products = setOf("express", "regional"), areas = listOf("Paris 12e", "Paris", "France"))
        val partDieu = stop("tr:fr-lpd", "Lyon Part-Dieu", 45.7605 to 4.8590, products = setOf("express", "regional"), areas = listOf("Lyon", "France"))
        assertEquals("Paris Gare de Lyon", merged("Gare de Lyon", listOf(partDieu, gareDeLyon)).first().name)
        // "Paris Gare de Lyon" names Paris: Lyon's station, which lacks the words, goes.
        assertEquals(listOf("Paris Gare de Lyon"), merged("Paris Gare de Lyon", listOf(partDieu, gareDeLyon)).map { it.name })
    }

    @Test
    fun aStationFoundByItsNameInAnotherLanguageStaysWithinEurope() {
        // "Prag" and "Warschau" typed in Berlin, where "Prager Platz" and "Warschauer Str." begin with them.
        val prager = stop("900044151", "Prager Platz (Berlin)", 52.4930 to 13.3270)
        val praha = stop("5400014", "Praha hl.n.", 50.0830 to 14.4350, products = setOf("express", "regional"))
        val warschauer = stop("900120004", "S+U Warschauer Str. (Berlin)", 52.5059 to 13.4495, products = setOf("suburban", "subway", "tram"))
        val warszawa = stop("5100065", "Warszawa Centralna", 52.2287 to 21.0030, products = setOf("express"))
        fun vbb(query: String, stops: List<Stop>) = mergeSearch(
            query, listOf(DataSource.Bvg to Result.success(stops)), Result.success(emptyList()), 10, berlin, berlin, covered = { _, _ -> true },
        ).map { it.name }
        assertEquals(listOf("Prager Platz (Berlin)", "Praha hl.n."), vbb("Prag", listOf(prager, praha)))
        assertEquals(listOf("S+U Warschauer Str. (Berlin)", "Warszawa Centralna"), vbb("Warschau", listOf(warschauer, warszawa)))
    }

    /**
     * rv135 review: the rule that drops local matches of "station" alone keeps the local answers
     * of Berlin queries with a station word, and changes nothing where the query is only station
     * and town words ("Hauptbahnhof", "Station Berlin").
     */
    @Test
    fun berlinQueriesWithAStationWordKeepTheirLocalAnswers() {
        val ostkreuz = stop("vbb:ostkreuz", "S Ostkreuz", 52.5030 to 13.4690, products = setOf("suburban", "regional", "bus", "tram"), areas = listOf("Berlin"))
        val zoo = stop("vbb:zoo", "S+U Zoologischer Garten Bhf", 52.5070 to 13.3320, products = setOf("suburban", "subway", "regional", "bus"), areas = listOf("Berlin"))
        val zooBar = place("osm:zoo-bar", "Zoo Station", 52.5060 to 13.3330, detail = "Bar", areas = listOf("Berlin"))
        val suedkreuz = stop("vbb:suedkreuz", "S Südkreuz Bhf", 52.4750 to 13.3650, products = setOf("suburban", "regional", "express", "bus"), areas = listOf("Berlin"))
        val hbf = stop("vbb:hbf", "S+U Berlin Hauptbahnhof", 52.5250 to 13.3690, products = setOf("suburban", "subway", "regional", "express"), areas = listOf("Berlin"))
        val venue = place("osm:station-berlin", "Station Berlin", 52.4990 to 13.3810, detail = "Veranstaltungsort", areas = listOf("Berlin", "Kreuzberg"))
        val fire = stop("vbb:fire", "Feuerwache", 52.4000 to 13.6000, areas = listOf("Berlin"))
        val pump = stop("vbb:pump", "Waltersdorf (bei Berlin), Gaspumpstation", 52.3700 to 13.5900)

        assertEquals(listOf(ostkreuz), withoutStationWordOnlyMatches("Ostkreuz Station", listOf(ostkreuz, fire, pump), berlin))
        assertEquals(listOf(zoo, zooBar), withoutStationWordOnlyMatches("Zoo Station", listOf(zoo, zooBar, fire, venue), berlin))
        assertEquals(listOf(zoo), withoutStationWordOnlyMatches("Bahnhof Zoo", listOf(zoo, fire), berlin))
        assertEquals(listOf(suedkreuz), withoutStationWordOnlyMatches("S Südkreuz Bhf", listOf(suedkreuz, fire), berlin))
        assertEquals(listOf(suedkreuz), withoutStationWordOnlyMatches("Südkreuz Bahnhof", listOf(suedkreuz, pump), berlin))
        // Only station and town words: nothing goes.
        assertEquals(listOf(hbf, venue, fire), withoutStationWordOnlyMatches("Hauptbahnhof", listOf(hbf, venue, fire), berlin))
        assertEquals(listOf(hbf, venue, fire), withoutStationWordOnlyMatches("Berlin Hbf", listOf(hbf, venue, fire), berlin))
        assertEquals(listOf(venue, hbf, pump), withoutStationWordOnlyMatches("Station Berlin", listOf(venue, hbf, pump), berlin))
        assertEquals(listOf(venue, hbf), withoutStationWordOnlyMatches("Bahnhof", listOf(venue, hbf), berlin))
        // Through the whole search as well: the station and the bar of the name stay, the stray stop goes.
        val names = merged("Zoo Station", transitous = listOf(zoo, fire), osm = listOf(zooBar)).map { it.name }
        assertTrue(names.toString(), names.any { it.startsWith("S+U Zoologischer Garten") })
        assertTrue(names.toString(), "Zoo Station" in names)
        assertFalse(names.toString(), "Feuerwache" in names)
        assertEquals("Station Berlin", merged("Station Berlin", transitous = listOf(hbf), osm = listOf(venue)).map { it.name }.firstOrNull { it == "Station Berlin" })
    }

    /**
     * rv135 review: without a known region no place lies "in the region" (as withoutFarNamesakes:
     * nothing goes), and a place without a position is kept, as there.
     */
    @Test
    fun withoutARegionOrAPositionNothingIsDroppedByTheStationWordRule() {
        val tokyo = stop("tr:jp-tokyo-ja", "東京", 35.681 to 139.767, products = setOf("express"))
        val moscow = stop("tr:ru-moscow", "Москва Ярославская", 55.776 to 37.657, products = setOf("express"))
        assertEquals(listOf(tokyo, moscow), withoutStationWordOnlyMatches("Tokyo Station", listOf(tokyo, moscow), null))
        val nowhere = Stop("osm:nowhere", "Imbiss am Platz", null, null, null, kind = PlaceKind.Poi)
        assertEquals(listOf(tokyo, nowhere), withoutStationWordOnlyMatches("Tokyo Station", listOf(tokyo, nowhere), berlin))
    }
}
