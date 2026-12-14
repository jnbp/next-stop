package io.github.jnbp.nextstop.data

/*
 * The order of the sections of a search for places, fixed whatever answers first (#208):
 * the fixed row of the own position ("Aktueller Standort"), then the contacts and appointments
 * that fit, then what the app knows at once (places picked before, favourites), then the
 * stations (the near ones first, "Nahverkehr" apart from "Fernverkehr"), last the other places
 * (addresses, points of interest). An answer that comes late goes into its own section, so it
 * never pushes an earlier one down: a contact found while typing "Sarah" stays where it is when
 * the places of the internet arrive.
 * The order of the connections of a search is searchOrder in SearchOrder.kt.
 */

/** A section of the list of a search for places while typing. */
enum class SearchSection { Lead, People, Known, Local, LongDistance, Places }

/**
 * The sections in the order they are shown (the owner's order for #208: contacts and appointments
 * first, then stations, then places; the own position stays the fixed first row).
 */
val SEARCH_SECTION_ORDER: List<SearchSection> = listOf(
    SearchSection.Lead,
    SearchSection.People,
    SearchSection.Known,
    SearchSection.Local,
    SearchSection.LongDistance,
    SearchSection.Places,
)

/** The sections of the list of a search for places, in the order they are shown (see [searchSections]). */
data class SearchSections(
    /** Shown at once, before any answer: places picked before, favourites. */
    val instant: List<Stop>,
    /** Stations and stops of local transport ("Nahverkehr"). */
    val local: List<Stop>,
    /** Stations with long-distance trains, here or in a far town ("Fernverkehr"). */
    val longDistance: List<Stop>,
    /** Addresses and points of interest. */
    val places: List<Stop>,
    /** The fixed rows above everything else: the own position (and a place offered when the search opened). */
    val lead: List<Stop> = emptyList(),
) {
    /** All place rows, section after section (contacts and appointments are not places; see [SEARCH_SECTION_ORDER]). */
    val all: List<Stop> get() = lead + instant + local + longDistance + places
}

// Within this distance a stop counts as near and comes first in its group (as NEAR_METERS of the ranking).
private const val NEAR_STATION_METERS = 3_000

/** True for a station served by long-distance trains (ICE, IC, EC, ...; see LONG_DISTANCE_PRODUCTS). */
fun isLongDistanceStation(place: Stop): Boolean = place.kind == PlaceKind.Stop && "express" in place.products

/**
 * The list of a search in its sections: those of [instant] whose id is in [leadIds] as the fixed
 * [SearchSections.lead], the rest of [instant] as they are (each once), then the stations
 * among [found] (each once, none of [instant] again), the near ones (within
 * NEAR_STATION_METERS of [near] or by their own distance) first and else in the order given;
 * those with long-distance trains and the stations of a far town [far] in their own group;
 * then the other places of [found] in their order. rv99: with the [query] typed, the stations of
 * "Long distance" that name every word of it come first ("Leipzig Hauptbahnhof" puts Leipzig Hbf
 * before the main station of the own town, which the local search found for "Hauptbahnhof"
 * alone); the list is drawn upwards, so the first one sits next to the field. Pure: the same
 * input gives the same list, and adding answers to [found] or [far] only ever adds rows to their
 * own section.
 */
fun searchSections(
    instant: List<Stop>,
    found: List<Stop>,
    far: List<Stop> = emptyList(),
    near: Pair<Double, Double>? = null,
    leadIds: Set<String> = emptySet(),
    query: String = "",
): SearchSections {
    val fixed = instant.distinctBy { it.id }
    val (lead, known) = fixed.partition { it.id in leadIds }
    val seen = fixed.mapTo(HashSet()) { it.id }
    val local = ArrayList<Stop>()
    val longDistance = ArrayList<Stop>()
    val places = ArrayList<Stop>()
    // rv115: a town typed alone ("Frankfurt (Oder)") gives its main station first among its stops,
    // also where long-distance trains stop there (it is no longer left in "Long distance", away from them).
    val mainIds = townMainStations(query, found.filter { it.id !in seen }).mapTo(HashSet()) { it.id }
    for (place in found) {
        if (!seen.add(place.id)) continue
        when {
            place.kind != PlaceKind.Stop -> places.add(place)
            place.id in mainIds -> local.add(place)
            isLongDistanceStation(place) -> longDistance.add(place)
            else -> local.add(place)
        }
    }
    for (place in far) {
        if (seen.add(place.id)) longDistance.add(place)
    }
    return SearchSections(known, mainStationsFirst(nearFirst(local, near), mainIds, searchTokens(query)), namingFirst(nearFirst(longDistance, near), searchTokens(query)), places, lead)
}

