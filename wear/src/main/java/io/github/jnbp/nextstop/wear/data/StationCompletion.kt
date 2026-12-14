package io.github.jnbp.nextstop.wear.data

import java.io.File
import java.util.concurrent.ConcurrentHashMap
import org.json.JSONArray
import org.json.JSONObject
import io.github.jnbp.nextstop.wear.data.station.dhidOf

/*
 * rv194: a station near the user is shown whole, however the provider orders its stops. The
 * nearby answer of a provider is a list of the nearest stops, not of stations: around a big
 * station (S+U Alexanderplatz, S+U Berlin Hauptbahnhof with its many bus bays, a hub with many
 * platforms) the first twenty can all be its tram and bus stops in the streets or single
 * platforms, and the stop that stands for the station (its name, its trains) comes later. Asking
 * for more stops (stationLookupSize) makes that rare; this makes it right. A shown station that
 * says of itself that it is only a part of one ("U Alexanderplatz [Tram]", "S+U Berlin Hbf [Bus
 * Invalidenstr.]", "U Alexanderplatz" without its U-Bahn, a platform of a stop place whose own
 * stop is missing) is looked up once by its name; the stops found close to it go through the
 * same rules as the nearby ones (stationGroups), so they join the station where the phone's rules
 * say they belong, and stops found that belong to no shown station are left out. One request per
 * such station, kept for the session and on the watch for a week (a station does not move), none
 * for a station that is whole.
 */

/**
 * True when [station] says of itself that it is only a part of a station (see the comment
 * above): a stop named with a part in square brackets, a name that says S-Bahn or U-Bahn where
 * none of its stops has it, or only platforms of a stop place (DHID with a platform) and not the
 * stop place itself.
 */
fun stationLooksPartial(station: NearbyStation): Boolean {
    val main = station.place
    if (main.kind != PlaceKind.Stop) return false
    if (PART_IN_BRACKETS.containsMatchIn(main.name)) return true
    val products = (listOf(main) + station.members).flatMap { it.products }.toSet()
    val sign = RAIL_SIGN.find(main.name)?.groupValues?.get(1)?.uppercase()
    if (sign != null && products.isNotEmpty()) {
        val wanted = when (sign) {
            "S+U" -> setOf("suburban", "subway")
            "S" -> setOf("suburban")
            else -> setOf("subway")
        }
        if (!products.containsAll(wanted)) return true
    }
    val ids = (listOf(main) + station.members).map { it.id }
    val placeIds = ids.mapNotNull { id -> dhidOf(id)?.let { id to it } }
    if (placeIds.isNotEmpty() && placeIds.size == ids.size && placeIds.none { (id, place) -> id.endsWith(place) }) return true
    return false
}

/**
 * The name to look [name]'s station up by: without the parts in brackets, the S, U, S+U in
 * front, "Bhf"/"Bf", a platform ("Gleis 12") and what follows a comma; null where under three
 * letters are left.
 */
fun stationSearchTerm(name: String): String? {
    val plain = name.replace(PART_IN_BRACKETS, " ").replace(PARENTHESES, " ").substringBefore(',')
        .replace(PLATFORM, " ").replace(RAIL_SIGN, " ").replace(STATION_WORD, " ")
        .replace(SPACES, " ").trim()
    return plain.takeIf { it.count { c -> c.isLetter() } >= 3 }
}

/**
 * The stations among [places] (stops near [latitude], [longitude]) with the [complete] nearest
 * of them made whole (see the comment above): for each that looks partial, [lookUp] finds the
 * stops of its name (at most once per name, see StationParts); those within
 * STATION_COMPLETE_METERS of one of its stops join the nearby ones before they are grouped again.
 */
suspend fun completedStations(
    places: List<Place>,
    latitude: Double,
    longitude: Double,
    complete: Int,
    lookUp: suspend (term: String, transitous: Boolean) -> List<Place>,
): List<NearbyStation> {
    val first = nearbyStationsOf(places)
    val partial = first.take(complete).filter(::stationLooksPartial)
    if (partial.isEmpty()) return first
    val known = places.mapTo(HashSet()) { it.id }
    val found = ArrayList<Place>()
    for (station in partial) {
        val term = stationSearchTerm(station.place.name) ?: continue
        val transitous = station.place.id.startsWith("tr:")
        val stops = (listOf(station.place) + station.members).filter { it.latitude != null && it.longitude != null }
        StationParts.get(term, transitous) { lookUp(term, transitous) }
            .filter { it.kind == PlaceKind.Stop && it.id !in known && it.latitude != null && it.longitude != null }
            .filter { candidate ->
                stops.any { metresBetween(it.latitude!!, it.longitude!!, candidate.latitude!!, candidate.longitude!!) <= STATION_COMPLETE_METERS }
            }
            .forEach { candidate ->
                known += candidate.id
                found += candidate.copy(distanceMeters = metresBetween(latitude, longitude, candidate.latitude!!, candidate.longitude!!))
            }
    }
    if (found.isEmpty()) return first
    val added = found.mapTo(HashSet()) { it.id }
    // Stops found that belong to no nearby station are no stations near the user: left out.
    return nearbyStationsOf(places + found).filter { station ->
        (listOf(station.place) + station.members).any { it.id !in added }
    }
}

