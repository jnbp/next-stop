package io.github.jnbp.nextstop.wear.data

/*
 * "All contacts" on the watch (r31wear): an ordinary list that touch and crown both scroll to
 * its end, with the letters as an index at its top. A tap on a letter jumps to its contacts,
 * a tap on a letter's header back to the index. The crown no longer jumps from letter to
 * letter: it skipped the contacts within a letter, and it took the list's own scrolling.
 */

/**
 * The list positions of the letter headers: the first after [lead] items, each letter followed
 * by its [groupSizes] contacts.
 */
fun letterItemIndices(lead: Int, groupSizes: List<Int>): List<Int> {
    var index = lead
    return groupSizes.map { size -> index.also { index += 1 + size } }
}

/** The [count] letters of the index in rows of [perRow] (the last one shorter); none for one letter or less. */
fun letterRows(count: Int, perRow: Int): List<IntRange> {
    if (count <= 1 || perRow <= 0) return emptyList()
    return (0 until count step perRow).map { start -> start until minOf(start + perRow, count) }
}

/** The letter (an index into [headers], see letterItemIndices) whose contacts stand at list item [centre]; -1 above the first. */
fun letterAt(headers: List<Int>, centre: Int): Int = headers.indexOfLast { it <= centre }
