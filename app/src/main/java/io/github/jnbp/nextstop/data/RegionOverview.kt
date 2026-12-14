package io.github.jnbp.nextstop.data

/*
 * The page "Regionen" as the user reads it (docs/regions.md): the regions of [regionRows]
 * grouped into countries, each with a verdict of its own and what is loaded of it, and "here":
 * the region the user is in (or looks at), with the card that says once what works there and
 * offers its station data. No Android: tested on the JVM (RegionOverviewTest).
 */

/** A country of the page: its regions, or itself where it is one pack or none. */
data class RegionCountry(
    /** ISO 3166-1 alpha-2, upper case; "" for a region the app cannot place in a country. */
    val code: String,
    val nameDe: String,
    val nameEn: String,
    /** Its regions by name in the language asked for; one row where the country is one pack or has none. */
    val regions: List<RegionRow>,
    /** True where the one row is the country itself (it then carries that row's name): the page shows no level below it. */
    val single: Boolean,
    val verdict: RegionVerdict,
    /** Bytes of its downloaded packs on the phone, and of all its downloadable packs once loaded. */
    val installedBytes: Long,
    val totalBytes: Long,
    /** What the feed list says of it; null for the app's own area alone or an unknown country. */
    val coverage: CountryCoverage?,
    /** Its verdict as a range from the least to the best of its regions where they differ ("Gut bis sehr gut"); null: one word, [verdict]. */
    val range: Pair<RegionVerdict, RegionVerdict>? = null,
) {
    fun name(language: String): String = if (language.lowercase().startsWith("de")) nameDe else nameEn

    /**
     * rv135: the bytes a download of its packs not yet on the phone takes, what "Stationsdaten zum
     * Laden" says (the same figure as the setup's region step and the rows of its regions). Not
     * [totalBytes], which is what they take on the phone once unpacked (Austria 7.6 MB for a
     * download of 1.8 MB); that one stays for "x von y MB geladen", in the same unit as [installedBytes].
     */
    val toLoadBytes: Long get() = regions.filter { it.pack == RegionPackState.Available }.sumOf { it.bytes }

    /** True where every region of it is in the app itself (Germany): nothing to load. */
    val allInApp: Boolean get() = regions.all { it.pack == RegionPackState.BuiltIn || it.pack == RegionPackState.Bundled }
}

// Worst first: a country is as good as the least of its regions.
private val VERDICT_ORDER = listOf(RegionVerdict.Unknown, RegionVerdict.TimetableOnly, RegionVerdict.Good, RegionVerdict.VeryGood)

/** The verdict of a country: that of the least of its regions, so "Sehr gut" is only said where it holds everywhere. */
fun countryVerdict(regions: List<RegionRow>): RegionVerdict =
    regions.map { it.quality.verdict }.minByOrNull { VERDICT_ORDER.indexOf(it) } ?: RegionVerdict.Unknown

/**
 * The verdict of a country as a range (the least of its regions, the best) where they differ, so
 * Germany reads "Gut bis sehr gut" and not only "Gut"; null where one word says it: the regions
 * agree, or the least is "Unbekannt" (a range from "Unbekannt" says nothing; the one word stays).
 */
fun countryVerdictRange(regions: List<RegionRow>): Pair<RegionVerdict, RegionVerdict>? {
    val verdicts = regions.map { it.quality.verdict }
    val least = verdicts.minByOrNull { VERDICT_ORDER.indexOf(it) } ?: return null
    val best = verdicts.maxByOrNull { VERDICT_ORDER.indexOf(it) } ?: return null
    return if (least == best || least == RegionVerdict.Unknown) null else least to best
}

/** What the fold-out "Verkehrsunternehmen und Datenquellen" of a country lists. */
enum class OperatorsView {
    /** The operators by name, with their marks. */
    Names,

    /** Only how many data sets there are and how many have realtime: the names are mostly titles of data sets. */
    Counts,

    /** The feed list names none. */
    None,
}

fun operatorsView(coverage: CountryCoverage?): OperatorsView = when {
    coverage == null -> OperatorsView.None
    coverage.datasetsOnly && coverage.feeds > 0 -> OperatorsView.Counts
    coverage.operators.isNotEmpty() -> OperatorsView.Names
    else -> OperatorsView.None
}

/**
 * [rows] as countries: [first] (the user's country) at the top, the others by name in the
 * language ([german]), compared by [compare] (a Collator of that language, so "Österreich"
 * sorts under O). A region without a country stands for itself under its own name.
 */
