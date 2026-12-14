package io.github.jnbp.nextstop.data

/*
 * rv118map (the owner, 11 December 2026): the page "Regionen & Daten" lists some 90 countries now. A
 * search field above the list finds a country by its name in German or English, or by the name
 * of one of its regions ("Bayern", "Bavaria" find Germany), without minding accents and umlauts
 * ("osterreich", "oesterreich" and "Österreich" find Austria). An empty query keeps the list as
 * it is. No Android: tested on the JVM (RegionSearchTest).
 */

/** The countries of [countries] that [query] finds, in their order; all of them for a blank query. */
fun countriesMatching(countries: List<RegionCountry>, query: String): List<RegionCountry> {
    val wanted = plainLetters(foldForSearch(query.trim()))
    if (wanted.isEmpty()) return countries
    return countries.filter { country -> countryMatches(country, wanted) }
}

/**
 * rv130: the countries the setup's region step shows as tiles: with a blank [query] the [first]
 * of them (all of them once "Alle N Länder" is open, [all]); with a query every country it finds
 * (see countriesMatching), as the search of "Regionen & Daten" does.
 */
fun setupCountriesShown(countries: List<RegionCountry>, query: String, all: Boolean, first: Int): List<RegionCountry> =
    if (query.isBlank()) (if (all) countries else countries.take(first)) else countriesMatching(countries, query)

/** Whether [country] holds the folded query [wanted] in one of its names or one of its regions' names. */
private fun countryMatches(country: RegionCountry, wanted: String): Boolean {
    if (nameHolds(country.nameDe, wanted) || nameHolds(country.nameEn, wanted)) return true
    // A region of a country of one row carries the country's name already.
    return !country.single && country.regions.any { nameHolds(it.nameDe, wanted) || nameHolds(it.nameEn, wanted) }
}

// The name folded both ways (umlauts dropped and spelled out) holds the query.
private fun nameHolds(name: String, wanted: String): Boolean =
    plainLetters(foldForSearch(name)).contains(wanted) || plainLetters(foldForSearch(name, umlautsSpelledOut = true)).contains(wanted)

// Letters with a stroke that no accent folding takes off ("Łódź" is found as "lodz").
private fun plainLetters(folded: String): String =
    if (folded.all { it.code < 0x80 }) folded else folded.replace('ł', 'l').replace('ø', 'o').replace('đ', 'd').replace('ı', 'i').replace("æ", "ae").replace("œ", "oe")

/*
 * rv118map (the owner): for Germany as a whole the page did not really say that long-distance trains
 * are there: its "Verkehrsunternehmen und Datenquellen" named the data sets of the feed list
 * (Amarillo bw, DELFI, KVV, ...), not DB Fernverkehr. DELFI is the nationwide timetable of all
 * German operators, the long-distance trains of DB Fernverkehr and the regional trains included;
 * live times come for the long-distance trains and for a part of the regional and local
 * operators (see RealtimeOffer.kt). The fold-out of Germany now says so first.
 */

/**
 * For the fold-out of [country]: how far the regional and local traffic of Germany has live
 * times where its nationwide timetable (DELFI) carries the whole country (long-distance trains
 * always have them, see realtimeOffer); null where that is not the case (another country, or a
 * table that does not name DELFI).
 */
fun germanyWideRealtime(country: RegionCountry): Support? {
    if (!country.code.equals("DE", ignoreCase = true)) return null
    val coverage = country.coverage ?: return null
    if (coverage.operators.none { it.name.trim().equals("DELFI", ignoreCase = true) }) return null
    return coverage.realtime ?: Support.Partly
}
