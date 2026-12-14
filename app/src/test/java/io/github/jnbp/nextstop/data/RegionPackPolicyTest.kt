package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RegionPackPolicyTest {
    private val now = 1_800_000_000_000L
    private val defaults = PackSettings()

    private fun auto(
        installed: Boolean = false,
        bundled: Boolean = false,
        busy: Boolean = false,
        foreground: Boolean = true,
        network: PackNetwork = PackNetwork.Connected,
        settings: PackSettings = PackSettings(autoDownload = true),
    ) = packAutoDownload(installed, bundled, busy, foreground, network, settings)

    @Test
    fun nothingLoadsByItselfUntilAutomaticIsOn() {
        assertFalse(defaults.autoDownload)
        assertFalse(auto(settings = defaults))
    }

    @Test
    fun automaticLoadsOverAnyNetworkButOnlyOnScreen() {
        // Packs are 0.06 to 3 MB: since rv77 there is no Wi-Fi rule, mobile data is a network like any other.
        assertTrue(auto())
        assertFalse(auto(network = PackNetwork.None))
        // Battery rule: never off screen.
        assertFalse(auto(foreground = false))
    }

    @Test
    fun automaticLoadsWhereThePhoneIsAndWhereTheUserSearches() {
        val position = 50.0 to 8.0
        val searched = listOf(47.4 to 8.5, 46.2 to 6.1)
        assertEquals(listOf(position) + searched, packAutoPlaces(position, searched))
        assertEquals(searched, packAutoPlaces(null, searched))
        assertEquals(listOf(position), packAutoPlaces(position, emptyList()))
    }

    @Test
    fun quickSearchesDropOnlyTheWaitingDownloadsOfPlacesLeftBehind() {
        val jobs = listOf(
            PackJob("bayern", PackJobState.Downloading, 10, 100),
            PackJob("hessen", PackJobState.Queued, 0, 100),
            PackJob("schweiz", PackJobState.Queued, 0, 100),
            PackJob("sachsen", PackJobState.Paused, 40, 100, pause = PackPause.Background),
            PackJob("bremen", PackJobState.Queued, 0, 100),
        )
        val auto = setOf("bayern", "hessen", "schweiz", "sachsen")
        // Searched for Zurich after Hesse: Hesse waits no longer; the running, the paused and the user's own (Bremen) stay.
        assertEquals(listOf("hessen"), packAutoStale(jobs, auto, setOf("schweiz")))
        // The switch off: every waiting one it queued goes.
        assertEquals(listOf("hessen", "schweiz"), packAutoStale(jobs, auto, emptySet()))
        assertEquals(emptyList<String>(), packAutoStale(jobs, emptySet(), emptySet()))
    }

    @Test
    fun nothingByItselfWhereThePackIsThereOrTheAppIsNotOnScreen() {
        assertFalse(auto(installed = true))
        assertFalse(auto(bundled = true))
        assertFalse(auto(busy = true))
        assertFalse(auto(foreground = false))
    }

    @Test
    fun theManifestIsAskedForOnceADayOverAnyNetwork() {
        val old = now - MANIFEST_MAX_AGE_MILLIS
        assertTrue(manifestDue(true, PackNetwork.Connected, old, now))
        assertTrue(manifestDue(true, PackNetwork.Connected, 0, now))
        assertFalse(manifestDue(true, PackNetwork.Connected, old + 1, now))
        assertFalse(manifestDue(false, PackNetwork.Connected, old, now))
        assertFalse(manifestDue(true, PackNetwork.None, old, now))
    }

    @Test
    fun aNewerBuildIsAnUpdate() {
        assertTrue(packUpdateAvailable("2026-11-30", "2027-01-15"))
        assertFalse(packUpdateAvailable("2026-11-30", "2026-11-30"))
        assertFalse(packUpdateAvailable("2027-01-15", "2026-11-30"))
        assertFalse(packUpdateAvailable("2026-11-30", ""))
        assertTrue(packUpdateAvailable("", "2026-11-30"))
    }

    @Test
    fun megabytesForTheCard() {
        assertEquals("0,4", packMegabytes(412_000, comma = true))
        assertEquals("0.4", packMegabytes(412_000, comma = false))
        assertEquals("3,1", packMegabytes(3_140_000, comma = true))
        assertEquals("12", packMegabytes(12_400_000, comma = true))
        assertEquals("10", packMegabytes(9_960_000, comma = true))
        assertEquals("0,1", packMegabytes(900, comma = true))
    }

    @Test
    fun aDownloadOlderThanTheBundledPackGivesWay() {
        assertEquals("2026-11-14", bundledPackDay("{\"license\":\"ODbL 1.0\",\"generated\":\"2026-11-14\",\"stations\":["))
        assertEquals("", bundledPackDay("{\"stations\":[]}"))
        fun region(id: String, day: String) = InstalledRegion(id, id, id, day, listOf("osm-$id.json"), 10, emptySet())
        val installed = listOf(region("bayern", "2026-11-01"), region("hessen", "2026-12-01"), region("luxembourg", "2026-01-01"), region("bremen", ""), region("saarland", "2026-11-14"))
        val bundled = mapOf("bayern" to "2026-11-14", "hessen" to "2026-11-14", "bremen" to "2026-11-14", "saarland" to "2026-11-14", "sachsen" to "")
        // Older, undated or as old: the bundled pack is read. Newer, or not bundled at all: the download stays.
        assertEquals(listOf("bayern", "bremen", "saarland"), shadowedDownloads(installed, bundled))
        assertEquals(emptyList<String>(), shadowedDownloads(installed, emptyMap()))
    }

    @Test
    fun theFeatureIsForEveryoneOnceTheBuildNamesAServer() {
        assertEquals(false, regionsFeatureOn(hostSet = false, developerPreview = false))
        assertEquals(true, regionsFeatureOn(hostSet = false, developerPreview = true))
        assertEquals(true, regionsFeatureOn(hostSet = true, developerPreview = false))
    }

    @Test
    fun onlyADownloadTheUserStartedMayFinishOffScreen() {
        val running = PackJob("berlin", PackJobState.Downloading, 10, 100)
        // Play policy: a user-initiated data transfer job only for a transfer the user started.
        assertTrue(packTransferFor(running, autoIds = emptySet()))
        assertTrue(packTransferFor(running, autoIds = setOf("bayern")))
        // Queued by "Automatisch laden": it pauses off screen and goes on when the app is back.
        assertFalse(packTransferFor(running, autoIds = setOf("berlin")))
        // Nothing runs: no job.
        assertFalse(packTransferFor(null, autoIds = emptySet()))
        assertFalse(packTransferFor(PackJob("berlin", PackJobState.Queued), autoIds = emptySet()))
    }
}
