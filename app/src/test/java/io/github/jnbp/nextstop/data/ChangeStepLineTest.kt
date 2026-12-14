package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** B2: the second line of a blue change card, "Gleis 1 → Pos. 1 (Bus 285)". */
class ChangeStepLineTest {
    @Test
    fun fromPlatformToPositionWithTheNextLine() {
        assertEquals("Gleis 1 → Pos. 1 (Bus 285)", changeStepLine("Gleis 1", "Pos. 1", "Bus 285"))
    }

    @Test
    fun theSamePlatformIsNamedOnce() {
        assertEquals("Gleis 2 (S1)", changeStepLine("Gleis 2", "Gleis 2", "S1"))
    }

    @Test
    fun oneSideAloneWhereTheOtherIsUnknown() {
        assertEquals("Pos. 4 (Bus 100)", changeStepLine(null, "Pos. 4", "Bus 100"))
        assertEquals("Gleis 7 (U2)", changeStepLine("Gleis 7", null, "U2"))
        assertEquals("Gleis 7 → Gleis 3", changeStepLine("Gleis 7", "Gleis 3", null))
    }

    @Test
    fun aPlatformThatNamesItsLinesGetsNoLineAgain() {
        // r45fb: "1 (U7) → 2 (U1/U3) (U3)" read the U3 twice.
        assertEquals("1 (U7) → 2 (U1/U3)", changeStepLine("1 (U7)", "2 (U1/U3)", "U3"))
        assertEquals("1 (U7) → 2 (U3)", changeStepLine("1 (U7)", "2 (U3)", "U3"))
        assertEquals("Pos. 1 (285)", changeStepLine(null, "Pos. 1 (285)", "Bus 285"))
        // Other lines in brackets, or a word, are no reason to leave it out.
        assertEquals("1 (U7) → 2 (U1) (U3)", changeStepLine("1 (U7)", "2 (U1)", "U3"))
        assertEquals("3 (Ost) (M10)", changeStepLine(null, "3 (Ost)", "M10"))
        // Only the side the next ride leaves from counts: the arriving line in brackets is another.
        assertEquals("1 (U3) → Gleis 2 (U3)", changeStepLine("1 (U3)", "Gleis 2", "U3"))
    }

    @Test
    fun theLineAloneOrNothing() {
        assertEquals("Tram M10", changeStepLine(null, null, "Tram M10"))
        assertEquals("Tram M10", changeStepLine(" ", "", "Tram M10"))
        assertNull(changeStepLine(null, null, null))
        assertNull(changeStepLine(null, null, " "))
    }
}
