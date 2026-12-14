package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** Where the sign of "my position" goes in a label: in front of the name it belongs to. */
class HereMarkTest {
    @Test
    fun inFrontOfTheNameAfterTheWordFrom() {
        assertEquals(listOf(5), hereMarkOffsets("From Example Street", listOf("Example Street")))
        assertEquals(listOf(4), hereMarkOffsets("Von Musterweg 3", listOf("Musterweg 3")))
    }

    @Test
    fun atTheStartOfABareName() {
        assertEquals(listOf(0), hereMarkOffsets("Example Street", listOf("Example Street")))
    }

    @Test
    fun theSecondNameIsSearchedBehindTheFirst() {
        // A pair whose two ends read alike: the second sign goes in front of the second name.
        assertEquals(listOf(0, 8), hereMarkOffsets("Markt → Markt", listOf("Markt", "Markt")))
        // Only the destination is "my position": its name is searched from the start.
        assertEquals(listOf(10), hereMarkOffsets("Central → Example St…", listOf("Example St…")))
    }

    @Test
    fun aNameThatIsNotInTheLabelGetsNoSign() {
        assertEquals(emptyList<Int>(), hereMarkOffsets("From here", listOf("Example Street")))
        assertEquals(emptyList<Int>(), hereMarkOffsets("From here", listOf("")))
    }

    @Test
    fun theLabelKeepsItsLettersAroundTheSign() {
        assertEquals(listOf("From ", "Example Street"), hereMarkParts("From Example Street", listOf(5)))
        assertEquals(listOf("", "Markt → ", "Markt"), hereMarkParts("Markt → Markt", listOf(0, 8)))
        assertEquals(listOf("From here"), hereMarkParts("From here", emptyList()))
    }
}
