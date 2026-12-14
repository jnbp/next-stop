package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RegionOverviewTest {
    private val full = PackContents(stations = true, walks = true, boarding = true)
    private val names = mapOf(
        "DE" to ("Deutschland" to "Germany"), "PL" to ("Polen" to "Poland"), "LU" to ("Luxemburg" to "Luxembourg"),
        "AT" to ("Österreich" to "Austria"), "FR" to ("Frankreich" to "France"), "HU" to ("Ungarn" to "Hungary"),
    )
    private val countryName = { code: String, german: Boolean -> names[code]?.let { if (german) it.first else it.second } ?: code }
    private val coverage = RegionCoverage(
        "2026-12-01",
        mapOf(
            "DE" to CountryCoverage(Support.Yes, Support.Partly, Support.Partly),
            "PL" to CountryCoverage(Support.Yes, Support.Yes, Support.Yes),
            "LU" to CountryCoverage(Support.Yes, Support.No, Support.No),
            "AT" to CountryCoverage(Support.Yes, Support.Partly, null),
            "FR" to CountryCoverage(Support.Yes, Support.Partly, Support.Partly, operators = listOf(RegionOperator("Ametis", true, true)), operatorsMore = 363),
        ),
    )

    private fun row(id: String, de: String, en: String, country: String, pack: RegionPackState, contents: PackContents = PackContents.NONE, own: Boolean = false, bytes: Long = 0, full: Long = 0) =
        RegionRow(id, de, en, country, pack, bytes, "2026-12-01", regionQuality(own, coverage.of(country), contents), fullBytes = full)

    private val rows = listOf(
        row("berlin", "Berlin", "Berlin", "DE", RegionPackState.BuiltIn, full, own = true),
        row("bayern", "Bayern", "Bavaria", "DE", RegionPackState.Bundled, full),
        row("brandenburg", "Brandenburg", "Brandenburg", "DE", RegionPackState.Bundled, full, own = true),
        row("austria", "Österreich", "Austria", "AT", RegionPackState.Available, bytes = 1_800_000, full = 7_600_000),
        row("luxembourg", "Luxemburg", "Luxembourg", "LU", RegionPackState.Installed, PackContents(true, true, false), bytes = 700_000, full = 700_000),
        row("poland-slaskie", "Schlesien", "Silesia", "PL", RegionPackState.Installed, PackContents(true, true, false), bytes = 2_400_000, full = 2_400_000),
        row("poland-opolskie", "Oppeln", "Opole", "PL", RegionPackState.Available, bytes = 90_000, full = 380_000),
        row("poland-lodzkie", "Łódź", "Łódź", "PL", RegionPackState.UpdateAvailable, PackContents(true, true, false), bytes = 250_000, full = 1_000_000),
        row("country-fr", "Frankreich", "France", "FR", RegionPackState.None),
        row("atlantis", "Atlantis", "Atlantis", "", RegionPackState.Available, bytes = 5, full = 9),
    )

    @Test
    fun countriesWithTheUsersFirstThenByNameInTheLanguage() {
        val german = regionCountries(rows, coverage, countryName, german = true, first = "pl", compare = java.text.Collator.getInstance(java.util.Locale.GERMAN))
        // Poland first (asked for), then by German name; "Österreich" under O, not after Z.
        assertEquals(listOf("Polen", "Atlantis", "Deutschland", "Frankreich", "Luxemburg", "Österreich"), german.map { it.nameDe })
        val english = regionCountries(rows, coverage, countryName, german = false, first = null)
        assertEquals(listOf("Atlantis", "Austria", "France", "Germany", "Luxembourg", "Poland"), english.map { it.nameEn })
    }

    @Test
    fun aCountryOfOnePackHasNoLevelBelowIt() {
        val countries = regionCountries(rows, coverage, countryName, german = true).associateBy { it.code }
        val germany = countries.getValue("DE")
        assertEquals(false, germany.single)
        assertEquals(listOf("Bayern", "Berlin", "Brandenburg"), germany.regions.map { it.nameDe })
        assertEquals(true, germany.allInApp)
        // Berlin and Brandenburg are "Sehr gut", Bavaria "Gut": the country is what holds everywhere.
        assertEquals(RegionVerdict.Good, germany.verdict)
        // ... and as a range, as the page says it: "Gut bis sehr gut".
        assertEquals(RegionVerdict.Good to RegionVerdict.VeryGood, germany.range)
        assertEquals(0L, germany.totalBytes)
        val poland = countries.getValue("PL")
        assertEquals(false, poland.single)
        // By name (where a letter like "Ł" sorts is the collator's business: the app passes the phone's).
        assertEquals(listOf("Oppeln", "Schlesien", "Łódź"), poland.regions.map { it.nameDe })
        // Loaded: Silesia and Łódź; all three once loaded.
        assertEquals(3_400_000L, poland.installedBytes)
        assertEquals(3_780_000L, poland.totalBytes)
        assertEquals(false, poland.allInApp)
        assertEquals(RegionVerdict.Good, poland.verdict)
        // Silesia with its walks loaded is "Sehr gut", Opole without them "Gut".
        assertEquals(RegionVerdict.Good to RegionVerdict.VeryGood, poland.range)
        assertNull(countries.getValue("LU").range)
        for (code in listOf("LU", "AT", "FR")) assertEquals(code, true, countries.getValue(code).single)
        assertEquals("Österreich", countries.getValue("AT").nameDe)
        assertEquals(RegionVerdict.TimetableOnly, countries.getValue("LU").verdict)
        assertEquals(363, countries.getValue("FR").coverage!!.operatorsMore)
        // A region the app cannot place stands for itself.
        val unplaced = countries.getValue("")
        assertEquals("Atlantis", unplaced.nameEn)
        assertNull(unplaced.coverage)
        assertEquals(RegionVerdict.Unknown, unplaced.verdict)
        assertNull(unplaced.range)
    }

    @Test
    fun aCountryVerdictIsARangeOnlyWhereItsRegionsDiffer() {
        val byId = rows.associateBy { it.id }
        val plain = byId.getValue("country-fr")
        fun with(verdictOf: RegionQuality) = plain.copy(quality = verdictOf)
        val veryGood = RegionQuality(Support.Yes, Support.Yes, Support.Yes, Support.Yes, Support.No)
        val good = RegionQuality(Support.Yes, Support.Partly, null, Support.No, Support.No)
        val timetable = RegionQuality(Support.Yes, Support.No, Support.No, Support.Yes, Support.No)
        val unknown = RegionQuality(null, null, null, Support.No, Support.No)
        assertEquals(RegionVerdict.Good to RegionVerdict.VeryGood, countryVerdictRange(listOf(with(veryGood), with(good), with(good))))
        assertEquals(RegionVerdict.TimetableOnly to RegionVerdict.VeryGood, countryVerdictRange(listOf(with(timetable), with(veryGood))))
        assertEquals(RegionVerdict.TimetableOnly to RegionVerdict.Good, countryVerdictRange(listOf(with(good), with(timetable))))
        // One word where they agree, for one region, and where the least is "Unbekannt".
        assertNull(countryVerdictRange(listOf(with(good), with(good))))
        assertNull(countryVerdictRange(listOf(with(veryGood))))
        assertNull(countryVerdictRange(emptyList()))
        assertNull(countryVerdictRange(listOf(with(unknown), with(veryGood))))
    }

    @Test
    fun aCountryWhoseFeedsAreDataSetTitlesIsCounted() {
        assertEquals(OperatorsView.Names, operatorsView(coverage.of("FR")))
        assertEquals(OperatorsView.None, operatorsView(coverage.of("DE")))
        assertEquals(OperatorsView.None, operatorsView(null))
        val titles = CountryCoverage(Support.Yes, Support.Partly, Support.Partly, feeds = 459, realtimeFeeds = 205, datasetsOnly = true)
        assertEquals(OperatorsView.Counts, operatorsView(titles))
        assertEquals(OperatorsView.None, operatorsView(titles.copy(feeds = 0)))
    }

    private val berlin = { latitude: Double, longitude: Double -> latitude in 52.33..52.68 && longitude in 13.08..13.77 }
    private val covers = listOf(
        "bayern" to setOf(regionCoverCell(481, 115)),
        "luxembourg" to setOf(regionCoverCell(496, 61)),
    )
    private val mitte = 52.52 to 13.40
    private val munich = 48.14 to 11.56
    private val luxembourg = 49.60 to 6.13
    private val nowhere = 10.0 to 10.0

    @Test
    fun hereIsWhereTheUserIsElseWhereTheAppLooks() {
        assertEquals("berlin", regionIdAt(mitte.first, mitte.second, berlin, covers))
        assertEquals("luxembourg", regionIdAt(luxembourg.first, luxembourg.second, berlin, covers))
        assertNull(regionIdAt(nowhere.first, nowhere.second, berlin, covers))
        // Standing abroad wins over whatever is searched.
        assertEquals(RegionHere("luxembourg", byPosition = true), regionHere(luxembourg, listOf(mitte, munich), berlin, covers))
        // At home in Berlin and looking at Munich: the place looked at, said as such.
        assertEquals(RegionHere("bayern", byPosition = false), regionHere(mitte, listOf(mitte, munich), berlin, covers))
        // Berlin only: Berlin (no card comes of it).
        assertEquals(RegionHere("berlin", byPosition = true), regionHere(mitte, listOf(mitte), berlin, covers))
        assertEquals(RegionHere("berlin", byPosition = false), regionHere(null, listOf(mitte), berlin, covers))
        // No position, or one the app knows no region for: the first place looked at that has one.
        assertEquals(RegionHere("luxembourg", byPosition = false), regionHere(nowhere, listOf(nowhere, luxembourg), berlin, covers))
        assertNull(regionHere(nowhere, listOf(nowhere), berlin, covers))
        assertNull(regionHere(null, emptyList(), berlin, covers))
    }

    @Test
    fun berlinIsHereLikeAnyRegionWhereItIsAPack() {
        // A build without Berlin built in: standing in Berlin is "here", also while Munich is looked at.
        assertEquals(RegionHere("berlin", byPosition = true), regionHere(mitte, listOf(mitte, munich), berlin, covers, builtInId = null))
        assertEquals(RegionHere("berlin", byPosition = false), regionHere(null, listOf(mitte, munich), berlin, covers, builtInId = null))
        // Built in, as before: the place looked at.
        assertEquals(RegionHere("bayern", byPosition = false), regionHere(mitte, listOf(mitte, munich), berlin, covers, builtInId = "berlin"))
    }

    @Test
    fun aRegionLookedAtIsSearchedOnlyWhereASearchOrABoardWasThere() {
        // The map rests on Munich: looked at, not searched.
        assertEquals(RegionHere("bayern", byPosition = false, searched = false), regionHere(mitte, listOf(munich), berlin, covers))
        // A journey to Munich (both ends, the search's places are the looked ones).
        assertEquals(RegionHere("bayern", byPosition = false, searched = true), regionHere(mitte, listOf(mitte, munich), berlin, covers, searched = listOf(mitte, munich)))
        // A search to Luxembourg earlier, the map now on Munich: Munich is here, and it was not searched.
        assertEquals(RegionHere("bayern", byPosition = false, searched = false), regionHere(mitte, listOf(munich), berlin, covers, searched = listOf(luxembourg)))
        // Standing there: by position, whatever was searched.
        assertEquals(RegionHere("luxembourg", byPosition = true, searched = false), regionHere(luxembourg, listOf(munich), berlin, covers, searched = listOf(munich)))
    }

    @Test
    fun theCardComesOncePerRegionAndNeverInBerlin() {
        val byId = rows.associateBy { it.id }
        val job = PackJob("austria", PackJobState.Downloading)
        assertEquals(HereCard.None, hereCard(null, dismissed = false, job = null, canLoad = true))
        assertEquals(HereCard.None, hereCard(byId["berlin"], dismissed = false, job = null, canLoad = true))
        // In the app or on the phone already: said once, nothing to load.
        assertEquals(HereCard.Info, hereCard(byId["bayern"], dismissed = false, job = null, canLoad = true))
        assertEquals(HereCard.Info, hereCard(byId["luxembourg"], dismissed = false, job = null, canLoad = true))
        assertEquals(HereCard.Info, hereCard(byId["country-fr"], dismissed = false, job = null, canLoad = true))
        // A pack to load: offered where the build can load, else the verdict alone.
        assertEquals(HereCard.Offer, hereCard(byId["austria"], dismissed = false, job = null, canLoad = true))
        assertEquals(HereCard.Info, hereCard(byId["austria"], dismissed = false, job = null, canLoad = false))
        assertEquals(HereCard.Loading, hereCard(byId["austria"], dismissed = false, job = job, canLoad = true))
        // Only looked at (a search, the map): a card where there is a pack to load, none that only informs.
        assertEquals(HereCard.Offer, hereCard(byId["austria"], dismissed = false, job = null, canLoad = true, byPosition = false, searched = true))
        assertEquals(HereCard.Loading, hereCard(byId["austria"], dismissed = false, job = job, canLoad = true, byPosition = false))
        for (id in listOf("bayern", "luxembourg", "country-fr")) assertEquals(id, HereCard.None, hereCard(byId[id], dismissed = false, job = null, canLoad = true, byPosition = false, searched = true))
        assertEquals(HereCard.None, hereCard(byId["austria"], dismissed = false, job = null, canLoad = false, byPosition = false, searched = true))
        // Only looked at by moving the map: no card, even with a pack to load.
        assertEquals(HereCard.None, hereCard(byId["austria"], dismissed = false, job = null, canLoad = true, byPosition = false, searched = false))
        // One such card in a run of the app: the one shown may stay, no other comes.
        assertEquals(HereCard.Offer, hereCard(byId["austria"], dismissed = false, job = null, canLoad = true, byPosition = false, searched = true, sessionCard = "austria"))
        assertEquals(HereCard.None, hereCard(byId["poland-opolskie"], dismissed = false, job = null, canLoad = true, byPosition = false, searched = true, sessionCard = "austria"))
        assertEquals(HereCard.Offer, hereCard(byId["poland-opolskie"], dismissed = false, job = null, canLoad = true, byPosition = false, searched = true))
        // Standing there is not counted against it: the card by position comes as before.
        assertEquals(HereCard.Offer, hereCard(byId["poland-opolskie"], dismissed = false, job = null, canLoad = true, byPosition = true, sessionCard = "austria"))
        assertEquals(HereCard.Info, hereCard(byId["luxembourg"], dismissed = false, job = null, canLoad = true, byPosition = true, sessionCard = "austria"))
        // Closed once, closed for good, whatever became of the region.
        for (id in listOf("bayern", "austria", "luxembourg")) assertEquals(HereCard.None, hereCard(byId[id], dismissed = true, job = job, canLoad = true))
    }

    @Test
    fun thePlainWordsOfTheCard() {
        val byId = rows.associateBy { it.id }
        assertEquals(HereJourneys.Live, hereJourneys(byId.getValue("brandenburg").quality))
        assertEquals(HereJourneys.PartlyLive, hereJourneys(byId.getValue("bayern").quality))
        assertEquals(HereJourneys.TimetableOnly, hereJourneys(byId.getValue("luxembourg").quality))
        assertEquals(HereJourneys.Unknown, hereJourneys(byId.getValue("atlantis").quality))
        assertEquals(HereWalks.Measured, hereWalks(byId.getValue("bayern").quality, loadable = false))
        assertEquals(HereWalks.AfterLoading, hereWalks(byId.getValue("austria").quality, loadable = true))
        assertEquals(HereWalks.RuleOfThumb, hereWalks(byId.getValue("country-fr").quality, loadable = false))
        assertEquals(HereWalks.StationsOnly, hereWalks(regionQuality(false, null, PackContents(true, false, false)), loadable = false))
    }

    @Test
    fun theHeaderOfTheDownloadManagerCountsWhatIsLoaded() {
        assertEquals(PackTotals(regions = 3, bytes = 4_100_000, updates = 1), packTotals(rows))
        assertEquals(PackTotals(0, 0, 0), packTotals(rows.filter { it.country == "DE" }))
    }

    @Test
    fun aPositionNoPackCoversStillFindsItsCountry() {
        // The phone's zone first, then the zone a source named near the position; Germany has no row of its own.
        assertEquals("country-fr", regionByCountry(listOf("FR", "LU"), rows))
        assertEquals("country-fr", regionByCountry(listOf("DE", null, "FR"), rows))
        assertNull(regionByCountry(listOf("DE", "001", null), rows))
        assertNull(regionByCountry(emptyList(), rows))
        val berlinBox = { lat: Double, lon: Double -> lat in 52.33..52.68 && lon in 13.08..13.77 }
        val paris = 48.85 to 2.35
        // No pack covers Paris: the country stands in, as where the user is.
        assertEquals(RegionHere("country-fr", byPosition = true), regionHere(paris, emptyList(), berlinBox, emptyList(), ownFallback = "country-fr"))
        // It beats a place only looked at, as a covered position does.
        val looked = listOf(52.5 to 13.4)
        assertEquals(RegionHere("country-fr", byPosition = true), regionHere(paris, looked, berlinBox, emptyList(), ownFallback = "country-fr"))
        // Without a position the fallback means nothing.
        assertEquals(RegionHere("berlin", byPosition = false), regionHere(null, looked, berlinBox, emptyList(), ownFallback = "country-fr"))
        // Its card informs once, and offers nothing to load.
        val france = rows.first { it.id == "country-fr" }
        assertEquals(HereCard.Info, hereCard(france, dismissed = false, job = null, canLoad = false, byPosition = true))
        assertEquals(HereCard.None, hereCard(france, dismissed = true, job = null, canLoad = false, byPosition = true))
    }

    /**
     * rv135 (walkthrough 11.12.): Austria said "1,8 MB" in the setup's region step and "Stationsdaten
     * laden · 7,6 MB" on the page "Regionen": the download against the size unpacked on the phone.
     * The line "to load" says the download, the same figure everywhere.
     */
    @Test
    fun aCountryToLoadSaysItsDownloadNotItsSizeUnpacked() {
        val countries = regionCountries(rows, coverage, countryName, german = true).associateBy { it.code }
        val austria = countries.getValue("AT")
        assertEquals(1_800_000L, austria.toLoadBytes)
        assertEquals(7_600_000L, austria.totalBytes)
        // Poland: only Opole is still to load (Łódź has an update, Silesia is there).
        assertEquals(90_000L, countries.getValue("PL").toLoadBytes)
        assertEquals(0L, countries.getValue("DE").toLoadBytes)
    }
}
