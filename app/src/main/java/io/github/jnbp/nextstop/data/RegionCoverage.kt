package io.github.jnbp.nextstop.data

import org.json.JSONObject

/*
 * The overview "Regionen": for every region the app knows, what it honestly offers there and a
 * verdict in one word. Station details, change walks and boarding hints come from the pack of
 * the region (bundled, downloaded or none); timetable, live times and notices come from the
 * source: the app's own in Berlin and Brandenburg, and elsewhere Transitous, whose reach per
 * country is read from the asset region-coverage.json (tools/build_region_coverage.py makes it
 * from Transitous's feed list). A country the table does not have is "unknown": the app does
 * not guess. No Android: tested on the JVM (RegionCoverageTest).
 */

const val REGION_COVERAGE_FORMAT = 1

/**
 * What Transitous has in a country; null: not known. [feeds] timetable feeds, of which
 * [realtimeFeeds] have realtime and [alertFeeds] say they carry alerts (the numbers the levels
 * were made from, for the detail line of the overview; 0 where the table has none).
 */
data class CountryCoverage(
    val timetable: Support?,
    val realtime: Support?,
    val alerts: Support?,
    val feeds: Int = 0,
    val realtimeFeeds: Int = 0,
    val alertFeeds: Int = 0,
    /** The operators and data sources the feed list names there, those with realtime first; at most a few dozen. */
    val operators: List<RegionOperator> = emptyList(),
    /** How many more the list has than [operators] names ("... and 380 more"). */
    val operatorsMore: Int = 0,
    /** True where the feed list names mostly titles of data sets there, not operators: the page gives only [feeds] and [realtimeFeeds]. */
    val datasetsOnly: Boolean = false,
)

/** A transport operator or data source of a country as Transitous's feed list names it, with what its feed carries. */
data class RegionOperator(val name: String, val realtime: Boolean, val alerts: Boolean)

/** The table by country (ISO 3166-1 alpha-2, upper case). */
class RegionCoverage(val generated: String, private val countries: Map<String, CountryCoverage>) {
    fun of(country: String): CountryCoverage? = countries[country.uppercase()]
    val countryCodes: Set<String> get() = countries.keys

    companion object {
        val EMPTY = RegionCoverage("", emptyMap())
    }
}

private fun supportOf(text: String): Support? = when (text) {
    "yes" -> Support.Yes
    "partly" -> Support.Partly
    "no" -> Support.No
    else -> null
}

/** Reads region-coverage.json; anything unreadable or of another format is the empty table (all unknown). */
fun parseRegionCoverage(text: String): RegionCoverage = try {
    val root = JSONObject(text)
    val countries = root.optJSONObject("countries")
    if (root.optInt("format", 0) != REGION_COVERAGE_FORMAT || countries == null) {
        RegionCoverage.EMPTY
    } else {
        val table = HashMap<String, CountryCoverage>()
        for (code in countries.keys()) {
            val entry = countries.optJSONObject(code) ?: continue
            if (code.length != 2) continue
            table[code.uppercase()] = CountryCoverage(
                timetable = supportOf(entry.optString("timetable", "")),
                realtime = supportOf(entry.optString("realtime", "")),
                alerts = supportOf(entry.optString("alerts", "")),
                feeds = entry.optInt("feeds", 0),
                realtimeFeeds = entry.optInt("realtimeFeeds", 0),
                alertFeeds = entry.optInt("alertFeeds", 0),
                operators = operatorsOf(entry.optJSONArray("operators")),
                operatorsMore = entry.optInt("operatorsMore", 0).coerceAtLeast(0),
                datasetsOnly = entry.optBoolean("datasetsOnly", false),
            )
        }
        RegionCoverage(root.optString("generated", ""), table)
    }
} catch (e: Exception) {
    RegionCoverage.EMPTY
}

// The operators of a country: [["Name", marks], ...] with marks 1 for realtime, 2 for alerts, 3 for both.
private fun operatorsOf(list: org.json.JSONArray?): List<RegionOperator> {
    if (list == null) return emptyList()
    val operators = ArrayList<RegionOperator>()
    for (i in 0 until list.length()) {
        val entry = list.optJSONArray(i) ?: continue
        val name = entry.optString(0, "").trim()
        if (name.isEmpty()) continue
        val marks = entry.optInt(1, 0)
        // rv78: as a person reads it (see operatorDisplayName).
        operators += RegionOperator(operatorDisplayName(name).take(80), realtime = marks and 1 != 0, alerts = marks and 2 != 0)
    }
    return operators
}

/** The five marks of a region in the overview; null: not known. */
data class RegionQuality(
    val timetable: Support?,
    val realtime: Support?,
    val alerts: Support?,
    val stationPaths: Support,
    val boardingHints: Support,
) {
    val verdict: RegionVerdict get() = regionVerdict(this)
}

enum class RegionVerdict { VeryGood, Good, TimetableOnly, Unknown }

