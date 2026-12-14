package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** The watch gets every contact the places' data item has room for, not the first 100 (r31wear). */
class WatchContactBudgetTest {
    @Test
    fun aLongAddressBookIsNotCutAtAHundred() {
        // 600 contacts of about 90 bytes: some 54 KB, well inside the data item.
        assertEquals(600, contactsWithinBytes(List(600) { 90 }, WATCH_PLACES_BYTES - 8_000))
    }

    @Test
    fun theListStopsWhereTheRoomEnds() {
        // [ + 10 + , + 10 + ] = 23 bytes: two fit 23, not 22.
        assertEquals(2, contactsWithinBytes(listOf(10, 10, 10), 23))
        assertEquals(1, contactsWithinBytes(listOf(10, 10, 10), 22))
    }

    @Test
    fun noRoomNoContacts() {
        assertEquals(0, contactsWithinBytes(listOf(10), 5))
        assertEquals(0, contactsWithinBytes(listOf(10), -100))
        assertEquals(0, contactsWithinBytes(emptyList(), 100))
    }
}