/** How far from a stop of a partial station a stop of its name may lie to be one of it (the parts of Berlin Hbf: some 150 m). */
const val STATION_COMPLETE_METERS = 400

/** How many of the nearest stations are made whole: the start card's, and the first of a list. */
const val STATION_COMPLETE_NEAREST = 3

/**
 * The stops found by the name of a station (see completedStations): kept for the session and,
 * once [attach]ed, on the watch for [DISK_DAYS] days; a failed lookup is kept as none for a
 * few minutes, so a station without network is not asked for again and again.
 */
object StationParts {
    private class Kept(val places: List<Place>, val atMillis: Long)

    private val kept = ConcurrentHashMap<String, Kept>()
    @Volatile private var file: File? = null
    @Volatile var now: () -> Long = { System.currentTimeMillis() }

    /** Keeps the found stops in [dir] as well (the app's cache folder). */
    fun attach(dir: File) {
        if (file != null) return
        val at = File(dir, FILE_NAME)
        file = at
        try {
            if (at.isFile) read(at.readText())
        } catch (e: Exception) {
            at.delete()
        }
    }

    /** The stops of [term] (Transitous' where [transitous]): kept ones, else [find]'s, kept from then on. */
    suspend fun get(term: String, transitous: Boolean, find: suspend () -> List<Place>): List<Place> {
        val key = (if (transitous) "tr|" else "bvg|") + term.lowercase()
        kept[key]?.let { if (now() - it.atMillis < (if (it.places.isEmpty()) FAILED_MILLIS else KEPT_MILLIS)) return it.places }
        val places = try {
            find()
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            // A lookup that took too long (see withHardTimeout) is a failed one, not a cancelled screen.
            emptyList()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
        kept[key] = Kept(places, now())
        if (kept.size > MAX_TERMS) kept.entries.minByOrNull { it.value.atMillis }?.let { kept.remove(it.key) }
        if (places.isNotEmpty()) write()
        return places
    }

    /** Forgets all (for tests). */
    fun clear() {
        kept.clear()
    }

    private fun read(text: String) {
        val json = JSONObject(text)
        val limit = now() - KEPT_MILLIS
        for (key in json.keys()) {
            val item = json.getJSONObject(key)
            val at = item.getLong("at")
            if (at < limit) continue
            val list = item.getJSONArray("places")
            kept[key] = Kept(
                (0 until list.length()).map { index ->
                    val place = list.getJSONObject(index)
                    val products = place.optJSONArray("products")
                    Place(
                        id = place.getString("id"),
                        name = place.getString("name"),
                        latitude = place.getDouble("lat"),
                        longitude = place.getDouble("lon"),
                        products = if (products == null) emptyList() else (0 until products.length()).map { products.getString(it) },
                    )
                },
                at,
            )
        }
    }

    private fun write() {
        val at = file ?: return
        try {
            val json = JSONObject()
            for ((key, value) in kept) {
                if (value.places.isEmpty()) continue
                val list = JSONArray()
                for (place in value.places) {
                    val lat = place.latitude ?: continue
                    val lon = place.longitude ?: continue
                    list.put(
                        JSONObject().put("id", place.id).put("name", place.name)
                            .put("lat", lat).put("lon", lon)
                            .put("products", JSONArray(place.products)),
                    )
                }
                json.put(key, JSONObject().put("at", value.atMillis).put("places", list))
            }
            at.writeText(json.toString())
        } catch (e: Exception) {
            // A cache only: the next lookup asks again.
        }
    }

    private const val FILE_NAME = "station-parts.json"
    private const val KEPT_MILLIS = 7L * 24 * 60 * 60 * 1000
    private const val FAILED_MILLIS = 10L * 60 * 1000
    private const val MAX_TERMS = 64
}

private val PART_IN_BRACKETS = Regex("\\[[^\\]]*\\]")
private val PARENTHESES = Regex("\\([^)]*\\)")
private val RAIL_SIGN = Regex("^\\s*(S\\+U|S|U)\\s+", RegexOption.IGNORE_CASE)
private val STATION_WORD = Regex("\\b(Bhf|Bf)\\b\\.?", RegexOption.IGNORE_CASE)
private val PLATFORM = Regex("\\b(Gleis|Gl\\.|Bahnsteig)\\s*[0-9].*$", RegexOption.IGNORE_CASE)
private val SPACES = Regex("\\s+")
