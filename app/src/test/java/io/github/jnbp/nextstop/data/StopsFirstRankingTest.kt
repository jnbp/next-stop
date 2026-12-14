package io.github.jnbp.nextstop.data

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv141: the merged ranking of a place search (all sources: the BVG, Transitous, OpenStreetMap),
 * table-driven. A stop or station comes before a point of interest or an address that answers
 * the query as well or about as well ("Zoo Station" typed: S+U Zoologischer Garten before the bar
 * "Zoo Station"). A place comes first only where it answers clearly better (the stops hold only a
 * generic word of it, as "Station Berlin": the venue), or where the query asks for a place: a
 * house number ("Kudamm 21"), a word of its kind ("Café", "Hotel", "Museum", "Bar"). Other names
 * of a station count as its name ("Zoo", "Bahnhof Zoo", "Hbf"). The sources list the places
 * before the stops here, as the worst case. Made-up ids; positions roughly real.
 */
class StopsFirstRankingTest {
    private val berlin = 52.520 to 13.405

    private fun stop(id: String, name: String, at: Pair<Double, Double>, products: Set<String> = setOf("bus"), areas: List<String> = emptyList()) =
        Stop(id, name, at.first, at.second, null, products = products, areas = areas)

    private fun poi(id: String, name: String, at: Pair<Double, Double>, detail: String? = null, areas: List<String> = listOf("Berlin"), kind: PlaceKind = PlaceKind.Poi, postcode: String? = null) =
        Stop(id, name, at.first, at.second, null, kind = kind, detail = detail, areas = areas, postcode = postcode)

    private fun address(id: String, name: String, at: Pair<Double, Double>, detail: String? = null, areas: List<String> = listOf("Berlin"), postcode: String? = null) =
        poi(id, name, at, detail, areas, PlaceKind.Address, postcode)

    private val rail = setOf("suburban", "subway", "regional", "bus")
    private val far = setOf("express", "regional", "suburban", "subway")

