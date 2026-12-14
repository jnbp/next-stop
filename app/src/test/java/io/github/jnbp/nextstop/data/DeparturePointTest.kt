package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Where the next ride leaves from for the estimate where to board by the points of the
 * stations: a bus or tram from its own stop position where it is known, as the estimate by
 * the platform already does; the source's point of the stop otherwise. Made-up places.
 */
class DeparturePointTest {
    private val time = OffsetDateTime.parse("2026-01-05T10:00:00+01:00")
    private val station = 52.40 to 13.30
    private val spot = BoardingGeometry.moved(station, north = 150.0, east = 0.0)

    private fun ride(product: String, from: Stop?, spot: WalkTarget? = null, path: List<Pair<Double, Double>> = emptyList()) = Leg(
        line = "X1", product = product, walking = false, from = "Hub", to = "Far",
        departure = time, plannedDeparture = time, arrival = time.plusMinutes(5), plannedArrival = time.plusMinutes(5),
        departurePlatform = "12", arrivalPlatform = null, direction = null, cancelled = false,
        path = path, fromPlace = from, boardingSpot = spot,
    )

    private val spotTarget = WalkTarget(WalkTargetKind.StopPosition, "12", spot.first, spot.second)
    private val stationStop = Stop("900990002", "Hub", station.first, station.second, null)

    @Test
    fun aTramLeavesFromItsOwnStopPosition() {
        // The source names the whole station for the tram, the same point the train arrives at.
        assertEquals(spot, departurePointOf(ride("tram", stationStop, spotTarget)))
        assertEquals(spot, departurePointOf(ride("bus", stationStop, spotTarget)))
    }

    @Test
    fun aStopPositionAloneIsEnough() {
        // No point from the source at all: the stop position still gives the way.
        val found = departurePointOf(ride("tram", Stop("x", "Hub", null, null, null), spotTarget))
        assertNotNull(found)
        assertEquals(spot, found)
    }

    @Test
    fun withoutStopPositionTheSourcePointCounts() {
        assertEquals(station, departurePointOf(ride("tram", stationStop)))
        val start = 52.41 to 13.31
        assertEquals(start, departurePointOf(ride("tram", null, path = listOf(start, 52.42 to 13.32))))
        assertNull(departurePointOf(ride("tram", null)))
    }

    @Test
    fun aTrainLeavesFromTheSourcePoint() {
        // A stop position is a thing of buses and trams; for a train the platform's point stays.
        assertEquals(station, departurePointOf(ride("suburban", stationStop, spotTarget)))
    }

    @Test
    fun theStopPositionGivesTheEstimateTheSamePointAloneDoesNot() {
        // From 400 m to the west, the train arrives at the station point; the tram leaves 150 m to its left.
        val previous = BoardingGeometry.moved(station, north = 0.0, east = -400.0)
        val same = BoardingGeometry.estimate(previous, station, departurePointOf(ride("tram", stationStop))!!, "suburban")
        assertNull(same.estimate)
        val bySpot = BoardingGeometry.estimate(previous, station, departurePointOf(ride("tram", stationStop, spotTarget))!!, "suburban")
        assertNotNull(bySpot.estimate)
    }
}
