package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RegionSetupTest {
    private fun row(id: String, country: String, pack: RegionPackState, bytes: Long = 0) =
        RegionRow(id, id, id, country, pack, bytes, "2026-11-13", regionQuality(false, null, PackContents.NONE))

    private val rows = listOf(
        row("berlin", "DE", RegionPackState.Available, 440_000),
        row("bayern", "DE", RegionPackState.Available, 2_590_000),
        row("hamburg", "DE", RegionPackState.Installed, 1_250_000),
        row("luxembourg", "LU", RegionPackState.UpdateAvailable, 160_000),
        row("saarland", "DE", RegionPackState.Bundled),
        row("country-fr", "FR", RegionPackState.None),
    )
    private val all = { _: String -> true }

    @Test
    fun theSetupOffersWhatHasAPackToLoadOrIsOnThePhone() {
        assertEquals(listOf("berlin", "bayern", "hamburg", "luxembourg"), setupPickable(rows).map { it.id })
    }

    @Test
    fun loadingStartsWhatIsPickedAndNotOnThePhoneOrLoadingAlready() {
        val plan = setupDownload(setOf("hamburg", "luxembourg", "berlin", "saarland", "bayern"), rows, canLoad = all, busy = { it == "bayern" })
        assertEquals(listOf("berlin", "luxembourg"), plan.ids)
        assertEquals(600_000L, plan.bytes)
        assertEquals(SetupDownload(emptyList(), 0), setupDownload(emptySet(), rows, all, { false }))
        assertEquals(emptyList<String>(), setupDownload(setOf("berlin"), rows, canLoad = { false }, busy = { false }).ids)
    }

    private val de = listOf(
        row("berlin", "DE", RegionPackState.Available, 440_000),
        row("bayern", "DE", RegionPackState.Available, 2_590_000),
        row("hamburg", "DE", RegionPackState.Available, 1_250_000),
    )

    private fun on(rows: List<RegionRow>, vararg ids: String) = rows.map { if (it.id in ids) it.copy(pack = RegionPackState.Installed) else it }

    @Test
    fun allRegionsBoxIsOffWhenNothingIsTickedAndLoadsEverything() {
        val all = allRegions(de, canLoad = this.all, busy = { false })
        assertEquals(AllBox.Off, all.box)
        assertEquals(listOf("berlin", "bayern", "hamburg"), all.load)
        assertEquals(4_280_000L, all.bytes)
        assertEquals(emptyList<String>(), all.cancel)
        assertEquals(true, all.enabled)
    }

    @Test
    fun allRegionsBoxIsIndeterminateWhenSomeAreTickedAndLoadsOnlyTheRest() {
        // One on the phone, one loading: the rest is loaded, nothing loaded twice.
        val all = allRegions(on(de, "berlin"), canLoad = this.all, busy = { it == "bayern" })
        assertEquals(AllBox.Some, all.box)
        assertEquals(listOf("hamburg"), all.load)
        assertEquals(1_250_000L, all.bytes)
        // An update counts as ticked, as in its own row, and is not loaded by "all".
        val update = de.map { if (it.id == "berlin") it.copy(pack = RegionPackState.UpdateAvailable) else it }
        val some = allRegions(update, canLoad = this.all, busy = { false })
        assertEquals(AllBox.Some, some.box)
        assertEquals(listOf("bayern", "hamburg"), some.load)
    }

    @Test
    fun allRegionsBoxTickedThroughClearsTheDownloadsAndKeepsWhatIsOnThePhone() {
        val all = allRegions(on(de, "berlin"), canLoad = this.all, busy = { it == "bayern" || it == "hamburg" })
        assertEquals(AllBox.On, all.box)
        assertEquals(emptyList<String>(), all.load)
        assertEquals(listOf("bayern", "hamburg"), all.cancel)
        // Everything on the phone: ticked through, and a tap has nothing to do (removing is asked per row).
        val done = allRegions(on(de, "berlin", "bayern", "hamburg"), canLoad = this.all, busy = { false })
        assertEquals(AllBox.On, done.box)
        assertEquals(emptyList<String>(), done.cancel)
        assertEquals(false, done.enabled)
    }

    @Test
    fun allRegionsIgnoresWhatCannotBeLoaded() {
        // Hamburg not on the host: Berlin and Bayern ticked are "all".
        val all = allRegions(on(de, "berlin", "bayern"), canLoad = { it != "hamburg" }, busy = { false })
        assertEquals(AllBox.On, all.box)
        // Nothing loadable and nothing ticked: off and inert.
        val none = allRegions(de, canLoad = { false }, busy = { false })
        assertEquals(AllBox.Off, none.box)
        assertEquals(false, none.enabled)
        // A failed download is not busy: its region counts as missing again.
        val failed = allRegions(on(de, "berlin", "bayern"), canLoad = this.all, busy = { false })
        assertEquals(AllBox.Some, failed.box)
        assertEquals(listOf("hamburg"), failed.load)
    }

    private val lift = PackContents(stations = true, walks = true, boarding = false)

    @Test
    fun whatAPackHoldsIsSaidAsItIs() {
        val all = listOf(PackPart.Platforms, PackPart.Entrances, PackPart.Lifts, PackPart.Walks)
        // Counted by the build tool: only what is there.
        assertEquals(PackParts(all, asMapped = false), packParts(lift, StationCounts(platforms = 900, entrances = 400, lifts = 120)))
        assertEquals(
            PackParts(listOf(PackPart.Platforms, PackPart.Entrances, PackPart.Walks), asMapped = false),
            packParts(lift, StationCounts(platforms = 18, entrances = 3, lifts = 0)),
        )
        assertEquals(
            PackParts(listOf(PackPart.Platforms), asMapped = false),
            packParts(PackContents(stations = true, walks = false, boarding = true), StationCounts(platforms = 18, entrances = 0, lifts = 0)),
        )
        // Not counted (an older manifest): the kinds of the station file, "where mapped".
        assertEquals(PackParts(all, asMapped = true), packParts(lift, null))
        assertEquals(PackParts(listOf(PackPart.Platforms, PackPart.Entrances, PackPart.Lifts), asMapped = true), packParts(PackContents(true, false, false), null))
        // No region known: what a pack can hold, "where mapped".
        assertEquals(PackParts(all, asMapped = true), packParts(null, null))
        // Nothing of it: nothing to say.
        assertEquals(PackParts(emptyList(), asMapped = false), packParts(PackContents.NONE, null))
    }

    @Test
    fun weiterAppliesTheBoxAutomatischNachladen() {
        // The setup's one "Weiter" applies the box: ticked (as it comes) switches "Automatisch laden" on, unticked off.
        assertEquals(RegionStepLeave.Automatic, regionStepLeave(seen = true, automatic = true))
        assertEquals(RegionStepLeave.Manual, regionStepLeave(seen = true, automatic = false))
        // A page never on screen offered no choice: the preselection is not the user's.
        assertEquals(RegionStepLeave.Nothing, regionStepLeave(seen = false, automatic = true))
    }

    private fun job(id: String, state: PackJobState, loaded: Long = 0, total: Long = 0, failure: PackFailure? = null) =
        PackJob(id, state, loaded, total, failure = failure)

    @Test
    fun theStatusRowSaysLoadedLoadingOrNotLoaded() {
        val hamburg = rows[2].copy(fullBytes = 4_000_000)
        assertEquals(SetupHere(SetupHereState.Loaded, "hamburg", 4_000_000, 1f), setupHere(hamburg, byPosition = true, job = null))
        assertEquals(SetupHere(SetupHereState.NotLoaded, "berlin", 440_000, 0f), setupHere(rows[0], byPosition = true, job = null))
        // Loading: the ring shows how far it is; queued or waiting, it has not begun.
        assertEquals(SetupHere(SetupHereState.Loading, "berlin", 440_000, 0.25f), setupHere(rows[0], true, job("berlin", PackJobState.Downloading, 110_000, 440_000)))
        assertEquals(SetupHere(SetupHereState.Loading, "berlin", 440_000, 0f), setupHere(rows[0], true, job("berlin", PackJobState.Queued)))
        // A download that failed is not loaded (the manager has "Erneut versuchen").
        assertEquals(SetupHereState.NotLoaded, setupHere(rows[0], true, job("berlin", PackJobState.Failed, failure = PackFailure.Network)).state)
        // An update of where the phone is: the old pack is there, so it is loaded.
        assertEquals(SetupHereState.Loaded, setupHere(rows[3], true, null).state)
        // Built into the app: loaded too.
        assertEquals(SetupHereState.Loaded, setupHere(rows[4], true, null).state)
        // A country without any pack: nothing to load there.
        assertEquals(SetupHere(SetupHereState.NoPack, "country-fr", 0, 0f), setupHere(rows[5], true, null))
        // Where the phone is not known (or only a place looked at): "sobald sie weiß, wo du bist".
        assertEquals(SetupHere(SetupHereState.Unknown, null, 0, 0f), setupHere(null, true, null))
        assertEquals(SetupHere(SetupHereState.Unknown, null, 0, 0f), setupHere(rows[0], byPosition = false, job = null))
    }

    private fun quality(realtime: Support?, paths: Support = Support.No, timetable: Support? = Support.Yes) =
        RegionQuality(timetable, realtime, null, paths, Support.No)

    private fun graded(pack: RegionPackState, quality: RegionQuality) = RegionRow("x", "x", "x", "XX", pack, 1, "", quality)

    @Test
    fun theLineSaysWhatIsMissing() {
        // No live times: the verdict is "Nur Fahrplan", and that is what is missing.
        assertEquals(RegionGap.NoRealtime, regionGap(graded(RegionPackState.Available, quality(Support.No)), canLoad = true))
        assertEquals(RegionGap.SomeRealtime, regionGap(graded(RegionPackState.Installed, quality(Support.Partly, Support.Yes)), canLoad = true))
        // Live times everywhere: then the ways in the stations, after loading or not to be had.
        assertEquals(RegionGap.AfterLoading, regionGap(graded(RegionPackState.Available, quality(Support.Yes)), canLoad = true))
        assertEquals(RegionGap.NoStationData, regionGap(graded(RegionPackState.Available, quality(Support.Yes)), canLoad = false))
        assertEquals(RegionGap.NoStationData, regionGap(graded(RegionPackState.None, quality(Support.Yes)), canLoad = true))
        assertEquals(RegionGap.NoWalks, regionGap(graded(RegionPackState.Installed, quality(Support.Yes, Support.Partly)), canLoad = true))
        // "Sehr gut": nothing missing; "Unbekannt": nothing to say beyond the word.
        assertNull(regionGap(graded(RegionPackState.Installed, quality(Support.Yes, Support.Yes)), canLoad = true))
        assertNull(regionGap(graded(RegionPackState.Available, quality(null)), canLoad = true))
        assertNull(regionGap(graded(RegionPackState.Available, quality(Support.No, timetable = null)), canLoad = true))
    }

    @Test
    fun theRealtimeTileNamesItsSourcesOnlyWhereTheyAreThatRegions() {
        val ops = listOf(RegionOperator("Alpha", true, false), RegionOperator("Beta", true, true), RegionOperator("Gamma", true, false), RegionOperator("Delta", true, false), RegionOperator("Epsilon", false, false))
        val country = CountryCoverage(Support.Yes, Support.Partly, Support.Partly, operators = ops)
        // The app's own sources (Berlin, Brandenburg): their names.
        assertEquals(RealtimeTile.Names(listOf("BVG", "VBB"), more = false), realtimeTile(ownSource = true, ownNames = listOf("BVG", "VBB"), coverage = null, wholeCountry = false))
        // A country of one pack: the operators with live times, three at most.
        assertEquals(RealtimeTile.Names(listOf("Alpha", "Beta", "Gamma"), more = true), realtimeTile(false, emptyList(), country, wholeCountry = true))
        assertEquals(RealtimeTile.Names(listOf("Alpha"), more = false), realtimeTile(false, emptyList(), country.copy(operators = ops.take(1)), wholeCountry = true))
        // All named ones have live times and the list has more: "u. a.".
        assertEquals(RealtimeTile.Names(listOf("Alpha"), more = true), realtimeTile(false, emptyList(), country.copy(operators = ops.take(1), operatorsMore = 30), wholeCountry = true))
        // A part of a country: the country's operators may be elsewhere, so only the level.
        assertEquals(RealtimeTile.Some, realtimeTile(false, emptyList(), country, wholeCountry = false))
        assertEquals(RealtimeTile.All, realtimeTile(false, emptyList(), country.copy(realtime = Support.Yes), wholeCountry = false))
        // Data sets rather than operators: the level.
        assertEquals(RealtimeTile.Some, realtimeTile(false, emptyList(), country.copy(datasetsOnly = true), wholeCountry = true))
        assertEquals(RealtimeTile.None, realtimeTile(false, emptyList(), country.copy(realtime = Support.No), wholeCountry = true))
        assertEquals(RealtimeTile.Unknown, realtimeTile(false, emptyList(), null, wholeCountry = true))
        assertEquals(RealtimeTile.Unknown, realtimeTile(false, emptyList(), country.copy(realtime = null), wholeCountry = true))
    }

    @Test
    fun countryTilesCountWhatIsLoaded() {
        fun country(vararg members: RegionRow) = RegionCountry("DE", "D", "D", members.toList(), members.size == 1, RegionVerdict.Good, 0, 0, null)
        val de = country(rows[0], rows[1], rows[2])
        assertEquals(CountryTile(regions = 3, loaded = 1, loading = false), countryTile(de) { false })
        assertEquals(CountryTile(regions = 3, loaded = 1, loading = true), countryTile(de) { it == "bayern" })
        assertEquals(CountryTile(regions = 1, loaded = 0, loading = false), countryTile(country(rows[0])) { false })
        assertEquals(CountryTile(regions = 1, loaded = 1, loading = false), countryTile(country(rows[3])) { false })
    }

    @Test
    fun regionsAreMeasuredToTheirNearestCell() {
        val cover = setOf(regionCoverCell(500, 80), regionCoverCell(500, 81))
        // Inside a cell (or right by it): 0.
        assertEquals(0.0, regionDistanceKm(cover, 50.05, 8.05)!!, 0.001)
        // One degree of latitude north of the cells: about 111 km from the middle of the nearest one.
        assertEquals(111.0, regionDistanceKm(cover, 51.05, 8.05)!!, 2.0)
        assertNull(regionDistanceKm(emptySet(), 50.0, 8.0))
    }

    @Test
    fun theSheetListsTheRegionsByNearnessWhereThePhoneIsFirst() {
        val far = mapOf("bayern" to 400.0, "berlin" to 0.0, "hamburg" to 250.0)
        val de = listOf(rows[1], rows[2], rows[0], row("bremen", "DE", RegionPackState.Available, 1))
        // Here first, then by distance, those without one last in their order.
        assertEquals(listOf("berlin", "hamburg", "bayern", "bremen"), regionsByNearness(de, "berlin") { far[it] }.map { it.id })
        assertEquals(listOf("berlin", "hamburg", "bayern", "bremen"), regionsByNearness(de, null) { far[it] }.map { it.id })
        assertEquals(listOf("hamburg", "berlin", "bayern", "bremen"), regionsByNearness(de, "hamburg") { far[it] }.map { it.id })
        // Without a position nothing is measured: the order stays.
        assertEquals(de.map { it.id }, regionsByNearness(de, null) { null }.map { it.id })
    }

    @Test
    fun countryTilesComeOwnCountryFirstThenByDistance() {
        fun country(code: String, vararg ids: String) =
            RegionCountry(code, code, code, ids.map { row(it, code, RegionPackState.Available) }, ids.size == 1, RegionVerdict.Good, 0, 0, null)
        val list = listOf(country("AT", "austria"), country("CH", "switzerland"), country("DE", "berlin", "bayern"), country("PL", "slaskie", "mazowieckie"), country("LU", "luxembourg"))
        val far = mapOf("austria" to 500.0, "switzerland" to 700.0, "berlin" to 3.0, "bayern" to 400.0, "slaskie" to 450.0, "mazowieckie" to 520.0)
        // A country is as near as its nearest region (Poland by Silesia before Austria).
        assertEquals(listOf("DE", "PL", "AT", "CH", "LU"), countriesByNearness(list, "DE") { far[it] }.map { it.code })
        // Abroad: the country where the phone is first, even when another is nearer by a region.
        assertEquals(listOf("CH", "DE", "PL", "AT", "LU"), countriesByNearness(list, "CH") { far[it] }.map { it.code })
        // Nothing measured: the own country first, the rest as given.
        assertEquals(listOf("PL", "AT", "CH", "DE", "LU"), countriesByNearness(list, "pl") { null }.map { it.code })
    }
}
