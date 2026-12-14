package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** rv118map: the search of the countries on the page "Regionen & Daten", and what it says of Germany as a whole. */
class RegionSearchTest {
    private val names = mapOf(
        "DE" to ("Deutschland" to "Germany"), "AT" to ("Österreich" to "Austria"), "FR" to ("Frankreich" to "France"),
        "CZ" to ("Tschechien" to "Czechia"), "PL" to ("Polen" to "Poland"),
    )
    private val countryName = { code: String, german: Boolean -> names[code]?.let { if (german) it.first else it.second } ?: code }
    private val delfi = CountryCoverage(
        Support.Yes, Support.Partly, Support.Partly, feeds = 6, realtimeFeeds = 5,
        operators = listOf(RegionOperator("Amarillo bw", true, false), RegionOperator("DELFI", true, true), RegionOperator("KVV", true, false)),
    )
    private val coverage = RegionCoverage(
        "2026-12-01",
        mapOf(
            "DE" to delfi,
            "AT" to CountryCoverage(Support.Yes, Support.Partly, null),
            "FR" to CountryCoverage(Support.Yes, Support.Partly, Support.Partly),
            "CZ" to CountryCoverage(Support.Yes, Support.Yes, null),
            "PL" to CountryCoverage(Support.Yes, Support.Yes, Support.Yes),
        ),
    )

    private fun row(id: String, de: String, en: String, country: String) =
        RegionRow(id, de, en, country, RegionPackState.Available, 0, "", regionQuality(false, coverage.of(country), PackContents.NONE))

    private val rows = listOf(
        row("bayern", "Bayern", "Bavaria", "DE"),
        row("thueringen", "Thüringen", "Thuringia", "DE"),
        row("berlin", "Berlin", "Berlin", "DE"),
        row("austria", "Österreich", "Austria", "AT"),
        row("country-fr", "Frankreich", "France", "FR"),
        row("country-cz", "Tschechien", "Czechia", "CZ"),
        row("poland-slaskie", "Schlesien", "Silesia", "PL"),
        row("poland-lodzkie", "Łódź", "Łódź", "PL"),
    )
    private val countries = regionCountries(rows, coverage, countryName, german = true)

    private fun found(query: String) = countriesMatching(countries, query).map { it.code }

    @Test
    fun theSetupStepShowsTheFirstTilesUntilSearched() {
        assertEquals(countries.take(2), setupCountriesShown(countries, "", all = false, first = 2))
        assertEquals(countries, setupCountriesShown(countries, " ", all = true, first = 2))
        // A query shows every country it finds, beyond the first tiles, as the regions page does.
        assertEquals(listOf("PL"), setupCountriesShown(countries, "lodz", all = false, first = 2).map { it.code })
        assertEquals(listOf("DE"), setupCountriesShown(countries, "Bavaria", all = false, first = 1).map { it.code })
        assertEquals(countriesMatching(countries, "o"), setupCountriesShown(countries, "o", all = false, first = 1))
        assertEquals(emptyList<RegionCountry>(), setupCountriesShown(countries, "Atlantis", all = true, first = 2))
    }

    @Test
    fun aBlankQueryKeepsTheWholeList() {
        assertEquals(countries, countriesMatching(countries, ""))
        assertEquals(countries, countriesMatching(countries, "   "))
    }

    @Test
    fun countriesByTheirGermanOrEnglishName() {
        assertEquals(listOf("FR"), found("frank"))
        assertEquals(listOf("FR"), found("France"))
        assertEquals(listOf("DE"), found("GERMANY"))
        assertEquals(listOf("CZ"), found("tschech"))
        assertEquals(listOf("CZ"), found("czech"))
    }

    @Test
    fun accentsAndUmlautsDoNotMatter() {
        assertEquals(listOf("AT"), found("Österreich"))
        assertEquals(listOf("AT"), found("osterreich"))
        assertEquals(listOf("AT"), found("Oesterreich"))
        assertEquals(listOf("DE"), found("thuringen"))
        assertEquals(listOf("DE"), found("Thueringen"))
        assertEquals(listOf("PL"), found("lodz"))
    }

    @Test
    fun aRegionNameFindsItsCountry() {
        assertEquals(listOf("DE"), found("Bayern"))
        assertEquals(listOf("DE"), found("bavaria"))
        assertEquals(listOf("PL"), found("silesia"))
    }

    @Test
    fun nothingFoundIsAnEmptyList() {
        assertEquals(emptyList<String>(), found("xyzq"))
    }

    @Test
    fun germanyAsAWholeIsSaidToComeThroughDelfi() {
        val germany = countries.first { it.code == "DE" }
        assertEquals(Support.Partly, germanyWideRealtime(germany))
        // Other countries, or a table without DELFI: nothing of the kind.
        assertNull(germanyWideRealtime(countries.first { it.code == "AT" }))
        assertNull(germanyWideRealtime(germany.copy(coverage = delfi.copy(operators = listOf(RegionOperator("KVV", true, false))))))
        assertNull(germanyWideRealtime(germany.copy(coverage = null)))
    }
}
