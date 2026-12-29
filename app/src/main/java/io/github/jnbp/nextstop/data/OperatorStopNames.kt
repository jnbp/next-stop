package io.github.jnbp.nextstop.data

/*
 * The stops of an operator that runs across Europe, as its own feed names them (Transitous):
 * "FlixTrain Dresden-Neustadt", "FlixTrain Cologne Hbf". The brand in front is no part of the
 * name (the badge of the ride says who runs it), and the town may stand there in English. The brand
 * goes; the town takes the name the station itself has in OpenStreetMap where its data is on the
 * phone: "Köln Hbf" (see ownTownName). Where it is not, the handful of German towns that have an
 * English name of their own (ENGLISH_TOWNS) are said in German, as the English words for a
 * station are (StopNameTerms.kt).
 * Applied where a provider's answer is read (localStopTerms). The watch has a twin of
 * [withoutOperatorPrefix] in its data/StopNameTerms.kt: change both together.
 */

// Brands that put themselves in front of their stops' names: those whose rides carry a brand too (see agencyBrand).
private val OPERATOR_PREFIX = Regex(
    "^(?:flix ?(?:train|bus)|blabla ?(?:car(?: bus)?|bus)|regiojet|leo ?express|eurolines|european sleeper|nightjet)\\s*[:,–-]?\\s+",
    RegexOption.IGNORE_CASE,
)

// What is left must name a place, not only a kind of place ("FlixBus Haltestelle" stays whole).
private val ONLY_A_KIND = Regex(
    "^(?:haltestelle|halt|stop|bus ?stop|terminal|bahnhof|hbf|hauptbahnhof|zob|bus ?bahnhof|(?:central |main )?(?:bus |coach |train )?station)$",
    RegexOption.IGNORE_CASE,
)

/** [name] without the brand of an operator in front ("FlixTrain Berlin Südkreuz" as "Berlin Südkreuz"); as it is where nothing but a kind of stop would be left. */
fun withoutOperatorPrefix(name: String): String {
    val trimmed = name.trim()
    val match = OPERATOR_PREFIX.find(trimmed) ?: return name
    val rest = trimmed.substring(match.range.last + 1).trim()
    return if (rest.isEmpty() || !rest.first().isUpperCase() || ONLY_A_KIND.matches(rest)) name else rest
}

/**
 * [name] with the town as the station at the same spot has it: one of [stations] (names from
 * OpenStreetMap right there) that is the same name but for its first word, the town ("Cologne Hbf"
 * and "Köln Hauptbahnhof" give "Köln Hbf"). Null where none is, or where one has the very name.
 */
fun ownTownName(name: String, stations: List<String>): String? {
    val words = railwayStationName(name).split(' ').filter { it.isNotEmpty() }
    if (words.size < 2) return null
    var own: String? = null
    for (station in stations) {
        val there = railwayStationName(station).split(' ').filter { it.isNotEmpty() }
        if (there.size != words.size || there.drop(1) != words.drop(1)) continue
        if (there.first().equals(words.first(), ignoreCase = true)) return null
        if (own == null) own = there.joinToString(" ")
    }
    return own
}

// The English names of towns in Germany, all there are in use: a matter of language, like "central station".
private val ENGLISH_TOWNS = mapOf("cologne" to "Köln", "munich" to "München", "nuremberg" to "Nürnberg", "hanover" to "Hannover", "brunswick" to "Braunschweig")

// A name that says "Hbf" is a station in Germany (or Austria) also where its place is not known.
private val GERMAN_MAIN_STATION = Regex("\\b(?:Hbf|Hauptbahnhof)\\b")

/** [name] with an English town in front in German ("Munich Hbf" as "München Hbf"): only known to lie in Germany ([inGermany]), or by its "Hbf" where that is not known (null). */
fun germanTownName(name: String, inGermany: Boolean?): String {
    if (!(inGermany ?: GERMAN_MAIN_STATION.containsMatchIn(name))) return name
    val town = name.takeWhile { it.isLetter() }
    return ENGLISH_TOWNS[town.lowercase()]?.let { it + name.substring(town.length) } ?: name
}

/** The towns of an operator's stops in their own name, as far as the station data on the phone tells. */
object OwnStationNames {
    // How far the operator's point of a stop may lie from the middle of its station (m).
    private const val AT_STATION_METERS = 400.0

    /** [name], a stop of an operator (its brand taken off) at [latitude], [longitude] (null: a direction, which comes without a place), in German. */
    fun at(name: String, latitude: Double?, longitude: Double?): String {
        if (latitude == null || longitude == null) return germanTownName(name, null)
        return ownTownName(name, OsmStations.stationsNear(latitude to longitude, AT_STATION_METERS).map { it.name })
            ?: germanTownName(name, insideGermany(latitude, longitude))
    }
}