/**
 * The quality of a region: [ownSource] where the app's own sources answer (Berlin and
 * Brandenburg: timetable, live times and notices all there), else what the table says of its
 * country ([coverage], null where it says nothing); the station marks from the [pack] parts
 * that are on the phone.
 */
fun regionQuality(ownSource: Boolean, coverage: CountryCoverage?, pack: PackContents): RegionQuality {
    val paths = when {
        pack.walks -> Support.Yes
        pack.stations -> Support.Partly
        else -> Support.No
    }
    val boarding = if (pack.boarding) Support.Yes else Support.No
    return if (ownSource) {
        RegionQuality(Support.Yes, Support.Yes, Support.Yes, paths, boarding)
    } else {
        RegionQuality(coverage?.timetable, coverage?.realtime, coverage?.alerts, paths, boarding)
    }
}

/**
 * The verdict in one word:
 *  - "Sehr gut": timetable, live times throughout and measured change walks;
 *  - "Gut": timetable and live times at least in part;
 *  - "Nur Fahrplan": a timetable and no live times;
 *  - "Unbekannt": the app does not know whether there is a timetable or live times (or there is no timetable).
 * Station details alone never lift a region: without live times a journey there is a plan, not a forecast.
 */
fun regionVerdict(quality: RegionQuality): RegionVerdict = when {
    quality.timetable == null || quality.timetable == Support.No || quality.realtime == null -> RegionVerdict.Unknown
    quality.realtime == Support.No -> RegionVerdict.TimetableOnly
    quality.timetable == Support.Yes && quality.realtime == Support.Yes && quality.stationPaths == Support.Yes -> RegionVerdict.VeryGood
    else -> RegionVerdict.Good
}

/** How a region stands with its pack. */
enum class RegionPackState { BuiltIn, Bundled, Installed, UpdateAvailable, Available, None }

/** One row of the overview. */
data class RegionRow(
    val id: String,
    val nameDe: String,
    val nameEn: String,
    val country: String,
    val pack: RegionPackState,
    /** The bytes on the phone (installed) or to download (available); 0 where neither is known. */
    val bytes: Long,
    val dataDate: String,
    val quality: RegionQuality,
    /** The bytes the pack takes on the phone once it is there (what it takes now when installed); 0 where there is none to load. */
    val fullBytes: Long = 0,
    /** What the table says of its country, where the marks come from it (not for the app's own sources); else null. */
    val coverage: CountryCoverage? = null,
) {
    fun name(language: String): String = if (language.lowercase().startsWith("de")) nameDe else nameEn
}

/** The regions the app's own sources answer in (BVG, VBB): timetable, live times and notices all there. */
val OWN_SOURCE_REGIONS: Set<String> = setOf("berlin", "brandenburg")

/** A bundled region as the overview needs it. */
data class BundledRegion(val id: String, val contents: PackContents)

/**
 * The rows of the overview: Berlin first where it is built in ([berlinBuiltIn]), then every
 * region with a pack on the phone or in the [manifest], by name (Berlin among them where it is a
 * pack like the others; listed even before a manifest came), then the countries the coverage
 * table knows that have no pack (named by [countryName]). German regions take the coverage of
 * "DE"; [ownSourceIds] are the regions the app's own sources answer in (Berlin and Brandenburg).
 */
fun regionRows(
    manifest: RegionManifest?,
    installed: List<InstalledRegion>,
    bundled: List<BundledRegion>,
    coverage: RegionCoverage,
    knownRegions: Map<String, Triple<String, String, String>>,
    countryName: (code: String, german: Boolean) -> String,
    ownSourceIds: Set<String> = OWN_SOURCE_REGIONS,
    berlinBuiltIn: Boolean = true,
): List<RegionRow> {
    val rows = ArrayList<RegionRow>()
    // rv105world: by id, not searched per row (some 250 regions of the whole world).
    val installedById = installed.associateBy { it.id }
    val bundledById = bundled.associateBy { it.id }
    fun names(id: String): Triple<String, String, String> =
        knownRegions[id]
            ?: manifest?.region(id)?.let { Triple(it.nameDe, it.nameEn, it.country) }
            ?: installedById[id]?.let { Triple(it.nameDe, it.nameEn, "") }
            ?: Triple(id, id, "")
    val full = PackContents(stations = true, walks = true, boarding = true)
    if (berlinBuiltIn) {
        rows += names("berlin").let { (de, en, country) ->
            RegionRow("berlin", de, en, country, RegionPackState.BuiltIn, 0, "", regionQuality(true, coverage.of(country), full))
        }
    }
    val ids = LinkedHashSet<String>()
    if (!berlinBuiltIn) ids += "berlin"
    bundled.forEach { ids += it.id }
    installed.forEach { ids += it.id }
    manifest?.regions?.forEach { ids += it.id }
    if (berlinBuiltIn) ids.remove("berlin")
    val packRows = ids.map { id ->
        val (de, en, country) = names(id)
        val onPhone = installedById[id]
        val inAssets = bundledById[id]
        val offered = manifest?.region(id)
        val state = when {
            onPhone != null && offered != null && packUpdateAvailable(onPhone.dataDate, offered.dataDate) -> RegionPackState.UpdateAvailable
            onPhone != null -> RegionPackState.Installed
            inAssets != null -> RegionPackState.Bundled
            offered != null -> RegionPackState.Available
            else -> RegionPackState.None
        }
        val contents = when {
            onPhone != null -> PackContents.of(id, onPhone.files)
            inAssets != null -> inAssets.contents
            else -> PackContents.NONE
        }
        RegionRow(
            id = id,
            nameDe = de,
            nameEn = en,
            country = country,
            pack = state,
            bytes = when (state) {
                RegionPackState.Installed -> onPhone?.bytes ?: 0
                RegionPackState.UpdateAvailable, RegionPackState.Available -> offered?.downloadBytes ?: 0
                else -> 0
            },
            dataDate = onPhone?.dataDate ?: offered?.dataDate ?: "",
            fullBytes = onPhone?.bytes ?: (if (inAssets == null) offered?.installedBytes else null) ?: 0,
            quality = regionQuality(id in ownSourceIds, coverage.of(country), contents),
            coverage = coverage.of(country).takeIf { id !in ownSourceIds },
        )
    }.sortedBy { it.nameEn.lowercase() }
    rows += packRows
    val covered = rows.map { it.country }.toSet()
    rows += coverage.countryCodes.filter { it !in covered }.map { code ->
        RegionRow(
            id = "country-" + code.lowercase(),
            nameDe = countryName(code, true),
            nameEn = countryName(code, false),
            country = code,
            pack = RegionPackState.None,
            bytes = 0,
            dataDate = "",
            quality = regionQuality(false, coverage.of(code), PackContents.NONE),
            coverage = coverage.of(code),
        )
    }.sortedBy { it.nameEn.lowercase() }
    return rows
}

