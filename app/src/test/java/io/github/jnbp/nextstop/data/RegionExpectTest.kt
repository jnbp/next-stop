package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** rv83: the detected region in plain words, its loading in the setup, and the line of the start page. */
class RegionExpectTest {
    private fun row(id: String, pack: RegionPackState, quality: RegionQuality) = RegionRow(id, id, id, "DE", pack, 400_000, "2026-12-01", quality)

    private val full = PackContents(stations = true, walks = true, boarding = true)
    private val stationsOnly = PackContents(stations = true, walks = false, boarding = false)

    @Test
    fun aRegionWithLiveTimesIsVeryGoodOnceItsWalksAreLoaded() {
        // Not on the phone yet: "Gut" now, but the card says what the user gets.
        val berlin = row("berlin", RegionPackState.Available, regionQuality(true, null, PackContents.NONE))
        assertEquals(RegionVerdict.Good, berlin.quality.verdict)
        assertEquals(RegionExpect(RegionVerdict.VeryGood, listOf(ExpectPart.Realtime, ExpectPart.Platforms, ExpectPart.Walks)), regionExpect(berlin, full))
        // On the phone already: the same, from what is there.
        val loaded = row("berlin", RegionPackState.Installed, regionQuality(true, null, full))
        assertEquals(RegionExpect(RegionVerdict.VeryGood, listOf(ExpectPart.Realtime, ExpectPart.Platforms, ExpectPart.Walks)), regionExpect(loaded, null))
    }

    @Test
    fun withoutMeasuredWalksItIsGoodWithPlatforms() {
        val q = RegionQuality(Support.Yes, Support.Partly, Support.No, Support.No, Support.No)
        assertEquals(RegionExpect(RegionVerdict.Good, listOf(ExpectPart.SomeRealtime, ExpectPart.Platforms)), regionExpect(row("x", RegionPackState.Available, q), stationsOnly))
        // Nothing to load at all: only the live times.
        assertEquals(RegionExpect(RegionVerdict.Good, listOf(ExpectPart.SomeRealtime)), regionExpect(row("x", RegionPackState.None, q), null))
    }

    @Test
    fun timetableOnlyAndUnknownNameNothingMore() {
        val timetable = RegionQuality(Support.Yes, Support.No, Support.No, Support.No, Support.No)
        assertEquals(RegionExpect(RegionVerdict.TimetableOnly, emptyList()), regionExpect(row("x", RegionPackState.Available, timetable), full))
        val unknown = RegionQuality(null, null, null, Support.No, Support.No)
        assertEquals(RegionExpect(RegionVerdict.Unknown, emptyList()), regionExpect(row("x", RegionPackState.Available, unknown), full))
    }

    @Test
    fun theLineReadsLikeTheOwnersExample() {
        assertEquals("Berlin · Sehr gut: Echtzeit, Gleise, Umstiegswege", expectLine("Berlin", "Sehr gut", listOf("Echtzeit", "Gleise", "Umstiegswege")))
        assertEquals("Luxemburg · Nur Fahrplan", expectLine("Luxemburg", "Nur Fahrplan", emptyList()))
    }

    @Test
    fun theSetupLoadsTheDetectedRegionOnceWithAutomaticTicked() {
        val notLoaded = SetupHere(SetupHereState.NotLoaded, "sachsen", 900_000, 0f)
        assertTrue(setupLoadsHere(notLoaded, auto = true, active = true, canLoad = true, started = emptySet()))
        assertFalse(setupLoadsHere(notLoaded, auto = false, active = true, canLoad = true, started = emptySet()))
        assertFalse(setupLoadsHere(notLoaded, auto = true, active = false, canLoad = true, started = emptySet()))
        assertFalse(setupLoadsHere(notLoaded, auto = true, active = true, canLoad = false, started = emptySet()))
        // Started once (and perhaps cancelled by the user): not again in this visit.
        assertFalse(setupLoadsHere(notLoaded, auto = true, active = true, canLoad = true, started = setOf("sachsen")))
        listOf(SetupHereState.Loaded, SetupHereState.Loading, SetupHereState.NoPack, SetupHereState.Unknown).forEach { state ->
            assertFalse(state.name, setupLoadsHere(notLoaded.copy(state = state), auto = true, active = true, canLoad = true, started = emptySet()))
        }
    }

    @Test
    fun theStartPageSaysOneLineOnlyWhileLoadingOrWhereDataIsMissingAndAutoIsOff() {
        val here = row("sachsen", RegionPackState.Available, regionQuality(false, null, PackContents.NONE))
        val running = PackJob("bayern", PackJobState.Downloading, loaded = 500, total = 1000)
        assertEquals(StartHint.Loading("bayern", 0.5f), startHint(here, true, listOf(running), auto = true, canLoad = true, dismissed = false))
        // A failed download is no line (its notification said it).
        assertEquals(StartHint.None, startHint(null, false, listOf(PackJob("x", PackJobState.Failed)), auto = true, canLoad = true, dismissed = false))
        assertEquals(StartHint.NoData("sachsen"), startHint(here, true, emptyList(), auto = false, canLoad = true, dismissed = false))
        // Automatic on: it will load by itself; no task for the user.
        assertEquals(StartHint.None, startHint(here, true, emptyList(), auto = true, canLoad = true, dismissed = false))
        // Only looked at (a search), put away, or nothing to load: nothing.
        assertEquals(StartHint.None, startHint(here, false, emptyList(), auto = false, canLoad = true, dismissed = false))
        assertEquals(StartHint.None, startHint(here, true, emptyList(), auto = false, canLoad = true, dismissed = true))
        assertEquals(StartHint.None, startHint(here, true, emptyList(), auto = false, canLoad = false, dismissed = false))
        assertEquals(StartHint.None, startHint(here.copy(pack = RegionPackState.Installed), true, emptyList(), auto = false, canLoad = true, dismissed = false))
    }

    @Test
    fun laterOnTheUpgradeScreenStopsOnlyWhatThePageStartedByItself() {
        // rv83 review: the box comes ticked and the region starts at once; "Später" applies nothing.
        val jobs = listOf(
            PackJob("berlin", PackJobState.Downloading, 10, 100),
            PackJob("bayern", PackJobState.Queued),
            PackJob("hessen", PackJobState.Failed),
        )
        assertEquals(listOf("berlin"), laterCancels(setOf("berlin"), jobs))
        assertEquals(listOf("berlin", "hessen"), laterCancels(setOf("hessen", "berlin"), jobs))
        // What the page did not start, and what is not under way any more (on the phone), stays.
        assertEquals(emptyList<String>(), laterCancels(emptySet(), jobs))
        assertEquals(emptyList<String>(), laterCancels(setOf("sachsen"), jobs))
    }
}
