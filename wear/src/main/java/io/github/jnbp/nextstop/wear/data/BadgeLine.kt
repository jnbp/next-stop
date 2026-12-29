package io.github.jnbp.nextstop.wear.data

/*
 * The name of a line on a badge of the watch, never longer than BADGE_MAX_CHARS. Twin of the
 * phone's ui/LineNames.kt badgeLine: change both together. Lines the phone sends are already
 * in this form; the watch's own answers (Transitous: "FlixBus N1334") get it here.
 */

/**
 * [line] as it fits a badge: as it is up to [BADGE_MAX_CHARS], else the operator by its short
 * name ("Flix N1334"), else the number alone where it has digits ("N1334"), else cut with an
 * ellipsis.
 */
fun badgeLine(line: String?): String? {
    val spaced = line?.trim()?.replace(Regex("\\s+"), " ")?.takeIf { it.isNotEmpty() } ?: return null
    // Without the word for the product, like the phone's badges ("Tram 17" as "17", r30wear).
    val short = withoutProductWord(spaced)
    // Every FlixBus alike, whatever its length: "Flix 260", "Flix N1334", "Flix".
    FLIX_BUS.matchEntire(short)?.let { bus ->
        val code = bus.groupValues[1]
        if (code.isEmpty()) return "Flix"
        if (code.length + 5 <= BADGE_MAX_CHARS) return "Flix $code"
    }
    if (short.length <= BADGE_MAX_CHARS) return short
    val split = OPERATOR_AND_CODE.matchEntire(short)
    if (split != null) {
        val operator = split.groupValues[1]
        val code = split.groupValues[2]
        val brief = OPERATOR_SHORT[operator.lowercase()]
        if (brief != null && brief.length + 1 + code.length <= BADGE_MAX_CHARS) return "$brief $code"
        if (code.any { it.isDigit() } && code.length <= BADGE_MAX_CHARS) return code
    }
    return short.take(BADGE_MAX_CHARS - 1).trimEnd() + "…"
}

// The words for a product in front of a line name (twin of the phone's data/Products.kt).
private val PRODUCT_PREFIXES = setOf(
    "bus", "tram", "str", "strab", "straßenbahn", "strassenbahn", "fähre", "faehre", "ferry",
)

// A short line name after such a word: with a digit and up to six characters, or two to four capitals.
private val PREFIXED_LINE = Regex("^(?=.*\\d)[\\p{L}\\d/.-]{1,6}$|^[\\p{Lu}]{2,4}$")

/**
 * [name] without the word for its product in front: "Tram 50" and "STR 50" as "50", "Bus 585"
 * as "585", "Bus M48" as "M48"; "Bus" alone, "S1", "ICE 27" or "FlixBus 260" stay. Twin of the
 * phone's withoutProductWord (data/Products.kt): change both together.
 */
fun withoutProductWord(name: String): String {
    val trimmed = name.trim()
    val blank = trimmed.indexOfFirst { it.isWhitespace() }
    if (blank <= 0) return trimmed
    val word = trimmed.substring(0, blank)
    if (word.lowercase() !in PRODUCT_PREFIXES) return trimmed
    val rest = trimmed.substring(blank).trim()
    return if (PREFIXED_LINE.matches(rest)) rest else trimmed
}

/**
 * How many of the badges of [widths] fit one row of [available] width with [gap] between them,
 * where a chip "+N" for the rest ([plusWidth] of N) must fit too whenever any is left out. At
 * least none; all of them when they fit without a chip. Pure, for BadgeRow and its tests.
 */
fun badgesThatFit(widths: List<Float>, available: Float, gap: Float, plusWidth: (Int) -> Float): Int {
    var used = 0f
    for ((index, width) in widths.withIndex()) {
        used += (if (index > 0) gap else 0f) + width
        if (used > available) break
        if (index == widths.lastIndex) return widths.size
    }
    // Not all fit: the most that still leave room for "+N" behind them.
    for (shown in widths.size - 1 downTo 0) {
        val badges = widths.take(shown).sum() + gap * (shown - 1).coerceAtLeast(0)
        val chip = plusWidth(widths.size - shown) + if (shown > 0) gap else 0f
        if (badges + chip <= available) return shown
    }
    return 0
}

/** The most characters of a line name on a badge (see [badgeLine]). */
const val BADGE_MAX_CHARS = 10

// An operator's name, then the code of its line: "FlixBus N1334", "BlaBlaCar 1234".
private val OPERATOR_AND_CODE = Regex("^([A-Za-zÀ-ÿ]{4,}) (\\S+)$")

// Operators of coaches and trains by the short name their vehicles carry.
private val OPERATOR_SHORT = mapOf(
    "flixbus" to "Flix",
    "flixtrain" to "Flix",
    "blablacar" to "BlaBla",
    "blablabus" to "BlaBla",
    "eurolines" to "EL",
    "nightjet" to "NJ",
    // Trains whose kind is spelled out keep their number: "Railjet 1234" as "RJ 1234".
    "railjet" to "RJ",
    "eurocity" to "EC",
    "intercity" to "IC",
    "euronight" to "EN",
    "regionalbahn" to "RB",
    "regionalexpress" to "RE",
    "leokexpress" to "Leo",
)

// A FlixBus in the app's form (see flixLineName), with the code of its line or none.
private val FLIX_BUS = Regex("^FlixBus(?: (\\S+))?$")

