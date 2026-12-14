package io.github.jnbp.nextstop.data

/*
 * The names of MOTIS lines (Transitous), apart from the source so they can be tested without
 * Android. See TransitousSource.lineName.
 */

// The modes of long-distance trains.
private val LONG_DISTANCE_MODES = setOf("HIGHSPEED_RAIL", "LONG_DISTANCE", "NIGHT_RAIL")

internal val TRAIN_MODES = setOf("HIGHSPEED_RAIL", "LONG_DISTANCE", "NIGHT_RAIL", "REGIONAL_RAIL", "REGIONAL_FAST_RAIL", "RAIL")

/**
 * The name of a line. Trains and coaches get their kind in front of a bare number:
 * "ICE 29" for a route named "29" without a trip number, "ICE 1234" for a route named only
 * "ICE" (or a line such as "ICE 41") with trip number 1234, "RE 1" for a regional route "1". The kind comes from the category, else
 * from the display name, the route names, and last from the operator (FlixTrain); never from the mode alone.
 * Other lines keep the short name of the route or what MOTIS shows.
 */
internal fun composeLineName(
    mode: String?,
    route: String?,
    number: String?,
    display: String?,
    category: String?,
    longName: String?,
    agency: String?,
): String? {
    // rv161: a ride no field names (a night train with neither number nor route, a coach whose
    // feed leaves its line empty) goes by its kind where one is known ("NJ"), else by the brand
    // of its operator ("BlaBla"); only where neither is known it has no name (the badge then
    // shows the word for its product, see rideWord), never a bare "?".
    val name = composedLineName(mode, route, number, display, category, longName, agency)
        ?: unnamedRideName(mode, category, display, route, longName, agency)
    // Foreign feeds write train numbers with leading zeros (Rejseplanen: "000384"): a train
    // never shows them ("RJ 384", #279).
    return if (mode in TRAIN_MODES) withoutTrainNumberZeros(name) else name
}