    // Berlin
    private val zoo = stop("vbb:zoo", "S+U Zoologischer Garten Bhf", 52.5070 to 13.3320, rail, listOf("Berlin"))
    private val zooBar = poi("osm:zoo-bar", "Zoo Station", 52.5060 to 13.3330, detail = "Bar")
    private val zooHafasBar = poi("vbb:poi-zoo-bar", "Berlin, Zoo Station (Bar)", 52.5061 to 13.3331)
    private val zooPark = poi("osm:zoo-park", "Zoo Berlin", 52.5085 to 13.3375, detail = "Zoo")
    private val zooPalast = poi("osm:zoo-palast", "Zoo Palast", 52.5055 to 13.3340, detail = "Kino")
    private val zooGarden = poi("vbb:poi-zoo", "Berlin, Zoologischer Garten", 52.5080 to 13.3370)
    private val alex = stop("vbb:alex", "S+U Alexanderplatz Bhf", 52.5219 to 13.4132, rail + "tram", listOf("Berlin"))
    private val alexBus = stop("vbb:alex-bus", "S+U Alexanderplatz Bhf/Dircksenstr.", 52.5225 to 13.4115, setOf("bus"), listOf("Berlin"))
    private val alexSquare = address("osm:alex-square", "Alexanderplatz", 52.5215 to 13.4120, detail = "Berlin, Mitte")
    private val alexa = poi("osm:alexa", "Alexa", 52.5197 to 13.4150, detail = "Einkaufszentrum")
    private val ostkreuz = stop("vbb:ostkreuz", "S Ostkreuz Bhf", 52.5030 to 13.4690, setOf("suburban", "regional", "tram", "bus"), listOf("Berlin"))
    private val ostkreuzPlace = poi("osm:ostkreuz", "Ostkreuz", 52.5032 to 13.4680, detail = "Bahnhof")
    private val ostbf = stop("vbb:ostbf", "S Ostbahnhof", 52.5100 to 13.4350, setOf("suburban", "regional", "express", "bus"), listOf("Berlin"))
    private val ostbfTr = stop("tr:de-ostbf", "Berlin Ostbahnhof", 52.5101 to 13.4348, setOf("express", "regional", "suburban"), listOf("Berlin"))
    private val ostbfPlace = poi("osm:ostbf", "Ostbahnhof", 52.5102 to 13.4352, detail = "Bahnhof")
    private val hbf = stop("vbb:hbf", "S+U Berlin Hauptbahnhof", 52.5250 to 13.3690, far + "bus", listOf("Berlin"))
    private val hbfPlace = poi("osm:hbf", "Hauptbahnhof", 52.5251 to 13.3695, detail = "Bahnhof")
    private val hbfHotel = poi("osm:hbf-hotel", "Hotel am Hauptbahnhof", 52.5260 to 13.3700, detail = "Hotel")
    private val potsdamHbf = stop("vbb:potsdam-hbf", "S Potsdam Hauptbahnhof", 52.3916 to 13.0670, setOf("suburban", "regional", "express", "tram"), listOf("Potsdam"))
    private val suedkreuz = stop("vbb:suedkreuz", "S Südkreuz Bhf", 52.4750 to 13.3650, setOf("suburban", "regional", "express", "bus"), listOf("Berlin"))
    private val gesundbrunnen = stop("vbb:gesundbrunnen", "S+U Gesundbrunnen Bhf", 52.5486 to 13.3884, setOf("suburban", "subway", "regional", "express"), listOf("Berlin"))
    private val venue = poi("osm:station-berlin", "Station Berlin", 52.4990 to 13.3810, detail = "Veranstaltungsort", areas = listOf("Berlin", "Kreuzberg"))
    private val kudammStop = stop("vbb:kudamm", "U Kurfürstendamm", 52.5036 to 13.3315, setOf("subway", "bus"), listOf("Berlin"))
    private val kudamm21 = address("osm:kudamm-21", "Kurfürstendamm 21", 52.5034 to 13.3300, detail = "10719 Berlin", postcode = "10719")
    private val kudammStreet = address("osm:kudamm", "Kurfürstendamm", 52.5010 to 13.3150, detail = "Berlin, Charlottenburg")
    private val kadewe = poi("osm:kadewe", "KaDeWe", 52.5015 to 13.3410, detail = "Kaufhaus")
    private val kaiserdamm = stop("vbb:kaiserdamm", "U Kaiserdamm", 52.5100 to 13.2810, setOf("subway"), listOf("Berlin"))
    private val einsteinCafe = poi("osm:einstein", "Café Einstein Stammhaus", 52.5020 to 13.3530, detail = "Café")
    private val einsteinLinden = poi("osm:einstein-linden", "Café Einstein Unter den Linden", 52.5170 to 13.3870, detail = "Café")
    private val einsteinufer = stop("vbb:einsteinufer", "Einsteinufer", 52.5150 to 13.3270, setOf("bus"), listOf("Berlin"))
    private val hermannplatz = stop("vbb:hermannplatz", "U Hermannplatz", 52.4867 to 13.4247, setOf("subway", "bus"), listOf("Berlin"))
    private val hermannSquare = address("osm:hermannplatz", "Hermannplatz", 52.4865 to 13.4245, detail = "Berlin, Neukölln")
    private val mexiko = stop("vbb:mexiko", "S Mexikoplatz", 52.4367 to 13.2328, setOf("suburban", "bus"), listOf("Berlin"))
    private val mexikoSquare = address("osm:mexiko", "Mexikoplatz", 52.4368 to 13.2330, detail = "Berlin, Zehlendorf")
    private val messeSued = stop("vbb:messe-sued", "S Messe Süd (Eichkamp)", 52.4983 to 13.2700, setOf("suburban", "bus"), listOf("Berlin"))
    private val messeEntrance = poi("osm:messe-sued", "Messe Berlin Eingang Süd", 52.4990 to 13.2720, detail = "Messe")
    private val ber = stop("vbb:ber", "S Flughafen BER - Terminal 1-2", 52.3640 to 13.5100, setOf("suburban", "regional", "express", "bus"), listOf("Schönefeld"))
    private val berAirport = poi("osm:ber", "Flughafen Berlin Brandenburg", 52.3667 to 13.5033, detail = "Flughafen", areas = listOf("Schönefeld"))
    private val berTerminal = poi("osm:ber-t1", "Flughafen BER Terminal 1", 52.3650 to 13.5090, detail = "Terminal", areas = listOf("Schönefeld"))
    private val philStop = stop("vbb:phil", "Philharmonie", 52.5100 to 13.3690, setOf("bus"), listOf("Berlin"))
    private val philHall = poi("osm:phil", "Philharmonie", 52.5098 to 13.3700, detail = "Konzerthaus")
    private val tor = stop("vbb:tor", "S+U Brandenburger Tor", 52.5163 to 13.3810, setOf("suburban", "subway", "bus"), listOf("Berlin"))
    private val torPlace = poi("osm:tor", "Brandenburger Tor", 52.5163 to 13.3777, detail = "Sehenswürdigkeit")
    private val adlon = poi("osm:adlon", "Hotel Adlon Kempinski", 52.5160 to 13.3800, detail = "Hotel")
    private val rathaus = stop("vbb:rathaus-steglitz", "S+U Rathaus Steglitz", 52.4560 to 13.3210, setOf("suburban", "subway", "bus"), listOf("Berlin"))
    private val rathausHall = poi("osm:rathaus-steglitz", "Rathaus Steglitz", 52.4565 to 13.3215, detail = "Rathaus")
    private val naturkunde = poi("osm:naturkunde", "Museum für Naturkunde", 52.5300 to 13.3790, detail = "Museum")
    private val naturkundeStop = stop("vbb:naturkunde", "U Naturkundemuseum", 52.5310 to 13.3820, setOf("subway", "tram"), listOf("Berlin"))

