package io.github.jnbp.nextstop.data

import org.json.JSONArray
import org.json.JSONObject

/*
 * The manifest of the downloadable station packs (pack format 2, see docs/regions.md): which
 * regions there are, what area each covers and which files it is made of. It is written by
 * tools/build_pack_manifest.py and lies beside the packs on a plain file host; the app reads it
 * from REGION_PACKS_BASE_URL + "manifest.json". Nothing here touches Android, so it is tested
 * on the JVM (RegionManifestTest).
 */

/** The manifest format this app reads; a newer one is left alone until the app is updated. */
const val REGION_MANIFEST_FORMAT = 2

/** The cells of a cover are this many degrees wide and high unless the manifest says otherwise (as OsmStations.REGION_CELL). */
const val REGION_COVER_CELL = 0.1

// A place this close (in degrees, about 2 km) to a cell of a region counts as in it (as OsmStations.REGION_MARGIN).
private const val COVER_MARGIN = 0.02

private val REGION_ID = Regex("[a-z0-9]+(-[a-z0-9]+)*")
private val REMOTE_NAME = Regex("[A-Za-z0-9][A-Za-z0-9._-]*")
private val SHA256 = Regex("[0-9a-f]{64}")

/** One file of a pack: [name] is what it is called once installed, [url] where it lies beside the manifest. */
data class RegionPackFile(
    val name: String,
    val url: String,
    /** "gzip" or "none": how the bytes at [url] are packed. */
    val compression: String,
    /** The bytes at [url] and their SHA-256 (lower-case hex). */
    val size: Long,
    val sha256: String,
    /** The bytes of the installed file and their SHA-256. */
    val rawSize: Long,
    val rawSha256: String,
)

/** What the station file of a pack holds, counted by tools/build_pack_manifest.py. */
data class StationCounts(val platforms: Int, val entrances: Int, val lifts: Int)

/** A region of the manifest. [cover] holds its cells ([regionCoverCell]). */
data class RegionPack(
    val id: String,
    val nameDe: String,
    val nameEn: String,
    /** ISO 3166-1 alpha-2 of the country it lies in, upper case, or "". */
    val country: String,
    /** The day of the OpenStreetMap extract it was built from, "2026-11-30". */
    val dataDate: String,
    val files: List<RegionPackFile>,
    val cover: Set<Long>,
    /** What its station file holds; null where the manifest does not say (written before 0.4's tool). */
    val stationCounts: StationCounts? = null,
) {
    val downloadBytes: Long get() = files.sumOf { it.size }
    val installedBytes: Long get() = files.sumOf { it.rawSize }

    /** The name for a user whose language is [language] ("de", "en", ...): German for German, English otherwise. */
    fun name(language: String): String = if (language.lowercase().startsWith("de")) nameDe else nameEn

    fun covers(latitude: Double, longitude: Double, cell: Double = REGION_COVER_CELL): Boolean =
        coverHolds(cover, latitude, longitude, cell)
}

data class RegionManifest(
    val format: Int,
    /** The day the manifest was written. */
    val generated: String,
    val attribution: String,
    val cell: Double,
    val regions: List<RegionPack>,
) {
    // rv105world: a manifest of the whole world has some 250 regions, asked by id for every row
    // and every download: looked up, not searched (not part of equals: it is made of [regions]).
    private val byId: Map<String, RegionPack> by lazy { regions.associateBy { it.id } }

    fun region(id: String): RegionPack? = byId[id]

    /** The regions whose cover holds the place (several near a border). */
    fun regionsAt(latitude: Double, longitude: Double): List<RegionPack> =
        regions.filter { it.covers(latitude, longitude, cell) }
}

sealed class RegionManifestResult {
    data class Ok(val manifest: RegionManifest) : RegionManifestResult()

    /** Written for a newer app: nothing of it is used. */
    data class TooNew(val format: Int) : RegionManifestResult()

    data class Invalid(val reason: String) : RegionManifestResult()
}

/** A cell of a cover as one number, as OsmStations.regionCell. */
fun regionCoverCell(row: Long, column: Long): Long = (row shl 32) + (column and 0xFFFFFFFFL)

/** Whether [cover] has the cell of the place or one within about 2 km of it. */
fun coverHolds(cover: Set<Long>, latitude: Double, longitude: Double, cell: Double = REGION_COVER_CELL): Boolean {
    if (cover.isEmpty() || cell <= 0.0) return false
    for (dy in doubleArrayOf(-COVER_MARGIN, 0.0, COVER_MARGIN)) {
        for (dx in doubleArrayOf(-COVER_MARGIN, 0.0, COVER_MARGIN)) {
            val row = Math.floor((latitude + dy) / cell).toLong()
            val column = Math.floor((longitude + dx) / cell).toLong()
            if (regionCoverCell(row, column) in cover) return true
        }
    }
    return false
}

/**
 * A cover from its runs: `[[row, firstColumn, lastColumn], ...]` (a run of one cell may be
 * written `[row, column]`). Runs keep the manifest small: a country is a few hundred rows.
 */
fun coverFromRuns(runs: JSONArray?): Set<Long> {
    val cells = HashSet<Long>()
    if (runs == null) return cells
    for (i in 0 until runs.length()) {
        val run = runs.optJSONArray(i) ?: continue
        if (run.length() < 2) continue
        val row = run.optLong(0)
        val first = run.optLong(1)
        val last = if (run.length() > 2) run.optLong(2) else first
        // A run longer than the earth is around is a broken file, not a region.
        if (last < first || last - first > 3600) continue
        for (column in first..last) cells.add(regionCoverCell(row, column))
    }
    return cells
}

