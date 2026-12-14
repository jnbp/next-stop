package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RegionCoverageTest {
    private val table = parseRegionCoverage(
        """{"format":1,"generated":"2026-12-02","countries":{
            "DE":{"timetable":"yes","realtime":"partly","alerts":"unknown","feeds":120,"realtimeFeeds":30},
            "LU":{"timetable":"yes","realtime":"yes","alerts":"partly"},
            "HU":{"timetable":"yes","realtime":"no","alerts":"no"},
            "XXL":{"timetable":"yes"}}}""",
    )
    private val full = PackContents(stations = true, walks = true, boarding = true)
    private val names = mapOf(
        "berlin" to Triple("Berlin", "Berlin", "DE"),
        "brandenburg" to Triple("Brandenburg", "Brandenburg", "DE"),
        "bayern" to Triple("Bayern", "Bavaria", "DE"),
        "luxembourg" to Triple("Luxemburg", "Luxembourg", "LU"),
    )

    @Test
    fun readsTheTableAndKnowsWhatItDoesNotKnow() {
        assertEquals(CountryCoverage(Support.Yes, Support.Partly, null, feeds = 120, realtimeFeeds = 30), table.of("DE"))
        assertEquals(table.of("DE"), table.of("de"))
        assertEquals(CountryCoverage(Support.Yes, Support.No, Support.No), table.of("HU"))
        assertNull(table.of("FR"))
        assertEquals(setOf("DE", "LU", "HU"), table.countryCodes)
        // The placeholder of the repository, a newer format and rubbish: nothing is known.
        assertEquals(emptySet<String>(), parseRegionCoverage("""{"format":1,"generated":"","countries":{}}""").countryCodes)
        assertEquals(emptySet<String>(), parseRegionCoverage("""{"format":2,"countries":{"DE":{"timetable":"yes"}}}""").countryCodes)
        assertEquals(emptySet<String>(), parseRegionCoverage("<html>").countryCodes)
    }

    @Test
    fun theVerdictInOneWord() {
        // Berlin: the app's own sources and everything measured.
        assertEquals(RegionVerdict.VeryGood, regionQuality(true, null, full).verdict)
        // Live times only in part: good, whatever the pack holds.
        assertEquals(RegionVerdict.Good, regionQuality(false, table.of("DE"), full).verdict)
        assertEquals(RegionVerdict.Good, regionQuality(false, table.of("DE"), PackContents.NONE).verdict)
        // Live times throughout: very good only with measured walks.
        assertEquals(RegionVerdict.VeryGood, regionQuality(false, table.of("LU"), full).verdict)
        assertEquals(RegionVerdict.Good, regionQuality(false, table.of("LU"), PackContents(true, false, false)).verdict)
        // No live times: a plan, however good the station data.
        assertEquals(RegionVerdict.TimetableOnly, regionQuality(false, table.of("HU"), full).verdict)
        // Nothing known: the app does not guess, even with a pack.
        assertEquals(RegionVerdict.Unknown, regionQuality(false, null, full).verdict)
        assertEquals(RegionVerdict.Unknown, regionVerdict(RegionQuality(Support.Yes, null, null, Support.Yes, Support.Yes)))
        assertEquals(RegionVerdict.Unknown, regionVerdict(RegionQuality(Support.No, Support.No, Support.No, Support.No, Support.No)))
    }

    @Test
    fun theMarksOfThePackComeFromWhatIsOnThePhone() {
        val none = regionQuality(false, table.of("LU"), PackContents.NONE)
        assertEquals(Support.No, none.stationPaths)
        assertEquals(Support.No, none.boardingHints)
        val stations = regionQuality(false, table.of("LU"), PackContents(true, false, false))
        assertEquals(Support.Partly, stations.stationPaths)
        val all = regionQuality(false, table.of("LU"), full)
        assertEquals(Support.Yes, all.stationPaths)
        assertEquals(Support.Yes, all.boardingHints)
        assertEquals(Support.Partly, all.alerts)
        assertNull(regionQuality(false, table.of("DE"), full).alerts)
    }

    @Test
    fun theOverviewListsBerlinThenPacksThenCountries() {
        val cover = setOf(regionCoverCell(496, 61))
        val file = RegionPackFile("osm-luxembourg.json", "a.gz", "gzip", 160_000, "a".repeat(64), 700_000, "b".repeat(64))
        val manifest = RegionManifest(2, "2026-12-02", "", 0.1, listOf(RegionPack("luxembourg", "Luxemburg", "Luxembourg", "LU", "2026-12-01", listOf(file), cover)))
        val rows = regionRows(
            manifest = manifest,
            installed = emptyList(),
            bundled = listOf(BundledRegion("bayern", full), BundledRegion("brandenburg", full)),
            coverage = table,
            knownRegions = names,
            countryName = { code, german -> if (german) "Land $code" else "Country $code" },
        )
        assertEquals(listOf("berlin", "bayern", "brandenburg", "luxembourg", "country-hu"), rows.map { it.id })
        assertEquals(RegionPackState.BuiltIn, rows[0].pack)
        assertEquals(RegionVerdict.VeryGood, rows[0].quality.verdict)
        assertEquals(RegionPackState.Bundled, rows[1].pack)
        assertEquals(RegionVerdict.Good, rows[1].quality.verdict)
        // Brandenburg: the app's own sources.
        assertEquals(RegionVerdict.VeryGood, rows[2].quality.verdict)
        // Luxembourg: a pack to download, nothing on the phone yet.
        assertEquals(RegionPackState.Available, rows[3].pack)
        assertEquals(160_000L, rows[3].bytes)
        assertEquals(Support.No, rows[3].quality.stationPaths)
        assertEquals(RegionVerdict.Good, rows[3].quality.verdict)
        assertEquals("Luxemburg", rows[3].name("de"))
        // Hungary: a country of the table without a pack.
        // The numbers behind the marks go with the rows that take them from the table, not with Berlin and Brandenburg.
        assertEquals(120, rows[1].coverage?.feeds)
        assertEquals(30, rows[1].coverage?.realtimeFeeds)
        assertNull(rows[0].coverage)
        assertNull(rows[2].coverage)
        assertEquals("Land HU", rows[4].nameDe)
        assertEquals(RegionPackState.None, rows[4].pack)
        assertEquals(RegionVerdict.TimetableOnly, rows[4].quality.verdict)
    }

    @Test
    fun berlinIsAPackLikeTheOthersWhereTheAppDoesNotHaveItBuiltIn() {
        val berlinCover = setOf(regionCoverCell(525, 134))
        val file = RegionPackFile("osm-berlin.json", "b.gz", "gzip", 440_000, "a".repeat(64), 2_770_000, "b".repeat(64))
        val manifest = RegionManifest(2, "", "", 0.1, listOf(RegionPack("berlin", "Berlin", "Berlin", "DE", "2026-11-13", listOf(file), berlinCover)))
        val offered = regionRows(manifest, emptyList(), emptyList(), table, names, { c, _ -> c }, berlinBuiltIn = false)
        val berlin = offered.first { it.id == "berlin" }
        assertEquals(RegionPackState.Available, berlin.pack)
        assertEquals(440_000L, berlin.bytes)
        // Its own sources still answer there; what changes is the station data, which is not on the phone yet.
        assertEquals(Support.No, berlin.quality.stationPaths)
        assertNull(berlin.coverage)
        assertEquals(1, offered.count { it.id == "berlin" })
        val onPhone = InstalledRegion("berlin", "Berlin", "Berlin", "2026-11-13", listOf("osm-berlin.json", "transfer-walks-berlin.json", "osm-change-positions-berlin.ndjson"), 2_770_000, berlinCover)
        val loaded = regionRows(manifest, listOf(onPhone), emptyList(), table, names, { c, _ -> c }, berlinBuiltIn = false).first { it.id == "berlin" }
        assertEquals(RegionPackState.Installed, loaded.pack)
        assertEquals(RegionVerdict.VeryGood, loaded.quality.verdict)
        // Without a manifest and not loaded it is still listed, with nothing to load.
        val offline = regionRows(null, emptyList(), emptyList(), RegionCoverage.EMPTY, names, { c, _ -> c }, berlinBuiltIn = false)
        assertEquals(listOf("berlin"), offline.map { it.id })
        assertEquals(RegionPackState.None, offline[0].pack)
        // Whether this build has it built in: by the files at the top of its assets.
        assertEquals(true, berlinBuiltIn(listOf("osm-berlin.json", "osm-regions", "region-coverage.json")))
        assertEquals(false, berlinBuiltIn(listOf("osm-regions", "region-coverage.json", "vbb-change-positions.ndjson")))
    }

    @Test
    fun anInstalledPackShowsItsBytesAndAnUpdate() {
        val cover = setOf(regionCoverCell(496, 61))
        val file = RegionPackFile("osm-luxembourg.json", "a.gz", "gzip", 160_000, "a".repeat(64), 700_000, "b".repeat(64))
        val manifest = RegionManifest(2, "", "", 0.1, listOf(RegionPack("luxembourg", "Luxemburg", "Luxembourg", "LU", "2027-01-15", listOf(file), cover)))
        val onPhone = InstalledRegion("luxembourg", "Luxemburg", "Luxembourg", "2026-12-01", listOf("osm-luxembourg.json", "transfer-walks-luxembourg.json"), 710_000, cover)
        val update = regionRows(manifest, listOf(onPhone), emptyList(), table, names, { c, _ -> c }).first { it.id == "luxembourg" }
        assertEquals(RegionPackState.UpdateAvailable, update.pack)
        assertEquals(160_000L, update.bytes)
        assertEquals(Support.Yes, update.quality.stationPaths)
        assertEquals(RegionVerdict.VeryGood, update.quality.verdict)
        val same = regionRows(manifest.copy(regions = manifest.regions.map { it.copy(dataDate = "2026-12-01") }), listOf(onPhone), emptyList(), table, names, { c, _ -> c })
            .first { it.id == "luxembourg" }
        assertEquals(RegionPackState.Installed, same.pack)
        assertEquals(710_000L, same.bytes)
        // Without a manifest (no host set, or offline) the installed pack is still listed.
        val offline = regionRows(null, listOf(onPhone), emptyList(), RegionCoverage.EMPTY, emptyMap(), { c, _ -> c })
        assertEquals(listOf("berlin", "luxembourg"), offline.map { it.id })
        assertEquals(RegionVerdict.Unknown, offline[1].quality.verdict)
        assertEquals(RegionVerdict.VeryGood, offline[0].quality.verdict)
    }

    @Test
    fun theBundledPacksAreReadFromTheNamesOfTheirFiles() {
        val assets = listOf(
            "index.json", "osm-bayern.json", "transfer-walks-bayern.json", "transfer-paths-bayern.json",
            "osm-change-positions-bayern.ndjson", "osm-bremen.json", "transfer-walks-bremen.json", "osm-saarland.json",
        )
        assertEquals(
            listOf(
                BundledRegion("bayern", PackContents(true, true, true)),
                BundledRegion("bremen", PackContents(true, true, false)),
                BundledRegion("saarland", PackContents(true, false, false)),
            ),
            bundledRegions(assets),
        )
        assertEquals(emptyList<BundledRegion>(), bundledRegions(listOf("index.json")))
        assertEquals(16, GERMAN_REGION_NAMES.size)
    }

    @Test
    fun outsideEveryPackWithWalksAChangeIsARuleOfThumb() {
        val berlin = { latitude: Double, longitude: Double -> latitude in 52.33..52.68 && longitude in 13.08..13.77 }
        val bavaria = setOf(regionCoverCell(481, 115))
        val munich = 48.14 to 11.56
        val budapest = 47.50 to 19.04
        val mitte = 52.52 to 13.40
        assertEquals(false, ratedByRuleOfThumb(listOf(mitte), berlin, emptyList()))
        assertEquals(false, ratedByRuleOfThumb(listOf(mitte, munich), berlin, listOf(bavaria)))
        assertEquals(true, ratedByRuleOfThumb(listOf(mitte, munich), berlin, emptyList()))
        assertEquals(true, ratedByRuleOfThumb(listOf(munich, budapest), berlin, listOf(bavaria)))
        assertEquals(false, ratedByRuleOfThumb(emptyList(), berlin, emptyList()))
    }

    @Test
    fun readsTheTableTheToolMadeFromTheRealFeedList() {
        // tools/build_region_coverage.py on Transitous's feeds of 2026-12-01, four of its rows as written.
        val real = parseRegionCoverage(
            """{"format":1,"generated":"2026-12-01","source":"Transitous feed list, https://github.com/public-transport/transitous","countries":{
            "CH":{"timetable":"yes","realtime":"yes","alerts":"yes","feeds":2,"realtimeFeeds":1,"alertFeeds":1,"realtimeSources":2},
            "DE":{"timetable":"yes","realtime":"partly","alerts":"partly","feeds":83,"realtimeFeeds":5,"alertFeeds":1,"realtimeSources":7},
            "HU":{"timetable":"yes","realtime":"yes","alerts":"yes","feeds":88,"realtimeFeeds":68,"alertFeeds":67,"realtimeSources":137},
            "LU":{"timetable":"yes","realtime":"no","alerts":"no","feeds":1,"realtimeFeeds":0,"alertFeeds":0,"realtimeSources":0}}}""",
        )
        assertEquals("2026-12-01", real.generated)
        assertEquals(CountryCoverage(Support.Yes, Support.Yes, Support.Yes, 88, 68, 67), real.of("HU"))
        assertEquals(RegionVerdict.VeryGood, regionQuality(false, real.of("CH"), full).verdict)
        assertEquals(RegionVerdict.Good, regionQuality(false, real.of("DE"), full).verdict)
        assertEquals(RegionVerdict.TimetableOnly, regionQuality(false, real.of("LU"), full).verdict)
    }

    @Test
    fun readsTheOperatorsOfACountry() {
        val table = parseRegionCoverage(
            """{"format":1,"generated":"2026-12-01","countries":{
            "HU":{"timetable":"yes","realtime":"yes","alerts":"yes","feeds":88,"realtimeFeeds":68,"alertFeeds":67,
                  "operators":[["BKK",1],["MAV",3],["Volan ajka",0],["",1],"junk",["Only alerts",2]],"operatorsMore":48},
            "LU":{"timetable":"yes","realtime":"no","alerts":"no","feeds":1,"operators":[["Administration des transports publics",0]]}}}""",
        )
        val hungary = table.of("HU")!!
        assertEquals(
            listOf(RegionOperator("BKK", true, false), RegionOperator("MAV", true, true), RegionOperator("Volan Ajka", false, false), RegionOperator("Only Alerts", false, true)),
            hungary.operators,
        )
        assertEquals(48, hungary.operatorsMore)
        assertEquals(0, table.of("LU")!!.operatorsMore)
        assertEquals(1, table.of("LU")!!.operators.size)
        assertEquals(false, hungary.datasetsOnly)
    }

    @Test
    fun readsACountryWhoseFeedsAreCountedOnly() {
        val table = parseRegionCoverage(
            """{"format":1,"generated":"2026-12-01","countries":{
            "FR":{"timetable":"yes","realtime":"partly","alerts":"partly","feeds":459,"realtimeFeeds":205,"alertFeeds":35,"datasetsOnly":true}}}""",
        )
        val france = table.of("FR")!!
        assertEquals(true, france.datasetsOnly)
        assertEquals(459, france.feeds)
        assertEquals(205, france.realtimeFeeds)
        assertEquals(emptyList<RegionOperator>(), france.operators)
    }
}