    // Abroad
    private val praha = stop("tr:cz-praha", "Praha hl.n.", 50.0830 to 14.4350, far, listOf("Praha", "Česko"))
    private val prahaPlace = poi("osm:praha", "Praha hlavní nádraží", 50.0832 to 14.4352, detail = "Bahnhof", areas = listOf("Praha", "Česko"))
    private val tokyo = stop("tr:jp-tokyo", "東京", 35.681 to 139.767, setOf("express", "regional", "subway"), listOf("Chiyoda", "Tokyo", "Japan"))
    private val tokyoPoi = poi("tr:jp-tokyo-poi", "Tokyo Station, Chiyoda", 35.6812 to 139.7671, detail = "Chiyoda", areas = listOf("Chiyoda", "Tokyo", "Japan"))
    private val tokyoHotel = poi("tr:jp-hotel", "Tokyo Station Hotel", 35.6800 to 139.7660, detail = "Hotel", areas = listOf("Chiyoda", "Tokyo", "Japan"))
    private val lyon = stop("tr:fr-lyon", "Paris Gare de Lyon", 48.8443 to 2.3743, far, listOf("Paris", "France"))
    private val lyonPlace = poi("osm:fr-lyon", "Gare de Lyon", 48.8445 to 2.3740, detail = "Bahnhof", areas = listOf("Paris", "France"))
    private val westbf = stop("tr:at-westbf", "Wien Westbahnhof", 48.1966 to 16.3378, setOf("regional", "express", "subway"), listOf("Wien", "Österreich"))
    private val westbfPlace = poi("osm:at-westbf", "Westbahnhof", 48.1968 to 16.3380, detail = "Bahnhof", areas = listOf("Wien", "Österreich"))
    private val westbfMall = poi("osm:at-westbf-mall", "BahnhofCity Wien West", 48.1970 to 16.3375, detail = "Einkaufszentrum", areas = listOf("Wien", "Österreich"))
    private val wienHbf = stop("tr:at-hbf", "Wien Hauptbahnhof", 48.1851 to 16.3770, setOf("regional", "express", "subway"), listOf("Wien", "Österreich"))
    private val wienHbfPlace = poi("osm:at-hbf", "Wien Hauptbahnhof", 48.1852 to 16.3772, detail = "Bahnhof", areas = listOf("Wien", "Österreich"))
    private val centraal = stop("tr:nl-ams", "Amsterdam Centraal", 52.3791 to 4.9003, far, listOf("Amsterdam", "Nederland"))
    private val centraalPlace = poi("osm:nl-ams", "Amsterdam Centraal", 52.3790 to 4.9000, detail = "Bahnhof", areas = listOf("Amsterdam", "Nederland"))
    private val grandCentral = stop("tr:us-gc", "Grand Central-42 St", 40.7527 to -73.9772, setOf("subway"), listOf("New York", "USA"))
    private val grandCentralPlace = poi("osm:us-gc", "Grand Central Terminal", 40.7528 to -73.9770, detail = "Bahnhof", areas = listOf("New York", "USA"))

