package io.github.jnbp.nextstop.wear.data

import java.util.concurrent.ConcurrentHashMap
import io.github.jnbp.nextstop.wear.data.station.Stop as StationStop
import io.github.jnbp.nextstop.wear.data.station.joinNamedStationParts
import io.github.jnbp.nextstop.wear.data.station.stationGroups

/*
 * rv190: one station, one place, as on the phone. Providers list the parts of a station as
 * stops of their own ("S+U Alexanderplatz Bhf (Berlin)", its "[U2]", "[U8]", the trams of
 * "Alexanderplatz/Dircksenstr." beside it; a German and a French stop of Frankfurt Hbf in
 * Transitous). The watch showed the nearest of them, often a tram stop in the street, with
 * its products alone. The stops near the user now go through the phone's own rules
 * (stationGroups, copied to the station package): the stop that stands for the station gives
 * id, name and position, the place carries the products and lines of all its stops and the
 * distance to the nearest of them, and the departures of all of them (StationMembers, as the
 * phone's RoutingSource.joinComplex).
 */

/** A station near the user: [place] stands for it, [members] are its other stops (their departures belong to it). */
data class NearbyStation(val place: Place, val members: List<Place> = emptyList())

/**
 * [places] (stops near a position) grouped by station by the phone's rules (see stationGroups,
 * and joinNamedStationParts for the parts named after a station), nearest first by the
 * distance of the nearest stop of each. Places that are no stops (an
 * address, a point of interest) stay as they are.
 */
fun nearbyStationsOf(places: List<Place>): List<NearbyStation> {
    val distinct = places.distinctBy { it.id }
    if (distinct.size < 2) return distinct.map { NearbyStation(it) }
    val byId = distinct.associateBy { it.id }
    // rv195: the parts the provider names after a station ("U Alexanderplatz [Tram]") are of it here.
    val groups = joinNamedStationParts(stationGroups(distinct.map { it.asStationStop() }))
    return groups.map { group ->
        val main = byId.getValue(group.main.id)
        val members = group.members.map { byId.getValue(it.id) }
        NearbyStation(if (members.isEmpty()) main else stationPlace(main, members), members)
    }.sortedWith(compareBy(nullsLast()) { station: NearbyStation -> station.place.distanceMeters })
}

/**
 * The stations among [places] as the watch shows them (see nearbyStationsOf), at most [limit];
 * the other stops of each are remembered for its departures (StationMembers).
 */
fun nearbyStations(places: List<Place>, limit: Int = Int.MAX_VALUE): List<Place> =
    nearbyStationsOf(places).take(limit).map { station ->
        StationMembers.join(station.place.id, station.members)
        station.place
    }

/**
 * How many stops to ask the provider for when [results] stations are wanted (rv193): twice as
 * many, and never fewer than [STATION_LOOKUP_MIN]. Around a big station the nearest few stops
 * are its tram and bus stops in the streets; the stop that stands for the station (and names
 * it, with all its products) can be the seventh or tenth. Asked for three, the start page and
 * the complications got only those street stops and showed "U Alexanderplatz [Tram]" with its
 * trams, where the map (asking for more) showed the whole station.
 */
fun stationLookupSize(results: Int): Int = maxOf(results * 2, STATION_LOOKUP_MIN)

/** The fewest stops asked for to find the stations near a position (see stationLookupSize). */
const val STATION_LOOKUP_MIN = 20

/**
 * [main] standing for its station with [members]: the products and lines of all (main's
 * first, in the providers' order), the distance of the nearest of them.
 */
internal fun stationPlace(main: Place, members: List<Place>): Place {
    val all = listOf(main) + members
    val products = all.flatMap { it.products }.distinct()
        .sortedBy { STATION_PRODUCT_ORDER.indexOf(it).let { rank -> if (rank < 0) STATION_PRODUCT_ORDER.size else rank } }
    val lines = all.flatMap { it.lines }.distinctBy { it.product + "|" + normalLine(it.name) }
        .sortedBy { STATION_PRODUCT_ORDER.indexOf(it.product).let { rank -> if (rank < 0) STATION_PRODUCT_ORDER.size else rank } }
    val distance = all.mapNotNull { it.distanceMeters }.minOrNull()
    return main.copy(products = products, lines = lines, distanceMeters = distance)
}

private fun Place.asStationStop() = StationStop(id, name, latitude, longitude, distanceMeters, products.toSet(), kind)

// The order of products the watch shows (as BvgClient's): rail first.
private val STATION_PRODUCT_ORDER = listOf("suburban", "subway", "tram", "bus", "ferry", "express", "regional")

/**
 * The other stops of the stations the watch shows as one place, by the id of the stop that
 * stands for each: their departures are that place's too (see TransitRouter.departures). As
 * the phone's RoutingSource.joinComplex; kept while the app runs.
 */
object StationMembers {
    private val members = ConcurrentHashMap<String, List<Place>>()

    /** Remembers [others] as further stops of the station shown as [host]. */
    fun join(host: String, others: List<Place>) {
        val more = others.filter { it.id != host }
        if (more.isEmpty()) return
        if (members.size > MAX_STATIONS) members.clear()
        members[host] = (members[host].orEmpty() + more).distinctBy { it.id }.take(MAX_MEMBERS)
    }

    /** The other stops of the station shown as [host]; empty for a stop of its own. */
    fun of(host: String): List<Place> = members[host].orEmpty()

    private const val MAX_STATIONS = 512
    private const val MAX_MEMBERS = 8
}

/**
 * The departures of a station's stops as one board ([lists]: the stop that stands for it
 * first): by time, each run once (by its handle), as the phone's nearbyMerged.
 */
fun stationBoard(lists: List<List<Departure>>): List<Departure> {
    val seenRuns = HashSet<String>()
    return departureBoard(lists.flatten().filter { departure -> departure.tripId == null || seenRuns.add(departure.tripId) })
}
