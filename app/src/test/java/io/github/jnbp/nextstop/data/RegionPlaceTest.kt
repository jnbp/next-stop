package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** rv89: which position the regions go by, which region a position without a pack is in, the packs near it, "Mein Standort". */
class RegionPlaceTest {
    private val quality = RegionQuality(Support.Yes, Support.Yes, Support.No, Support.No, Support.No)

    private fun row(id: String, country: String, pack: RegionPackState) = RegionRow(id, id, id, country, pack, 0, "", quality)

    private val zurich = 47.37 to 8.54
    private val berlin = 52.52 to 13.40

    @Test
    fun theRegionsGoByTheOwnFixWhileFreshElseTheLastFixOfAnyApp() {
        assertEquals(berlin, regionPosition(berlin, 1_000, zurich, 5_000))
        // The own fix is old: the last fix of the phone, which before the step only read once.
        assertEquals(zurich, regionPosition(berlin, REGION_OWN_MAX_AGE_MILLIS + 1, zurich, 60_000))
        // No own fix (outside every source, as on the emulator): still the phone's.
        assertEquals(zurich, regionPosition(null, 0, zurich, 60_000))
        assertNull(regionPosition(null, 0, zurich, REGION_LAST_KNOWN_MAX_AGE_MILLIS + 1))
        assertNull(regionPosition(null, 0, null, null))
    }

    @Test
    fun aPlaceWithoutAPackIsInTheCountryTheMapSaysBeforeTheTimeZones() {
        val rows = listOf(row("bayern", "DE", RegionPackState.Available), row("country-ch", "CH", RegionPackState.None), row("country-at", "AT", RegionPackState.None))
        // Zurich on a phone set to Berlin's time zone: Switzerland, not nothing (rel030: "Noch keine Region erkannt").
        assertEquals("country-ch", regionOfPlace(null, "CH", listOf(null, "DE"), rows))
        // A state of the map that is a row wins (before the host's list names its cover).
        assertEquals("bayern", regionOfPlace("bayern", "DE", listOf("DE"), rows))
        // The map knows nothing there: the position's zone, then the phone's.
        assertEquals("country-at", regionOfPlace(null, null, listOf("AT", "DE"), rows))
        assertNull(regionOfPlace(null, "DE", listOf("DE"), rows))
    }

    @Test
    fun theNearestRegionsWithStationDataAreOfferedNearestFirst() {
        val rows = listOf(
            row("country-ch", "CH", RegionPackState.None),
            row("baden-wuerttemberg", "DE", RegionPackState.Available),
            row("bayern", "DE", RegionPackState.Installed),
            row("berlin", "DE", RegionPackState.Available),
            row("country-at", "AT", RegionPackState.None),
        )
        val km = mapOf("baden-wuerttemberg" to 60.0, "bayern" to 180.0, "berlin" to 670.0, "country-at" to 90.0)
        val nearest = nearestPacks(rows, "country-ch", { km[it] })
        assertEquals(listOf("baden-wuerttemberg", "bayern"), nearest.map { it.first.id })
        assertEquals(60.0, nearest.first().second, 1e-9)
        // Too far away: none (the phone in America).
        assertTrue(nearestPacks(rows, "country-us", { 8_000.0 }).isEmpty())
        // Distance not known: none.
        assertTrue(nearestPacks(rows, "country-ch", { null }).isEmpty())
    }

    @Test
    fun myLocationOnlyWhereThePositionIsKnownAndTheStandInSaysSo() {
        // rel030: "Mein Standort · Littenstr." while the start page stood at the fallback point Alexanderplatz (the phone in California).
        assertEquals(FromLabel.StandIn, startFromLabel(originSet = false, viewHeld = false, shown = StartFromNow.NearestStop, positionKnown = false, fallbackSaid = true))
        assertEquals(FromLabel.MyLocation, startFromLabel(originSet = false, viewHeld = false, shown = StartFromNow.NearestStop, positionKnown = true, fallbackSaid = false))
        // Still looking (no reason known yet): plain "Von", no flicker of a stand-in at every start.
        assertEquals(FromLabel.From, startFromLabel(originSet = false, viewHeld = false, shown = StartFromNow.NearestStop, positionKnown = false, fallbackSaid = false))
        assertEquals(FromLabel.From, startFromLabel(originSet = true, viewHeld = false, shown = StartFromNow.NearestStop, positionKnown = true, fallbackSaid = false))
        assertEquals(FromLabel.From, startFromLabel(originSet = false, viewHeld = true, shown = StartFromNow.NearestStop, positionKnown = false, fallbackSaid = true))
        assertEquals(FromLabel.From, startFromLabel(originSet = false, viewHeld = false, shown = StartFromNow.Empty, positionKnown = true, fallbackSaid = false))
    }

    @Test
    fun aRegionWithoutStationDataSaysWhatThatMeans() {
        // Outside the area the app answers in, whatever the level of the country's data.
        assertEquals(NoPackNote.OutsideArea, noPackNote(inArea = false, verdict = RegionVerdict.Good))
        assertEquals(NoPackNote.TimetableHere, noPackNote(inArea = true, verdict = RegionVerdict.Good))
        assertEquals(NoPackNote.None, noPackNote(inArea = true, verdict = RegionVerdict.Unknown))
        // rv106: California is in the area now (Transitous has the US); Mongolia, without a feed, is not.
        assertTrue(inWideArea(37.42, -122.08))
        assertFalse(inWideArea(47.92, 106.92))
        assertTrue(inWideArea(47.37, 8.54))
    }
}
