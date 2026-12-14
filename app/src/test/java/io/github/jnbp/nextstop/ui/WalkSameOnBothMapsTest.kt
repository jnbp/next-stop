package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.PathJoin
import io.github.jnbp.nextstop.data.Stop
import io.github.jnbp.nextstop.data.WalkTarget
import io.github.jnbp.nextstop.data.WalkTargetKind
import io.github.jnbp.nextstop.data.rideToWalkEnd
import java.io.File
import java.time.OffsetDateTime
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv166: the big map draws the walk of a change exactly as its small map does, with no dotted
 * link from a platform pin to a ride (seen 14.12.: a change between two platforms of a main
 * station and between U-Bahn and S-Bahn each had one or two more pieces on the big map): the
 * rides are led to the pins instead. Made-up points.
 */
class WalkSameOnBothMapsTest {
    private val start: OffsetDateTime = OffsetDateTime.parse("2026-01-01T12:00:00+01:00")

    @After
    fun reset() = WalkWaySources.reset()

    // A track that passes about 40 m east of a platform pin.
    private val pin = 52.50000 to 13.40000
    private val track = listOf(52.49800 to 13.40060, 52.50000 to 13.40060, 52.50200 to 13.40060)

    @Test
    fun anArrivingRideIsCutBesideThePinAndLedOnToIt() {
        val led = rideToWalkEnd(track, pin, arriving = true)
        assertEquals(pin, led.last())
        assertEquals(track.first(), led.first())
        // Cut where it passes the pin: the stretch beyond it is not drawn.
        assertFalse(led.contains(track.last()))
    }

    @Test
    fun aBoardedRideStartsAtThePin() {
        val led = rideToWalkEnd(track, pin, arriving = false)
        assertEquals(pin, led.first())
        assertEquals(track.last(), led.last())
        assertFalse(led.contains(track.first()))
    }

    @Test
    fun aRideFarFromThePinStaysAsItIs() {
        val far = listOf(52.49800 to 13.41000, 52.50200 to 13.41000)
        assertEquals(far, rideToWalkEnd(far, pin, arriving = true))
    }

    @Test
    fun aLinkToAnEndOfTheWalkIsCountedOthersAreNot() {
        val walk = listOf(pin, 52.50050 to 13.40020, 52.50100 to 13.40000)
        val link = listOf(pin, 52.49990 to 13.40060)
        val elsewhere = listOf(52.51000 to 13.41000, 52.51100 to 13.41000)
        assertEquals(1, walkEndLinks(listOf(link, elsewhere), walk))
        assertEquals(0, walkEndLinks(listOf(elsewhere), walk))
    }

    @Test
    fun theSameWayHashesTheSameAndAnotherNot() {
        val walk = listOf(pin, 52.50100 to 13.40000)
        assertEquals(walkPointsHash(walk), walkPointsHash(walk.map { it.first to it.second }))
        assertNotEquals(walkPointsHash(walk), walkPointsHash(walk + (52.502 to 13.4)))
    }

    private fun stop(id: String, point: Pair<Double, Double>) = Stop(id, "Musterplatz", point.first, point.second, null)

    @Test
    fun aBusChangeStartsAtThePositionLeftNotWhereTheBusWayEnds() {
        // The provider's way of the bus ends at the middle of the station, 80 m north of its positions.
        val middle = 52.50080 to 13.38000
        val left = 52.50000 to 13.38000
        val boarded = 52.50000 to 13.38100
        val arriving = Leg(
            "N1", "bus", false, "A", "Musterplatz", start, start, start.plusMinutes(10), start.plusMinutes(10), null, null, null, false,
            path = listOf(52.49000 to 13.37000, middle), fromPlace = stop("a", 52.49000 to 13.37000), toPlace = stop("m", middle),
            alightingSpot = WalkTarget(WalkTargetKind.StopPosition, "6", left.first, left.second),
        )
        val next = Leg(
            "N2", "bus", false, "Musterplatz", "B", start.plusMinutes(12), start.plusMinutes(12), start.plusMinutes(20), start.plusMinutes(20), null, null, null, false,
            path = listOf(boarded, 52.51000 to 13.39000), fromPlace = stop("m", middle), toPlace = stop("b", 52.51000 to 13.39000),
            boardingSpot = WalkTarget(WalkTargetKind.StopPosition, "5", boarded.first, boarded.second),
        )
        WalkWaySources.footWay = { a, b -> listOf(a, b) }
        WalkWaySources.straightBetween = { _, _ -> true }
        val way = spotsWay(arriving, next)!!
        assertEquals(left, way.points.first())
        assertEquals(boarded, way.points.last())
        assertTrue(PathJoin.meters(way.points.first(), middle) > SPOT_PATH_END_METERS)
    }

    private fun source(name: String) =
        File(listOf("src/main/java", "app/src/main/java").first { File(it).exists() }, "io/github/jnbp/nextstop/ui/$name").readText()

    @Test
    fun theBigMapDrawsTheWalkItselfWithoutLinks() {
        val app = source("AppRoot.kt")
        val focus = app.substring(app.indexOf("private fun focusRoutes("), app.indexOf("private fun extraWalkSegments("))
        // Its own points, as the small map; no joining to the rides.
        assertTrue(focus.contains("val points = way.points"))
        assertFalse(focus.contains("drawnWalkPoints"))
        val journey = app.substring(app.indexOf("private fun journeyRoutes("), app.indexOf("private fun busRoad("))
        assertFalse("ways through stations are drawn whole, the rides led to them", journey.contains("joinedStationWalk"))
        assertTrue(journey.contains("rideToWalkEnd"))
    }
}