fun regionCountries(
    rows: List<RegionRow>,
    coverage: RegionCoverage,
    countryName: (code: String, german: Boolean) -> String,
    german: Boolean,
    first: String? = null,
    compare: Comparator<in String> = Comparator<String> { a, b -> a.lowercase().compareTo(b.lowercase()) },
): List<RegionCountry> {
    fun shown(row: RegionRow) = if (german) row.nameDe else row.nameEn
    val groups = LinkedHashMap<String, MutableList<RegionRow>>()
    for (row in rows) groups.getOrPut(if (row.country.isEmpty()) "?" + row.id else row.country.uppercase()) { ArrayList() } += row
    val countries = groups.map { (key, members) ->
        val placed = !key.startsWith("?")
        val sorted = members.sortedWith { a, b -> compare.compare(shown(a), shown(b)) }
        val only = sorted.singleOrNull()
        // One row is the whole country as far as the app knows it (its one pack, or none): it
        // stands under the name of that row, which for a pack is the name its builder gave it.
        val single = only != null
        val loaded = sorted.filter { it.pack == RegionPackState.Installed || it.pack == RegionPackState.UpdateAvailable }
        RegionCountry(
            code = if (placed) key else "",
            nameDe = only?.nameDe ?: countryName(key, true),
            nameEn = only?.nameEn ?: countryName(key, false),
            regions = sorted,
            single = single,
            verdict = countryVerdict(sorted),
            range = countryVerdictRange(sorted),
            installedBytes = loaded.sumOf { it.fullBytes },
            totalBytes = sorted.sumOf { it.fullBytes },
            coverage = if (placed) coverage.of(key) else null,
        )
    }
    val top = first?.uppercase()
    return countries.sortedWith { a, b ->
        when {
            a.code == top && b.code != top && !top.isNullOrEmpty() -> -1
            b.code == top && a.code != top && !top.isNullOrEmpty() -> 1
            else -> compare.compare(a.name(if (german) "de" else "en"), b.name(if (german) "de" else "en"))
        }
    }
}

/**
 * The id of the region a place lies in: "berlin" inside the built-in area ([inBuiltIn]), else
 * the first of [covers] (region id to its cells; packs on the phone before those of the host)
 * that holds it, else null: the app does not know the place (no pack covers it).
 *
 * rv105world: where several regions hold the place, those whose cells hold the place itself (not
 * only within the margin of about 2 km) come first, and of them a region lying inside another
 * ([coverLiesIn]) wins, the smallest such: Singapore, cut out of the extract of Malaysia,
 * Singapore and Brunei, lies inside the cover of Malaysia, and Berlin inside that of Brandenburg.
 * Two neighbours whose covers only overlap along their border (Brandenburg and Lubuskie at
 * Frankfurt (Oder): the cells are some 10 km wide) are taken in the order of [covers], the packs
 * on the phone first, as before: the smaller of them is not "here" for being smaller.
 */
fun regionIdAt(
    latitude: Double,
    longitude: Double,
    inBuiltIn: (Double, Double) -> Boolean,
    covers: List<Pair<String, Set<Long>>>,
): String? {
    if (inBuiltIn(latitude, longitude)) return "berlin"
    val holding = covers.filter { coverHolds(it.second, latitude, longitude) }
    if (holding.size <= 1) return holding.firstOrNull()?.first
    val cell = regionCoverCell(Math.floor(latitude / REGION_COVER_CELL).toLong(), Math.floor(longitude / REGION_COVER_CELL).toLong())
    val own = holding.filter { cell in it.second }.distinctBy { it.first }
    if (own.isEmpty()) return holding.first().first
    val inner = own.filter { small -> own.any { big -> big.first != small.first && coverLiesIn(small.second, big.second) } }
    return (inner.minByOrNull { it.second.size } ?: own.first()).first
}

/** Share of the cells of a region that must lie in another's cover for it to count as lying inside it. */
private const val COVER_INSIDE_SHARE = 0.9

/**
 * rv105world review: whether cover [small] lies (nearly, [COVER_INSIDE_SHARE]) inside cover [big]:
 * Singapore in Malaysia, Hong Kong in China, Berlin in Brandenburg; not two neighbours sharing
 * the cells along their border. Stops counting once too many cells are outside.
 */
fun coverLiesIn(small: Set<Long>, big: Set<Long>): Boolean {
    if (small.isEmpty() || small.size > big.size) return false
    val allowedOutside = (small.size * (1 - COVER_INSIDE_SHARE)).toInt()
    var outside = 0
    for (key in small) {
        if (key !in big && ++outside > allowedOutside) return false
    }
    return true
}

/**
 * The row of a country that has no pack (id "country-xx" in [rows], see regionRows) for the
 * first of [countries] (ISO codes, best guess first: the phone's time zone, the zone a source
 * named near the position) that has one; null where none has. Where no manifest says where its
 * packs lie, this is how a position abroad still finds its country, for the card's verdict.
 */
