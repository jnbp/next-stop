package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r40board: the developer test "Sonnenseite testen" forced a sun chip on every ride, also on a
 * U-Bahn fully in its tunnel (#219). It still forces one whatever the sun and the weather, but
 * only on a ride mostly above ground. Synthetic grid as in RailTunnelsTest.
 */
class SunTestUndergroundTest {
    // A grid of 0.01 degree cells over 52..53 N, 13..14 E: 100 columns; the row at 52.52 N.
    private fun grid(tunnel: List<Int>, open: List<Int>) =
        TunnelGrid(52.0, 13.0, 53.0, 14.0, 0.01, 0.01, 100, tunnel.sorted().toIntArray(), open.sorted().toIntArray())
    private fun cells(fromCol: Int, toCol: Int) = (fromCol..toCol).map { 52 * 100 + it }
    private val east = listOf(52.525 to 13.2, 52.525 to 13.35, 52.525 to 13.5)

    @Test
    fun aRideInItsTunnelIsNotAboveGround() {
        val tunnel = undergroundTest("subway", grid(tunnel = cells(15, 55), open = emptyList()))
        assertFalse(mostlyAboveGround(east, tunnel))
        // The test no longer forces a side there.
        assertNull(shownSunSide(on = true, test = true, side = null, shines = false, aboveGround = false))
    }

    @Test
    fun aMixedRideIsAboveGroundWithAQuarterOpen() {
        // The way runs from 13.20 to 13.50 E: a third open is enough (SUN_MIN_OPEN_SHARE is a quarter).
        val third = undergroundTest("suburban", grid(tunnel = cells(15, 39), open = cells(40, 55)))
        assertTrue(mostlyAboveGround(east, third))
        // A tenth open: not.
        val tenth = undergroundTest("suburban", grid(tunnel = cells(15, 47), open = cells(48, 55)))
        assertFalse(mostlyAboveGround(east, tenth))
    }

    @Test
    fun withoutTunnelsOrAWayEverythingIsOpen() {
        assertTrue(mostlyAboveGround(east, null))
        assertTrue(mostlyAboveGround(listOf(52.525 to 13.2), { _, _ -> true }))
        assertTrue(mostlyAboveGround(east, undergroundTest("bus", grid(tunnel = cells(15, 55), open = emptyList()))))
    }

    @Test
    fun theTestStillForcesASideAboveGround() {
        assertEquals(SunSide.Left, shownSunSide(on = true, test = true, side = null, shines = false, aboveGround = true))
        assertEquals(SunSide.Right, shownSunSide(on = true, test = true, side = SunSide.Right, shines = false))
        // Without the test nothing changes: the side of a real sunny ride.
        assertEquals(SunSide.Left, shownSunSide(on = true, test = false, side = SunSide.Left, shines = true, aboveGround = false))
        assertNull(shownSunSide(on = false, test = true, side = SunSide.Left, shines = true))
    }

    // The chips of the test say "Test" (#241): never without the developer options.
    @Test
    fun theDeveloperTestNeedsTheDeveloperOptions() {
        assertTrue(sunTestActive(stored = true, developerOptions = true))
        assertFalse(sunTestActive(stored = true, developerOptions = false))
        assertFalse(sunTestActive(stored = false, developerOptions = true))
    }
}
