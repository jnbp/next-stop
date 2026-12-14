package io.github.jnbp.nextstop.widget

/*
 * Where the buttons of a widget go at its size, so that none is ever cut off (r36): small
 * forms (one row of cells, or two rows two cells wide) leave a button out or put it beside
 * the content; a tap on the card still opens the app there. Sizes in dp, as WidgetLayout
 * has them ([space] the height inside the card, 0 unknown; [wide] from WIDE_WIDGET on).
 */

/** Where the button "Start" of a connection goes. */
internal enum class ButtonPlace {
    /** In a row of its own under the connection (the roomy form). */
    Below,

    /** At the end of the row of the connection (wide forms with too little height for a row of its own). */
    Inline,

    /** Left out: there is no room; the card itself opens the app. */
    None,
}

/**
 * The height the connection needs with "Start" in a row of its own under it: the header (about
 * 18), a gap (6), the small tile (42), a gap (4) and the small button (about 24).
 */
internal const val CONNECTION_BUTTON_ROW_SPACE = 94f

/** The height the appointment needs with "Start" in its header: the header with the button (about 24), a gap, the title and the tile. */
internal const val APPOINTMENT_HEADER_BUTTON_SPACE = 88f

/**
 * Where "Start" of a connection goes ([compact]: one row of cells). Compact or too low for a
 * row of its own, it goes beside the connection while the widget is wide, else it is left out
 * (two cells wide hold the tile and the lines, not a button beside them as well).
 */
internal fun connectionStartPlace(compact: Boolean, wide: Boolean, space: Float): ButtonPlace = when {
    !compact && (space <= 0f || space >= CONNECTION_BUTTON_ROW_SPACE) -> ButtonPlace.Below
    wide -> ButtonPlace.Inline
    else -> ButtonPlace.None
}

/** True: the automatic widget's appointment shows "Start" in its header (only with room for it). */
internal fun appointmentHeaderStartShown(space: Float): Boolean = space <= 0f || space >= APPOINTMENT_HEADER_BUTTON_SPACE

/** True: the appointment shows "Route" beside its tile: only wide forms have room for it next to the tile and the lines. */
internal fun appointmentRouteShown(wide: Boolean): Boolean = wide

/** From this height inside the card ([space], dp) the trip widget is the big form (larger tile, line under the minutes). */
internal const val TRIP_BIG_SPACE = 128f

/** Whether the trip widget at [space] is its big form; 0 (unknown) counts as big. */
internal fun tripBig(space: Float): Boolean = space <= 0f || space >= TRIP_BIG_SPACE

/**
 * Whether the row of the tile and the step stands in the middle between the header and the band
 * of the rides, with even room above and below it: in the small form, where a fixed gap under
 * the header left all the rest of the room below the row.
 */
internal fun tripRowCentred(space: Float): Boolean = !tripBig(space)

// ---------------------------------------------------------------------------------------
// Text widths (r41): Glance cannot measure text, so the widths are estimated from the letters,
// on the wide side (bold Roboto), so that what is judged to fit does fit.

/** About how wide [text] is at [size] sp, in dp ([scale]: the font scale of the system). */
internal fun widgetTextWidth(text: String, size: Float, scale: Float = 1f): Float =
    text.sumOf { widgetCharEm(it).toDouble() }.toFloat() * size * scale

// The width of a letter in em of bold Roboto, a little generous.
private fun widgetCharEm(c: Char): Float = when {
    c == ' ' -> 0.27f
    c in "iljtfrI.,:;'!|()[]" -> 0.33f
    c in "mwMW" -> 0.88f
    c == '…' -> 0.9f
    c.isDigit() -> 0.58f
    c.isUpperCase() -> 0.68f
    else -> 0.58f
}

/** How wide a widget button with [text] is ([small]: the small button; see WidgetButton). */
internal fun widgetButtonWidth(text: String, small: Boolean, scale: Float = 1f): Float =
    widgetTextWidth(text, if (small) 12f else 13f, scale) + if (small) 20f else 28f

/** The sign of the automatic widget and the gap after it in front of the caption (see WidgetHeader). */
internal const val AUTO_GLYPH_SPACE = 16f

/** The least room the lines and the minutes beside the appointment's tile keep (see AppointmentBody). */
internal const val APPOINTMENT_LINES_MIN = 56f

/** Where "Start" of the automatic widget's appointment goes. */
internal enum class AppointmentStartPlace {
    /** At the right of the header, beside the caption ("Termin um 14:00"). */
    Header,

    /** In the bottom row, beside the tile with when to leave. */
    BesideTile,

    /** Left out: the card itself opens the way there. */
    None,
}

/**
 * Where "Start" goes on the automatic widget's appointment, [width] dp wide inside the card (0:
 * unknown) and [space] high. The caption [header] has priority and is never cut for the button:
 * "Start" stands in the header only if the whole caption fits beside it (and the header has the
 * height for it), else beside the tile ([tileWidth] dp) if the lines keep their room there (and
 * "Route", [routeWidth] dp, 0 when not shown), else nowhere.
 */