fun regionByCountry(countries: List<String?>, rows: List<RegionRow>): String? =
    countries.asSequence()
        .filterNotNull()
        .filter { it.length == 2 }
        .mapNotNull { code -> "country-${code.lowercase()}".takeIf { id -> rows.any { it.id == id } } }
        .firstOrNull()

/**
 * "Here": the region and whether the user stands in it ([byPosition]) or only looks at it (a
 * search, the map); [searched]: looked at with a journey search or a departure board there, not
 * only by moving the map.
 */
data class RegionHere(val id: String, val byPosition: Boolean, val searched: Boolean = false)

/**
 * Where "here" is: the region of the user's [position] where that is known and has a region;
 * else the first place the app [looked] at (the origin of a search, the middle of the map) that
 * lies in a region outside the built-in area; else the built-in area when anything lies in it.
 * A region looked at is [RegionHere.searched] where one of the places of the last journey search
 * or departure board ([searched]) lies in it. [builtInId]: the region whose data the app has
 * built in ("berlin"), which gives way to the others; null where Berlin is a pack like them.
 */
fun regionHere(
    position: Pair<Double, Double>?,
    looked: List<Pair<Double, Double>>,
    inBuiltIn: (Double, Double) -> Boolean,
    covers: List<Pair<String, Set<Long>>>,
    ownFallback: String? = null,
    searched: List<Pair<Double, Double>> = emptyList(),
    builtInId: String? = "berlin",
): RegionHere? {
    val here = regionHereOf(position, looked, inBuiltIn, covers, ownFallback, builtInId) ?: return null
    if (here.byPosition || searched.isEmpty()) return here
    return here.copy(searched = searched.any { regionIdAt(it.first, it.second, inBuiltIn, covers) == here.id })
}

private fun regionHereOf(
    position: Pair<Double, Double>?,
    looked: List<Pair<Double, Double>>,
    inBuiltIn: (Double, Double) -> Boolean,
    covers: List<Pair<String, Set<Long>>>,
    ownFallback: String?,
    builtInId: String?,
): RegionHere? {
    // A position that no pack covers is still in a country: [ownFallback] (see regionByCountry).
    val own = position?.let { regionIdAt(it.first, it.second, inBuiltIn, covers) ?: ownFallback }
    if (own != null && own != builtInId) return RegionHere(own, byPosition = true)
    val seen = looked.mapNotNull { regionIdAt(it.first, it.second, inBuiltIn, covers) }
    seen.firstOrNull { it != builtInId }?.let { return RegionHere(it, byPosition = false) }
    return when {
        own != null -> RegionHere(own, byPosition = true)
        seen.isNotEmpty() -> RegionHere(seen.first(), byPosition = false)
        else -> null
    }
}

/** What the card "Hier" does for a region. */
enum class HereCard {
    /** No card: the built-in area, a region whose card was closed before, or none known. */
    None,

    /** The verdict and what it means, once: nothing to load (in the app, on the phone, or no server to load from). */
    Info,

    /** The same with the offer to load the station data. */
    Offer,

    /** Its pack is in the download manager: the card shows how far it is. */
    Loading,
}

/**
 * The card for the region the user is in or looks at ([row]; null: none known). Never in the
 * built-in area, where everything is there. [dismissed]: the user closed the card of this
 * region before ("Nicht jetzt" or "OK"); it is remembered for good, the page "Regionen" still
 * has everything. [job]: its download, if one is under way. [canLoad]: the build names a server
 * and it has the pack. [byPosition]: the user stands there. A region that is only looked at gets
 * a card only for something to do, its pack to load, and only where the user [searched] there (a
 * journey search, a departure board; moving the map does not count, it must not leave a trail of
 * cards), and at most one such card in a run of the app: [sessionCard] is the region whose card
 * for a region looked at was shown in this run (null: none yet); only that one may come again.
 */
fun hereCard(
    row: RegionRow?,
    dismissed: Boolean,
    job: PackJob?,
    canLoad: Boolean,
    byPosition: Boolean = true,
    searched: Boolean = false,
    sessionCard: String? = null,
): HereCard = when {
    row == null || row.pack == RegionPackState.BuiltIn || dismissed -> HereCard.None
    job != null -> HereCard.Loading
    !byPosition && (!searched || (sessionCard != null && sessionCard != row.id)) -> HereCard.None
    row.pack == RegionPackState.Available && canLoad -> HereCard.Offer
    byPosition -> HereCard.Info
    else -> HereCard.None
}

/** The two halves of the plain sentence of the card: what journeys are like there, and what changes are like. */
enum class HereJourneys { Live, PartlyLive, TimetableOnly, Unknown }

