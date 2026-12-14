package io.github.jnbp.nextstop.wear.ui

/*
 * How the label of a watch button fits its width without splitting a word (#179): at large font
 * scales or low on the round screen "Übersicht" broke into "Übersich" and "t", because a word
 * wider than the line is cut where the line ends. The label shrinks until its widest word fits
 * (down to [MIN_LABEL_SCALE]); two lines are fine, but only at word boundaries.
 */

/** The smallest share of its style's size a button label shrinks to before it ends in an ellipsis instead. */
const val MIN_LABEL_SCALE = 0.7f

// A little room for rounding between measuring the word and laying it out.
private const val LABEL_FIT_SLACK = 0.98f

/** The words of a label, where it may break into a second line. */
fun labelWords(text: String): List<String> = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }

/**
 * The share of its font size a label needs so that its widest word ([widestWord], measured at
 * the full size) fits [available]: 1 where it fits as it is, less down to [minScale], null where
 * even that is too wide (then the label stays on one line and ends in an ellipsis, never cut
 * inside a word). Unknown widths (0 or less) leave the label as it is.
 */
fun wordFitScale(widestWord: Float, available: Float, minScale: Float = MIN_LABEL_SCALE): Float? {
    if (widestWord <= 0f || available <= 0f || widestWord <= available) return 1f
    val scale = available / widestWord * LABEL_FIT_SLACK
    return if (scale >= minScale) scale else null
}

/** True where pieces of [widths], [gap] apart, fit [available] on one line (unknown width: no). */
fun fitsOnOneLine(widths: List<Float>, gap: Float, available: Float): Boolean {
    if (available <= 0f) return false
    val total = widths.sum() + gap * (widths.size - 1).coerceAtLeast(0)
    return total <= available
}

/** How an edge button shows its label (r31wear): with its icon or without, at [scale] of its size. */
data class EdgeLabelPlan(val icon: Boolean, val scale: Float)

// The least share of its size a label shrinks to so that the icon can stay beside it.
private const val EDGE_ICON_KEEP_SCALE = 0.85f

/**
 * How the label of an edge button fits the [available] width of its content (r31wear: never
 * "Auf …"): [label] wide at full size, [iconRoom] for the icon with its gap (0 without one).
 * The icon stays while the label needs to shrink only a little beside it; otherwise it goes and
 * the label alone shrinks as far as [minScale]; below that it keeps [minScale] and ends in an
 * ellipsis (the button says the full text to TalkBack anyway). Unknown widths: as it is.
 */
fun edgeLabelPlan(label: Float, iconRoom: Float, available: Float, minScale: Float = MIN_LABEL_SCALE): EdgeLabelPlan {
    val withIcon = iconRoom > 0f
    if (label <= 0f || available <= 0f) return EdgeLabelPlan(withIcon, 1f)
    if (label + iconRoom <= available) return EdgeLabelPlan(withIcon, 1f)
    if (withIcon) {
        val beside = (available - iconRoom) / label * LABEL_FIT_SLACK
        if (beside >= EDGE_ICON_KEEP_SCALE) return EdgeLabelPlan(true, beside)
    }
    if (label <= available) return EdgeLabelPlan(false, 1f)
    return EdgeLabelPlan(false, (available / label * LABEL_FIT_SLACK).coerceAtLeast(minScale))
}

/**
 * The first of texts [widths] wide (the fullest wording first) that fits [available]; the
 * last, the shortest, where none does. Unknown width: the first.
 */
fun firstFitting(widths: List<Float>, available: Float): Int {
    if (widths.isEmpty()) return -1
    if (available <= 0f) return 0
    val index = widths.indexOfFirst { it <= available }
    return if (index >= 0) index else widths.lastIndex
}

/** The minute sign the watch writes after a number ("4′"). */
const val PRIME = '′'

/**
 * Where [text] has a number followed by the minute sign (r31wear): the index of each digit right
 * before a [PRIME], so the number and its sign can be drawn as one tight unit.
 */
fun primeDigits(text: String): List<Int> =
    text.indices.filter { index -> text[index] == PRIME && index > 0 && text[index - 1].isDigit() }.map { it - 1 }