    // rv141 review: false positives of queryAsksForPlace (a number or a kind word in the name of a station).
    private val hermannstr = stop("vbb:hermannstr", "S+U Hermannstr.", 52.4673 to 13.4317, rail, listOf("Berlin"))
    private val hermann1 = address("osm:hermann-1", "Hermannstraße 1", 52.4862 to 13.4248, detail = "12049 Berlin", postcode = "12049")
    private val hermannStreet = address("osm:hermannstr", "Hermannstraße", 52.4770 to 13.4280, detail = "Berlin, Neukölln")
    private val luftbruecke = stop("vbb:luftbruecke", "U Platz der Luftbrücke", 52.4855 to 13.3860, setOf("subway", "bus"), listOf("Berlin"))
    private val luftbrueckeSquare = address("osm:luftbruecke", "Platz der Luftbrücke", 52.4840 to 13.3870, detail = "Berlin, Tempelhof")
    private val museumsinsel = stop("vbb:museumsinsel", "U Museumsinsel", 52.5170 to 13.4000, setOf("subway"), listOf("Berlin"))
    private val museumsinselPlace = poi("osm:museumsinsel", "Museumsinsel", 52.5200 to 13.3980, detail = "Sehenswürdigkeit")
    private val kaiserdamm1 = address("osm:kaiserdamm-1", "Kaiserdamm 1", 52.5105 to 13.2950, detail = "14057 Berlin", postcode = "14057")
    private val kaiserdammStreet = address("osm:kaiserdamm", "Kaiserdamm", 52.5100 to 13.2800, detail = "Berlin, Charlottenburg")
    private val westend = stop("vbb:westend", "S Westend", 52.5185 to 13.2850, setOf("suburban", "bus"), listOf("Berlin"))
    private val westendArea = address("osm:westend", "Westend", 52.5150 to 13.2700, detail = "Berlin, Charlottenburg")
    private val berT1 = stop("vbb:ber-t1", "S Flughafen BER - Terminal 1-2", 52.3640 to 13.5100, setOf("suburban", "regional", "express", "bus"), listOf("Berlin"))
    private val hdv = stop("tr:fr-hdv", "Hôtel de Ville", 48.8574 to 2.3514, setOf("subway"), listOf("Paris", "France"))
    private val hdvHall = poi("osm:fr-hdv", "Hôtel de Ville", 48.8564 to 2.3525, detail = "Rathaus", areas = listOf("Paris", "France"))
    private val orsay = stop("tr:fr-orsay", "Musée d'Orsay", 48.8610 to 2.3250, setOf("suburban"), listOf("Paris", "France"))
    private val orsayMuseum = poi("osm:fr-orsay", "Musée d'Orsay", 48.8600 to 2.3266, detail = "Museum", areas = listOf("Paris", "France"))
    private val louvreRivoli = stop("tr:fr-louvre", "Louvre - Rivoli", 48.8608 to 2.3409, setOf("subway"), listOf("Paris", "France"))
    private val louvreMuseum = poi("osm:fr-louvre", "Musée du Louvre", 48.8606 to 2.3376, detail = "Museum", areas = listOf("Paris", "France"))
    private val timesSq = stop("tr:us-times", "Times Sq-42 St", 40.7553 to -73.9869, setOf("subway"), listOf("New York", "USA"))
    private val timesSquare = poi("osm:us-times", "Times Square 42", 40.7580 to -73.9855, detail = "Platz", areas = listOf("New York", "USA"))
    private val heathrow5 = stop("tr:gb-lhr5", "Heathrow Terminal 5", 51.4723 to -0.4900, setOf("regional", "subway"), listOf("London", "United Kingdom"))
    private val heathrow5Building = poi("osm:gb-lhr5", "Heathrow Terminal 5", 51.4720 to -0.4880, detail = "Terminal", areas = listOf("London", "United Kingdom"))
    private val terminal5 = poi("osm:gb-t5", "Terminal 5", 51.4718 to -0.4885, detail = "Terminal", areas = listOf("London", "United Kingdom"))
    private val berTerminalHafas = poi("vbb:poi-ber-t1", "Flughafen BER Terminal 1", 52.3650 to 13.5090, detail = "Terminal", areas = listOf("Schönefeld"))
    private val terminal1 = poi("osm:ber-t1-building", "Terminal 1", 52.3652 to 13.5085, detail = "Terminal", areas = listOf("Schönefeld"))
    private val lyonHdv = stop("tr:fr-lyon-hdv", "Hôtel de Ville - Louis Pradel", 45.7675 to 4.8363, setOf("subway"), listOf("Lyon", "France"))
    private val lyonHdvHall = poi("osm:fr-lyon-hdv", "Hôtel de Ville", 45.7670 to 4.8360, detail = "Rathaus", areas = listOf("Lyon", "France"))

