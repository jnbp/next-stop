package io.github.jnbp.nextstop.data

/*
 * rv104 (the owner): "Gut" read as "no live times for me" in Bavaria, though long-distance trains
 * there are live and many regional and local lines too. The verdict word stays; next to it the
 * page says positively and concretely what is live there, from what the app knows:
 *  - Berlin and Brandenburg (the app's own sources, BVG and VBB): live times for all traffic;
 *  - the rest of Germany: long-distance trains are live (DELFI via Transitous, and where DELFI
 *    has none the HAFAS of the VBB/BVG stands in for the run, see RideLive.kt #274); regional and
 *    local traffic as far as the national feed carries it (region-coverage.json: "partly", "the
 *    national feed has realtime for a part of its operators");
 *  - other countries: the operators with live times that Transitous's feed list names (where the
 *    row is the whole country), else how many of its data sets have live times.
 *  - a country whose whole timetable comes from a handful of data sources ([FEW_SOURCES]) names
 *    them, with or without live times: "every connection by the timetable" stood under Nigeria,
 *    where the one source is the ferries of Lagos. The feed list cannot tell a national timetable
 *    from one operator, so the line claims neither; it says whose timetable it is.
 * The coverage table knows nothing per mode outside Germany, so nothing per mode is said there.
 * No Android: tested on the JVM (RealtimeOfferTest).
 */

/** What is live at a place, in the words the page uses (see above). */
sealed class RealtimeOffer {
    /** By kind of traffic: long-distance trains, regional trains, local traffic (buses, trams, metro). */
    data class Modes(val longDistance: Support, val regional: Support, val local: Support) : RealtimeOffer()

    /** The operators with live times by name ([more]: there are others). */
    data class Names(val names: List<String>, val more: Boolean) : RealtimeOffer()

    /** [live] of [of] data sets carry live times. */
    data class Datasets(val live: Int, val of: Int) : RealtimeOffer()

    /** Every data source there sends live times. */
    object Everywhere : RealtimeOffer()

    /** Live times for a part, nothing more known. */
    object Some : RealtimeOffer()

    /** All there is comes from these few data sources by [names]; [live]: with live times. */
    data class FewSources(val names: List<String>, val live: Boolean) : RealtimeOffer()

    /** By the timetable of many data sources, no live times. */
    object TimetableOnly : RealtimeOffer()

    /** Not known: nothing is said. */
    object Unknown : RealtimeOffer()
}

private const val OFFER_NAMES = 2

/** Up to so many timetable feeds a country's sources are named instead of praised (FEW_FEEDS of tools/build_region_coverage.py). */
const val FEW_SOURCES = 3

/** The names of the few data sources all of a country comes from ([FEW_SOURCES]); null where it has more, or they are not known by name. */
fun fewSources(coverage: CountryCoverage?): List<String>? {
    if (coverage == null || coverage.timetable != Support.Yes || coverage.datasetsOnly || coverage.operatorsMore > 0) return null
    if (coverage.feeds !in 1..FEW_SOURCES || coverage.operators.isEmpty()) return null
    return coverage.operators.map { it.name }
}

/**
 * What is live in a region of [country] (ISO code): [ownSource] where the app's own sources answer
 * (Berlin, Brandenburg); [coverage] what the feed list says of the country; [wholeCountry] where
 * the row stands for the whole country (only then are its operators named: they may all lie in
 * another region of it).
 */
fun realtimeOffer(country: String, ownSource: Boolean, coverage: CountryCoverage?, wholeCountry: Boolean): RealtimeOffer {
    if (ownSource) return RealtimeOffer.Modes(Support.Yes, Support.Yes, Support.Yes)
    val level = coverage?.realtime ?: return RealtimeOffer.Unknown
    if (country.equals("DE", ignoreCase = true)) return RealtimeOffer.Modes(Support.Yes, level, level)
    val few = fewSources(coverage)
    if (few != null && level != Support.Partly) return RealtimeOffer.FewSources(few, live = level == Support.Yes)
    if (level == Support.No) return RealtimeOffer.TimetableOnly
    if (level == Support.Yes) return RealtimeOffer.Everywhere
    val live = coverage.operators.filter { it.realtime }
    if (wholeCountry && !coverage.datasetsOnly && live.isNotEmpty()) {
        val more = live.size > OFFER_NAMES || coverage.operatorsMore > 0
        return RealtimeOffer.Names(live.take(OFFER_NAMES).map { it.name }, more)
    }
    if (coverage.feeds > 0 && coverage.realtimeFeeds > 0) return RealtimeOffer.Datasets(coverage.realtimeFeeds, coverage.feeds)
    return RealtimeOffer.Some
}

/** [realtimeOffer] of a row of the overview. */
fun realtimeOffer(row: RegionRow, coverage: CountryCoverage?, wholeCountry: Boolean): RealtimeOffer =
    realtimeOffer(row.country, row.id in OWN_SOURCE_REGIONS, row.coverage ?: coverage, wholeCountry)

/** [realtimeOffer] of a country of the page: its own sources only where every region of it has them. */
fun realtimeOffer(country: RegionCountry): RealtimeOffer =
    realtimeOffer(country.code, country.regions.isNotEmpty() && country.regions.all { it.id in OWN_SOURCE_REGIONS }, country.coverage, wholeCountry = true)

/**
 * What [row] lacks in its stations, as regionGap says it, without the live times: those are said
 * by the offer line (see [realtimeOffer]). Null where nothing is missing or the verdict is
 * "Unbekannt".
 */
fun regionStationGap(row: RegionRow, canLoad: Boolean): RegionGap? {
    val quality = row.quality
    if (quality.verdict == RegionVerdict.Unknown) return null
    return regionGap(row.copy(quality = quality.copy(realtime = Support.Yes)), canLoad)
}
