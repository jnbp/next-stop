package io.github.jnbp.nextstop.widget

/*
 * The title of an appointment as the widgets write it: the calendar may start or end it with
 * emoji or other pictographs ("❓ Meeting"), which the widgets never show (no emoji in the UI);
 * the words in between stay as they are. Pure, no Android.
 */

/** [title] without the emoji and pictographs (and the spaces by them) at its start and end. */
internal fun widgetEventTitle(title: String): String {
    var start = 0
    while (start < title.length) {
        val point = title.codePointAt(start)
        if (!decorative(point)) break
        start += Character.charCount(point)
    }
    var end = title.length
    while (end > start) {
        val point = title.codePointBefore(end)
        if (!decorative(point)) break
        end -= Character.charCount(point)
    }
    return title.substring(start, end)
}

// A pictograph or symbol ("❓", "📅", "⭐"), what joins and shapes emoji, a flag letter, or a space.
private fun decorative(point: Int): Boolean =
    Character.isWhitespace(point) ||
        Character.getType(point) == Character.OTHER_SYMBOL.toInt() ||
        point == ZERO_WIDTH_JOINER ||
        point in VARIATION_SELECTORS ||
        point in SKIN_TONES ||
        point == KEYCAP ||
        point in TAGS ||
        point in REGIONAL_INDICATORS

private const val ZERO_WIDTH_JOINER = 0x200D
private const val KEYCAP = 0x20E3
private val VARIATION_SELECTORS = 0xFE00..0xFE0F
private val SKIN_TONES = 0x1F3FB..0x1F3FF
private val TAGS = 0xE0020..0xE007F
private val REGIONAL_INDICATORS = 0x1F1E6..0x1F1FF
