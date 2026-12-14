package io.github.jnbp.nextstop.data

/*
 * The disruption notices of a departure board for the watch (r32wear): the watch showed only a
 * headline ("Störung.") and the phone sent none. Each notice that warns the traveller (see
 * alertingWarnings) goes once into the answer's list, shortened so the answer stays small; each
 * departure names its notices by their place in that list. Plain Kotlin (WatchNoticesTest).
 */

/** The notices of a board for the watch: [notices] ("title" to "body") and, per departure, their places in it. */
data class WatchNoticeTable(val notices: List<Pair<String, String>>, val places: List<List<Int>>)

/** At most this many notices go to the watch for one board. */
const val WATCH_NOTICES_MAX = 6

/** A notice's text is cut to this many characters for the watch (a wrist cannot show more anyway). */
const val WATCH_NOTICE_BODY_MAX = 700

/** A notice's headline is cut to this many characters. */
const val WATCH_NOTICE_TITLE_MAX = 120

/**
 * The table of [boards] (the warnings of each departure, in board order) for the watch: each
 * alerting notice once (by its id, else by its words), at most [WATCH_NOTICES_MAX] of them.
 */
fun watchNoticeTable(boards: List<List<Warning>>, stepFree: Boolean): WatchNoticeTable {
    val notices = ArrayList<Pair<String, String>>()
    val index = HashMap<String, Int>()
    val places = boards.map { warnings ->
        alertingWarnings(warnings, stepFree).mapNotNull { warning ->
            val title = cutNotice(warning.summary.trim(), WATCH_NOTICE_TITLE_MAX)
            val body = cutNotice(warning.text.trim(), WATCH_NOTICE_BODY_MAX).takeIf { it != title }.orEmpty()
            if (title.isEmpty() && body.isEmpty()) return@mapNotNull null
            val key = warning.id?.let { "id:$it" } ?: "words:${title.lowercase()}|${body.lowercase()}"
            index[key] ?: if (notices.size < WATCH_NOTICES_MAX) {
                notices.add(title to body)
                (notices.size - 1).also { index[key] = it }
            } else {
                null
            }
        }.distinct()
    }
    return WatchNoticeTable(notices, places)
}

/** [text] cut to at most [max] characters at a space where it is longer, with "…". */
fun cutNotice(text: String, max: Int): String {
    if (text.length <= max) return text
    val cut = text.substring(0, max - 1)
    val space = cut.lastIndexOf(' ')
    return (if (space > max / 2) cut.substring(0, space) else cut).trimEnd() + "…"
}
