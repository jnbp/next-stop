package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv105world: the packs of the whole world (tools/world-packs.tsv): a manifest of many countries,
 * countries of many regions (the United States, France, Japan), a country cut out of another's
 * extract (Singapore in the cover of Malaysia), countries too small for the outlines of the map.
 */
class RegionWorldTest {
    private val sha = "a".repeat(64)

    // A region of the manifest whose cover is the cells of the boxes (south, west, north, east in degrees, cells of 0.1).
    private fun region(id: String, country: String, vararg boxes: DoubleArray): String {
        val runs = boxes.flatMap { b ->
            val r0 = Math.floor(b[0] / 0.1).toLong()
            val r1 = Math.floor(b[2] / 0.1).toLong()
            val c0 = Math.floor(b[1] / 0.1).toLong()
            val c1 = Math.floor(b[3] / 0.1).toLong()
            (r0..r1).map { "[$it,$c0,$c1]" }
        }
        return """{"id":"$id","name":{"de":"$id-de","en":"$id"},"country":"$country","dataDate":"2026-12-10",""" +
            """"files":[{"name":"osm-$id.json","url":"20261210-osm-$id.json.gz","compression":"gzip","size":1000,"sha256":"$sha","rawSize":4000,"rawSha256":"$sha"}],""" +
            """"cover":[${runs.joinToString(",")}],"stations":{"platforms":1,"entrances":2,"lifts":0}}"""
    }

    private fun box(s: Double, w: Double, n: Double, e: Double) = doubleArrayOf(s, w, n, e)

    private val manifestText = """{"format":2,"generated":"2026-12-10","attribution":"OSM","cell":0.1,"regions":[""" + listOf(
        region("bayern", "DE", box(48.0, 11.4, 48.3, 11.8)),
        region("poland-slaskie", "PL", box(50.2, 18.9, 50.3, 19.1)),
        region("us-new-york", "US", box(40.6, -74.1, 40.9, -73.8)),
        region("us-california", "US", box(37.7, -122.5, 37.9, -122.3), box(34.0, -118.4, 34.1, -118.2)),
        region("us-nevada", "US", box(36.1, -115.3, 36.2, -115.1)),
        region("france-ile-de-france", "FR", box(48.8, 2.2, 48.9, 2.4)),
        region("france-alsace", "FR", box(48.5, 7.7, 48.6, 7.8)),
        region("japan-kanto", "JP", box(35.6, 139.6, 35.8, 139.8)),
        region("malaysia", "MY", box(1.2, 103.5, 1.5, 104.1), box(3.0, 101.6, 3.2, 101.8)),
        region("singapore", "SG", box(1.25, 103.6, 1.45, 104.0)),
    ).joinToString(",") + "]}"

    private val manifest = (parseRegionManifest(manifestText) as RegionManifestResult.Ok).manifest
    private val coverage = RegionCoverage(
        "2026-12-01",
        listOf("DE", "PL", "US", "FR", "JP", "MY", "SG", "MX", "CH").associateWith { CountryCoverage(Support.Yes, Support.Partly, Support.Partly) },
    )
    private val countryName = { code: String, _: Boolean -> "name-$code" }
    private val rows = regionRows(manifest, emptyList(), emptyList(), coverage, GERMAN_REGION_NAMES, countryName, berlinBuiltIn = false)

    @Test
    fun aManifestOfManyCountriesIsReadWholeAndLookedUpById() {
        assertEquals(10, manifest.regions.size)
        assertEquals("US", manifest.region("us-nevada")?.country)
        assertNull(manifest.region("us-texas"))
        assertEquals(listOf("us-california", "us-nevada", "us-new-york"), manifest.regions.filter { it.country == "US" }.map { it.id }.sorted())
    }

    @Test
    fun countriesOfManyRegionsAreGroupedAndThoseWithoutPacksStayCountries() {
        val countries = regionCountries(rows, coverage, countryName, german = false).associateBy { it.code }
        val us = countries.getValue("US")
        assertFalse(us.single)
        assertEquals(3, us.regions.size)
        assertEquals("name-US", us.nameEn)
        assertEquals(2, countries.getValue("FR").regions.size)
        // One pack: the country under the pack's name.
        assertTrue(countries.getValue("SG").single)
        assertTrue(countries.getValue("JP").single)
        // A country of the table without a pack keeps its own row; one with packs has none.
        assertEquals("country-mx", countries.getValue("MX").regions.single().id)
        assertTrue(rows.none { it.id == "country-us" || it.id == "country-fr" })
        // Berlin is a pack of the host like the others (not in this manifest): listed, nothing to load.
        assertNotNull(rows.firstOrNull { it.id == "berlin" })
        assertTrue(rows.filter { it.country == "US" }.all { it.pack == RegionPackState.Available })
    }

