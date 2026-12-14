package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** rv104: what is live in a region, said positively next to its level word (see RealtimeOffer.kt). */
class RealtimeOfferTest {
    private val germany = CountryCoverage(Support.Yes, Support.Partly, Support.Partly, feeds = 6, realtimeFeeds = 5)
    private val austria = CountryCoverage(
        Support.Yes, Support.Partly, null, feeds = 9, realtimeFeeds = 1,
        operators = listOf(RegionOperator("Styria", true, false), RegionOperator("Tyrol", false, false)),
    )
    private val many = CountryCoverage(
        Support.Yes, Support.Partly, Support.Partly, feeds = 40, realtimeFeeds = 12,
        operators = listOf(RegionOperator("A", true, false), RegionOperator("B", true, false), RegionOperator("C", true, true)),
    )
    private val sets = CountryCoverage(Support.Yes, Support.Partly, Support.Partly, feeds = 459, realtimeFeeds = 205, datasetsOnly = true)

    private fun row(id: String, country: String, realtime: Support?, coverage: CountryCoverage? = null) = RegionRow(
        id, id, id, country, RegionPackState.Available, 0, "",
        RegionQuality(Support.Yes, realtime, realtime, Support.No, Support.No), coverage = coverage,
    )

    @Test
    fun theAppsOwnAreaIsLiveForAllTraffic() {
        assertEquals(RealtimeOffer.Modes(Support.Yes, Support.Yes, Support.Yes), realtimeOffer("DE", ownSource = true, coverage = germany, wholeCountry = false))
        assertEquals(RealtimeOffer.Modes(Support.Yes, Support.Yes, Support.Yes), realtimeOffer(row("brandenburg", "DE", Support.Yes), germany, false))
    }

    @Test
    fun restOfGermanyHasLiveLongDistanceAndPartlyRegionalAndLocal() {
        // A German region outside the own area: "Gut", and live long-distance trains.
        assertEquals(RealtimeOffer.Modes(Support.Yes, Support.Partly, Support.Partly), realtimeOffer(row("example-state", "DE", Support.Partly), germany, false))
    }

    @Test
    fun otherCountriesNameTheirLiveOperatorsOnlyForTheWholeCountry() {
        assertEquals(RealtimeOffer.Names(listOf("Styria"), more = false), realtimeOffer("AT", false, austria, wholeCountry = true))
        assertEquals(RealtimeOffer.Datasets(1, 9), realtimeOffer("AT", false, austria, wholeCountry = false))
        assertEquals(RealtimeOffer.Names(listOf("A", "B"), more = true), realtimeOffer("XX", false, many, wholeCountry = true))
        assertEquals(RealtimeOffer.Datasets(205, 459), realtimeOffer("FR", false, sets, wholeCountry = true))
    }

    @Test
    fun clearCasesSayItInAWord() {
        assertEquals(RealtimeOffer.Everywhere, realtimeOffer("PL", false, CountryCoverage(Support.Yes, Support.Yes, Support.Yes), true))
        assertEquals(RealtimeOffer.TimetableOnly, realtimeOffer("LU", false, CountryCoverage(Support.Yes, Support.No, Support.No), true))
        assertEquals(RealtimeOffer.Unknown, realtimeOffer("ZZ", false, null, true))
        assertEquals(RealtimeOffer.Some, realtimeOffer("YY", false, CountryCoverage(Support.Yes, Support.Partly, null), false))
    }

    @Test
    fun aCountryIsOwnOnlyWhereAllItsRegionsAre() {
        val country = RegionCountry("DE", "Deutschland", "Germany", listOf(row("berlin", "DE", Support.Yes), row("example-state", "DE", Support.Partly)), false, RegionVerdict.Good, 0, 0, germany)
        assertEquals(RealtimeOffer.Modes(Support.Yes, Support.Partly, Support.Partly), realtimeOffer(country))
        assertEquals(RealtimeOffer.Modes(Support.Yes, Support.Yes, Support.Yes), realtimeOffer(country.copy(regions = listOf(row("berlin", "DE", Support.Yes)))))
    }

    @Test
    fun theStationGapLeavesTheLiveTimesToTheOfferLine() {
        val partly = row("example-state", "DE", Support.Partly)
        assertEquals(RegionGap.SomeRealtime, regionGap(partly, canLoad = true))
        assertEquals(RegionGap.AfterLoading, regionStationGap(partly, canLoad = true))
        assertEquals(RegionGap.NoStationData, regionStationGap(row("x", "LU", Support.No), canLoad = false))
        assertNull(regionStationGap(row("y", "ZZ", null), canLoad = true))
    }
}
