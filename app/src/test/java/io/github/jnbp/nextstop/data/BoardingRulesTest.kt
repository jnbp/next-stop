package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The general rules of the boarding hint by the map (see [BoardingRules]): the same island
 * platform, and a bus or tram stop at an end of the platform whose entrance is not mapped.
 * Made-up positions: a platform of 200 m running north from [south] to [north].
 */
class BoardingRulesTest {
    private val origin = 10.0 to 20.0
    private fun at(north: Double, east: Double) = BoardingGeometry.moved(origin, north, east)

    private val south = at(0.0, 0.0)
    private val north = at(200.0, 0.0)
    private val island = OsmPlatform(south, north, "3;4", "1", listOf("S1", "S2"))
    private val otherSide = OsmPlatform(at(0.0, 15.0), at(200.0, 15.0), "5;6", "1", listOf("S1", "S2"))
    private val station = Any()

    // The entrances are mapped at the south end only; the train comes from the south.
    private val southEntrance = at(-10.0, 5.0)
    private val behind = at(-500.0, 0.0)

    @Test
    fun bothTracksOfOneIslandAreTheSamePlatform() {
        val from = PlatformChange.Ends(station, listOf(island))
        val to = PlatformChange.Ends(station, listOf(island))
        val position = BoardingRules.samePlatformPosition(from, to, allowed = true)
        assertEquals(BoardingRules.SAME_PLATFORM, position)
        // No part is made up: it says "same platform" only, and is marked as coming from the map.
        assertTrue(position!!.samePlatform)
        assertTrue(position.estimated)
    }

    @Test
    fun noSamePlatformWhereItIsNotSure() {
        val one = PlatformChange.Ends(station, listOf(island))
        // A change that may not be one platform at all (another family of transport).
        assertNull(BoardingRules.samePlatformPosition(one, one, allowed = false))
        // Another platform of the station.
        assertNull(BoardingRules.samePlatformPosition(one, PlatformChange.Ends(station, listOf(otherSide)), allowed = true))
        // Both lines on both platforms (no track known): either platform is possible.
        val both = PlatformChange.Ends(station, listOf(island, otherSide))
        assertNull(BoardingRules.samePlatformPosition(both, both, allowed = true))
        // Another station, or not known.
        assertNull(BoardingRules.samePlatformPosition(one, PlatformChange.Ends(Any(), listOf(island)), allowed = true))
        assertNull(BoardingRules.samePlatformPosition(one, null, allowed = true))
    }

    @Test
    fun stopAtTheEndWithoutMappedEntranceButWithALiftIsReachedThere() {
        // The tram stops beyond the north end, 230 m from the only mapped entrance; a lift of
        // the platform stands at the north end: the way out is there, not at the south.
        val stop = at(215.0, 25.0)
        val lift = at(190.0, 2.0)
        val targets = BoardingRules.stopTargets(stop, southEntrance, listOf(southEntrance), listOf(lift), listOf(island))
        assertEquals(listOf(stop), targets)
        // The train from the south stops with its front at the north end: board at the front.
        val estimate = BoardingGeometry.platformEstimate(south, north, behind, targets.single(), "suburban").estimate
        assertEquals(2, estimate?.part)
    }

    @Test
    fun stopFarFromEveryAccessGivesBothPoints() {
        val stop = at(215.0, 25.0)
        // No lift at its end: the exit and the stop both count, the exit first.
        assertEquals(listOf(southEntrance, stop), BoardingRules.stopTargets(stop, southEntrance, listOf(southEntrance), emptyList(), listOf(island)))
        // A lift beside the entrance tells nothing about the north end.
        val liftAtEntrance = at(5.0, 1.0)
        assertEquals(
            listOf(southEntrance, stop),
            BoardingRules.stopTargets(stop, southEntrance, listOf(southEntrance), listOf(liftAtEntrance), listOf(island)),
        )
        // A lift of another platform (60 m away) is none of this one.
        val otherLift = at(205.0, 60.0)
        assertEquals(
            listOf(southEntrance, stop),
            BoardingRules.stopTargets(stop, southEntrance, listOf(southEntrance), listOf(otherLift), listOf(island)),
        )
        // A stop far to the side of the platform is not at it, lift or not.
        val aside = at(120.0, 200.0)
        assertEquals(
            listOf(southEntrance, aside),
            BoardingRules.stopTargets(aside, southEntrance, listOf(southEntrance), listOf(at(190.0, 2.0)), listOf(island)),
        )
    }

    @Test
    fun stopNearAnEntranceOrWithoutEntrances() {
        // Within reach of a mapped entrance: by the exit, as before.
        val near = at(-40.0, 30.0)
        assertEquals(listOf(southEntrance), BoardingRules.stopTargets(near, southEntrance, listOf(southEntrance), emptyList(), listOf(island)))
        // No entrance mapped at all: the stop itself.
        val stop = at(215.0, 25.0)
        assertEquals(listOf(stop), BoardingRules.stopTargets(stop, null, emptyList(), emptyList(), listOf(island)))
    }

    @Test
    fun exitAndStopAgreeUnlessAtOppositeEnds() {
        assertEquals(2, BoardingRules.agreedPart(byExit = 2, byStop = 2))
        // A third apart: the way most likely leads through the exit.
        assertEquals(1, BoardingRules.agreedPart(byExit = 1, byStop = 2))
        assertEquals(0, BoardingRules.agreedPart(byExit = 0, byStop = 1))
        // Front against rear: no hint rather than one that may be wrong by the whole train.
        assertNull(BoardingRules.agreedPart(byExit = 0, byStop = 2))
        assertNull(BoardingRules.agreedPart(byExit = 2, byStop = 0))
    }

    @Test
    fun farStopAtTheOtherEndWithoutLiftGivesNoHint() {
        val stop = at(215.0, 25.0)
        val targets = BoardingRules.stopTargets(stop, southEntrance, listOf(southEntrance), emptyList(), listOf(island))
        val parts = targets.map { BoardingGeometry.platformEstimate(south, north, behind, it, "suburban").estimate!!.part }
        assertEquals(listOf(0, 2), parts)
        assertNull(BoardingRules.agreedPart(parts[0], parts[1]))
    }
}
