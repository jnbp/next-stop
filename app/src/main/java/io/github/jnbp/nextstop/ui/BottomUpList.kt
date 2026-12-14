package io.github.jnbp.nextstop.ui

/**
 * rv91: the search is built from below, where the thumbs are. The list keeps its order and
 * ranking (the best first), but is drawn upwards: the best row sits right above the field, the
 * next one above it, and so on. A group keeps its heading above its rows, so the heading still
 * reads before the rows it names; the groups themselves stack upwards too.
 *
 * This file only works out that order, so it can be checked without a screen.
 */

/** A group of the list: [titled] when a heading stands above its [size] rows. */
data class BottomUpBlock(val titled: Boolean, val size: Int)

/**
 * One place in the list as drawn from the top down: the [block] (its index in the list given),
 * the [item] in that block ([BOTTOM_UP_TITLE] for its heading), and [reading], its place in the
 * order of before (heading, then the rows, block after block), which is also the order the
 * screen reader goes through it.
 */
data class BottomUpSlot(val block: Int, val item: Int, val reading: Int)

/** The [BottomUpSlot.item] of a heading. */
const val BOTTOM_UP_TITLE = -1

/**
 * The slots of [blocks] from the top of the screen down to the field: the last block first, in
 * each block its heading, then its rows from the last to the first. Empty blocks and their
 * headings are left out. The very last slot is the first row of the first block that has rows.
 */
fun bottomUpSlots(blocks: List<BottomUpBlock>): List<BottomUpSlot> {
    val starts = IntArray(blocks.size)
    var reading = 0
    blocks.forEachIndexed { index, block ->
        starts[index] = reading
        if (block.size > 0) reading += block.size + if (block.titled) 1 else 0
    }
    val slots = ArrayList<BottomUpSlot>(reading)
    for (index in blocks.indices.reversed()) {
        val block = blocks[index]
        if (block.size <= 0) continue
        val head = if (block.titled) 1 else 0
        if (block.titled) slots += BottomUpSlot(index, BOTTOM_UP_TITLE, starts[index])
        for (item in block.size - 1 downTo 0) slots += BottomUpSlot(index, item, starts[index] + head + item)
    }
    return slots
}

/**
 * The corner of a row [index] of a group with the last index [lastIndex], drawn upwards: the
 * first row is at the bottom of the group, so it takes the rounding of the last one.
 */
fun bottomUpGroupIndex(index: Int, lastIndex: Int): Int = lastIndex - index

/**
 * Row [item] of the first group of the search ("Aktueller Standort" and what follows it): the
 * first row, then the [quick] stops near the user right after it, then the other rows. Returns
 * the index into the quick stops when it is one, else -1 - the index into the rows.
 */
fun leadRowAt(item: Int, quick: Int): Int = when {
    item == 0 -> -1
    item <= quick -> item - 1
    else -> -1 - (item - quick)
}

/**
 * The key of [slot] in the composition, with [shows] the place, appointment or other thing its
 * row shows (null where it has none of its own: a heading, a contact, a note). The list is drawn
 * upwards, so what comes in for a group further up goes before the rows below it: keyed by what
 * they show, those rows (the best one next to the field among them) stay as they are and do not
 * come in again. Unique within a list as long as [shows] is unique within its block.
 */
fun bottomUpKey(slot: BottomUpSlot, shows: Any?): String = when {
    slot.item == BOTTOM_UP_TITLE -> "${slot.block}:title"
    shows != null -> "${slot.block}:$shows"
    else -> "${slot.block}#${slot.item}"
}
