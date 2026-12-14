package io.github.jnbp.nextstop.wear.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlatformChangeTest {
    @Test
    fun aBoardRunFromAnotherPlatformSaysWhichOneItWas() {
        assertEquals("1", platformChange("2", "1"))
        assertNull(platformChange("2", "2"))
        assertNull(platformChange(" 2 ", "2"))
        assertNull(platformChange("2", null))
        assertNull(platformChange(null, "1"))
    }

    private fun step(platform: String?, place: String = "Hauptbahnhof", key: String = "t1") = TripSnapshot(
        active = true,
        kind = StepKind.Board,
        line = "S8",
        place = place,
        platform = platform,
        tripKey = key,
        planIndex = 1,
    )

    @Test
    fun theLiveTripRemembersTheOldPlatformOfTheSameStep() {
        val first = step("1")
        val moved = step("2")
        assertEquals("1", tripPlatformChange(first, moved, null))
        // A later state of the same step keeps it.
        assertEquals("1", tripPlatformChange(moved, step("2"), "1"))
        // Back to the first platform: no change any more.
        assertNull(tripPlatformChange(moved, step("1"), "1"))
        // The next step or another trip forgets it.
        assertNull(tripPlatformChange(moved, step("3", place = "Ostbahnhof"), "1"))
        assertNull(tripPlatformChange(moved, step("2", key = "t2"), "1"))
        assertNull(tripPlatformChange(null, moved, "1"))
    }
}
