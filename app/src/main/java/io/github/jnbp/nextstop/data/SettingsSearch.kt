package io.github.jnbp.nextstop.data

import java.text.Normalizer
import java.util.Locale

/*
 * The search of the settings page, as far as it is plain text work: what is known of a row
 * (its title and its explaining line in every language of the app, and hand-written keywords),
 * how a typed query is compared with it, and in which order the rows that match are listed.
 * No Android here: ui/SettingsIndex.kt lists the rows, ui/SettingsSearch.kt shows the hits.
 */

/**
 * One row of the settings for the search: its [titles] and [texts] in every language of the app
 * (whatever language the app shows, "Akku" and "battery" both find the battery saver) and its
 * [keywords], words that neither says but people type.
 */
class SettingDoc(val titles: List<String>, val texts: List<String>, val keywords: String = "")

/**
 * Where a query was found in a row; the order is the order of the hits: the title, then the
 * keywords (written for exactly what people type, so "dunkel" finds the choice of light or dark
 * before rows that only mention dark in passing), then the explaining line.
 */
enum class SettingMatch { Title, Keyword, Text }

/** The row [index] of the searched list matches, found in [field] (the weakest one a word needed). */
data class SettingHit(val index: Int, val field: SettingMatch)

// How a word of the query sits in a word of a row: the whole word, its beginning, inside it, or
// the row's word with an ending more ("kacheln" for "Kachel", "notifications" for "notification").
private const val WHOLE_WORD = 0
private const val WORD_START = 1
private const val INSIDE = 2
private const val WITH_ENDING = 3
private const val NO_MATCH = Int.MAX_VALUE

// A typed word may be this many letters longer than the row's word (a plural, a case ending),
// where the row's word is at least this long (so "uhren" does not find every "Uhr").
private const val ENDING_LETTERS = 2
private const val ENDING_STEM = 4

private val MARKS = Regex("\\p{M}+")
private val NOT_A_WORD = Regex("[^\\p{L}\\p{N}]+")

/**
 * [text] as the search compares it: lower case, without accents and umlaut dots ("Störung" is
 * "storung") and with "ß" as "ss". With [umlautsSpelledOut], "ä", "ö" and "ü" become "ae",
 * "oe" and "ue" instead ("stoerung"), the way they are typed on a keyboard without them.
 */
fun foldForSearch(text: String, umlautsSpelledOut: Boolean = false): String {
    var folded = text.lowercase(Locale.ROOT).replace("ß", "ss")
    if (umlautsSpelledOut) folded = folded.replace("ä", "ae").replace("ö", "oe").replace("ü", "ue")
    return MARKS.replace(Normalizer.normalize(folded, Normalizer.Form.NFD), "")
}

/** The words of [text] a query can match: folded both ways (see [foldForSearch]), without doubles. */
fun searchWords(text: String): List<String> =
    (NOT_A_WORD.split(foldForSearch(text)) + NOT_A_WORD.split(foldForSearch(text, umlautsSpelledOut = true)))
        .filter { it.isNotEmpty() }
        .distinct()

/** The words of a typed [query], folded; empty for a query of blanks or signs only. */
fun queryWords(query: String): List<String> = NOT_A_WORD.split(foldForSearch(query)).filter { it.isNotEmpty() }

private fun fit(word: String, words: List<String>): Int {
    var best = NO_MATCH
    for (candidate in words) {
        val now = when {
            candidate == word -> WHOLE_WORD
            candidate.startsWith(word) -> WORD_START
            word in candidate -> INSIDE
            candidate.length >= ENDING_STEM && word.length - candidate.length <= ENDING_LETTERS && word.startsWith(candidate) -> WITH_ENDING
            else -> NO_MATCH
        }
        if (now < best) best = now
        if (best == WHOLE_WORD) break
    }
    return best
}

/**
 * The rows of a settings index prepared for searching: built once from the [docs], asked for
 * every typed query.
 */
class SettingsSearcher(docs: List<SettingDoc>) {
    private class Prepared(val title: List<String>, val text: List<String>, val keywords: List<String>)

    private val prepared = docs.map { doc ->
        Prepared(
            title = doc.titles.flatMap(::searchWords).distinct(),
            text = doc.texts.flatMap(::searchWords).distinct(),
            keywords = searchWords(doc.keywords),
        )
    }

    /**
     * The rows that match [query], best first. Every word of the query must be found in the row:
     * as a word, as the beginning of one or inside one (or as a word of the row with an ending
     * more), in the title, the keywords or the explaining line. A row counts as found where its
     * weakest word was found (title before keywords before text), so rows with all words in the
     * title come first, then those that need a keyword, then those that need the text; among
     * equals whole words and word beginnings come before finds inside a word, then the order of
     * the settings page. An empty query matches nothing.
     */
    fun search(query: String): List<SettingHit> {
        val words = queryWords(query)
        if (words.isEmpty()) return emptyList()
        class Scored(val hit: SettingHit, val closeness: Int)
        val found = ArrayList<Scored>()
        prepared.forEachIndexed { index, row ->
            var field = SettingMatch.Title
            var closeness = 0
            for (word in words) {
                val inTitle = fit(word, row.title)
                val inText = fit(word, row.text)
                val inKeywords = fit(word, row.keywords)
                val (where, how) = when {
                    inTitle != NO_MATCH -> SettingMatch.Title to inTitle
                    inKeywords != NO_MATCH -> SettingMatch.Keyword to inKeywords
                    inText != NO_MATCH -> SettingMatch.Text to inText
                    else -> return@forEachIndexed
                }
                if (where > field) field = where
                closeness += how
            }
            found += Scored(SettingHit(index, field), closeness)
        }
        return found.sortedWith(compareBy<Scored>({ it.hit.field }, { it.closeness }, { it.hit.index })).map { it.hit }
    }
}

/**
 * [text] cut into pieces for showing a hit: each piece with whether it is what the [query]
 * found (to be set in bold). Only word beginnings are marked, and only where folding keeps the
 * length of the text (so "ß" and letters that fold to two are left unmarked rather than wrong).
 */
fun markMatches(text: String, query: String): List<Pair<String, Boolean>> {
    val words = queryWords(query)
    val folded = foldForSearch(text)
    if (words.isEmpty() || folded.length != text.length) return listOf(text to false)
    val marked = BooleanArray(text.length)
    var at = 0
    while (at < folded.length) {
        val wordStart = folded[at].isLetterOrDigit() && (at == 0 || !folded[at - 1].isLetterOrDigit())
        if (wordStart) {
            val longest = words.filter { folded.startsWith(it, at) }.maxOfOrNull { it.length } ?: 0
            for (i in at until at + longest) marked[i] = true
        }
        at++
    }
    val pieces = ArrayList<Pair<String, Boolean>>()
    var start = 0
    for (i in 1..text.length) {
        if (i == text.length || marked[i] != marked[start]) {
            pieces += text.substring(start, i) to marked[start]
            start = i
        }
    }
    return pieces
}
