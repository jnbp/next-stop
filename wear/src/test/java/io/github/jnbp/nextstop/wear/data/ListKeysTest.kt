package io.github.jnbp.nextstop.wear.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ListKeysTest {
    @Test
    fun noKeyIsUsedTwice() {
        val keys = uniqueKeys(listOf("stop|1", "stop|2", "stop|1", "stop|1"))
        assertEquals(listOf("stop|1", "stop|2", "stop|1#1", "stop|1#2"), keys)
        assertEquals(keys.size, keys.toSet().size)
    }

    @Test
    fun anItemKeepsItsKeyWhenOneAboveHasGone() {
        assertEquals(uniqueKeys(listOf("a", "b", "c")).drop(1), uniqueKeys(listOf("b", "c")))
    }
}
