package io.github.jnbp.nextstop.data

/*
 * rv78: the operators of the feed list of Transitous are named as the list writes its feeds
 * ("Opentransportdataswiss", "Delijn", "Volan ajka"); the tile "Echtzeit" and the operators of a
 * country on the Regionen page showed them so. A small clean-up for reading, nothing more.
 */

// Feeds the list names by a glued or shouted word, as their operators write themselves.
private val KNOWN_OPERATOR_NAMES = mapOf(
    "opentransportdataswiss" to "opentransportdata.swiss",
    "delijn" to "De Lijn",
    "viarail" to "VIA Rail",
    "octranspo" to "OC Transpo",
    "addisababatransportall" to "Addis Ababa Transport",
    "ukrzaliznytsya" to "Ukrzaliznytsia",
    "visimarsrutai" to "Visi maršrutai",
    "jdf merged" to "JDF",
    "sofia" to "Sofia",
    "split" to "Split",
    "zadar" to "Zadar",
    "sisak" to "Sisak",
)

/**
 * [raw], a name of the feed list, as a person reads it: a known feed by its operator's own
 * name, else each word written in lower case alone with a capital ("Volan ajka" -> "Volan
 * Ajka"). Short words ("for", "de", "y", "lr") and words written otherwise (acronyms, "McX",
 * other scripts) stay as they are.
 */
fun operatorDisplayName(raw: String): String {
    val text = raw.trim()
    KNOWN_OPERATOR_NAMES[text.lowercase()]?.let { return it }
    return text.split(' ').joinToString(" ") { word ->
        if (word.length >= 4 && word.all { it.isLowerCase() }) word.replaceFirstChar { it.titlecase() } else word
    }
}