// A name of FlixBus or FlixTrain: "FLX 040", "Flix 260", "FlixBus N1334", "FlixTrain 1234".
private val FLIX_NAME = Regex("^(FLX|Flix|FlixBus|FlixTrain)(?: ?(FLX(?= ?[0-9]))? ?([A-Za-z]?[0-9]+[A-Za-z]?))?$", RegexOption.IGNORE_CASE)

/**
 * [name] of a FlixBus or FlixTrain ride in the app's one form: "FlixBus 260" or "FlixBus" for a
 * bus ([product] coach or bus), "FLX 30" or "FlixTrain" for a train. Twin of the phone's
 * data/Products.kt flixLineName: change both together.
 */
fun flixLineName(name: String, product: String): String {
    val match = FLIX_NAME.matchEntire(name.trim()) ?: return name
    val word = match.groupValues[1].lowercase()
    val code = match.groupValues[3].uppercase().ifEmpty { null }
    return when {
        // Said twice ("FlixTrain FLX30"): the code of the train says it all.
        match.groupValues[2].isNotEmpty() && (word == "flixtrain" || (product != "coach" && product != "bus")) -> "FLX $code"
        product == "coach" || product == "bus" -> if (code != null) "FlixBus $code" else "FlixBus"
        product in setOf("express", "regional", "") && (word == "flx" || word == "flixtrain") ->
            if (code != null && code.all { it.isDigit() }) "FLX $code" else if (code == null) "FlixTrain" else name
        else -> name
    }
}

/** The kind of vehicle a badge shows as a small icon where its name does not tell it (see [modeHint]). */
enum class TravelMode { Bus, Train }

/**
 * The kind of vehicle to show beside [line] of [product], only where the name does not make it
 * plain: a coach ("Flix 260"), a FlixTrain ("FLX 30"), a train named by a bare number ("174"),
 * a name that is only an operator's. Twin of the phone's ui/LineNames.kt modeHint: change both
 * together.
 */
fun modeHint(line: String?, product: String): TravelMode? {
    val name = line?.trim().orEmpty()
    val train = product == "express" || product == "regional"
    val kind = name.takeWhile { it.isLetter() }
    val flx = kind.equals("FLX", ignoreCase = true) && (name.length == 3 || name[3] == ' ' || name[3].isDigit())
    val operatorOnly = name.length >= 5 && name.none { it.isDigit() } && name.all { it.isLetter() || it == ' ' || it == '-' }
    return when {
        product == "coach" -> TravelMode.Bus
        train && (name.isEmpty() || name.all { it.isDigit() }) -> TravelMode.Train
        (train || product == "") && flx -> TravelMode.Train
        operatorOnly && train -> TravelMode.Train
        operatorOnly && product == "bus" -> TravelMode.Bus
        else -> null
    }
}

// The kinds of long-distance trains whose numbers never carry leading zeros on a badge.
private val ZERO_FREE_KINDS = setOf("ICE", "IC", "EC", "ECE", "EN", "NJ", "RJ", "RJX", "TGV", "ES", "EST", "THA", "EUR", "D", "IR", "IRE")

// A long-distance train name with leading zeros in its number: "RJ 000384", "ICE0601".
private val ZEROED_TRAIN_NUMBER = Regex("^([A-Z]{1,5}) ?0+([1-9][0-9]*)$")

/**
 * [line] without the leading zeros a foreign feed puts in a train number: "RJ 000383" as
 * "RJ 383" (#279). Twin of the phone's data/RideKinds.kt withoutTrainNumberZeros: change both
 * together. FlixBus codes ("FLX 040") and every other name stay as they are.
 */
fun withoutTrainNumberZeros(line: String?): String? {
    val match = line?.trim()?.let { ZEROED_TRAIN_NUMBER.matchEntire(it) } ?: return line
    if (match.groupValues[1] !in ZERO_FREE_KINDS) return line
    return "${match.groupValues[1]} ${match.groupValues[2]}"
}

/**
 * The widths of the parts of a journey's colour band (r30wear) as shares of the whole: each
 * leg by its [minutes] (at least one), every ride ([ride] true) at least [minShare] so its line
 * name fits, the walks giving up what the rides need. Sums to 1 (empty for no legs).
 */
fun bandShares(minutes: List<Long>, ride: List<Boolean>, minShare: Float): List<Float> {
    if (minutes.isEmpty()) return emptyList()
    val raw = minutes.map { it.coerceAtLeast(1L).toFloat() }
    val total = raw.sum()
    val shares = raw.map { it / total }.toMutableList()
    val rides = ride.count { it }
    val floor = minOf(minShare, 1f / rides.coerceAtLeast(1))
    // Rides below the floor are raised to it; everything else shrinks in proportion to make room.
    val raised = shares.indices.filter { ride.getOrElse(it) { false } && shares[it] < floor }
    if (raised.isEmpty()) return shares
    val need = raised.sumOf { (floor - shares[it]).toDouble() }.toFloat()
    val others = shares.indices.filter { it !in raised }
    val pool = others.sumOf { shares[it].toDouble() }.toFloat()
    raised.forEach { shares[it] = floor }
    others.forEach { shares[it] = if (pool > 0f) shares[it] * (pool - need).coerceAtLeast(0f) / pool else 0f }
    val sum = shares.sum()
    return if (sum > 0f) shares.map { it / sum } else shares
}