/**
 * The regions the app has always known by name: Berlin and the German states of the bundled
 * packs (id to German name, English name, country), as tools/regions.py PACK_REGIONS has them.
 * Regions of the manifest bring their own names.
 */
val GERMAN_REGION_NAMES: Map<String, Triple<String, String, String>> = mapOf(
    "baden-wuerttemberg" to Triple("Baden-Württemberg", "Baden-Württemberg", "DE"),
    "bayern" to Triple("Bayern", "Bavaria", "DE"),
    "berlin" to Triple("Berlin", "Berlin", "DE"),
    "brandenburg" to Triple("Brandenburg", "Brandenburg", "DE"),
    "bremen" to Triple("Bremen", "Bremen", "DE"),
    "hamburg" to Triple("Hamburg", "Hamburg", "DE"),
    "hessen" to Triple("Hessen", "Hesse", "DE"),
    "mecklenburg-vorpommern" to Triple("Mecklenburg-Vorpommern", "Mecklenburg-Western Pomerania", "DE"),
    "niedersachsen" to Triple("Niedersachsen", "Lower Saxony", "DE"),
    "nordrhein-westfalen" to Triple("Nordrhein-Westfalen", "North Rhine-Westphalia", "DE"),
    "rheinland-pfalz" to Triple("Rheinland-Pfalz", "Rhineland-Palatinate", "DE"),
    "saarland" to Triple("Saarland", "Saarland", "DE"),
    "sachsen" to Triple("Sachsen", "Saxony", "DE"),
    "sachsen-anhalt" to Triple("Sachsen-Anhalt", "Saxony-Anhalt", "DE"),
    "schleswig-holstein" to Triple("Schleswig-Holstein", "Schleswig-Holstein", "DE"),
    "thueringen" to Triple("Thüringen", "Thuringia", "DE"),
)

/**
 * Whether this build has Berlin's station data built in: by the names of the files at the top
 * of its assets (nextstop.bundledRegions leaves osm-berlin.json out where Berlin is a pack to
 * download like the other regions).
 */
fun berlinBuiltIn(rootAssetNames: Collection<String>): Boolean = "osm-berlin.json" in rootAssetNames

/** The parts of the bundled packs by region, from the names of the files in the assets folder of the packs. */
fun bundledRegions(assetNames: Collection<String>): List<BundledRegion> =
    assetNames.filter { it.startsWith("osm-") && it.endsWith(".json") && !it.startsWith("osm-change-positions-") }
        .map { it.removePrefix("osm-").removeSuffix(".json") }
        .sorted()
        .map { id -> BundledRegion(id, PackContents.of(id, assetNames)) }

/**
 * Whether the changes at [points] are rated by rules of thumb: true when one of them lies
 * outside Berlin ([inBuiltIn]) and outside every cover of a pack with measured walks
 * ([walkCovers]: the bundled and installed packs that have their walks file).
 */
fun ratedByRuleOfThumb(
    points: List<Pair<Double, Double>>,
    inBuiltIn: (Double, Double) -> Boolean,
    walkCovers: Collection<Set<Long>>,
): Boolean = points.any { (latitude, longitude) ->
    !inBuiltIn(latitude, longitude) && walkCovers.none { coverHolds(it, latitude, longitude) }
}
