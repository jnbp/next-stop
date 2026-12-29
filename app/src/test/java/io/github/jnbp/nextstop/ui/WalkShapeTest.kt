package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.StationWalkWay
import io.github.jnbp.nextstop.data.Stop
import io.github.jnbp.nextstop.data.WalkSegmentKind
import io.github.jnbp.nextstop.data.WalkTarget
import io.github.jnbp.nextstop.data.WalkTargetKind
import java.io.File
import java.time.OffsetDateTime
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv147: one walk, one way on every map. The small map of a change through a station drew its
 * measured way ("Gl. 5", stairs, passage); the big map opened from it got the foot router's
 * way and the followed trip a straight link. Now every map takes the way from WalkShape.kt.
 * Made-up stops and points; the measured way and the foot router are stand-ins.
 */
class WalkShapeTest {
    private val start: OffsetDateTime = OffsetDateTime.parse("2026-01-01T12:00:00+01:00")

    // A subway platform and, some 120 m away, a suburban platform of the same station.
    private val subwayEnd = 52.50000 to 13.33000
    private val suburbanStart = 52.50080 to 13.33120
    private val measured = StationWalkWay(
        points = listOf(subwayEnd, 52.50010 to 13.33040, 52.50060 to 13.33060, suburbanStart),
        kinds = listOf(WalkSegmentKind.Steps, WalkSegmentKind.Corridor, WalkSegmentKind.Steps),
        fromRef = "2",
        toRef = "5",
    )

    private fun stop(id: String, point: Pair<Double, Double>) = Stop(id, "Musterbahnhof", point.first, point.second, null)

    private fun ride(
        line: String,
        product: String,
        from: Stop,
        to: Stop,
        leaves: Long,
        arrives: Long,
        path: List<Pair<Double, Double>>,
        boarding: WalkTarget? = null,
        alighting: WalkTarget? = null,
    ) = Leg(
        line, product, false, from.name, to.name,
        start.plusMinutes(leaves), start.plusMinutes(leaves), start.plusMinutes(arrives), start.plusMinutes(arrives),
        null, null, null, false,
        path = path, fromPlace = from, toPlace = to, boardingSpot = boarding, alightingSpot = alighting,
    )

    private val subway = ride(
        "U9", "subway", stop("far-u", 52.49000 to 13.33000), stop("station-u", subwayEnd), 0, 10,
        listOf(52.49000 to 13.33000, subwayEnd),
    )
    private val suburban = ride(
        "S3", "suburban", stop("station-s", suburbanStart), stop("far-s", 52.52000 to 13.40000), 12, 30,
        listOf(suburbanStart, 52.52000 to 13.40000),
    )

    private fun standIns(station: StationWalkWay?) {
        WalkWaySources.stationWay = { a, n -> if (a === subway && n === suburban) station else null }
        WalkWaySources.footWay = { a, b -> listOf(a, b) }
        WalkWaySources.footPath = { it.path }
        WalkWaySources.straightBetween = { _, _ -> true }
        WalkWaySources.straightWalk = { true }
    }

    @After
    fun reset() = WalkWaySources.reset()

    @Test
    fun theBigMapOfAChangeTakesTheMeasuredWayItsSmallMapShows() {
        standIns(measured)
        val small = stationChangeWay(subway, suburban)
        assertNotNull(small)
        assertEquals(measured.points, small!!.path)
        // "Open the big map" of that change: the same way, not the foot router's straight one.
        val opened = changeFocusWalk(subway, suburban)
        assertNotNull(opened)
        assertEquals(measured.points, opened!!.path)
        // The big map works the way out again from the walk it was given: the same as the small map.
        val big = focusedWalkWay(opened, listOf(subway, suburban))
        assertEquals(small, big)
        val smallShape = walkShapeOf(small)
        val bigShape = walkShapeOf(big)
        assertEquals(smallShape, bigShape)
        // The platforms at its ends are labelled on both, as tracks, each in its ride's colour.
        assertEquals(WalkEndLabel.Track("2"), bigShape.startLabel)
        assertEquals(WalkEndLabel.Track("5"), bigShape.targetLabel)
        assertTrue(bigShape.startRide === subway && bigShape.targetRide === suburban)
        assertEquals(measured.kinds, bigShape.segments)
    }

    @Test
    fun withoutAMeasuredWayBothTakeTheFootRoutersWay() {
        standIns(null)
        val small = stationChangeWay(subway, suburban)!!
        assertEquals(listOf(subwayEnd, suburbanStart), small.path)
        assertTrue(small.straight)
        assertEquals(small, focusedWalkWay(changeFocusWalk(subway, suburban)!!, listOf(subway, suburban)))
    }