/** [cover] as runs, rows and columns ascending (the inverse of [coverFromRuns]). */
fun coverToRuns(cover: Set<Long>): JSONArray {
    val byRow = java.util.TreeMap<Long, java.util.TreeSet<Long>>()
    for (cell in cover) {
        val column = cell.toInt().toLong()
        val row = (cell - (column and 0xFFFFFFFFL)) shr 32
        byRow.getOrPut(row) { java.util.TreeSet() }.add(column)
    }
    val runs = JSONArray()
    for ((row, columns) in byRow) {
        var first: Long? = null
        var last = 0L
        for (column in columns) {
            if (first != null && column == last + 1) {
                last = column
                continue
            }
            if (first != null) runs.put(JSONArray().put(row).put(first).put(last))
            first = column
            last = column
        }
        if (first != null) runs.put(JSONArray().put(row).put(first).put(last))
    }
    return runs
}

/** The names a file of the pack of [regionId] may have once installed: those the loaders read. */
fun regionPackFileNames(regionId: String): Set<String> = setOf(
    "osm-$regionId.json",
    "osm-change-positions-$regionId.ndjson",
    "transfer-walks-$regionId.json",
    "transfer-paths-$regionId.json",
)

/**
 * Reads a manifest. A region that is not well formed (an id or file name that is none of the
 * pack's, a missing checksum, no station file) is left out rather than trusted: file names go
 * into the app's storage, so only the known names of the region's own pack are accepted.
 */
fun parseRegionManifest(text: String): RegionManifestResult {
    val root = try {
        JSONObject(text)
    } catch (e: Exception) {
        return RegionManifestResult.Invalid("not JSON")
    }
    val format = root.optInt("format", 0)
    if (format <= 0) return RegionManifestResult.Invalid("no format")
    if (format > REGION_MANIFEST_FORMAT) return RegionManifestResult.TooNew(format)
    if (format < REGION_MANIFEST_FORMAT) return RegionManifestResult.Invalid("format $format")
    val cell = root.optDouble("cell", REGION_COVER_CELL).takeIf { it > 0.0 && it <= 5.0 } ?: REGION_COVER_CELL
    val list = root.optJSONArray("regions") ?: return RegionManifestResult.Invalid("no regions")
    val regions = ArrayList<RegionPack>()
    val seen = HashSet<String>()
    for (i in 0 until list.length()) {
        val region = list.optJSONObject(i)?.let(::parseRegionPack) ?: continue
        if (seen.add(region.id)) regions += region
    }
    return RegionManifestResult.Ok(
        RegionManifest(
            format = format,
            generated = root.optString("generated", ""),
            attribution = root.optString("attribution", ""),
            cell = cell,
            regions = regions,
        ),
    )
}

private fun parseRegionPack(json: JSONObject): RegionPack? {
    val id = json.optString("id", "")
    if (!REGION_ID.matches(id) || id.length > 48) return null
    val names = json.optJSONObject("name")
    val nameEn = names?.optString("en", "").orEmpty().ifBlank { names?.optString("de", "").orEmpty() }.ifBlank { id }
    val nameDe = names?.optString("de", "").orEmpty().ifBlank { nameEn }
    val allowed = regionPackFileNames(id)
    val list = json.optJSONArray("files") ?: return null
    val files = ArrayList<RegionPackFile>()
    for (i in 0 until list.length()) {
        val file = list.optJSONObject(i) ?: return null
        val name = file.optString("name", "")
        val url = file.optString("url", "")
        val compression = file.optString("compression", "none")
        val size = file.optLong("size", -1)
        val rawSize = file.optLong("rawSize", if (compression == "none") size else -1)
        val sha = file.optString("sha256", "").lowercase()
        val rawSha = file.optString("rawSha256", if (compression == "none") sha else "").lowercase()
        if (name !in allowed || files.any { it.name == name }) return null
        if (!REMOTE_NAME.matches(url) || url.length > 120) return null
        if (compression != "gzip" && compression != "none") return null
        if (size <= 0 || rawSize <= 0 || !SHA256.matches(sha) || !SHA256.matches(rawSha)) return null
        files += RegionPackFile(name, url, compression, size, sha, rawSize, rawSha)
    }
    if (files.none { it.name == "osm-$id.json" }) return null
    val cover = coverFromRuns(json.optJSONArray("cover"))
    if (cover.isEmpty()) return null
    return RegionPack(
        id = id,
        nameDe = nameDe,
        nameEn = nameEn,
        country = json.optString("country", "").uppercase().take(2),
        dataDate = json.optString("dataDate", ""),
        files = files,
        cover = cover,
        stationCounts = parseStationCounts(json.optJSONObject("stations")),
    )
}

// {"platforms": 120, "entrances": 35, "lifts": 4}; null where it is missing or any count is not a count.
private fun parseStationCounts(json: JSONObject?): StationCounts? {
    if (json == null) return null
    fun count(key: String): Int? = (json.opt(key) as? Number)?.toLong()?.takeIf { it in 0..Int.MAX_VALUE }?.toInt()
    return StationCounts(count("platforms") ?: return null, count("entrances") ?: return null, count("lifts") ?: return null)
}
