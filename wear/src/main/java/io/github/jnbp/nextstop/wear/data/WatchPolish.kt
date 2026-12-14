package io.github.jnbp.nextstop.wear.data

import kotlin.math.floor

/*
 * rv135 (watch walkthrough 11.12.): the minutes in the tile's black disc and the start page's
 * header under the pull indicator.
 */

/**
 * The font size (sp) of [label] in the tile's black disc of [disc] dp ("Jetzt"/"Now" was wider
 * than the disc and touched its edge, 27-tile-nearby): at most [largest], small enough that the
 * label's estimated width (see discLabelWidth) stays within [DISC_LABEL_SHARE] of the disc, in
 * half steps, never below [DISC_LABEL_LEAST].
 */
fun discLabelSp(label: String, disc: Float, largest: Float): Float {
    val width = discLabelWidth(label)
    if (width <= 0f) return largest
    val fits = disc * DISC_LABEL_SHARE / width
    return (floor(fits * 2f) / 2f).coerceIn(DISC_LABEL_LEAST, largest)
}

/** The width of [label] in bold, in units of its font size: by kinds of letters, generous for the wide ones. */
fun discLabelWidth(label: String): Float = label.sumOf { c ->
    when {
        c in "MWmw" -> 0.82
        c in "ijlrtf:'’.,1| " -> 0.34
        c.isDigit() -> 0.56
        c.isUpperCase() -> 0.70
        else -> 0.60
    }
}.toFloat()

/** The share of the disc's width a label may take (inside the round edge at its middle). */
const val DISC_LABEL_SHARE = 0.76f

/** The smallest size a label in the disc gets. */
const val DISC_LABEL_LEAST = 8f

/**
 * How far the start page's header (the app's mark and name) gives way to the disc of the pull
 * (04-start-planned: the spinner stood on the name, "N◯Stop"): as the pull grows, and wholly
 * while the page loads. 0: the header as it is, 1: gone.
 */
fun headerVeil(pullFraction: Float, refreshing: Boolean): Float = if (refreshing) 1f else pullFraction.coerceIn(0f, 1f)
