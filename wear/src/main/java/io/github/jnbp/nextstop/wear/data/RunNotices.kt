package io.github.jnbp.nextstop.wear.data

import org.json.JSONArray

/*
 * The disruption notices of a departure board in full (r32wear): the banner of the board showed
 * only the provider's headline ("Störung."), as BVG sends a short "summary" and the real text
 * apart, and the phone sent none at all. Plain Kotlin, tested on the JVM (RunNoticesTest).
 */

/**
 * [html] as plain text: line breaks for <br> and paragraphs, other tags dropped, the usual
 * entities decoded, runs of spaces made one; empty for null.
 */
fun noticePlainText(html: String?): String {
    if (html.isNullOrBlank()) return ""
    val broken = html
        .replace(BREAK_TAG, "\n")
        .replace(PARAGRAPH_TAG, "\n")
        .replace(ANY_TAG, "")
        // BVG's link placeholders ("[MEHR/MORE]", "[KARTE/MAPS]"): the watch cannot open them.
        .replace(LINK_PLACEHOLDER, "")
    val decoded = ENTITIES.entries.fold(broken) { text, (entity, plain) -> text.replace(entity, plain, ignoreCase = true) }
    return decoded.lines()
        .map { it.replace(SPACES, " ").trim() }
        .filter { it.isNotEmpty() }
        .joinToString("\n")
}

private val BREAK_TAG = Regex("<br\\s*/?>", RegexOption.IGNORE_CASE)
private val PARAGRAPH_TAG = Regex("</?p\\b[^>]*>", RegexOption.IGNORE_CASE)
private val ANY_TAG = Regex("<[^>]*>")
private val PLACEHOLDER_WORD = "(?:mehr|more|info|infos|details|weitere|link|karte|karten|map|maps|plan|lageplan)"
private val LINK_PLACEHOLDER = Regex("\\[\\s*$PLACEHOLDER_WORD(?:\\s*/\\s*$PLACEHOLDER_WORD)*\\s*]", RegexOption.IGNORE_CASE)
private val SPACES = Regex("[ \\t\\u00A0]+")
private val ENTITIES = linkedMapOf(
    "&nbsp;" to " ", "&lt;" to "<", "&gt;" to ">", "&quot;" to "\"", "&#39;" to "'", "&apos;" to "'", "&amp;" to "&",
)

/**
 * A notice from a provider's [summary] (its headline) and [text]; the text is dropped where it
 * only repeats the headline. Null where both are empty.
 */
fun runNotice(summary: String?, text: String?): RunNotice? {
    val title = noticePlainText(summary)
    val body = noticePlainText(text).let { if (sameWords(it, title)) "" else it }
    if (title.isEmpty() && body.isEmpty()) return null
    return RunNotice(title, body)
}

/**
 * The notices a departure board shows at its top: those of all its runs, each once, in the order
 * of the board. A run without full notices (an older cache or phone) gives its headlines; a
 * headline alone is dropped where a notice with the same title also has a text. Notices about
 * lifts and step-free access only with [liftNotices] (rv196, as the phone chose, see NoticeKinds).
 */
fun boardNotices(departures: List<Departure>, liftNotices: Boolean = true): List<RunNotice> {
    val all = departures.flatMap { departure ->
        departure.notices.ifEmpty { departure.warnings.mapNotNull { runNotice(it, null) } }
    }.filter { noticeShown(it, liftNotices) }
    val distinct = all.distinctBy { normalWords(it.title) to normalWords(it.body) }
    val titled = distinct.filter { it.body.isNotEmpty() }.map { normalWords(it.title) }.toSet()
    return distinct.filterNot { it.body.isEmpty() && normalWords(it.title) in titled }
}

private fun normalWords(text: String): String = text.lowercase().replace(Regex("[\\s.:!]+"), " ").trim()

private fun sameWords(a: String, b: String): Boolean = normalWords(a) == normalWords(b)

/**
 * The disruption notices of an answer of the phone or of the cache ("notices": "title" and
 * "body" each), in their order; null for one that is empty.
 */
fun parseNoticeTable(list: JSONArray?): List<RunNotice?> {
    if (list == null) return emptyList()
    return (0 until list.length()).map { index ->
        val item = list.optJSONObject(index) ?: return@map null
        runNotice(item.optString("title", ""), item.optString("body", ""))
    }
}

/** The notices of [table] at the [places] a departure of the phone names (r32wear), each once; places outside it are skipped. */
fun noticesAt(places: JSONArray?, table: List<RunNotice?>): List<RunNotice> {
    if (places == null) return emptyList()
    return (0 until places.length()).mapNotNull { table.getOrNull(places.optInt(it, -1)) }.distinct()
}