enum class HereWalks { Measured, AfterLoading, StationsOnly, RuleOfThumb }

fun hereJourneys(quality: RegionQuality): HereJourneys = when {
    quality.timetable != Support.Yes || quality.realtime == null -> HereJourneys.Unknown
    quality.realtime == Support.Yes -> HereJourneys.Live
    quality.realtime == Support.Partly -> HereJourneys.PartlyLive
    else -> HereJourneys.TimetableOnly
}

/** [loadable]: a pack is there to load that is not on the phone. */
fun hereWalks(quality: RegionQuality, loadable: Boolean): HereWalks = when {
    quality.stationPaths == Support.Yes -> HereWalks.Measured
    loadable -> HereWalks.AfterLoading
    quality.stationPaths == Support.Partly -> HereWalks.StationsOnly
    else -> HereWalks.RuleOfThumb
}

/** What the header of the download manager counts: the downloaded regions and their bytes on the phone. */
data class PackTotals(val regions: Int, val bytes: Long, val updates: Int)

fun packTotals(rows: List<RegionRow>): PackTotals {
    val loaded = rows.filter { it.pack == RegionPackState.Installed || it.pack == RegionPackState.UpdateAvailable }
    return PackTotals(loaded.size, loaded.sumOf { it.fullBytes }, loaded.count { it.pack == RegionPackState.UpdateAvailable })
}

/** rv89: how old the app's own position may be for the regions, and the last fix any app got. */
const val REGION_OWN_MAX_AGE_MILLIS = 10 * 60_000L
const val REGION_LAST_KNOWN_MAX_AGE_MILLIS = 24 * 60 * 60_000L

/**
 * rv89: the one position the regions go by, on the start page and in the step "Deine Region"
 * alike: the app's own fix ([own], [ownAgeMillis] old) while it is fresh, else the last fix any
 * app got ([lastKnown]; nothing is asked of the phone for it), while it is not older than a day.
 * Before, the step took only the last fix once, when it opened (none yet: "Noch keine Region
 * erkannt" for good), and the start page only fixes inside a data source.
 */
fun regionPosition(own: Pair<Double, Double>?, ownAgeMillis: Long, lastKnown: Pair<Double, Double>?, lastKnownAgeMillis: Long?): Pair<Double, Double>? = when {
    own != null && ownAgeMillis in 0..REGION_OWN_MAX_AGE_MILLIS -> own
    lastKnown != null && lastKnownAgeMillis != null && lastKnownAgeMillis in 0..REGION_LAST_KNOWN_MAX_AGE_MILLIS -> lastKnown
    else -> null
}

/**
 * rv89: the region of a position no pack covers: the state of the map there where it is a row
 * ([mapRegion], "bayern" before the host's list came), else the country of the map there
 * ([mapCountry], "CH": "Du bist in der Schweiz"), else the countries of the time zones
 * ([zoneCountries]: the position's, then the phone's). Before, the phone's time zone came first
 * and the map was not asked: a phone set to Berlin's zone in Zurich found no region at all.
 */
fun regionOfPlace(
    mapRegion: String?,
    mapCountry: String?,
    zoneCountries: List<String?>,
    rows: List<RegionRow>,
    nearestInCountry: (String) -> String? = { null },
): String? =
    mapRegion?.takeIf { id -> rows.any { it.id == id } }
        // rv105world: a country of several packs has no row of its own (the United States, France):
        // a place between their covers (a village in Nevada) is in the nearest region of that
        // country. Each country in turn, the map's first: its row, else its nearest region.
        ?: (listOf(mapCountry) + zoneCountries).asSequence()
            .filterNotNull()
            .filter { it.length == 2 }
            .mapNotNull { code -> regionByCountry(listOf(code), rows) ?: nearestInCountry(code.uppercase()) }
            .firstOrNull()

/** How far (km) a place may lie from the nearest cover of a region of its country to count as in that region. */
const val REGION_NEAREST_IN_COUNTRY_KM = 150.0

/**
 * rv105world: the region of country [code] whose cover is nearest ([distance], km; null: not
 * known), within [withinKm]; null where the country has no pack or none is that near.
 */
fun nearestRegionOfCountry(
    code: String,
    rows: List<RegionRow>,
    distance: (String) -> Double?,
    withinKm: Double = REGION_NEAREST_IN_COUNTRY_KM,
): String? =
    rows.asSequence()
        .filter { it.country.equals(code, ignoreCase = true) && it.pack != RegionPackState.None }
        .mapNotNull { row -> distance(row.id)?.takeIf { it <= withinKm }?.let { row.id to it } }
        .minByOrNull { it.second }
        ?.first
