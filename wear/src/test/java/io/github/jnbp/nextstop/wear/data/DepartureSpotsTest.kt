package io.github.jnbp.nextstop.wear.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DepartureSpotsTest {
    private val stop = Place("900100003", "S+U Alexanderplatz", 52.5219, 13.4115)
    private val bus = Departure("M48", "bus", "Zehlendorf", 0L, 0, "Pos. 4", false)

    @Test
    fun theExactSpotWinsOverTheStop() {
        val exact = departureSpot(bus.copy(spot = 52.5225 to 13.4120), stop)!!
        assertTrue(exact.exact)
        assertEquals(52.5225 to 13.4120, exact.point)
        val asked = departureSpot(bus, stop, asked = 52.523 to 13.413)!!
        assertTrue(asked.exact)
        val plain = departureSpot(bus, stop)!!
        assertFalse(plain.exact)
        assertEquals(52.5219 to 13.4115, plain.point)
        assertNull(departureSpot(bus, Place("x", "Nowhere", null, null)))
    }

    @Test
    fun theUserNearByIsFramedWithTheWay() {
        val spot = 52.5219 to 13.4115
        val near = spotFrame(spot, 52.5250 to 13.4150)
        assertTrue(near.withUser)
        assertEquals(52.5250, near.map.fromLatitude, 0.0)
        val far = spotFrame(spot, 48.137 to 11.575)
        assertFalse(far.withUser)
        assertEquals(spot.first, far.map.fromLatitude, 0.0)
        assertFalse(spotFrame(spot, null).withUser)
    }

    @Test
    fun metresAreRoughlyRight() {
        assertEquals(111.3, spotMetres(52.0 to 13.0, 52.001 to 13.0), 0.5)
        assertEquals(68.5, spotMetres(52.0 to 13.0, 52.0 to 13.001), 0.5)
    }
}
