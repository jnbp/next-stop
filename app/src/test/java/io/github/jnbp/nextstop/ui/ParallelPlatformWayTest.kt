package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.BoardingGeometry
import io.github.jnbp.nextstop.data.OsmPlatform
import io.github.jnbp.nextstop.data.StationWalkWay
import io.github.jnbp.nextstop.data.WalkSegmentKind.Escalator
import io.github.jnbp.nextstop.data.WalkSegmentKind.Corridor
import io.github.jnbp.nextstop.data.WalkSegmentKind.Platform
import io.github.jnbp.nextstop.data.WalkSegmentKind.Steps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r40board2: a change between platforms side by side, where the way between them is not the
 * nearest point of the other platform but the stairs, escalator or lift of the station. The
 * platforms and the ways of the changes as in osm-berlin.json and transfer-paths-berlin.json
 * (© OpenStreetMap contributors, ODbL 1.0).
 */
class ParallelPlatformWayTest {
    // S Südkreuz: the platform of the S2 ("1;2") and the regional platform "3;4" beside it.
    private val suedkreuzS2 = OsmPlatform(52.475473 to 13.364793, 52.476763 to 13.365528, "1;2", null, listOf("S2", "S25", "S26"))
    private val suedkreuzRegional = OsmPlatform(52.474417 to 13.364531, 52.477845 to 13.366497, "3;4", null, emptyList())

    // The way from "1;2" to "3;4": up the escalator at 1;2, along the passage, down to 3;4.
    private val suedkreuzWay = StationWalkWay(
        listOf(
            52.475831 to 13.365032, 52.476019 to 13.365143, 52.476072 to 13.365175, 52.475929 to 13.365265,
            52.475905 to 13.365383, 52.475926 to 13.365395, 52.476115 to 13.365504,
        ),
        listOf(Escalator, Corridor, Corridor, Corridor, Corridor, Escalator),
    )

    // Ostkreuz: the regional platform "Ro" and the stairs from it to the platforms "D" and "Rn1".
    private val ostkreuzRo = OsmPlatform(52.502465 to 13.469569, 52.503753 to 13.470127, "Ro", null, emptyList())
    private val ostkreuzWayRoToD = StationWalkWay(listOf(52.503216 to 13.469915, 52.503246 to 13.469752), listOf(Steps))
    private val ostkreuzWayRoToRn1 = StationWalkWay(listOf(52.503529 to 13.469928, 52.503508 to 13.470059), listOf(Steps))

    // Points on the ways in, as the stops before: Priesterweg south of Südkreuz; east of Ostkreuz.
    private val priesterweg = 52.4594 to 13.3561
    private val fromNorth = BoardingGeometry.moved(52.4767 to 13.3655, north = 3000.0, east = 1700.0)
    private val fromSouthOstkreuz = BoardingGeometry.moved(52.5025 to 13.4695, north = -3000.0, east = -1300.0)

    private fun part(platform: OsmPlatform, previous: Pair<Double, Double>, exit: Pair<Double, Double>, product: String) =
        BoardingGeometry.platformEstimate(platform.a, platform.b, previous, exit, product)

    /**
     * A way that runs along its platform to the stairs and back up over it (an end spike, which
     * the small map cuts, see withoutEndSpikes): it leaves the platform at the foot of the
     * stairs, not at the pin of the platform. The hint reads the way as the file has it.
     */
    @Test
    fun theSpikeOfTheMapDoesNotMoveWhereTheWayLeaves() {
        val pin = 52.47 to 13.36
        val foot = BoardingGeometry.moved(pin, north = 40.0, east = 0.0)
        val back = BoardingGeometry.moved(pin, north = 3.0, east = 2.0)
        val on = BoardingGeometry.moved(pin, north = 3.0, east = 60.0)
        val platform = OsmPlatform(BoardingGeometry.moved(pin, north = -80.0, east = 0.0), BoardingGeometry.moved(pin, north = 80.0, east = 0.0), "1", null, emptyList())
        val way = StationWalkWay(listOf(pin, foot, back, on), listOf(Platform, Steps, Corridor))
        assertEquals(foot, platformLeavePoint(way, listOf(platform)))
        // The map's way of it starts at the pin with the stairs: that would say the pin.
        val cut = io.github.jnbp.nextstop.data.withoutEndSpikes(way)
        assertEquals(pin, platformLeavePoint(cut, listOf(platform)))
    }

