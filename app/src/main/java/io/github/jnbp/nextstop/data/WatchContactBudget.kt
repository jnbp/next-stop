package io.github.jnbp.nextstop.data

/*
 * The contacts the phone gives the watch (r31wear): all with an address, as far as the data item
 * of the places allows (the Data Layer takes 100 KB). A fixed count of 100 cut a long address
 * book off after the first hundred names by the alphabet, so "All contacts" on the watch ended
 * at F.
 */

/** The room of the places' data item (the Data Layer allows 100 KB), with a margin for its own wrapping. */
const val WATCH_PLACES_BYTES = 92_000

/**
 * How many of the contacts, each [sizes] bytes in the list (in their order), fit together into
 * [budget] bytes, one more byte each for the comma between them; none where nothing is left.
 */
fun contactsWithinBytes(sizes: List<Int>, budget: Int): Int {
    var used = 2
    var count = 0
    for (size in sizes) {
        used += size + if (count > 0) 1 else 0
        if (used > budget) break
        count++
    }
    return count
}
