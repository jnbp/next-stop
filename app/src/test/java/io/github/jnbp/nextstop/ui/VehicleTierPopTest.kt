package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VehicleTierPopTest {
    @Test
    fun dotsAndBadgesSwitchAtOneZoom() {
        assertFalse(vehicleBadgesShown(VEHICLE_BADGE_ZOOM - 0.01))
        assertTrue(vehicleBadgesShown(VEHICLE_BADGE_ZOOM))
        assertTrue(vehicleBadgesShown(VEHICLE_BADGE_ZOOM + 2.0))
    }

    @Test
    fun aCrossingIsSeenOnceEachWayAndNotAtTheFirstLook() {
        val watch = VehicleTierWatch()
        assertFalse(watch.crossed(15.0))
        assertFalse(watch.crossed(14.5))
        assertTrue(watch.crossed(13.9))
        assertFalse(watch.crossed(13.0))
        assertTrue(watch.crossed(14.0))
        watch.reset()
        assertFalse(watch.crossed(12.0))
    }

    @Test
    fun aPopRunsFromItsStartToFull() {
        assertEquals(0f, vehiclePopShare(0L, 180L), 1e-6f)
        assertEquals(0.5f, vehiclePopShare(90L, 180L), 1e-6f)
        assertEquals(1f, vehiclePopShare(400L, 180L), 1e-6f)
        // Animations off: no duration, there at once.
        assertEquals(1f, vehiclePopShare(0L, 0L), 1e-6f)
        assertEquals(0f, vehiclePopOpacity(0f), 1e-6f)
        assertEquals(1f, vehiclePopOpacity(0.6f), 1e-6f)
        assertEquals(1f, vehiclePopOpacity(1f), 1e-6f)
    }

    @Test
    fun aDotGrowsPastItsSizeAndSettles() {
        assertEquals(VEHICLE_POP_FROM_SCALE, vehiclePopScale(0f), 1e-5f)
        assertEquals(1f, vehiclePopScale(1f), 1e-5f)
        val peak = (1..99).maxOf { vehiclePopScale(it / 100f) }
        assertTrue(peak > 1f)
        assertTrue(peak < 1.15f)
    }

    @Test
    fun theSideThatGoesShrinksAndFadesBeforeTheEnd() {
        assertEquals(1f, vehiclePopOutOpacity(0f), 1e-6f)
        assertEquals(1f, vehiclePopOutScale(0f), 1e-6f)
        assertEquals(0f, vehiclePopOutOpacity(0.6f), 1e-6f)
        assertEquals(VEHICLE_POP_TO_SCALE, vehiclePopOutScale(1f), 1e-6f)
        // Monotonic: it never comes back while it goes.
        val opacities = (0..100).map { vehiclePopOutOpacity(it / 100f) }
        assertTrue(opacities.zipWithNext().all { (a, b) -> b <= a })
    }

    @Test
    fun aLeaveFallsFromFullToNothing() {
        assertEquals(1f, vehicleLeaveOp(0f), 1e-6f)
        assertEquals(0f, vehicleLeaveOp(1f), 1e-6f)
        assertTrue(vehicleLeaveOp(0.5f) > 0.5f)
    }

    @Test
    fun anEmptiedListPopsOutItsLastVehiclesThenIsEmpty() {
        val leave = VehicleLeave<String>()
        val shown = listOf("a", "b")
        assertEquals(shown to 1f, leave.step(shown, null, 0L, 200L))
        val first = leave.step(emptyList(), shown, 10L, 200L)
        assertEquals(shown, first.first)
        assertTrue(leave.active)
        val middle = leave.step(emptyList(), emptyList(), 110L, 200L)
        assertEquals(shown, middle.first)
        assertTrue(middle.second < 1f && middle.second > 0f)
        val done = leave.step(emptyList(), emptyList(), 300L, 200L)
        assertTrue(done.first.isEmpty())
        assertFalse(leave.active)
    }

    @Test
    fun withoutAnimationsOrAnythingShownTheListEmptiesAtOnce() {
        val leave = VehicleLeave<String>()
        assertTrue(leave.step(emptyList(), listOf("a"), 0L, 0L).first.isEmpty())
        assertTrue(leave.step(emptyList(), null, 0L, 200L).first.isEmpty())
        assertFalse(leave.active)
    }

    @Test
    fun vehiclesBackWhileTheyGoAreTakenAndTheCutIsTold() {
        val leave = VehicleLeave<String>()
        leave.step(emptyList(), listOf("a"), 0L, 200L)
        val back = listOf("a", "c")
        val result = leave.step(back, emptyList(), 100L, 200L)
        assertEquals(back to 1f, result)
        assertTrue(leave.cutAt < 1f)
        assertFalse(leave.active)
        leave.step(back, back, 130L, 200L)
        assertEquals(1f, leave.cutAt, 1e-6f)
    }

    @Test
    fun theSideThatGoesIsBackAtFullStrengthWhenThePopEnds() {
        // Mid-pop it is faded and shrunk ...
        val (midOpacity, midScale) = vehiclePopOutSide(0.5f)
        assertTrue(midOpacity < 1f && midScale < 1f)
        // ... at the end (out of its zoom range by then) at full strength, so that it does not stay
        // faded out when it comes back without a pop (animations off, battery saver, a cut-off pop).
        assertEquals(1f to 1f, vehiclePopOutSide(1f))
    }

    @Test
    fun vehiclesBackFromALeaveGoOnFromWhereTheLeaveWasCut() {
        val appear = 260f
        for (cut in listOf(0f, 0.2f, 0.5f, 0.9f, 1f)) {
            val now = 10_000L
            val born = vehicleBornFor(now, cut, appear)
            // The same easing as appearShare in MapLayers.kt.
            val t = ((now - born) / appear).coerceIn(0f, 1f)
            val share = 1f - (1f - t) * (1f - t)
            assertEquals(cut, share, 0.01f)
        }
        // Without animations it is just now.
        assertEquals(5L, vehicleBornFor(5L, 0.5f, 0f))
    }
}
