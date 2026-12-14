package io.github.jnbp.nextstop.wear.data.station

import io.github.jnbp.nextstop.wear.data.PlaceKind

/*
 * The phone's rules of "one station, many stops" on the watch (rv190). The files of this
 * package are copies of the phone's, so both apps merge the stops of one station alike:
 * StationIdentity.kt (app data/StationIdentity.kt) and StationSigns.kt (app ui/StationSigns.kt)
 * unchanged but for their package, and here the few helpers and the stop they use (from the
 * phone's data/Models.kt, data/ChangePositions.kt, data/OsmStations.kt, ui/MapStops.kt).
 * The watch has no OpenStreetMap packs: no station complexes, no stops of "osm:" ids.
 * Change them on the phone first, then copy them here.
 */

/** A stop as the phone's rules read it (the phone's Stop, the fields they use). */
data class Stop(
    val id: String,
    val name: String,
    val latitude: Double?,
    val longitude: Double?,
    val distanceMeters: Int?,
    /** Products that serve a stop, as named by the provider: suburban, subway, tram, bus, ferry, express, regional, coach. */
    val products: Set<String> = emptySet(),
    val kind: PlaceKind = PlaceKind.Stop,
) {
    /** Latitude and longitude as a pair, or null when one of them is missing. */
    val position: Pair<Double, Double>?
        get() = if (latitude != null && longitude != null) latitude to longitude else null
}

/** The start of the id of a stop known only from OpenStreetMap (none on the watch). */
const val OSM_STOP_PREFIX = "osm:"

fun isOsmOnlyStop(id: String?): Boolean = id?.startsWith(OSM_STOP_PREFIX) == true

/**
 * A bus or tram stop whose sign stands farther than this from the sign of a rail station keeps
 * a sign ("H") of its own, whatever its name: "S+U Alexanderplatz/Memhardstraße" (the
 * provider's "S+U Alexanderplatz (Bln) [Bus K.-Liebknecht-Str]") is 230 m from the station's
 * sign, a walk of its own. Closer, the station's sign stands for it (the trams of "S+U
 * Alexanderplatz/Dircksenstraße", 20 m): two signs would cover each other.
 */
const val STREET_STOP_OWN_SIGN_METERS = 120.0

/**
 * A station name in one form to compare names of different providers: lower case, without
 * "S+U", "S", "U" in front, the lines and places in brackets or behind, and punctuation.
 */
fun stationNameKey(name: String): String {
    // Each pattern only where it can match (it runs for every name of every pack read): the
    // same result as applying them all, with far less garbage.
    var text = name.lowercase()
    if (text.indexOf('(') >= 0) text = text.replace(NAME_BRACKETS, " ")
    text = separatorsToSpace(text.replace("straße", "str").replace("strasse", "str")).trim()
    if (text.startsWith("s ") || text.startsWith("u ")) text = text.replace(NAME_RAPID_PREFIX, "")
    // Lines named behind the station, as in the dataset: "... s2 u7".
    if (text.isNotEmpty() && text.last() in '0'..'9') text = text.replace(NAME_LINE_SUFFIX, "")
    text = text.removePrefix("berlin ").removeSuffix(" berlin").removeSuffix(" bhf").trim()
    return text.replace(" ", "")
}

// The patterns of [stationNameKey], compiled once: it runs for every stop on the map.
private val NAME_BRACKETS = Regex("\\(.*?\\)")

// [text] with every run of characters other than a-z, 0-9, ä, ö, ü and ß as one space (the
// regular expression "[^a-z0-9äöüß]+" replaced by " "); [text] itself where it has none.
internal fun separatorsToSpace(text: String): String {
    fun kept(c: Char) = c in 'a'..'z' || c in '0'..'9' || c == 'ä' || c == 'ö' || c == 'ü' || c == 'ß'
    var i = 0
    while (i < text.length && kept(text[i])) i++
    if (i == text.length) return text
    val out = StringBuilder(text.length)
    out.append(text, 0, i)
    var inRun = false
    while (i < text.length) {
        val c = text[i++]
        if (kept(c)) {
            out.append(c)
            inRun = false
        } else if (!inRun) {
            out.append(' ')
            inRun = true
        }
    }
    return out.toString()
}
private val NAME_RAPID_PREFIX = Regex("^(s u|s|u)\\s+")
private val NAME_LINE_SUFFIX = Regex("(\\s+(s|u|re|rb)\\d+)+$")

/**
 * Station ids in one form: the dataset writes the long VBB form ("900000" and six digits),
 * the providers the short one ("900" and the same six digits), some inside a longer id
 * with a prefix and a platform after it ("de:11000:900" and six digits, then "::2").
 */
fun normalStationId(id: String): String {
    // A VBB number holds "900"; the pattern is only tried where it can match.
    if (id.contains("900")) VBB_ID.find(id)?.let { match ->
        val digits = match.value
        return if (digits.length == 12) "900" + digits.substring(6) else digits
    }
    val plain = id.substringAfterLast(':')
    return if (plain.length == 12 && plain.startsWith("900000")) "900" + plain.substring(6) else plain
}

// A VBB station number, long or short, not part of a longer number.
private val VBB_ID = Regex("(?<![0-9])(900000[0-9]{6}|900[0-9]{6})(?![0-9])")

// A DHID at the level of the stop place ("de:05913:1128"), inside a longer id or one with a prefix.
private val DHID_PLACE = Regex("(?<![0-9A-Za-z])de:[0-9]{5}:[0-9A-Za-z_]+")

/** The DHID of the stop place in [id] ("de-DELFI_de:05913:1128:1:1" of Transitous gives "de:05913:1128"); null where there is none. */
fun dhidOf(id: String?): String? = id?.let { DHID_PLACE.find(it)?.value }
