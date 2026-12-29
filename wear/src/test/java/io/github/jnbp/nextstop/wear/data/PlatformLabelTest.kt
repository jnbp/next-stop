package io.github.jnbp.nextstop.wear.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** A platform without the line the badge beside it says (see platformWithoutLine). */
class PlatformLabelTest {
    @Test
    fun theRowsLineInBracketsIsLeftOut() {
        assertEquals("1", platformWithoutLine("1 (U7)", "U7"))
        assertEquals("2", platformWithoutLine("2(S 41)", "S41"))
    }

    @Test
    fun otherBracketsStay() {
        assertEquals("1 (U8)", platformWithoutLine("1 (U8)", "U7"))
        assertEquals("3 (Ost)", platformWithoutLine("3 (Ost)", "M10"))
        // r45fb: the brackets name more lines of the platform, the U3 among them.
        assertEquals("2", platformWithoutLine("2 (U1/U3)", "U3"))
        assertEquals("2 (U1/U3)", platformWithoutLine("2 (U1/U3)", "U7"))
        assertEquals("Pos. 11", platformWithoutLine("Pos. 11", "U7"))
        assertEquals("1 (U7)", platformWithoutLine("1 (U7)", null))
    }

    @Test
    fun noPlatform() {
        assertNull(platformWithoutLine(null, "U7"))
        assertNull(platformWithoutLine(" ", "U7"))
    }

    @Test
    fun aPlatformAndItsTrackAreReadApart() {
        assertEquals("2" to "1", watchPlatformAndTrack("2 t. 1"))
        assertEquals("2" to "1", watchPlatformAndTrack("Peron 2 tor 1"))
        assertEquals(null, watchPlatformAndTrack("2/1"))
        assertEquals(null, watchPlatformAndTrack("Pos. 11"))
        assertEquals(null, watchPlatformAndTrack(null))
    }
}