internal fun appointmentStartPlace(
    header: String,
    width: Float,
    space: Float,
    start: Float,
    tileWidth: Float,
    routeWidth: Float = 0f,
    scale: Float = 1f,
): AppointmentStartPlace {
    val headerHeight = appointmentHeaderStartShown(space)
    if (width <= 0f) return if (headerHeight) AppointmentStartPlace.Header else AppointmentStartPlace.None
    val headerNeeds = AUTO_GLYPH_SPACE + widgetTextWidth(header, 12f, scale) + 6f + start
    if (headerHeight && headerNeeds <= width) return AppointmentStartPlace.Header
    val route = if (routeWidth > 0f) 6f + routeWidth else 0f
    val rowNeeds = tileWidth + 6f + start + 10f + APPOINTMENT_LINES_MIN + route
    return if (rowNeeds <= width) AppointmentStartPlace.BesideTile else AppointmentStartPlace.None
}

/** How a title is written: its [text] (cut with "…" where it would not fit), at [size] sp in up to [maxLines] lines. */
internal data class TitleFit(val text: String, val size: Float, val maxLines: Int)

/** The sizes a title of an appointment may take, largest first. */
internal val APPOINTMENT_TITLE_SIZES = listOf(16f, 14f, 13f)

/**
 * How the title [text] fits [width] dp (0: unknown, as it is) in [maxLines] lines: lines break
 * only between words (or after a hyphen), never inside a word. A word too long for a line at the
 * largest size takes a smaller one where that suffices; text left over at the last line ends
 * with "…" after the last whole word, and a word too long even at the smallest size is cut with
 * "…" where it ends that line.
 */
internal fun appointmentTitleFit(
    text: String,
    width: Float,
    maxLines: Int,
    scale: Float = 1f,
    sizes: List<Float> = APPOINTMENT_TITLE_SIZES,
): TitleFit {
    val first = sizes.first()
    if (width <= 0f || text.isBlank() || maxLines < 1) return TitleFit(text, first, maxLines)
    val pieces = titlePieces(text)
    val size = sizes.firstOrNull { s -> pieces.all { widgetTextWidth(it.text, s, scale) <= width } } ?: sizes.last()
    fun w(s: String) = widgetTextWidth(s, size, scale)
    val ellipsis = "…"
    val out = StringBuilder()
    var line = ""
    var lines = 1
    for (piece in pieces) {
        val joint = if (line.isEmpty() || !piece.spaced) "" else " "
        if (line.isEmpty() || w(line + joint + piece.text) <= width) {
            if (line.isEmpty() && w(piece.text) > width) {
                // Too long even alone: cut it where the line ends, and end there.
                return TitleFit(out.toString() + cutToWidth(piece.text, width, ::w) + ellipsis, size, maxLines)
            }
            line += joint + piece.text
            out.append(if (out.isEmpty()) "" else joint).append(piece.text)
            continue
        }
        // A new line for this piece.
        if (lines == maxLines) {
            // No line left: end the last one with "…" after the last whole word that leaves room for it.
            return TitleFit(endWithEllipsis(out.toString(), line, width, ::w), size, maxLines)
        }
        lines++
        line = ""
        if (w(piece.text) > width) {
            // Too long even for a line of its own: cut it with "…" and end there.
            return TitleFit(out.toString() + (if (piece.spaced) " " else "") + cutToWidth(piece.text, width, ::w) + ellipsis, size, maxLines)
        }
        line = piece.text
        out.append(if (piece.spaced) " " else "").append(piece.text)
    }
    return TitleFit(text, size, maxLines)
}

// A piece of a title between two places a line may break, and whether a space stood before it.
private data class TitlePiece(val text: String, val spaced: Boolean)

// The title in pieces: words, split after their hyphens ("Kultur-" "Abend").
private fun titlePieces(text: String): List<TitlePiece> =
    Regex("""[^\s-]*-+|[^\s-]+""").findAll(text).map { match ->
        TitlePiece(match.value, match.range.first > 0 && text[match.range.first - 1].isWhitespace())
    }.toList()

// [all] (whose last line is [line]) cut at the last whole piece of that line that leaves room for "…".
private fun endWithEllipsis(all: String, line: String, width: Float, w: (String) -> Float): String {
    val ellipsis = "…"
    val head = all.substring(0, all.length - line.length)
    var rest = line
    while (rest.isNotEmpty() && w(rest + ellipsis) > width) {
        val cut = maxOf(rest.lastIndexOf(' '), rest.lastIndexOf('-').let { if (it >= 0) it + 1 else -1 })
        if (cut <= 0) return head + cutToWidth(rest, width, w) + ellipsis
        rest = rest.substring(0, cut).trimEnd()
    }
    return head + rest.trimEnd('-', ' ') + ellipsis
}

// The longest start of [word] that fits [width] with "…" after it (at least one letter).
private fun cutToWidth(word: String, width: Float, w: (String) -> Float): String {
    var end = word.length
    while (end > 1 && w(word.substring(0, end) + "…") > width) end--
    return word.substring(0, end)
}
