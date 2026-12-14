package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.ChangeMapKind
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.StationWalkWay
import io.github.jnbp.nextstop.data.Stop
import io.github.jnbp.nextstop.data.WalkSegmentKind
import io.github.jnbp.nextstop.data.joinedChangeWalk
import java.io.File
import java.time.OffsetDateTime
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv159: the big map of a change shows the very way its small map shows. On the device (a
 * change at Zoologischer Garten from the U9 on track 2 to the S9 on track 5, with a walk leg of
 * the provider between them) the small map drew the measured way through the station, while
 * the big map opened from it drew another dotted way, cut to where the ride ways end, and its
 * card spoke of a plain walk with other details. Now the opener hands its way over
 * (WalkWayHandoff), the big map draws exactly it (focusWay, drawnWalkPoints) and its card
 * takes its words from it. Made-up points around the station; the measured way is a stand-in.
 */
class WalkFocusHandoffTest {
    private val start: OffsetDateTime = OffsetDateTime.parse("2026-01-01T22:30:00+01:00")

    // Track 2 of the U9 lies half way along its drawn way; the way through the station starts there.
    private val u9Far = 52.49800 to 13.33300
    private val track2 = 52.50440 to 13.33440
    private val u9End = 52.50520 to 13.33470
    private val track5 = 52.50480 to 13.33050
    private val s9Start = 52.50560 to 13.33110
    private val s9Far = 52.51500 to 13.32000
    private val measured = StationWalkWay(
        points = listOf(track2, 52.50460 to 13.33380, 52.50490 to 13.33330, 52.50500 to 13.33200, track5),
        kinds = listOf(WalkSegmentKind.Steps, WalkSegmentKind.Corridor, WalkSegmentKind.Corridor, WalkSegmentKind.Steps),
        fromRef = "2",
        toRef = "5",
    )

    private fun stop(id: String, name: String, point: Pair<Double, Double>) = Stop(id, name, point.first, point.second, null)

    private val uStation = stop("u-zoo", "U Zoologischer Garten", track2)
    private val sStation = stop("su-zoo", "S+U Zoologischer Garten", track5)

    private fun ride(line: String, product: String, from: Stop, to: Stop, leaves: Long, arrives: Long, path: List<Pair<Double, Double>>, platform: String) = Leg(
        line, product, false, from.name, to.name,
        start.plusMinutes(leaves), start.plusMinutes(leaves), start.plusMinutes(arrives), start.plusMinutes(arrives),
        if (product == "suburban") platform else null, if (product == "subway") platform else null, null, false,
        path = path, fromPlace = from, toPlace = to,
    )

    private val u9 = ride("U9", "subway", stop("far-u", "Startplatz", u9Far), uStation, 0, 10, listOf(u9Far, track2, u9End), "2")
    private val s9 = ride("S9", "suburban", sStation, stop("far-s", "Zielplatz", s9Far), 17, 32, listOf(s9Start, s9Far), "5")

    // The provider's walk between them: 3 minutes along its own straight way.
    private val walk = Leg(
        null, "", true, u9.to, s9.from, u9.arrival, null, u9.arrival.plusMinutes(3), null, null, null, null, false,
        path = listOf(u9End, s9Start), fromPlace = uStation, toPlace = sStation,
    )

    private fun standIns() {
        // The measured way is known for the change between these rides only (by line and platforms, as StationPaths).
        WalkWaySources.stationWay = { a, n -> if (a.line == "U9" && n.line == "S9" && a.arrivalPlatform == "2") measured else null }
        WalkWaySources.footWay = { a, b -> listOf(a, b) }
        WalkWaySources.footPath = { it.path }
        WalkWaySources.straightBetween = { _, _ -> false }
        WalkWaySources.straightWalk = { false }
    }

    @After
    fun reset() {
        WalkWaySources.reset()
        WalkWayHandoff.clear()
    }

    // The journey as the big map was given it: another copy (live times came in, a second walk
    // leg of the provider stands between the rides), in which the rides around the walk are not found.
    private fun otherCopy(): Journey {
        val u = u9.copy(arrival = u9.arrival.plusMinutes(1), arrivalPlatform = null)
        val w = walk.copy(departure = walk.departure.plusMinutes(1), arrival = walk.arrival.plusMinutes(1))
        val stand = walk.copy(departure = w.arrival, arrival = w.arrival, path = listOf(s9Start, s9Start))
        return Journey(listOf(u, w, stand, s9))
    }

