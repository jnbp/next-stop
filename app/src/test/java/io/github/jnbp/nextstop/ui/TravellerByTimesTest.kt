package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.Leg
import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Without a device position the map puts the traveller where the step's times and the drawn vehicle say. */
class TravellerByTimesTest {
    private fun at(clock: String): OffsetDateTime = OffsetDateTime.parse("2026-01-01T${clock}:00+01:00")

    // A made-up ride due north along a straight way of 0.4 degrees, then a short walk.
    private val way = listOf(50.0 to 13.0, 50.2 to 13.0, 50.4 to 13.0)
    private val ride = Leg("RE 1", "regional", false, "Example A", "Example B", at("10:00"), at("10:00"), at("10:40"), at("10:40"),
        null, null, null, false, realtime = true, path = way, tripId = "re1")
    private val walk = Leg(null, "walk", true, "Example B", "Example C", at("10:40"), at("10:40"), at("10:50"), at("10:50"),
        null, null, null, false, path = listOf(50.4 to 13.0, 50.41 to 13.0))
    private val journey = Journey(listOf(ride, walk))

    @Test
    fun inTheVehicleWhereItsBadgeIsDrawn() {
        // The badge (by the live times of the run) is still well before the end although the
        // even pace by the leg's times would have the traveller near it: the vehicle wins.
        val badge = 50.1 to 13.0
        assertEquals(badge, travellerByTimes(journey, at("10:36")) { id -> if (id == "re1") badge else null })
    }

    @Test
    fun withoutTheVehicleAtAnEvenPaceByTheShownTimes() {
        val spot = travellerByTimes(journey, at("10:20"))!!
        assertEquals(50.2, spot.first, 1e-6)
        assertEquals(13.0, spot.second, 1e-6)
    }

    @Test
    fun beforeTheRideAtItsStartAndAfterTheTripAtTheEnd() {
        assertEquals(50.0 to 13.0, travellerByTimes(journey, at("09:50")))
        assertEquals(50.41 to 13.0, travellerByTimes(journey, at("11:00")))
    }

    @Test
    fun onFootTheVehicleIsNotAsked() {
        val spot = travellerByTimes(journey, at("10:45")) { 0.0 to 0.0 }!!
        assertEquals(50.405, spot.first, 1e-6)
    }

    @Test
    fun theRideByTimesOnlyWithoutAPosition() {
        assertEquals("re1", rideByTimes(journey, at("10:20"), ownKnown = false))
        assertNull(rideByTimes(journey, at("10:20"), ownKnown = true))
        assertNull(rideByTimes(journey, at("10:45"), ownKnown = false))
    }
}
