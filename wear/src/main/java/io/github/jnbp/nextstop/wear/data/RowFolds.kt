package io.github.jnbp.nextstop.wear.data

import kotlin.math.ceil

/*
 * Rows of a watch list that unfold in place (r33wear, "Abfahrt antippen"): at most one at a time,
 * by the key of its item; and rows of a departure board that leave it, kept a moment for their
 * way out (they fade and shrink instead of vanishing).
 */

/** The row unfolded after a tap on the row [tapped] while [open] was: the same row closes, another one opens instead. */
fun toggledRow(open: String?, tapped: String): String? = if (open == tapped) null else tapped

/**
 * The row that stays unfolded: [open] while it is still among [keys] (a departure that left the
 * board closes) and the page is not in always-on mode ([ambient] closes it, without motion).
 */
fun keptRow(open: String?, keys: Collection<String>, ambient: Boolean): String? =
    if (ambient || open == null || open !in keys) null else open

/** One row of a board: its [key], what it shows, and whether it is on its way out ([leaving]). */
data class BoardRow<T>(val key: String, val item: T, val leaving: Boolean = false)

/**
 * The rows of a board now: every item of [items] (with its key of [keys]) in order, and each
 * row of [before] whose key is gone, as leaving, right after the row it followed before (at
 * the top when none). Leaving rows in [dropped] (their way out has ended) are left out.
 */
fun <T> rowsWithLeaving(before: List<BoardRow<T>>, keys: List<String>, items: List<T>, dropped: Set<String> = emptySet()): List<BoardRow<T>> {
    require(keys.size == items.size) { "a key for each item" }
    val now = keys.indices.map { BoardRow(keys[it], items[it]) }
    val present = keys.toHashSet()
    val result = ArrayList<BoardRow<T>>(now)
    var previous: String? = null
    for (row in before) {
        if (row.key in present) {
            previous = row.key
            continue
        }
        if (row.key in dropped) continue
        // After the row it followed (or the leaving row placed before it), else at the top.
        val at = previous?.let { key -> result.indexOfFirst { it.key == key } }?.let { it + 1 } ?: leadingLeaving(result)
        result.add(at, row.copy(leaving = true))
        previous = row.key
    }
    return result
}

// Where a leaving row without a row before it goes: after the leaving rows already at the top.
private fun <T> leadingLeaving(rows: List<BoardRow<T>>): Int = rows.indexOfFirst { !it.leaving }.let { if (it < 0) rows.size else it }

/**
 * The walk to a place [metres] away as the crow flies, in minutes: on streets about a third
 * longer, at 4.5 km/h; at least 1. Null for no distance.
 */
fun spotWalkMinutes(metres: Double?): Int? {
    if (metres == null || metres.isNaN() || metres < 0) return null
    return ceil(metres * WALK_DETOUR / WALK_METRES_PER_MINUTE).toInt().coerceAtLeast(1)
}

/**
 * The colour of a second button on a line colour [argb]: the line's colour darkened by a third
 * (r33wear, "Linienverlauf" in the unfolded departure), so it stands apart from the row and from the first button.
 */
fun lineToneArgb(argb: Long): Long = mixArgb(argb, 0xFF000000L, LINE_TONE_DARKEN)

private const val WALK_DETOUR = 1.3
private const val WALK_METRES_PER_MINUTE = 75.0
private const val LINE_TONE_DARKEN = 0.35
