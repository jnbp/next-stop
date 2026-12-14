package io.github.jnbp.nextstop.ui

/*
 * Rows of short texts with a dot between them ("09:00 Fahrplan · 09:00 pünktlich · 09:17
 * verspätet"), broken so that no row ends or starts with a dot. Pure logic, no Android.
 *
 * As one text the legend of the times broke after a dot wherever the next word did not fit:
 * "… · 09:17 verspätet ·" stood at the end of the first row, the last item alone below it.
 */

/**
 * The items of the given [widths] in rows of at most [maxWidth], in order, as the indices of
 * each row: an item joins the row while it fits behind a separator of [separator]; else it
 * starts the next row, and no separator is drawn between the two. An item wider than a row
 * has a row of its own (and wraps in itself).
 */
fun separatedRows(widths: List<Int>, separator: Int, maxWidth: Int): List<List<Int>> {
    val rows = ArrayList<MutableList<Int>>()
    var used = 0
    widths.forEachIndexed { index, width ->
        val row = rows.lastOrNull()
        if (row != null && used + separator + width <= maxWidth) {
            row.add(index)
            used += separator + width
        } else {
            rows.add(mutableListOf(index))
            used = width
        }
    }
    return rows
}