    @Test
    fun theSmallerRegionWinsWhereOneLiesInAnother() {
        val covers = manifest.regions.map { it.id to it.cover }
        val noBerlin = { _: Double, _: Double -> false }
        // Singapore lies in the cover of Malaysia too (one extract): Singapore, whatever the order.
        assertEquals("singapore", regionIdAt(1.30, 103.85, noBerlin, covers))
        assertEquals("singapore", regionIdAt(1.30, 103.85, noBerlin, covers.reversed()))
        assertEquals("malaysia", regionIdAt(3.1, 101.7, noBerlin, covers))
        assertEquals("us-nevada", regionIdAt(36.15, -115.2, noBerlin, covers))
        assertEquals("japan-kanto", regionIdAt(35.68, 139.7, noBerlin, covers))
        assertNull(regionIdAt(-33.9, 151.2, noBerlin, covers))
        // Berlin as a pack inside the cover of Brandenburg: Berlin.
        val brandenburg = coverFromRuns(org.json.JSONArray("[[523,130,138],[524,130,138],[525,130,138],[526,130,138]]"))
        val berlin = coverFromRuns(org.json.JSONArray("[[524,133,135],[525,133,135]]"))
        assertEquals("berlin", regionIdAt(52.52, 13.40, noBerlin, listOf("brandenburg" to brandenburg, "berlin" to berlin)))
        assertEquals("brandenburg", regionIdAt(52.35, 13.05, noBerlin, listOf("brandenburg" to brandenburg, "berlin" to berlin)))
    }

    @Test
    fun neighboursSharingTheCellsOfTheirBorderKeepTheOrderOfTheCovers() {
        val noBerlin = { _: Double, _: Double -> false }
        // Frankfurt (Oder) and Slubice share a cell of some 10 km: Brandenburg (on the phone, first)
        // stays "here" there, though the cover of Lubuskie is the smaller one.
        val brandenburg = coverFromRuns(org.json.JSONArray("[[522,130,145],[523,130,145],[524,130,145]]"))
        val lubuskie = coverFromRuns(org.json.JSONArray("[[522,145,152],[523,145,152]]"))
        assertFalse(coverLiesIn(lubuskie, brandenburg))
        assertEquals("brandenburg", regionIdAt(52.34, 14.55, noBerlin, listOf("brandenburg" to brandenburg, "poland-lubuskie" to lubuskie)))
        assertEquals("poland-lubuskie", regionIdAt(52.34, 14.55, noBerlin, listOf("poland-lubuskie" to lubuskie, "brandenburg" to brandenburg)))
        // Away from the border each its own, whatever the order.
        assertEquals("poland-lubuskie", regionIdAt(52.25, 15.05, noBerlin, listOf("brandenburg" to brandenburg, "poland-lubuskie" to lubuskie)))
        // One inside the other still wins, in any order: Singapore in Malaysia.
        val malaysia = manifest.region("malaysia")!!.cover
        val singapore = manifest.region("singapore")!!.cover
        assertTrue(coverLiesIn(singapore, malaysia))
        assertFalse(coverLiesIn(malaysia, singapore))
        assertEquals("singapore", regionIdAt(1.30, 103.85, noBerlin, listOf("malaysia" to malaysia, "singapore" to singapore, "malaysia" to malaysia)))
    }

    @Test
    fun aPlaceBetweenTheCoversOfACountryOfManyRegionsFindsTheNearest() {
        val position = 36.6 to -116.0 // in Nevada, some 80 km from the cover of Las Vegas, none nearer
        val distance = { id: String -> manifest.region(id)?.cover?.let { regionDistanceKm(it, position.first, position.second) } }
        assertEquals("us-nevada", nearestRegionOfCountry("US", rows, distance))
        // Too far from every region of its country: none.
        val desert = 41.5 to -117.0
        val far = { id: String -> manifest.region(id)?.cover?.let { regionDistanceKm(it, desert.first, desert.second) } }
        assertNull(nearestRegionOfCountry("US", rows, far))
        // Through regionOfPlace: the map says "US", there is no row "country-us".
        assertEquals("us-nevada", regionOfPlace(null, "US", listOf("CH"), rows) { nearestRegionOfCountry(it, rows, distance) })
        // A country of the table without packs still answers by its own row first.
        assertEquals("country-mx", regionOfPlace(null, "MX", emptyList(), rows) { nearestRegionOfCountry(it, rows, distance) })
        // Without a nearest function (as before): nothing for the United States.
        assertNull(regionOfPlace(null, "US", emptyList(), rows))
    }

