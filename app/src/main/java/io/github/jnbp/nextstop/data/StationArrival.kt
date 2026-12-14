package io.github.jnbp.nextstop.data

/*
 * r62: a journey to a place that is the station itself. Picked as a place ("S Adlershof", the
 * bus stop sign of the station in OpenStreetMap, or an address of that name), the destination
 * lies a few metres from the platform the last train arrives at, and the provider adds a walk
 * of some minutes to it: the detail said "Walk 4' to S Adlershof" after the arrival at
 * S Adlershof, platform 3. Such a walk is no walk of its own and is not shown; where the place
 * lies farther away or is something else, the walk stays as it is. (A walk "to the exit" would
 * need the exit's name, which the bundled station data does not have.)
 */

/** A last walk to a place this close to the stop it starts at may be the station itself. */
const val STATION_ITSELF_METERS = 150.0

// A place this close to a platform, an entrance or a stop position of the station lies inside it.
private const val STATION_AREA_METERS = 60.0

/**
 * True where the last walk from the stop [stopName] at [stopAt] to the place [placeName] at
 * [placeAt] only leads into the station itself: the place lies within [STATION_ITSELF_METERS]
 * of the stop and either has the stop's name with its sign ("S Adlershof" for "S Adlershof
 * (Berlin)", the town in brackets aside; rv62: not the plain "Adlershof") or lies within STATION_AREA_METERS of
 * one of [stationPoints] (the platforms, entrances and stop positions of the station in the
 * bundled data). False without both positions.
 */
fun walkStaysInStation(
    stopName: String,
    stopAt: Pair<Double, Double>?,
    placeName: String,
    placeAt: Pair<Double, Double>?,
    stationPoints: List<Pair<Double, Double>> = emptyList(),
): Boolean {
    if (stopAt == null || placeAt == null) return false
    if (groundDistance(stopAt, placeAt) > STATION_ITSELF_METERS) return false
    // rv62: only the name with its sign ("S Adlershof") is the station; a square, town hall or
    // concert hall with the plain name of its station or bus stop ("Alexanderplatz",
    // "Philharmonie") lies outside it, and its walk is one of its own.
    val signed = stopName.plainStopName()
    val stopWords = searchTokens(signed)
    if (signed != signed.briefStopName() && stopWords.isNotEmpty() && stopWords == searchTokens(placeName.substringBefore(',').plainStopName())) return true
    return stationPoints.any { groundDistance(it, placeAt) <= STATION_AREA_METERS }
}

/**
 * The points of [station] that make its area: its middle and the ends of its platforms. Not its
 * entrances (rv62): they lie on the street, and an address or shop within metres of one is a
 * destination outside the station with a walk of its own.
 */
fun stationAreaPoints(station: OsmStation?): List<Pair<Double, Double>> {
    station ?: return emptyList()
    return listOf(station.position) + station.platforms.flatMap { listOf(it.a, it.b) }
}