    @Test
    fun theBigMapTakesTheWayItsSmallMapHandedOver() {
        standIns()
        // The card of the change draws the walk's way between its rides (ChangeMapOf → WalkMap).
        val card = changeCardWay(ChangeMapKind.Walk, u9, s9, walk)
        assertNotNull(card)
        assertEquals(measured.points, card!!.path)
        var opened: Leg? = null
        openWalkWay(card, walk) { opened = it }
        assertTrue(opened === walk)
        val focus = WalkFocus(opened!!, otherCopy())
        val big = focusWay(focus)
        assertEquals(card.points, big.points)
        assertEquals(walkShapeOf(card).details, walkShapeOf(big).details)
        assertEquals(walkShapeOf(card).segments, walkShapeOf(big).segments)
        assertEquals(WalkEndLabel.Track("2"), walkShapeOf(big).startLabel)
        assertEquals(WalkEndLabel.Track("5"), walkShapeOf(big).targetLabel)
    }

    @Test
    fun withoutTheHandoverTheBigMapFoundAnotherWay() {
        standIns()
        // What the big map did before: the way worked out again from the journey it was given.
        val again = focusedWalkWay(walk, otherCopy().legs)
        assertNull(again.stationWay)
        assertNotEquals(measured.points, again.points)
        // And with nothing handed over, the walk in focus still falls back to that.
        assertNull(WalkFocus(walk, otherCopy()).way)
    }

    @Test
    fun theDrawnWayKeepsEveryPointOfTheMeasuredWay() {
        standIns()
        val way = legWalkWay(walk, u9 to s9)
        val drawn = drawnWalkPoints(way, u9.path, s9.path)
        // Track 2 lies on the U9's way: no link there; track 5 lies off the S9's way: a short link to it.
        assertEquals(way.points, drawn.take(way.points.size))
        assertEquals(way.points.size + 1, drawn.size)
        // Before, the way was joined to the ends of the ride ways and lost its start at track 2.
        val joined = joinedChangeWalk(way.points, u9.path.last(), s9.path.first())
        assertFalse(joined.contains(track2))
    }

    @Test
    fun theJourneysOwnDrawingOfTheWalkGivesWayToTheFocusedOne() {
        standIns()
        val way = legWalkWay(walk, u9 to s9)
        val copy = otherCopy()
        assertTrue(isFocusedWalk(way, walk))
        // The same walk in another copy of the journey, a minute later.
        assertTrue(isFocusedWalk(way, copy.legs[1]))
        assertFalse(isFocusedWalk(way, u9))
        val change = stationChangeWay(u9, s9)!!
        assertTrue(isFocusedChange(change, u9, s9))
        assertTrue(isFocusedChange(change, u9.copy(arrival = u9.arrival.plusMinutes(2)), s9))
        assertFalse(isFocusedChange(change, s9, u9))
        assertFalse(isFocusedChange(way, u9, s9))
    }

    @Test
    fun aWalkPassedOnAsAnotherCopyKeepsItsWay() {
        standIns()
        val card = legWalkWay(walk, u9 to s9)
        WalkWayHandoff.hand(card)
        val provided = walk.copy(departure = walk.departure.plusMinutes(1))
        WalkWayHandoff.moved(walk, provided)
        val focus = WalkFocus(provided, null)
        assertNotNull(focus.way)
        assertEquals(card.points, focusWay(focus).points)
        // A walk handed over for another walk is not taken.
        assertNull(WalkFocus(u9, null).way)
    }

    @Test
    fun everyOpenerHandsItsWayAndEveryBigMapPartTakesIt() {
        val base = "src/main/java/io/github/jnbp/nextstop/ui"
        val dir = listOf(File(base), File("app/$base")).first { it.isDirectory }
        fun text(name: String) = File(dir, name).readText()
        assertTrue(text("WalkMapFold.kt").contains("onClick = { onFocusWalk(WalkWayHandoff.hand(way)) }"))
        val blue = text("BlueChange.kt")
        assertTrue(blue.contains("openWalkWay(changeCardWay(mapKind, change.arriving, change.next, walk), walk, onFocusWalk)"))
        assertFalse(blue.contains("changeFocusWalk("))
        val focus = text("WalkFocus.kt")
        assertTrue(focus.contains("walkShapeOf(focusWay(focus))"))
        assertTrue(focus.contains("wayParts = shape.wayParts"))
        assertTrue(text("WalkFocusDetails.kt").contains("walkShapeOf(focusWay(focus))"))
        val root = text("AppRoot.kt")
        assertTrue(root.contains("else -> focusRoutes(focus)"))
        assertFalse(root.contains("joinedChangeWalk(walkPathFor("))
        // The companion's cards hand theirs too (no bare onFocusWalk(walk) on a card's tap).
        assertFalse(Regex("onClick = \\{ onFocusWalk\\((walk|leg)\\) \\}").containsMatchIn(text("Companion.kt")))
    }
}