    @Test
    fun theWalkLegOfAChangeIsTheSameOnBothMaps() {
        standIns(measured)
        val walk = Leg(
            null, "", true, subway.to, suburban.from, subway.arrival, null, suburban.departure, null, null, null, null, false,
            path = listOf(subwayEnd, suburbanStart), fromPlace = subway.toPlace, toPlace = suburban.fromPlace,
        )
        val legs = listOf(subway, walk, suburban)
        // As the small map of the change draws the walk (ChangeMapOf → WalkMap with the rides around it).
        val small = legWalkWay(walk, subway to suburban)
        assertEquals(measured.points, small.path)
        val big = focusedWalkWay(walk, legs)
        assertEquals(small, big)
        assertEquals(walkShapeOf(small), walkShapeOf(big))
    }

    @Test
    fun aChangeBetweenTwoStopPositionsIsTheSameOnBothMaps() {
        standIns(null)
        val a = 52.50000 to 13.30000
        val b = 52.50070 to 13.30090
        val bus = ride(
            "100", "bus", stop("far-1", 52.49 to 13.30), stop("stop-1", a), 0, 10, listOf(52.49 to 13.30, a),
            alighting = WalkTarget(WalkTargetKind.StopPosition, "1", a.first, a.second),
        )
        val tram = ride(
            "M1", "tram", stop("stop-1", b), stop("far-2", 52.51 to 13.31), 12, 20, listOf(b, 52.51 to 13.31),
            boarding = WalkTarget(WalkTargetKind.StopPosition, "4", b.first, b.second),
        )
        val small = spotsWay(bus, tram)!!
        val big = focusedWalkWay(small.walk, listOf(bus, tram))
        assertEquals(small, big)
        val shape = walkShapeOf(big)
        assertEquals(WalkEndLabel.Text("1"), shape.startLabel)
        assertEquals(WalkEndLabel.Text("4"), shape.targetLabel)
        assertTrue(shape.targetIsPosition)
    }

    @Test
    fun theWayToAStopPositionIsTheSameOnBothMaps() {
        standIns(null)
        val own = 52.50000 to 13.30000
        val spot = 52.50030 to 13.30050
        val bus = ride(
            "100", "bus", stop("stop-1", 52.50020 to 13.30020), stop("far-1", 52.51 to 13.31), 5, 15, listOf(spot, 52.51 to 13.31),
            boarding = WalkTarget(WalkTargetKind.StopPosition, "7", spot.first, spot.second),
        )
        val small = boardingWay(bus, own)!!
        assertEquals(small, focusedWalkWay(small.walk, listOf(bus)))
    }

    // The guard: no map works out the way of a walk, its ends or its details on its own.
    @Test
    fun noMapWorksOutTheWayOfAWalkOnItsOwn() {
        val base = "src/main/java/io/github/jnbp/nextstop/ui"
        val dir = listOf(File(base), File("app/$base")).first { it.isDirectory }
        val offenders = ArrayList<String>()
        for (file in dir.walkTopDown().filter { it.isFile && it.name.endsWith(".kt") }) {
            if (file.name == "WalkShape.kt") continue
            val code = file.readLines().filterNot { it.trimStart().startsWith("//") || it.trimStart().startsWith("*") }.joinToString("\n")
            for (call in listOf("StationPaths.wayFor(", "walkDetails(", "spotWalk(", "fun changeFocusWalk(")) {
                if (code.contains(call)) offenders.add(file.name + ": " + call)
            }
            // The big map's walk in focus: its details, ends and labels from the way (FocusedWalkOverlay).
            if (file.name == "AppRoot.kt" && code.contains("WalkDetailsOverlay(")) offenders.add("AppRoot.kt: WalkDetailsOverlay( instead of FocusedWalkOverlay(")
        }
        assertEquals(emptyList<String>(), offenders)
    }

    @Test
    fun aChangeOnOnePlatformGoesStraightAcrossWithoutTheWayThroughTheStation() {
        standIns(measured)
        val arriving = subway.copy(arrivalPlatform = "5")
        val next = suburban.copy(departurePlatform = "4")
        WalkWaySources.stationWay = { _, _ -> measured }
        WalkWaySources.acrossPlatform = { a, n -> if (a === arriving && n === next) listOf(a.path.last(), n.path.first()) else null }
        val walk = Leg(
            null, "walking", true, "Musterbahnhof", "Musterbahnhof", start.plusMinutes(10), null, start.plusMinutes(12), null,
            null, null, null, false, path = measured.points,
        )
        val shape = walkShapeOf(legWalkWay(walk, arriving to next))
        assertTrue(shape.way.onePlatform)
        assertEquals(listOf(subwayEnd, suburbanStart), shape.points)
        // No escalator, lift or stairs is named, and it is no "straight line" for want of a way.
        assertTrue(shape.details.isEmpty)
        assertTrue(shape.wayParts.isEmpty())
        assertEquals(false, shape.way.straight)
        assertEquals(WalkEndLabel.Track("5"), shape.startLabel)
        assertEquals(WalkEndLabel.Track("4"), shape.targetLabel)
        // Any other change keeps the measured way.
        assertEquals(measured.points, legWalkWay(walk, arriving to next.copy(departurePlatform = "7")).path)
    }
}
