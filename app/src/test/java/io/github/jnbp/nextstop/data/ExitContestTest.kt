package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The exit by the way really walked (see ExitContest.kt), at U Walther-Schreiber-Platz with its
 * platform and entrances as in the bundled osm-berlin.json (© OpenStreetMap contributors, ODbL
 * 1.0): the U9 platform from 52.466679, 13.328244 (north) to 52.465481, 13.328267 (south), the
 * exits A and B at its north end, C and D at its south end on the square. The place is a point
 * 300 m up a street from the square (the street leaves the square to the
 * north-east; the two bus stop positions of the M48 in the asset give its line).
 */
class ExitContestTest {
    private val north = 52.466679 to 13.328244
    private val south = 52.465481 to 13.328267
    private val exitA = 52.466867 to 13.32816
    private val exitB = 52.466865 to 13.328446
    private val exitC = 52.465467 to 13.328591
    private val exitD = 52.465046 to 13.328167
    // Along the line of that street (through the bus stop positions 52.464273, 13.327623 and 52.465274, 13.329007).
    private val place = BoardingGeometry.moved(exitC, north = 230.0, east = 193.0)

    private fun inside(door: Pair<Double, Double>) = PathJoin.nearest(listOf(north, south), door).meters
    private fun door(at: Pair<Double, Double>, way: Double? = null) = DoorWay(at, inside(at), PathJoin.meters(at, place), way)

    @Test
    fun byStraightLinesTheNorthExitLooksShortest() {
        val least = listOf(exitA, exitB, exitC, exitD).associateWith { door(it).leastMeters }
        assertEquals(exitB, least.minByOrNull { it.value }!!.key)
        // The south exit is some 90 m farther by air ...
        assertTrue(least.getValue(exitC) - least.getValue(exitB) > 60.0)
    }

    @Test
    fun aLongWayFromTheChosenExitAsksForTheOthersThatCouldBeShorter() {
        // ... but the real way from B runs 155 m back south to the square and then 300 m up the street.
        val chosen = door(exitB, way = 455.0)
        val rivals = doorRivals(chosen, listOf(door(exitA), door(exitC), door(exitD)))
        assertEquals(listOf(exitA, exitC), rivals.map { it.door })
    }

    @Test
    fun aWayAboutAsLongAsItsLineAsksForNothing() {
        val chosen = door(exitB, way = PathJoin.meters(exitB, place) * 1.4)
        assertTrue(doorRivals(chosen, listOf(door(exitA), door(exitC), door(exitD))).isEmpty())
        // A short way that is twice its line (a crossing farther on) is no reason either.
        assertTrue(doorRivals(DoorWay("x", 10.0, 60.0, 130.0), listOf(DoorWay("y", 10.0, 40.0))).isEmpty())
        // Not known yet: nothing either.
        assertTrue(doorRivals(door(exitB), listOf(door(exitC))).isEmpty())
    }

    @Test
    fun theShortestWalkInAllWins() {
        val chosen = door(exitB, way = 455.0)
        assertEquals(exitC, shortestDoor(chosen, listOf(door(exitA, way = 470.0), door(exitC, way = 305.0))))
        // Not shorter by the margin: the chosen door stays, the journey does not flip for a few metres.
        assertEquals(exitB, shortestDoor(chosen, listOf(door(exitC, way = 430.0))))
        // The router had no way from the other door.
        assertEquals(exitB, shortestDoor(chosen, listOf(door(exitC))))
        assertEquals(exitB, shortestDoor(door(exitB), listOf(door(exitC, way = 100.0))))
    }

    @Test
    fun theDoorLearnedIsKeptByStationAndPlace() {
        ExitMemory.clear()
        val station = 52.465325 to 13.32826
        val key = ExitMemory.key(station, place, leaving = true)
        assertNull(ExitMemory.doorFor(key))
        assertFalse(ExitMemory.isLearned(exitC))
        ExitMemory.learn(key, exitC)
        assertEquals(exitC, ExitMemory.doorFor(key))
        assertTrue(ExitMemory.isLearned(exitC))
        // A place a few metres on is the same walk; the way in is another one.
        assertEquals(exitC, ExitMemory.doorFor(ExitMemory.key(station, BoardingGeometry.moved(place, north = 0.5, east = 0.5), leaving = true)))
        assertNull(ExitMemory.doorFor(ExitMemory.key(station, place, leaving = false)))
        ExitMemory.clear()
    }
}