    @Test
    fun countriesTooSmallForTheOutlinesGetABoxOfTheirOwn() {
        val base = parseCoverageMap(
            """
            c MY
            r 10000 100 500 0 0 500 -500 0
            c US
            r -12000 3000 4000 0 0 1500 -4000 0
            s DE bayern
            r 900 4700 400 0 0 300 -400 0
            """.trimIndent(),
        )
        val packs = manifest.regions.map { it.country to it.cover }
        val map = coverageMapWithPackAreas(base, packs)
        val added = map.areas.drop(base.areas.size).map { it.key }
        // Singapore, France, Japan and Poland have no outline in this small map; Germany has its state, the US and Malaysia theirs.
        assertEquals(listOf("FR", "JP", "PL", "SG"), added)
        val sg = map.area("SG")!!
        assertTrue(sg.holds(103.85, 1.30))
        assertTrue(sg.size < MAP_SMALL_AREA)
        // Tapped there, the box of Singapore (smaller) wins over Malaysia around it.
        assertEquals("SG", hitArea(map, 103.85, 1.30, tolerance = 0.0)?.key)
        assertEquals(listOf("singapore"), mapAreaRegions(sg, rows).map { it.id })
        // Nothing missing: the same map.
        assertTrue(coverageMapWithPackAreas(map, packs) === map)
    }

    @Test
    fun aTappedCountryOfManyRegionsCountsThemAndListsOnlyWhatMattersNow() {
        val states = (1..51).map { i ->
            RegionRow("us-$i", "S$i", "S$i", "US", if (i % 10 == 0) RegionPackState.Installed else RegionPackState.Available, 0, "", regionQuality(false, null, PackContents.NONE))
        }
        val listed = areaRows(states, hereId = "us-7", busy = { it == "us-33" })
        assertTrue(listed.summed)
        assertEquals(5, listed.loaded)
        assertEquals(51, listed.total)
        assertEquals(listOf("us-7", "us-33", "us-10"), listed.rows.map { it.id })
        val few = areaRows(states.take(3), hereId = null, busy = { false })
        assertFalse(few.summed)
        assertEquals(3, few.rows.size)
    }

    @Test
    fun nearnessMeasuresEachRegionOnce() {
        val countries = regionCountries(rows, coverage, countryName, german = false)
        var calls = 0
        val position = 40.7 to -74.0
        val distance = { id: String ->
            calls++
            manifest.region(id)?.cover?.let { regionDistanceKm(it, position.first, position.second) }
        }
        val ordered = countriesByNearness(countries, null, distance)
        assertEquals("US", ordered.first().code)
        assertEquals(rows.size, calls)
        calls = 0
        val us = ordered.first().regions
        assertEquals(listOf("us-new-york", "us-nevada", "us-california"), regionsByNearness(us, null, distance).map { it.id })
        assertEquals(us.size, calls)
    }

    @Test
    fun aManifestOfSomeThreeHundredRegionsIsReadAndFound() {
        val many = (0 until 300).map { i -> region("r$i", if (i < 150) "US" else "JP", box(30.0 + i * 0.1, -100.0, 30.0 + i * 0.1, -99.5)) }
        val text = """{"format":2,"generated":"2026-12-10","attribution":"OSM","cell":0.1,"regions":[${many.joinToString(",")}]}"""
        val parsed = (parseRegionManifest(text) as RegionManifestResult.Ok).manifest
        assertEquals(300, parsed.regions.size)
        assertEquals("JP", parsed.region("r299")?.country)
        assertEquals(listOf("r50"), parsed.regionsAt(35.05, -99.8).map { it.id })
        val all = regionRows(parsed, emptyList(), emptyList(), coverage, GERMAN_REGION_NAMES, countryName, berlinBuiltIn = false)
        assertEquals(301, all.count { it.pack != RegionPackState.None || it.id == "berlin" })
    }
}
