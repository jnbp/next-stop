package io.github.jnbp.nextstop.wear.tile

import io.github.jnbp.nextstop.wear.data.RunNotice
import io.github.jnbp.nextstop.wear.data.SyncedWayNotice
import io.github.jnbp.nextstop.wear.data.SyncedWayNotices

/*
 * The pure part of the tile "Störungen" (r35stoer, design E): what it shows of the notices the
 * phone sent for the user's own ways (SyncedWayNotices), and how a notice reads in one row
 * ("U9 · Halt entfällt"). Tested in WayNoticeViewTest.
 */

/** What the tile "Störungen" shows. */
sealed interface WayNoticeView {
    /** The phone sent nothing, or nothing it looked at lately: the tile says so (never "all is well" from old data). */
    data object Unknown : WayNoticeView

    /** The ways were looked at lately and no notice holds: "Alles läuft". */
    data object Clear : WayNoticeView

    /** The rows ("U9 · Halt entfällt") and how many notices more there are than rows. */
    data class Rows(val rows: List<String>, val more: Int) : WayNoticeView
}

/** The tile asks for new data at most this often; the places sync of the phone updates it in between. */
const val WAY_NOTICE_TILE_FRESHNESS_MILLIS = 15 * 60_000L

/** Notices the phone looked at longer ago than this are not shown as the state of now. */
const val WAY_NOTICE_MAX_AGE_MILLIS = 4 * 60 * 60_000L

/** The most rows of notices on the tile (with more notices the last row gives way to "+n"). */
const val WAY_NOTICE_TILE_ROWS = 3

/** A row's headline is cut to this many characters (a capsule shows one line). */
const val WAY_NOTICE_ROW_TITLE_MAX = 32

/**
 * What the tile shows of [summary] at [now]: [WayNoticeView.Unknown] without one or when it is
 * older than [maxAgeMillis], [WayNoticeView.Clear] without notices, else up to [maxRows] rows;
 * with more notices than that, one row less and the rest counted.
 */
fun wayNoticeView(
    summary: SyncedWayNotices?,
    now: Long,
    maxRows: Int = WAY_NOTICE_TILE_ROWS,
    maxAgeMillis: Long = WAY_NOTICE_MAX_AGE_MILLIS,
): WayNoticeView {
    if (summary == null || now - summary.checkedMillis > maxAgeMillis) return WayNoticeView.Unknown
    val notices = summary.notices
    if (notices.isEmpty()) return WayNoticeView.Clear
    val rows = maxRows.coerceAtLeast(1)
    val shown = if (notices.size > rows) notices.take((rows - 1).coerceAtLeast(1)) else notices
    return WayNoticeView.Rows(shown.map { wayNoticeRow(it) }, notices.size - shown.size)
}

/** One row of the tile: "U9 · Halt entfällt", the headline alone for a notice without a line. */
fun wayNoticeRow(notice: SyncedWayNotice): String {
    val title = cutTitle(shortNoticeTitle(notice.line, notice.title), WAY_NOTICE_ROW_TITLE_MAX)
    return if (notice.line.isEmpty()) title else "${notice.line} · $title"
}

/**
 * [title] without the lines it begins with when [line] names them anyway: "U9: Halt entfällt"
 * is "Halt entfällt", "Tram M27: Umleitung" is "Umleitung". Unchanged when nothing would be left.
 */
fun shortNoticeTitle(line: String, title: String): String {
    val colon = title.indexOf(':')
    if (line.isEmpty() || colon <= 0 || colon > TITLE_PREFIX_MAX) return title
    val prefix = title.substring(0, colon).lowercase()
    val named = line.split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
    if (named.none { Regex("(^|[^\\p{L}\\p{N}])" + Regex.escape(it) + "($|[^\\p{L}\\p{N}])").containsMatchIn(prefix) }) return title
    val rest = title.substring(colon + 1).trim()
    return rest.ifEmpty { title }
}

// The lines in front of a headline end within this many characters ("Bus M45, 245:").
private const val TITLE_PREFIX_MAX = 24

/** [text] cut to at most [max] characters at a space where it is longer, with "…". */
internal fun cutTitle(text: String, max: Int): String {
    if (text.length <= max) return text
    val cut = text.substring(0, max - 1)
    val space = cut.lastIndexOf(' ')
    return (if (space > max / 2) cut.substring(0, space) else cut).trimEnd() + "…"
}

/** The notices of [summary] for the page "Details": "U9 · Halt entfällt" with the whole text, as the notices of a board. */
fun wayNoticeDetails(summary: SyncedWayNotices?): List<RunNotice> = summary?.notices.orEmpty().map { notice ->
    val title = shortNoticeTitle(notice.line, notice.title)
    RunNotice(if (notice.line.isEmpty()) title else "${notice.line} · $title", notice.body)
}
