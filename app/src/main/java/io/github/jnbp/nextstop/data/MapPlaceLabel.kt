package io.github.jnbp.nextstop.data

/*
 * rv161: the name of a searched place as a label on the map. A place found by search may carry
 * its whole address and its operator's legal form ("ALDI International Services GmbH & Co. oHG
 * 36-40 Mintarder Straße, Mülheim an der Ruhr"): written out on the map it ran across the screen.
 * On the map a place shows its name alone, short; cards and sheets keep the whole name.
 */

/** The most characters of a place's name on the map (see mapPlaceLabel). */
const val MAP_PLACE_LABEL_MAX = 24

// Street words that tell where an address starts in a name ("… 36-40 Mintarder Straße").
private const val STREET_WORDS =
    "straße|strasse|str\\.|weg|platz|allee|gasse|ring|damm|ufer|chaussee|steig|pfad|markt|" +
        "street|st\\.|road|rd\\.|avenue|ave\\.|lane|way|boulevard|blvd\\.|rue|via|calle|plein|laan|straat|gracht"

// "… 36-40 Mintarder Straße" at the end: a house number, then a street.
private val NUMBER_THEN_STREET = Regex(
    "^(.*?\\S)\\s+\\d+\\s*[a-zA-Z]?(?:\\s*[-–/]\\s*\\d+\\s*[a-zA-Z]?)?\\s+\\S.*?(?:$STREET_WORDS)\\s*$",
    RegexOption.IGNORE_CASE,
)

// Street words that stand as a word of their own after the street's name ("Mintarder Straße").
private const val STREET_ALONE = "straße|strasse|str\\.|weg|platz|allee|gasse|damm|ring|ufer|chaussee|street|road|avenue|lane"

// Street words at the end of one word ("Kurfürstenstraße", "Bergweg").
private const val STREET_ENDING = "straße|strasse|str\\.|weg|platz|allee|gasse|damm|ring|ufer|chaussee"

// "… Mintarder Straße 36-40" or "… Kurfürstenstraße 58" at the end: a street, then a house number.
private val STREET_THEN_NUMBER = Regex(
    "^(.*?\\S)\\s+(?:\\S+\\s+(?:$STREET_ALONE)|\\S+(?:$STREET_ENDING))\\s+\\d+\\s*[a-zA-Z]?(?:\\s*[-–/]\\s*\\d+\\s*[a-zA-Z]?)?\\s*$",
    RegexOption.IGNORE_CASE,
)

// The legal form of an operator at the end of its name: "GmbH & Co. oHG", "GmbH", "AG", "Ltd.".
private val LEGAL_FORM = Regex(
    "\\s*,?\\s+(?:GmbH\\s*&\\s*Co\\.?\\s*(?:KG|oHG|KGaA)|GmbH|gGmbH|AG|SE|KG|KGaA|oHG|OHG|UG(?:\\s*\\(haftungsbeschränkt\\))?|e\\.\\s?V\\.|Ltd\\.?|Inc\\.?|LLC|S\\.?A\\.?|S\\.?r\\.?l\\.?|B\\.?V\\.?)\\s*$",
    RegexOption.IGNORE_CASE,
)

/**
 * [name] as a label on the map: the part before the first comma (the town and what follows go),
 * without an address behind the name of a shop or business, without its legal form, streets
 * shortened ("Str."), and at most [MAP_PLACE_LABEL_MAX] characters, cut at a word with "…".
 * A name that is only an address keeps it ("Hauptstr. 5"); a name never becomes empty.
 */
fun mapPlaceLabel(name: String, max: Int = MAP_PLACE_LABEL_MAX): String {
    val whole = name.trim().replace(Regex("\\s+"), " ")
    if (whole.isEmpty()) return whole
    var label = whole.substringBefore(',').trim().ifEmpty { whole }
    // An address behind a name: the name alone, where something is left that is not a number.
    for (pattern in listOf(NUMBER_THEN_STREET, STREET_THEN_NUMBER)) {
        val head = pattern.matchEntire(label)?.groupValues?.get(1)?.trim()
        if (head != null && head.length >= 2 && head.any { it.isLetter() }) {
            label = head
            break
        }
    }
    // Legal forms, possibly two in a row ("… GmbH & Co. oHG").
    repeat(2) {
        val shorter = LEGAL_FORM.replace(label, "").trim()
        if (shorter.length >= 2) label = shorter
    }
    label = label.abbreviateStreet()
    if (label.length <= max) return label
    // Cut at the last word that fits, with "…"; a single long word is cut inside it.
    val room = max - 1
    val atWord = label.take(room + 1).lastIndexOf(' ').takeIf { it >= room / 2 }
    return (if (atWord != null) label.take(atWord) else label.take(room)).trimEnd(' ', ',', '-', '&') + "…"
}