// rv115: [stops] with the main stations [mainIds] of the town [tokens] right before the first other
// stop of that town: first among the town's stops, while a stop elsewhere listed before them stays.
private fun mainStationsFirst(stops: List<Stop>, mainIds: Set<String>, tokens: List<String>): List<Stop> {
    if (mainIds.isEmpty()) return stops
    val (mains, rest) = stops.partition { it.id in mainIds }
    val at = rest.indexOfFirst { isStopOfTown(tokens, it) }.let { if (it < 0) rest.size else it }
    return rest.take(at) + mains + rest.drop(at)
}

// Words behind the name of a town that make a stop its main station ("Frankfurt (Oder), Bahnhof", "Cottbus, Hauptbahnhof").
private val TOWN_MAIN_WORDS = setOf("bahnhof", "bhf", "hbf", "hauptbahnhof")

/**
 * rv115: [place] is the main station of the town [tokens] name: a stop named the town alone, or
 * the town and one word for station ("Frankfurt (Oder), Bahnhof", "S Bernau Bhf", "Leipzig Hbf";
 * never "Frankfurt (Oder), Rosengarten Bhf").
 */
internal fun isTownMainStation(tokens: List<String>, place: Stop): Boolean {
    if (tokens.isEmpty() || place.kind != PlaceKind.Stop) return false
    val words = searchTokens(place.name.briefStopName())
    return words == tokens || (words.size == tokens.size + 1 && words.subList(0, tokens.size) == tokens && words.last() in TOWN_MAIN_WORDS)
}

/** rv115: [place] is a stop of the town [tokens] name, as Brandenburg's stops are named ("Frankfurt (Oder), Kantstr."). */
internal fun isStopOfTown(tokens: List<String>, place: Stop): Boolean =
    tokens.isNotEmpty() && place.kind == PlaceKind.Stop && ',' in place.name && searchTokens(place.name.substringBefore(',')) == tokens

/**
 * rv115: the main stations (see [isTownMainStation]) among [stops] of the town [query] names
 * alone, where [stops] hold other stops of that town too: the town is meant, and its main
 * station leads its stops. None otherwise ("Leipzig" typed in Berlin, beside "Leipziger Str.",
 * keeps Leipzig Hbf in "Long distance").
 */
internal fun townMainStations(query: String, stops: List<Stop>): List<Stop> {
    val tokens = searchTokens(query)
    if (tokens.isEmpty()) return emptyList()
    val mains = stops.filter { isTownMainStation(tokens, it) }
    if (mains.isEmpty()) return emptyList()
    val mainIds = mains.mapTo(HashSet()) { it.id }
    return if (stops.any { it.id !in mainIds && isStopOfTown(tokens, it) }) mains else emptyList()
}

/**
 * True when [place] names every word of [tokens] at the start of a word of its name, second
 * line or areas ("Hbf" for "Hauptbahnhof" too): "Leipzig, Hauptbahnhof" for "Leipzig Hauptbahnhof",
 * not "S+U Berlin Hauptbahnhof".
 */
internal fun namesEveryWord(tokens: List<String>, place: Stop): Boolean {
    if (tokens.isEmpty()) return false
    val words = searchTokens(listOfNotNull(place.name, place.detail).joinToString(" ") + " " + place.areas.joinToString(" "))
    return tokens.all { token -> words.any { sameStationWordStart(it, token) } }
}

// [stops] with those naming every word of [tokens] first, each part in the order given (a stable partition).
private fun namingFirst(stops: List<Stop>, tokens: List<String>): List<Stop> {
    if (tokens.isEmpty()) return stops
    val (naming, rest) = stops.partition { namesEveryWord(tokens, it) }
    return if (naming.isEmpty() || rest.isEmpty()) stops else naming + rest
}

// [stops] with those near [near] first, each part in the order given (a stable partition).
private fun nearFirst(stops: List<Stop>, near: Pair<Double, Double>?): List<Stop> {
    fun isNear(stop: Stop): Boolean {
        val meters = stop.distanceMeters?.toDouble()
            ?: near?.let { from -> stop.position?.let { groundDistance(from, it) } }
            ?: return false
        return meters <= NEAR_STATION_METERS
    }
    val (close, rest) = stops.partition { isNear(it) }
    return if (close.isEmpty() || rest.isEmpty()) stops else close + rest
}
