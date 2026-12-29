package io.github.jnbp.nextstop.wear.data

/*
 * Platforms as providers write them for a departure: some add the line in brackets ("1 (U7)"),
 * which the line's badge beside it already says.
 */

// A part in round brackets at the end of a platform: "1 (U7)".
private val PLATFORM_TRAILING_BRACKET = Regex("""^(.*\S)\s*\(([^()]+)\)$""")

/**
 * [platform] without a line in brackets at its end where that is [line] ("1 (U7)" for the U7 is
 * "1"), also where the brackets name more lines of that platform ("2 (U1/U3)" for the U3 is "2",
 * r45fb: the line was said twice); other brackets ("3 (Ost)") stay. Null for no platform.
 */
fun platformWithoutLine(platform: String?, line: String?): String? {
    val trimmed = platform?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val match = PLATFORM_TRAILING_BRACKET.matchEntire(trimmed) ?: return trimmed
    val named = match.groupValues[2].split(PLATFORM_LINE_SEPARATORS).any { sameLine(it, line) }
    return if (named) match.groupValues[1].trim() else trimmed
}

// Between the lines in the brackets of a platform: "U1/U3", "U1, U3".
private val PLATFORM_LINE_SEPARATORS = Regex("""\s*[/,;+&]\s*""")

private fun sameLine(a: String, b: String?): Boolean {
    if (b == null) return false
    val key = { s: String -> s.lowercase().filter { it.isLetterOrDigit() } }
    return key(a).isNotEmpty() && key(a) == key(b)
}

/*
 * Which platform to show at all (#19, #35e), as on the phone (shownPlatform in the app): the
 * track field of a provider also holds ids of stop points ("78" at Bonn Hbf, "13" for the
 * tram 66). For trains and anything unknown a track of 1 to 59 or 101 to 109 (S-Bahn tunnels)
 * is shown; for trams, buses and ferries a bay ("Steig") of 1 to 99 or a letter; bare numbers
 * beyond that and ids are left out; a text that says what it is ("Pos. 11") stays.
 */

/** True when a platform of a tram, bus or ferry stop: a bay ("Steig"), not a track. */
fun isBayProduct(product: String?): Boolean = product in setOf("tram", "bus", "coach", "ferry")

private val WATCH_PLATFORM_WORD = Regex("^(gleis|gl\\.?|platform|track|bstg\\.?|bahnsteig|steig)\\s*", RegexOption.IGNORE_CASE)
private val WATCH_NUMBERED = Regex("^(\\d{1,3})\\s?([A-Za-z]{1,2}(\\s?-\\s?[A-Za-z])?)?$")
private val WATCH_LETTERED = Regex("^[A-Za-z]{1,2}\\d{0,2}$")

// Stations that number the platform and its track apart: Polish "2 t. 1", "Peron 2 tor 1", "II/tor 4"
// (peron, tor), Czech and Slovak "nást. 2 kol. 3" (nástupiště/nástupište, kolej/koľaj). The word of the track must be there:
// "2/1" alone says nothing.
private val WATCH_PLATFORM_AND_TRACK = Regex(
    "^(?:(?:p(?:er(?:on)?)?|n[aá]st(?:upi[sš]t[eě])?)\\.?\\s*)?(\\d{1,2}[a-z]?|[ivx]{1,4})\\s*[,/]?\\s*(?:t(?:or)?|kol(?:ej|aj|ľaj)?|koľ(?:aj)?)\\.?\\s*(\\d{1,3}[a-z]?)$",
    RegexOption.IGNORE_CASE,
)

/** The platform and the track of [text] where a railway names both ("2 t. 1"); null else. Twin of platformAndTrack in P data/PlatformNames.kt. */
fun watchPlatformAndTrack(text: String?): Pair<String, String>? {
    val match = WATCH_PLATFORM_AND_TRACK.matchEntire(text?.trim()?.replace('\u00A0', ' ') ?: return null) ?: return null
    return match.groupValues[1].uppercase() to match.groupValues[2]
}

/**
 * [platform] (already without its line, see [platformWithoutLine]) where it is plausible for a
 * ride of [product], without a word in front; null else. [numbered] tells whether it is a
 * number or letter to put "Gl."/"Stg." in front of.
 */
fun plausibleWatchPlatform(platform: String?, product: String?): Pair<String, Boolean>? {
    val raw = platform?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val core = raw.replace(WATCH_PLATFORM_WORD, "").trim()
    if (core.isEmpty() || ':' in core) return null
    val bay = isBayProduct(product)
    WATCH_NUMBERED.matchEntire(core)?.let { match ->
        val number = match.groupValues[1].toInt()
        val plausible = if (bay) number in 1..99 else number in 1..59 || number in 100..109
        return if (plausible) core to true else null
    }
    if (WATCH_LETTERED.matches(core)) return core to true
    if (core.all { it.isDigit() || it.isWhitespace() || it == '_' || it == '-' }) return null
    return raw to false
}

/**
 * The platform of the timetable when the run leaves from another one ([platform] is not
 * [planned]): the "statt Gl. 1" of a change of platform (r30wear). Null where either is
 * missing or they are the same (ignoring case and blanks).
 */
fun platformChange(platform: String?, planned: String?): String? {
    val now = platform?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val before = planned?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return if (now.equals(before, ignoreCase = true)) null else before
}

/**
 * The platform the same step of a trip had before its platform changed, so the live trip can
 * say "Gl. 2 statt Gl. 1" (the trip state carries only the current platform): the platform of
 * [before] when [after] is the same step (kind, ride, line, place) with another platform;
 * [known] (the one remembered so far) while the step stays the same and its platform does not
 * go back to it; null for another step or trip.
 */
fun tripPlatformChange(before: TripSnapshot?, after: TripSnapshot, known: String?): String? {
    if (before == null || !after.active || before.tripKey != after.tripKey) return null
    val sameStep = before.kind == after.kind && before.planIndex == after.planIndex &&
        before.line == after.line && before.place == after.place
    if (!sameStep) return null
    val changed = platformChange(after.platform, before.platform)
    // The first platform stays the one named, also after a second change.
    val from = known ?: changed ?: return null
    // Back to the platform it had first: no change any more.
    return if (platformChange(after.platform, from) == null) null else from
}
