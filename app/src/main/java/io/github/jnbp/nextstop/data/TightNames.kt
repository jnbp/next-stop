package io.github.jnbp.nextstop.data

/**
 * rv79: the wordings of a stop's name for a place too narrow for it, the fullest first, each
 * one shorter and every one still telling the station apart. A row read "Dresden Bahnh…
 * Gleis 5": cut at its end, "Dresden Bahnhof Neustadt" could not be told from "Dresden
 * Hauptbahnhof". So the generic words go first and the end of a name, which tells a station
 * from the others of its town, stays:
 *
 * 1. the long generic words short ("Hauptbahnhof" as "Hbf", "Fernbahnhof" as "Fernbf",
 *    "Straße" as "Str.", "…straße" as "…str.");
 * 2. a generic station word between the town and the station's own name dropped ("Dresden
 *    Bahnhof Neustadt" is "Dresden Neustadt"), and one at the end ("Erkner Bhf" is "Erkner");
 *    "Hbf" always stays (it is what tells "Dresden Hbf" from the others);
 * 3. the signs of the network in front ("S+U ", "S ", "U ");
 * 4. a qualifier in brackets in the middle ("Frankfurt (Main) Hbf" is "Frankfurt Hbf"); one at
 *    the end stays ("Frankfurt (Oder)" is another town than "Frankfurt (Main)").
 *
 * Only for showing; a name that would end empty or as a bare generic word keeps its step before.
 */
fun tightNameWordings(name: String): List<String> {
    val full = name.trim().replace(TIGHT_SPACES, " ")
    if (full.isEmpty()) return listOf(name)
    val wordings = ArrayList<String>(5)
    wordings.add(full)
    var current = full
    fun step(next: String) {
        val clean = next.replace(TIGHT_SPACES, " ").trim()
        if (clean.isEmpty() || TIGHT_BARE_WORD.matches(clean)) return
        current = clean
        wordings.add(clean)
    }
    step(current.replace(TIGHT_MAIN, "Hbf").replace(TIGHT_LONG, "Fernbf").replace(TIGHT_STREET_WORD, "Str.").replace(TIGHT_STREET_END, "str."))
    step(current.replace(TIGHT_STATION_MIDDLE, " ").replace(TIGHT_STATION_END, ""))
    TIGHT_SIGN.find(current)?.let { sign -> step(current.substring(sign.range.last + 1)) }
    step(current.replace(TIGHT_MIDDLE_BRACKETS, " "))
    return wordings.distinct()
}

/** The shortest wording of [name] (see [tightNameWordings]): for a place that never has room for more. */
fun tightestName(name: String): String = tightNameWordings(name).last()

private val TIGHT_SPACES = Regex("\\s+")
private val TIGHT_MAIN = Regex("\\bHauptbahnhof\\b")
private val TIGHT_LONG = Regex("\\bFernbahnhof\\b")
private val TIGHT_STREET_WORD = Regex("\\bStra(?:ß|ss)e\\b")
private val TIGHT_STREET_END = Regex("(?<=\\p{L})stra(?:ß|ss)e\\b")

// A plain station word with words before and after it, and one at the very end (never "Hbf").
private val TIGHT_STATION_MIDDLE = Regex("(?<=\\S)\\s+(?:Bahnhof|Bhf\\.?|Bf\\.?)\\s+(?=[\\p{L}(])")
private val TIGHT_STATION_END = Regex("(?<=\\S),?\\s+(?:Bahnhof|Bhf\\.?|Bf\\.?)$")
private val TIGHT_SIGN = Regex("^(?:S\\+U|S|U)\\s+")

// Brackets with words after them: a qualifier of the town in the middle of the name.
private val TIGHT_MIDDLE_BRACKETS = Regex("\\s*\\([^()]*\\)\\s+(?=\\S)")

// What a name must never shrink to: a generic word alone.
private val TIGHT_BARE_WORD = Regex("^(?:Hauptbahnhof|Hbf\\.?|Bahnhof|Bf\\.?|Bhf\\.?|Busbahnhof|ZOB|S|U|S\\+U)$", RegexOption.IGNORE_CASE)
