package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RegionCapabilitiesTest {
    private val at = OffsetDateTime.parse("2026-11-19T10:00:00+01:00")
    private val tr = DataSource.Transitous.prefix

    private fun ride(realtime: Boolean, estimated: Boolean = false) = Leg(
        "3", "tram", false, "Musterplatz", "Lindenweg",
        at, at, at.plusMinutes(10), at.plusMinutes(10), null, null, "Lindenweg", false,
        realtime = realtime, tripId = "${tr}a", arrivalEstimated = estimated,
    )

    private fun walk() = Leg(null, "walking", true, "Lindenweg", "Ziel", at, null, at.plusMinutes(5), null, null, null, null, false)

    private val full = PackContents(stations = true, walks = true, boarding = true)

    @Test
    fun berlinWithItsOwnSourceAndPackHasEverything() {
        val here = regionCapabilities(Backend.Bvg, full, vbbArea = true)
        assertEquals(RegionCapabilities(Support.Yes, Support.Yes, Support.Yes, Support.Yes, Support.Yes, Support.Yes), here)
        assertFalse(here.ratingByRuleOfThumb)
        assertEquals(here, regionCapabilities(Backend.Vbb, full, vbbArea = true))
    }

    @Test
    fun transitousWithAPackPromisesLiveTimesOnlyInPart() {
        val bavaria = regionCapabilities(Backend.Transitous, full, vbbArea = false)
        assertEquals(Support.Yes, bavaria.timetable)
        assertEquals(Support.Partly, bavaria.realtime)
        assertEquals(Support.Partly, bavaria.alerts)
        assertEquals(Support.Yes, bavaria.stationPaths)
        assertEquals(Support.Yes, bavaria.boardingHints)
        assertEquals(Support.No, bavaria.tariffNotes)
    }

    @Test
    fun withoutAPackTheLevelsAreRulesOfThumb() {
        val hungary = regionCapabilities(Backend.Transitous, PackContents.NONE, vbbArea = false)
        assertEquals(Support.Yes, hungary.timetable)
        assertEquals(Support.No, hungary.stationPaths)
        assertEquals(Support.No, hungary.boardingHints)
        assertTrue(hungary.ratingByRuleOfThumb)
        // Stations without measured walks: entrances are known, the level of a change is still a rule of thumb.
        val stationsOnly = regionCapabilities(Backend.Transitous, PackContents(stations = true, walks = false, boarding = false), vbbArea = false)
        assertEquals(Support.Partly, stationsOnly.stationPaths)
        assertTrue(stationsOnly.ratingByRuleOfThumb)
    }

    @Test
    fun noSourceNoTimetable() {
        val nowhere = regionCapabilities(null, PackContents.NONE, vbbArea = false)
        assertEquals(RegionCapabilities(Support.No, Support.No, Support.No, Support.No, Support.No, Support.No), nowhere)
    }

    @Test
    fun thePartsOfAPackComeFromItsFiles() {
        assertEquals(full, PackContents.of("hungary", listOf("osm-hungary.json", "transfer-walks-hungary.json", "osm-change-positions-hungary.ndjson", "transfer-paths-hungary.json")))
        assertEquals(PackContents(true, false, false), PackContents.of("hungary", listOf("osm-hungary.json")))
        // Another region's files do not count.
        assertEquals(PackContents.NONE, PackContents.of("hungary", listOf("osm-bayern.json", "transfer-walks-bayern.json")))
        assertEquals(full, PackContents(true, false, false) + PackContents(false, true, true))
    }

    @Test
    fun aListWithoutLiveTimesIsNotLive() {
        // Transitous where the operator publishes no live times: every ride by the timetable.
        val planned = Journey(listOf(walk(), ride(realtime = false), ride(realtime = false)))
        assertFalse(journeysCarryRealtime(listOf(planned)))
        assertFalse(journeysCarryRealtime(emptyList()))
        assertEquals(Support.No, journeyRealtime(planned))
        // The app's own estimate of an arrival is no live time of anyone.
        assertFalse(journeysCarryRealtime(listOf(Journey(listOf(ride(realtime = false, estimated = true))))))
        // A cancelled ride comes without a delay, and is live news all the same.
        assertTrue(journeysCarryRealtime(listOf(Journey(listOf(ride(realtime = false).copy(cancelled = true))))))
        // A walk alone has nothing live about it.
        assertEquals(Support.No, journeyRealtime(Journey(listOf(walk()))))
        val mixed = Journey(listOf(ride(realtime = true), walk(), ride(realtime = false)))
        assertTrue(journeysCarryRealtime(listOf(planned, mixed)))
        assertEquals(Support.Partly, journeyRealtime(mixed))
        assertEquals(Support.Yes, journeyRealtime(Journey(listOf(ride(realtime = true), walk()))))
    }
}