    private class Case(val query: String, val bvg: List<Stop>, val transitous: List<Stop>, val osm: List<Stop>, val first: Stop)

    private val cases = listOf(
        Case("Zoo Station", listOf(zooHafasBar, zoo), listOf(), listOf(zooBar, zooPark), first = zoo),
        Case("Zoo", listOf(zooGarden, zoo), listOf(), listOf(zooPark, zooPalast, zooBar), first = zoo),
        Case("Bahnhof Zoo", listOf(zooGarden, zoo), listOf(), listOf(zooBar), first = zoo),
        Case("Zoo Station Bar", listOf(zoo), listOf(), listOf(zooBar), first = zooBar),
        Case("Alex", listOf(alex, alexBus), listOf(), listOf(alexa, alexSquare), first = alex),
        Case("Alexanderplatz", listOf(alex, alexBus), listOf(), listOf(alexSquare), first = alex),
        Case("Ostkreuz", listOf(ostkreuz), listOf(), listOf(ostkreuzPlace), first = ostkreuz),
        Case("Ostbahnhof", listOf(ostbf), listOf(ostbfTr), listOf(ostbfPlace), first = ostbf),
        Case("Berlin Ostbahnhof", listOf(ostbf), listOf(ostbfTr), listOf(ostbfPlace), first = ostbf),
        Case("Hbf", listOf(potsdamHbf, hbf), listOf(), listOf(hbfPlace, hbfHotel), first = hbf),
        Case("Berlin Hbf", listOf(hbf), listOf(), listOf(hbfPlace, hbfHotel), first = hbf),
        Case("Hauptbahnhof", listOf(potsdamHbf, hbf), listOf(), listOf(hbfPlace, hbfHotel), first = hbf),
        Case("Hotel am Hauptbahnhof", listOf(hbf), listOf(), listOf(hbfHotel), first = hbfHotel),
        Case("Station Berlin", listOf(hbf, suedkreuz, gesundbrunnen, ostbf), listOf(), listOf(venue), first = venue),
        Case("Kudamm 21", listOf(kudammStop), listOf(), listOf(kudammStreet, kudamm21), first = kudamm21),
        Case("Kudamm", listOf(kudammStop), listOf(), listOf(kudammStreet), first = kudammStop),
        Case("Kurfürstendamm", listOf(kudammStop), listOf(), listOf(kudammStreet), first = kudammStop),
        Case("KaDeWe", listOf(kaiserdamm), listOf(), listOf(kadewe), first = kadewe),
        Case("Café Einstein", listOf(einsteinufer), listOf(), listOf(einsteinLinden, einsteinCafe), first = einsteinLinden),
        Case("Einstein", listOf(einsteinufer), listOf(), listOf(einsteinCafe), first = einsteinufer),
        Case("Hermannplatz", listOf(hermannplatz), listOf(), listOf(hermannSquare), first = hermannplatz),
        Case("Mexikoplatz", listOf(mexiko), listOf(), listOf(mexikoSquare), first = mexiko),
        Case("Messe Süd", listOf(messeSued), listOf(), listOf(messeEntrance), first = messeSued),
        Case("Flughafen BER", listOf(ber), listOf(), listOf(berTerminal, berAirport), first = ber),
        Case("Philharmonie", listOf(philStop), listOf(), listOf(philHall), first = philStop),
        Case("Brandenburger Tor", listOf(tor), listOf(), listOf(torPlace), first = tor),
        Case("Hotel Adlon", listOf(tor), listOf(), listOf(adlon), first = adlon),
        Case("Rathaus Steglitz", listOf(rathaus), listOf(), listOf(rathausHall), first = rathaus),
        Case("Museum für Naturkunde", listOf(naturkundeStop), listOf(), listOf(naturkunde), first = naturkunde),
        Case("Naturkundemuseum", listOf(naturkundeStop), listOf(), listOf(naturkunde), first = naturkundeStop),
        Case("Praha hl.n.", listOf(), listOf(praha), listOf(prahaPlace), first = praha),
        Case("Tokyo Station", listOf(), listOf(tokyoPoi, tokyoHotel, tokyo), listOf(), first = tokyo),
        Case("Gare de Lyon", listOf(), listOf(lyon), listOf(lyonPlace), first = lyon),
        Case("Wien Westbahnhof", listOf(), listOf(westbf), listOf(westbfMall, westbfPlace), first = westbf),
        Case("Wien Hbf", listOf(), listOf(wienHbf), listOf(wienHbfPlace), first = wienHbf),
        Case("Amsterdam Centraal", listOf(), listOf(centraal), listOf(centraalPlace), first = centraal),
        Case("Grand Central", listOf(), listOf(grandCentral), listOf(grandCentralPlace), first = grandCentral),
    )