private fun composedLineName(
    mode: String?,
    route: String?,
    number: String?,
    display: String?,
    category: String?,
    longName: String?,
    agency: String?,
): String? {
    // A name that is only the word for the product ("Bus") is no name of a line: the number
    // comes from another field then.
    val routeName = route?.trim()?.takeIf { it.isNotEmpty() && !isProductWord(it) }
    // rv131 (Tokyo, 11.12.): a feed's internal number of a run ("10513664") is no name to show:
    // no train number has more than MAX_TRAIN_NUMBER_DIGITS digits. Nor is a shown name that is one.
    val trip = number?.trim()?.takeIf { it.isNotEmpty() && !isInternalRunNumber(it) }
    val shown = display?.trim()?.takeIf { it.isNotEmpty() && !isProductWord(it) && !isInternalRunNumber(it) }
    val shortLong = longName?.trim()?.takeIf { it.length in 1..5 && it.any { char -> char.isDigit() } && !it.contains(' ') }
    val categoryName = category?.trim()?.takeIf { it.isNotEmpty() }
    // A FlixBus by the code of its line ("N1334", "260"): "FlixBus N1334" (see flixLineName).
    if (mode == "COACH" && agency.orEmpty().contains("Flix", ignoreCase = true)) {
        val code = routeName ?: shown ?: trip
        return if (code == null || code.contains("flix", ignoreCase = true) || code.startsWith("FLX", ignoreCase = true)) {
            code ?: "FlixBus"
        } else {
            "FlixBus $code"
        }
    }
    if (mode in TRAIN_MODES || mode == "COACH") {
        val kind = trainKindOf(categoryName) ?: categoryName?.takeIf { it.none { char -> char.isDigit() } }
            ?: kindOf(shown) ?: kindOf(routeName) ?: kindOf(longName)
            ?: trainKindOf(longName) ?: trainKindOf(agency) ?: defaultKind(mode, agency)
        val routeIsNumber = routeName != null && routeName.all { it.isDigit() }
        val tripIsNumber = trip != null && trip.all { it.isDigit() }
        val routeKind = routeName?.takeIf { it.none { char -> char.isDigit() } }?.let { trainKindOf(it) }
        // A long-distance train goes by its train number, as on every board and at the DB
        // ("ICE 621"), never by the number of its line in the route ("41", "ICE 41": #85).
        if (mode in TRAIN_MODES && kind != null && tripIsNumber && isLongDistanceTrainName("$kind 1")) return "$kind $trip"
        // rv108: a long-distance train no field names the kind of goes by its train number alone
        // (a neutral badge), never by its line's number ("27") nor a kind made up from its mode.
        if (mode in LONG_DISTANCE_MODES && kind == null && tripIsNumber && (routeName == null || routeIsNumber) &&
            (shown == null || shown.all { it.isDigit() })
        ) return trip
        // DELFI may write the kind into the trip's number too ("ICE 9573" with route "83",
        // Transitous at Strasbourg, Nov 2026): the train number still wins over the line's.
        val tripRun = trip?.let { TRIP_WITH_KIND.matchEntire(it) }
        if (mode in TRAIN_MODES && kind != null && tripRun != null && isLongDistanceTrainName("$kind 1") &&
            tripRun.groupValues[1].equals(kind, ignoreCase = true)
        ) return "$kind ${tripRun.groupValues[2]}"
        when {
            // The route names only the kind: the trip number goes behind it.
            routeName != null && kind != null && routeName.equals(kind, ignoreCase = true) && tripIsNumber ->
                return "$routeName $trip"
            routeName != null && routeIsNumber && kind != null -> return "$kind $routeName"
            routeName == null && kind != null && shown != null && shown.all { it.isDigit() } -> return "$kind $shown"
            routeName == null && shown == null && kind != null && tripIsNumber -> return "$kind $trip"
            // The route names only the kind in words ("Railjet", "EuroCity"): the kind's code
            // and the number, from the trip or the shown name ("RJ 174"), never the word alone.
            // Trains only: a coach named "Intercity" is no IC.
            mode in TRAIN_MODES && routeKind != null -> {
                val code = routeKind
                if (tripIsNumber) return "$code $trip"
                if (shown != null && shown.all { it.isDigit() }) return "$code $shown"
                if (shown != null && shown.any { it.isDigit() } && kindOf(shown) != null) return shown
            }
        }
    }
    // rv131: the long name of the route where the feed has no short one and no usable number
    // ("山手線", "Yamanote Line" as "Yamanote"), before the bare word for the product.
    val routeLong = shortRouteLongName(longName)
    if (routeName == null && shown == null && shortLong == null) {
        // Only the product is named: a bus or tram without its number shows the trip number
        // only where nothing else is known.
        val word = route?.trim()?.takeIf { it.isNotEmpty() } ?: display?.trim()?.takeIf { it.isNotEmpty() && !isInternalRunNumber(it.trim()) }
        return trip?.takeIf { word == null || mode in TRAIN_MODES || it.length <= 4 } ?: routeLong ?: word ?: categoryName
    }
    return routeName ?: shown ?: shortLong ?: trip ?: categoryName ?: routeLong
}

/**
 * rv161: the name of a ride whose fields name no line: its kind (category, shown name, route
 * names, operator) where a train or coach has one, else its operator's brand (see agencyBrand).
 */
internal fun unnamedRideName(
    mode: String?,
    category: String?,
    display: String?,
    route: String?,
    longName: String?,
    agency: String?,
): String? {
    val categoryName = category?.trim()?.takeIf { it.isNotEmpty() }
    val kind = trainKindOf(categoryName) ?: categoryName?.takeIf { it.none { char -> char.isDigit() } && it.length <= 5 }
        ?: kindOf(display) ?: kindOf(route) ?: trainKindOf(longName) ?: trainKindOf(agency) ?: defaultKind(mode, agency)
    return kind ?: agencyBrand(agency)
}

/**
 * rv161: the brand of an operator as a ride's name where nothing else names it: the short name
 * its vehicles carry ("BlaBla", "Flix"), else its name where short enough for a badge, else its
 * first word ("Regiojet" from "RegioJet a.s."). Null for none, or for the word of a product alone.
 */
internal fun agencyBrand(agency: String?): String? {
    val name = agency?.trim()?.replace(Regex("\\s+"), " ")?.takeIf { it.isNotEmpty() && !isProductWord(it) } ?: return null
    val lower = name.lowercase()
    AGENCY_BRANDS.entries.firstOrNull { lower.startsWith(it.key) }?.let { return it.value }
    if (name.length <= 10) return name
    val first = name.substringBefore(' ').trimEnd(',', '.')
    return first.takeIf { it.length in 2..10 && !isProductWord(it) }
}

