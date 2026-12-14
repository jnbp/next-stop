package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** rv118map: vehicles that come into or leave the fetched set pop; dots at a station sit on their line where no sign is drawn. */
class VehicleArrivalsTest {
    private val pop = 240L

    @Test
    fun aNewVehiclePopsInLikeTheZoomThreshold() {
        val start = vehicleArrivalLook(1_000L, 1_000L, pop, leaving = false)!!
        assertEquals(0f, start.first, 1e-6f)
        assertEquals(VEHICLE_POP_FROM_SCALE, start.second, 1e-6f)
        // The same curves as the pop at VEHICLE_BADGE_ZOOM, at every share.
        for (elapsed in listOf(30L, 90L, 150L, 210L)) {
            val look = vehicleArrivalLook(1_000L, 1_000L + elapsed, pop, leaving = false)!!
            val share = vehiclePopShare(elapsed, pop)
            assertEquals(vehiclePopOpacity(share), look.first, 1e-6f)
            assertEquals(vehiclePopScale(share), look.second, 1e-6f)
        }
        // Over: drawn plainly again.
        assertNull(vehicleArrivalLook(1_000L, 1_000L + pop, pop, leaving = false))
    }

    @Test
    fun aLeavingVehicleShrinksAndFadesOut() {
        val mid = vehicleArrivalLook(0L, 60L, pop, leaving = true)!!
        assertTrue(mid.first < 1f && mid.first > 0f)
        assertTrue(mid.second < 1f)
        val late = vehicleArrivalLook(0L, 200L, pop, leaving = true)!!
        assertEquals(0f, late.first, 1e-6f)
        assertNull(vehicleArrivalLook(0L, pop, pop, leaving = true))
    }

    @Test
    fun noPopWithoutDurationOrStart() {
        // Animations off or the battery saver on: there at once, gone at once.
        assertNull(vehicleArrivalLook(0L, 10L, 0L, leaving = false))
        assertNull(vehicleArrivalLook(0L, 10L, 0L, leaving = true))
        assertNull(vehicleArrivalLook(-1L, 10L, pop, leaving = false))
    }

    @Test
    fun aVehicleBackWhileLeavingGoesOnFromWhereItWas() {
        val now = 5_000L
        val leftAt = now - 40L
        val out = vehicleArrivalLook(leftAt, now, pop, leaving = true)!!.first
        val start = vehicleReturnStart(now, leftAt, pop)
        val back = vehicleArrivalLook(start, now, pop, leaving = false)!!.first
        assertEquals(out, back, 0.01f)
        // Long gone: a fresh pop in.
        assertEquals(now, vehicleReturnStart(now, now - 10 * pop, pop))
    }

    @Test
    fun onlyVehiclesAfterTheStartPopIn() {
        // Held by the start, or there at once (animations off at the start): no pop.
        assertFalse(vehiclePopsIn(Long.MAX_VALUE, 10_000L, 260f, pop))
        assertFalse(vehiclePopsIn(Long.MIN_VALUE, 10_000L, 260f, pop))
        // Still in the fade of the start: they fade in with it.
        assertFalse(vehiclePopsIn(9_900L, 10_000L, 260f, pop))
        // Later: a pop; but none with the battery saver or animations off (no duration).
        assertTrue(vehiclePopsIn(9_000L, 10_000L, 260f, pop))
        assertFalse(vehiclePopsIn(9_000L, 10_000L, 260f, 0L))
    }

    @Test
    fun vehiclesPopOutOneByOneOnlyWhileOthersStay() {
        assertTrue(vehiclesPopOut(12, 1f, pop))
        // The list turned empty: VehicleLeave pops them all out.
        assertFalse(vehiclesPopOut(0, 1f, pop))
        assertFalse(vehiclesPopOut(12, 0.5f, pop))
        assertFalse(vehiclesPopOut(12, 1f, 0L))
        // Review: not on the first push after the layer starts again (shown again, zoomed back
        // in from beyond the dots): the map held none of them, nothing pops out unseen.
        assertFalse(vehiclesPopOut(12, 1f, pop, restarted = true))
    }

    @Test
    fun hundredsOfPopsAtOnceKeepTheLayersOwnPace() {
        // Review: the quick pace only for a handful of pops; none for no pop at all (no idle loop).
        assertFalse(vehiclePopsQuick(0))
        assertTrue(vehiclePopsQuick(1))
        assertTrue(vehiclePopsQuick(VEHICLE_POP_QUICK_MAX))
        assertFalse(vehiclePopsQuick(VEHICLE_POP_QUICK_MAX + 1))
        assertFalse(vehiclePopsQuick(300))
    }

    @Test
    fun aDotAtAStationSitsOnItsLineWhereNoSignIsDrawn() {
        val signs = 12.0
        val fade = 0.8
        assertEquals(0f, dotRowOnLineScale(10.0, signs, fade), 0f)
        assertEquals(0f, dotRowOnLineScale(11.99, signs, fade), 0f)
        assertEquals(0f, dotRowOnLineScale(signs, signs, fade), 0f)
        assertEquals(0.5f, dotRowOnLineScale(signs + fade / 2, signs, fade), 1e-6f)
        assertEquals(1f, dotRowOnLineScale(signs + fade, signs, fade), 0f)
        assertEquals(1f, dotRowOnLineScale(13.5, signs, fade), 0f)
        // Smooth: it never steps back while zooming in.
        var last = 0f
        var zoom = 11.5
        while (zoom < 13.5) {
            val now = dotRowOnLineScale(zoom, signs, fade)
            assertTrue(now >= last)
            assertTrue(now - last < 0.05f)
            last = now
            zoom += 0.01
        }
    }

    @Test
    fun theDriftOfADotFollowsItsScale() {
        // Below the signs the dot sits on its station: no drift, whatever the zoom.
        assertEquals(0.0, dotRowOnLineDriftDp(20f, 10.0, 11.0, 12.0, 0.8), 1e-9)
        // Above them it drifts with the zoom as before.
        assertEquals(20.0, dotRowOnLineDriftDp(20f, 13.0, 14.0, 12.0, 0.8), 1e-9)
        // Crossing into the band it moves.
        assertTrue(dotRowOnLineDriftDp(20f, 12.0, 12.4, 12.0, 0.8) > 5.0)
        assertNotNull(dotRowOnLineDriftDp(0f, Double.NaN, 1.0, 12.0, 0.8))
    }
}
