package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.tan

/**
 * rv165 (a bus tapped on the map, its course opened: the bus itself could not be seen). The
 * camera frames the vehicle and its next stops between the header and the sheet, and keeps the
 * band at the edges free where the arrows to the ends of the line stand.
 */
class CourseFollowRoomTest {
    private val density = 2.625
    // A phone 412 × 915 dp: the header ends at 122 dp, the sheet rests from 468 dp down.
    private val widthPx = (412 * density).toFloat()
    private val heightPx = (915 * density).toFloat()
    private val headerPx = (122 * density).toFloat()
    private val sheetPx = (468 * density).toFloat()

    // A line running south-east through public places (a neutral fixture), one stop every 400 m or so.
    private val stops: List<Pair<Double, Double>?> = (0 until 16).map { (52.470 - it * 0.0030) to (13.300 + it * 0.0035) }

    private fun mercY(latitude: Double): Double {
        val rad = Math.toRadians(latitude)
        return (1.0 - ln(tan(PI / 4.0 + rad / 2.0)) / PI) / 2.0
    }

    private fun mercX(longitude: Double) = (longitude + 180.0) / 360.0

    /** Where [point] stands on the screen (dp) under [view] on a map [width] × [height] dp. */
    private fun screen(point: Pair<Double, Double>, view: CourseView, width: Double, height: Double): Pair<Double, Double> {
        val world = 512.0 * 2.0.pow(view.zoom)
        val x = width / 2.0 + (mercX(point.second) - mercX(view.longitude)) * world
        val y = height / 2.0 + (mercY(point.first) - mercY(view.latitude)) * world
        return x to y
    }

    @Test
    fun theRoomLeavesTheHeaderTheSheetAndTheBandOfTheArrows() {
        val room = followRoom(widthPx, heightPx, headerPx, sheetPx, Float.NaN, density, margin = 24.0)!!
        assertEquals(122.0 + 24.0 + EDGE_POINTER_ROOM_DP, room[1], 1e-6)
        assertEquals(915.0 - 468.0 + 24.0 + EDGE_POINTER_ROOM_DP, room[3], 1e-6)
        assertEquals(24.0, room[0], 1e-6)
        assertEquals(412.0, room[4], 1e-3)
        assertEquals(915.0, room[5], 1e-3)
    }

    @Test
    fun theSheetWhereItRestsDecides() {
        val low = followRoom(widthPx, heightPx, headerPx, (700 * density).toFloat(), Float.NaN, density, 24.0)!!
        val high = followRoom(widthPx, heightPx, headerPx, (400 * density).toFloat(), Float.NaN, density, 24.0)!!
        assertTrue(high[3] > low[3])
        // A side panel keeps the frame to its right.
        val panel = followRoom(widthPx, heightPx, headerPx, sheetPx, (300 * density).toFloat(), density, 24.0)!!
        assertEquals(324.0, panel[0], 1e-6)
    }

    @Test
    fun unmeasuredNoRoom() {
        assertNull(followRoom(Float.NaN, heightPx, headerPx, sheetPx, Float.NaN, density, 24.0))
        // Unknown covers: the old defaults plus the band.
        val room = followRoom(widthPx, heightPx, Float.NaN, Float.NaN, Float.NaN, density, 24.0)!!
        assertEquals(130.0 + EDGE_POINTER_ROOM_DP, room[1], 1e-6)
        assertEquals(360.0 + EDGE_POINTER_ROOM_DP, room[3], 1e-6)
    }

    @Test
    fun theVehicleAndItsNextStopsStandBetweenTheArrowsAndTheSheet() {
        val vehicle = 52.4655 to 13.3053 // just after the second stop
        val ahead = aheadFrame(stops, 1.5f, vehicle)
        val room = followRoom(widthPx, heightPx, headerPx, sheetPx, Float.NaN, density, 24.0)!!
        val view = courseView(ahead, room[4], room[5], room[0], room[1], room[2], room[3], 16.0)
        assertNotNull(view)
        val headerDp = 122.0
        val sheetDp = 468.0
        for (point in ahead) {
            val (x, y) = screen(point, view!!, room[4], room[5])
            assertTrue("x $x", x >= 0.0 && x <= 412.0)
            assertTrue("y $y below the header and its arrows", y >= headerDp + EDGE_POINTER_ROOM_DP - 1e-6)
            assertTrue("y $y above the sheet", y <= sheetDp + 1e-6)
        }
        // The vehicle itself clear of the band where the arrow to the start of the line stands.
        val (_, vehicleY) = screen(vehicle, view!!, room[4], room[5])
        assertTrue(vehicleY >= headerDp + 24.0 + EDGE_POINTER_ROOM_DP - 1.0)
    }

    @Test
    fun withoutTheBandTheVehicleSatUnderTheArrow() {
        // The frame as before rv165: the vehicle 24 dp below the header, where the arrow and the
        // name of the start of the line (8 dp from the edge, ~32 dp tall) are drawn.
        val vehicle = 52.4655 to 13.3053
        val ahead = aheadFrame(stops, 1.5f, vehicle)
        val room = followRoom(widthPx, heightPx, headerPx, sheetPx, Float.NaN, density, 24.0, pointerRoom = 0.0)!!
        val view = courseView(ahead, room[4], room[5], room[0], room[1], room[2], room[3], 16.0)!!
        val (_, vehicleY) = screen(vehicle, view, room[4], room[5])
        assertTrue(vehicleY < 122.0 + 8.0 + 40.0)
    }

    @Test
    fun aBoxCoversAPointWithItsPad() {
        assertTrue(boxCovers(10f, 10f, 50f, 30f, 52f, 20f, pad = 4f))
        assertFalse(boxCovers(10f, 10f, 50f, 30f, 60f, 20f, pad = 4f))
        assertFalse(boxCovers(10f, 10f, 50f, 30f, Float.NaN, 20f, pad = 4f))
    }
}