// Operators by the short name their vehicles carry (as the badges have them, see badgeLine).
private val AGENCY_BRANDS = linkedMapOf(
    "flixbus" to "Flix",
    "flixtrain" to "Flix",
    "flix" to "Flix",
    "blablacar" to "BlaBla",
    "blablabus" to "BlaBla",
    "eurolines" to "EL",
    "nightjet" to "NJ",
    "european sleeper" to "ES",
    "regiojet" to "RegioJet",
    "leo express" to "Leo",
)

/** rv131: the most digits a real train number has ("FEX 021857"); longer runs of digits are a feed's internal number. */
internal const val MAX_TRAIN_NUMBER_DIGITS = 6

/** rv131: true for a feed's internal number of a run ("10513664", Tokyo): more digits than any train number has. */
internal fun isInternalRunNumber(text: String): Boolean = text.length > MAX_TRAIN_NUMBER_DIGITS && text.all { it.isDigit() }

// The generic word at the end of a route's long name ("Yamanote Line", "Linie Nord").
private val ROUTE_WORD_END = Regex("\\s+(?:line|linie|ligne|linea|línea|lijn|linja)$", RegexOption.IGNORE_CASE)

/**
 * rv131: the long name of a route as a line's name where nothing shorter names it: without the
 * generic word at its end ("Yamanote Line" as "Yamanote"); a badge cuts what is still too long
 * (see badgeLine). Null for none, or for the word of a product alone.
 */
internal fun shortRouteLongName(longName: String?): String? {
    val name = longName?.trim()?.replace(Regex("\\s+"), " ")?.takeIf { it.isNotEmpty() && !isProductWord(it) } ?: return null
    return ROUTE_WORD_END.replace(name, "").trim().ifEmpty { name }
}

/*
 * rv131: S- and U-Bahn lines named by their number alone get their letter in front only in the
 * countries that write them so (see rapidLineName): Germany, Austria and Switzerland. New
 * York's subway "1" stays "1" (it was "U1"), Tokyo's lines keep their own names.
 */

// The countries whose S- and U-Bahn lines are written with their letter ("S1", "U6").
private val RAPID_LETTER_COUNTRIES = setOf("de", "at", "ch")

// A feed tag of Transitous begins with the country: "de-DELFI", "us-ny-mta", "jp-odpt".
private val FEED_COUNTRY = Regex("^([a-z]{2})-")

/**
 * Whether the S- and U-Bahn lines of a ride get their letter: by the country of the feed of its
 * run ([tripId], a handle of Transitous: "20261211_09:12_de-DELFI_…"), else by where it runs
 * ([at]: inside the box of Germany, Austria and Switzerland). Where neither is known, as before (true).
 */
internal fun motisRapidLetters(tripId: String?, at: Pair<Double, Double>?): Boolean {
    val tag = transitousTrip(tripId)?.tag
    val country = tag?.let { FEED_COUNTRY.find(it)?.groupValues?.get(1) }
    if (country != null) return country in RAPID_LETTER_COUNTRIES
    val (latitude, longitude) = at ?: return true
    return latitude in 45.8..55.1 && longitude in 5.8..17.2
}

// A trip number with its kind in front: "ICE 9573".
private val TRIP_WITH_KIND = Regex("^([A-Za-z]{1,5}) ?([0-9]{1,6})$")

/**
 * The kind at the start of a line name such as "ICE 29", "RE1" or "OUIGO 7692": two to five
 * capitals before a number or the end (five: the SNCF's OUIGO keeps its own kind, never the
 * German default ICE).
 */
private fun kindOf(name: String?): String? {
    val text = name?.trim() ?: return null
    val kind = text.takeWhile { it.isLetter() && it.isUpperCase() }
    if (kind.length !in 2..5) return null
    val rest = text.substring(kind.length)
    return if (rest.isEmpty() || rest.first() == ' ' || rest.first().isDigit()) kind else null
}

/**
 * The kind of a long-distance train when MOTIS names none, by its operator alone: FlixTrain.
 * rv108: never by the mode: HIGHSPEED_RAIL is a class of product, not a kind, and an "ICE" made
 * up from it showed a Railjet as an ICE until HAFAS named it. Such a train keeps its bare number
 * (a neutral long-distance badge), which a HAFAS answer may complete (see kindCheckNumber).
 */
@Suppress("UNUSED_PARAMETER")
private fun defaultKind(mode: String?, agency: String?): String? =
    if (agency.orEmpty().contains("Flix", ignoreCase = true)) "FLX" else null