    // rv141 review: a number or a kind word in the name of a station does not make the query ask for a place.
    private val falsePositiveCases = listOf(
        Case("Hermannstraße 1", listOf(hermannstr), listOf(), listOf(hermannStreet, hermann1), first = hermann1),
        Case("Hermannstraße", listOf(hermannstr), listOf(), listOf(hermannStreet), first = hermannstr),
        Case("Platz der Luftbrücke", listOf(luftbruecke), listOf(), listOf(luftbrueckeSquare), first = luftbruecke),
        Case("Museumsinsel", listOf(museumsinsel), listOf(), listOf(museumsinselPlace), first = museumsinsel),
        Case("Kaiserdamm 1", listOf(kaiserdamm), listOf(), listOf(kaiserdammStreet, kaiserdamm1), first = kaiserdamm1),
        Case("Kaiserdamm", listOf(kaiserdamm), listOf(), listOf(kaiserdammStreet), first = kaiserdamm),
        Case("Westend", listOf(westend), listOf(), listOf(westendArea), first = westend),
        Case("Flughafen BER Terminal 1", listOf(berT1), listOf(), listOf(berTerminal, berAirport), first = berT1),
        // The provider lists its point of interest first and it scores as the station: the number is the station's.
        Case("Flughafen BER Terminal 1", listOf(berTerminalHafas, berT1), listOf(), listOf(berAirport), first = berT1),
        // A place named exactly as typed against a station that holds the words amid others: clearly better (two steps).
        Case("Terminal 1", listOf(berT1), listOf(), listOf(terminal1, berTerminal), first = terminal1),
        Case("Terminal 5", listOf(), listOf(heathrow5), listOf(terminal5), first = terminal5),
        Case("Hôtel de Ville", listOf(), listOf(lyonHdv), listOf(lyonHdvHall), first = lyonHdv),
        Case("Hôtel de Ville", listOf(), listOf(hdv), listOf(hdvHall), first = hdv),
        Case("Musée d'Orsay", listOf(), listOf(orsay), listOf(orsayMuseum), first = orsay),
        Case("Musée du Louvre", listOf(), listOf(louvreRivoli), listOf(louvreMuseum), first = louvreMuseum),
        Case("Louvre", listOf(), listOf(louvreRivoli), listOf(louvreMuseum), first = louvreRivoli),
        Case("Times Sq 42 St", listOf(), listOf(timesSq), listOf(timesSquare), first = timesSq),
        Case("Heathrow Terminal 5", listOf(), listOf(heathrow5), listOf(heathrow5Building), first = heathrow5),
    )

    private fun merged(case: Case): List<Stop> = mergeSearch(
        case.query,
        listOf(DataSource.Bvg to Result.success(case.bvg), DataSource.Transitous to Result.success(case.transitous)),
        Result.success(case.osm),
        10,
        berlin,
        berlin,
        covered = { _, _ -> true },
    )