    @Test
    fun theWayLeavesWhereItsEscalatorStarts() {
        val leave = platformLeavePoint(suedkreuzWay, listOf(suedkreuzS2))
        assertEquals(52.475831 to 13.365032, leave)
    }

    @Test
    fun theS2ByTheEscalatorAtSuedkreuz() {
        val leave = platformLeavePoint(suedkreuzWay, listOf(suedkreuzS2))!!
        // The escalator lies a little south of the middle of the platform: the middle of the
        // train from either side (before, platforms side by side gave no hint at all).
        assertEquals(1, part(suedkreuzS2, priesterweg, leave, "suburban").estimate?.part)
        assertEquals(1, part(suedkreuzS2, fromNorth, leave, "suburban").estimate?.part)
    }

    @Test
    fun aStretchAlongThePlatformComesFirst() {
        // Along the platform first, then the stairs: where the stairs begin.
        val way = StationWalkWay(
            listOf(52.475500 to 13.364810, 52.476200 to 13.365210, 52.476250 to 13.365300),
            listOf(Platform, Steps),
        )
        assertEquals(52.476200 to 13.365210, platformLeavePoint(way, listOf(suedkreuzS2)))
    }

    @Test
    fun aWayThatStartsOffThePlatformsTellsNothing() {
        // The way of "3;4" offered for the S2's platform: its start lies on neither.
        val elsewhere = StationWalkWay(listOf(52.4790 to 13.3700, 52.4795 to 13.3705), listOf(Steps))
        assertNull(platformLeavePoint(elsewhere, listOf(suedkreuzS2, suedkreuzRegional)))
        assertNull(platformLeavePoint(StationWalkWay(emptyList(), emptyList()), listOf(suedkreuzS2)))
    }

    @Test
    fun aRegionalTrainAtOstkreuzByTheStairs() {
        // The stairs about 25 m from the north end of "Ro": a train from the south stops with its
        // front there; railcar and long train alike have them by their middle third.
        val nearEnd = platformLeavePoint(ostkreuzWayRoToRn1, listOf(ostkreuzRo))!!
        assertEquals(1, part(ostkreuzRo, fromSouthOstkreuz, nearEnd, "regional").estimate?.part)
        // The stairs further in: a railcar and a long train lean to other thirds, so no hint.
        val further = platformLeavePoint(ostkreuzWayRoToD, listOf(ostkreuzRo))!!
        val decision = part(ostkreuzRo, fromSouthOstkreuz, further, "regional")
        assertNull(decision.estimate)
        assertTrue(decision.unclear)
    }

    @Test
    fun withoutAWayItStaysSilent() {
        val saved = BoardingWays.lookup
        try {
            BoardingWays.lookup = { _, _ -> null }
            assertNull(BoardingWays.lookup(dummy(), dummy()))
        } finally {
            BoardingWays.lookup = saved
        }
    }

    private fun dummy() = io.github.jnbp.nextstop.data.Leg(
        line = "S1", product = "suburban", walking = false, from = "A", to = "B",
        departure = java.time.OffsetDateTime.parse("2026-11-21T12:00:00+01:00"), plannedDeparture = null,
        arrival = java.time.OffsetDateTime.parse("2026-11-21T12:05:00+01:00"), plannedArrival = null,
        departurePlatform = null, arrivalPlatform = null, direction = null, cancelled = false,
    )
}
