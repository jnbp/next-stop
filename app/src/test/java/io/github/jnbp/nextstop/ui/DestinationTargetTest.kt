package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.BoardingGeometry
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.PlaceKind
import io.github.jnbp.nextstop.data.Stop
import io.github.jnbp.nextstop.data.Stopover
import io.github.jnbp.nextstop.data.WalkTarget
import io.github.jnbp.nextstop.data.WalkTargetKind
import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r40board: the hint where to board the last ride before a final walk to a place. S Baumschulenweg
 * has no mapped entrance in osm-berlin.json (© OpenStreetMap contributors, ODbL 1.0), like many
 * S-Bahn and regional stations: the walk there leaves by no known exit, and the place itself was
 * the target. A place more than 600 m away (BoardingGeometry.MAX_GAP) then gave no hint at all.
 */
class DestinationTargetTest {
    private val time = OffsetDateTime.parse("2026-11-21T12:00:00+01:00")
    private val plaenterwald = Stop("900191002", "S Plänterwald", 52.478589, 13.47324, null)
    private val baumschulenweg = Stop("900191001", "S Baumschulenweg", 52.4674, 13.489862, null)

    private fun ride() = Leg(
        line = "S9", product = "suburban", walking = false, from = plaenterwald.name, to = baumschulenweg.name,
        departure = time, plannedDeparture = time, arrival = time.plusMinutes(2), plannedArrival = time.plusMinutes(2),
        departurePlatform = null, arrivalPlatform = null, direction = null, cancelled = false,
        fromPlace = plaenterwald, toPlace = baumschulenweg, tripId = "s9",
        stopovers = listOf(Stopover(plaenterwald.name, time, time, plaenterwald), Stopover(baumschulenweg.name, time, time, baumschulenweg)),
    )

    private fun walk(end: Pair<Double, Double>, path: List<Pair<Double, Double>>? = null, exit: WalkTarget? = null) = Leg(
        line = null, product = "walking", walking = true, from = baumschulenweg.name, to = "Address",
        departure = time.plusMinutes(2), plannedDeparture = null, arrival = time.plusMinutes(12), plannedArrival = null,
        departurePlatform = null, arrivalPlatform = null, direction = null, cancelled = false,
        path = path ?: listOf(baumschulenweg.position!!, end), fromPlace = baumschulenweg,
        toPlace = Stop("address:x", "Address", end.first, end.second, null, kind = PlaceKind.Address), walkExit = exit,
    )

    // The direction the S9 runs in from Plänterwald: south-east.
    private val ahead = BoardingGeometry.moved(baumschulenweg.position!!, north = -560.0, east = 560.0)
    private val behind = BoardingGeometry.moved(baumschulenweg.position!!, north = 560.0, east = -560.0)

    @Test
    fun farPlaceAheadGivesTheFront() {
        // About 790 m away: before, "departure too far" and no hint on phone and watch alike.
        assertTrue(BoardingGeometry.distance(baumschulenweg.position!!, ahead) > BoardingGeometry.MAX_GAP)
        assertNull(BoardingGeometry.estimate(plaenterwald.position!!, baumschulenweg.position!!, ahead, "suburban").estimate)
        val found = destinationPositionOf(Journey(legs = listOf(ride(), walk(ahead))))
        assertNotNull(found)
        assertEquals(2, found!!.second.part)
        assertTrue(found.second.estimated)
    }

    @Test
    fun farPlaceBehindGivesTheRear() {
        assertEquals(0, destinationPositionOf(Journey(legs = listOf(ride(), walk(behind))))?.second?.part)
    }

    @Test
    fun walkWithoutAWayGoesByTheStraightLine() {
        // A provider that sends no way for a walk: from its start toward the place.
        assertEquals(2, destinationPositionOf(Journey(legs = listOf(ride(), walk(ahead, path = emptyList()))))?.second?.part)
    }

    @Test
    fun theFirstStretchOfTheWayDecides() {
        // The way leaves toward the rear first and only then turns toward a place ahead: the
        // direction it leaves the station in counts.
        val back = BoardingGeometry.moved(baumschulenweg.position!!, north = 250.0, east = -250.0)
        val path = listOf(baumschulenweg.position!!, back, BoardingGeometry.moved(back, north = -1200.0, east = 1200.0))
        val target = destinationTarget(walk(ahead, path = path))!!
        assertTrue(BoardingGeometry.distance(target, back) < BoardingGeometry.distance(target, ahead))
        assertEquals(0, destinationPositionOf(Journey(legs = listOf(ride(), walk(ahead, path = path))))?.second?.part)
    }

    @Test
    fun theExitWinsWhereOneIsKnown() {
        val exit = WalkTarget(WalkTargetKind.Entrance, "A", behind.first, behind.second)
        assertEquals(behind, destinationTarget(walk(ahead, exit = exit)))
    }

    @Test
    fun aShortWalkEndsAtThePlace() {
        val near = BoardingGeometry.moved(baumschulenweg.position!!, north = -80.0, east = 80.0)
        assertEquals(near, destinationTarget(walk(near)))
    }

    @Test
    fun pointAlongMeasuresTheWay() {
        val start = baumschulenweg.position!!
        val corner = BoardingGeometry.moved(start, north = 100.0, east = 0.0)
        val end = BoardingGeometry.moved(corner, north = 0.0, east = 300.0)
        val point = pointAlong(listOf(start, corner, end), 200.0)
        assertEquals(100.0, BoardingGeometry.distance(corner, point), 1.0)
        assertEquals(end, pointAlong(listOf(start, corner, end), 5_000.0))
    }

    @Test
    fun aJourneyToAStationGetsNone() {
        val toStop = walk(ahead).let { it.copy(toPlace = it.toPlace!!.copy(kind = PlaceKind.Stop)) }
        assertNull(destinationPositionOf(Journey(legs = listOf(ride(), toStop))))
    }
}