    @Test
    fun everyQueryOfTheTableGivesItsExpectedFirstHit() {
        val wrong = cases.mapNotNull { case ->
            val list = merged(case)
            if (list.firstOrNull()?.id == case.first.id) null else "\"${case.query}\": expected ${case.first.name}, got ${list.map { it.name }}"
        }
        assertTrue("${wrong.size} of ${cases.size} wrong:\n" + wrong.joinToString("\n"), wrong.isEmpty())
    }

    @Test
    fun aNumberOrKindWordInTheNameOfAStationIsNoSignOfAPlace() {
        val wrong = falsePositiveCases.mapNotNull { case ->
            val list = merged(case)
            if (list.firstOrNull()?.id == case.first.id) null else "\"${case.query}\": expected ${case.first.name}, got ${list.map { it.name }}"
        }
        assertTrue("${wrong.size} of ${falsePositiveCases.size} wrong:\n" + wrong.joinToString("\n"), wrong.isEmpty())
    }

    @Test
    fun kindWordsOfOtherLanguagesAskForAPlace() {
        for (query in listOf("Musée Rodin", "Museo del Prado", "Ristorante Da Mario", "Boulangerie Paul", "Pharmacie Lafayette", "Farmacia Centrale", "Hôpital Lariboisière", "Ospedale Maggiore", "Muzeum Narodowe", "Teatro Real")) {
            assertTrue(query, queryAsksForPlace(searchTokens(query)))
        }
        // The same words in the name of the station that answers: the station.
        assertTrue(!queryAsksForPlace(searchTokens("Hôtel de Ville"), listOf(hdv)))
        assertTrue(!queryAsksForPlace(searchTokens("Musée d'Orsay"), listOf(orsay)))
        assertTrue(!queryAsksForPlace(searchTokens("Times Sq 42 St"), listOf(timesSq)))
        // A stop that bears the word but does not answer the query by its name changes nothing.
        assertTrue(queryAsksForPlace(searchTokens("Hotel Adlon"), listOf(hdv)))
        assertTrue(queryAsksForPlace(searchTokens("Hermannstraße 1"), listOf(hermannstr, berT1)))
    }

    @Test
    fun aLongListIsRankedQuickly() {
        // rv141 review: 600 answers (stops and places of the same words) in well under a second.
        val many = (0 until 300).flatMap { i ->
            listOf(
                stop("vbb:s$i", "S+U Zoologischer Garten $i", 52.50 + i * 1e-4 to 13.33, rail, listOf("Berlin")),
                poi("osm:p$i", "Zoo Station $i", 52.50 + i * 1e-4 to 13.34),
            )
        }
        repeat(2) { rankPlaces("Zoo Station", many, berlin, berlin) }
        val start = System.nanoTime()
        val ranked = rankPlaces("Zoo Station", many, berlin, berlin)
        val millis = (System.nanoTime() - start) / 1_000_000
        assertTrue("$millis ms", millis < 1_000)
        assertTrue(ranked.size == many.size)
    }

    @Test
    fun theExpectedHitIsNeverDroppedAndTheOtherAnswersStay() {
        // The rule orders; it drops nothing the sources found and that answers the query.
        for (case in cases) {
            val names = merged(case).map { it.id }
            assertTrue("${case.query}: $names", case.first.id in names)
        }
        val zooList = merged(cases.first()).map { it.id }
        assertTrue(zooList.toString(), "osm:zoo-bar" in zooList)
        val venueList = merged(cases.first { it.query == "Station Berlin" }).map { it.id }
        assertTrue(venueList.toString(), "vbb:hbf" in venueList)
    }

    @Test
    fun aPlaceQueryIsToldFromAStationQuery() {
        for (query in listOf("Kudamm 21", "Café Einstein", "Hotel Adlon", "Museum für Naturkunde", "Zoo Station Bar", "Restaurant am See", "Invalidenstr. 3")) {
            assertTrue(query, queryAsksForPlace(searchTokens(query)))
        }
        for (query in listOf("Zoo Station", "Alex", "Hbf", "Station Berlin", "Messe Süd", "Flughafen BER", "Museumsinsel", "Praha hl.n.", "U2", "S1")) {
            assertTrue(query, !queryAsksForPlace(searchTokens(query)))
        }
    }
}
