package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which realtime sources are on, and how the page "Datenquellen" groups them. */
class OverlayChoiceTest {
    @Test
    fun everySourceStartsOnButTheLargeFeedOfGtfsDeThePlainHttpFeedOfVbnAndTheEfaServers() {
        val efa = OverlaySource.entries.filter { it.kind == OverlayKind.Efa }.toSet()
        assertEquals(14, efa.size)
        val startOff = setOf(OverlaySource.GtfsDeAlerts, OverlaySource.VbnRt) + efa
        OverlaySource.entries.forEach { source ->
            assertEquals(source.key, source !in startOff, overlayOn(source, emptySet(), emptySet()))
        }
        assertEquals(startOff.map { it.key }.toSet(), disabledOverlays(emptySet(), emptySet()))
        // Every source that starts on is fetched over https.
        OverlaySource.entries.filter { it.defaultOn }.forEach { assertTrue(it.key, it.url.startsWith("https://")) }
    }

    @Test
    fun vbnIsOffForAnInstallThatNeverTouchedItAndOnOnlyBySwitch() {
        // An install whose user switched another source off: VBN is off too.
        assertFalse(overlayOn(OverlaySource.VbnRt, setOf(OverlaySource.KvvSiri.key), emptySet()))
        val (off, on) = switchedOverlay(OverlaySource.VbnRt.key, true, emptySet(), emptySet())
        assertTrue(overlayOn(OverlaySource.VbnRt, off, on))
        assertFalse(OverlaySource.VbnRt.key in disabledOverlays(off, on))
    }

    @Test
    fun theEfaServersAreOffForAnInstallThatNeverTouchedThemAndOnOnlyBySwitch() {
        val efa = OverlaySource.entries.filter { it.kind == OverlayKind.Efa }
        // An install that only ever switched other sources: every EFA server is off.
        val (off, on) = switchedOverlay(OverlaySource.GtfsDeAlerts.key, true, setOf(OverlaySource.KvvSiri.key), emptySet())
        efa.forEach { assertFalse(it.key, overlayOn(it, off, on)) }
        efa.forEach { assertTrue(it.key, it.key in disabledOverlays(off, on)) }
        // One switched on by hand is on, the others stay off; switched off again, it is off.
        val (off2, on2) = switchedOverlay(OverlaySource.EfaMvv.key, true, off, on)
        assertTrue(overlayOn(OverlaySource.EfaMvv, off2, on2))
        assertFalse(OverlaySource.EfaMvv.key in disabledOverlays(off2, on2))
        assertFalse(overlayOn(OverlaySource.EfaVrr, off2, on2))
        val (off3, on3) = switchedOverlay(OverlaySource.EfaMvv.key, false, off2, on2)
        assertFalse(overlayOn(OverlaySource.EfaMvv, off3, on3))
        // An install that had switched one off by hand while they started on: still off.
        assertFalse(overlayOn(OverlaySource.EfaKvv, setOf(OverlaySource.EfaKvv.key), emptySet()))
    }

    @Test
    fun aSwitchByHandWinsOverHowASourceStarts() {
        val (off, on) = switchedOverlay(OverlaySource.GtfsDeAlerts.key, true, emptySet(), emptySet())
        assertTrue(overlayOn(OverlaySource.GtfsDeAlerts, off, on))
        val efaKeys = OverlaySource.entries.filter { it.kind == OverlayKind.Efa }.map { it.key }.toSet()
        assertEquals(setOf(OverlaySource.VbnRt.key) + efaKeys, disabledOverlays(off, on))
        val (off2, on2) = switchedOverlay(OverlaySource.VbbRt.key, false, off, on)
        assertFalse(overlayOn(OverlaySource.VbbRt, off2, on2))
        assertTrue(overlayOn(OverlaySource.GtfsDeAlerts, off2, on2))
        // Back on: in one set only.
        val (off3, on3) = switchedOverlay(OverlaySource.VbbRt.key, true, off2, on2)
        assertFalse(OverlaySource.VbbRt.key in off3)
        assertTrue(overlayOn(OverlaySource.VbbRt, off3, on3))
    }

    @Test
    fun theGroupsComeInOrderWithEverySourceOnce() {
        val groups = overlayGroups(efaIncluded = true)
        assertEquals(OverlayGroup.entries.toList(), groups.map { it.first })
        assertEquals(listOf(OverlaySource.VbbRt), groups.first().second)
        assertEquals(listOf(OverlaySource.GtfsDeAlerts), groups.last().second)
        assertEquals(OverlaySource.entries.toSet(), groups.flatMap { it.second }.toSet())
        assertEquals(OverlaySource.entries.size, groups.sumOf { it.second.size })
        // The EFA servers are unofficial, the open feeds official.
        groups.first { it.first == OverlayGroup.Efa }.second.forEach { assertFalse(it.official) }
        groups.filter { it.first != OverlayGroup.Efa }.flatMap { it.second }.forEach { assertTrue(it.official) }
        // Without public-transport-enabler there are no EFA servers to list.
        assertTrue(overlayGroups(efaIncluded = false).none { it.first == OverlayGroup.Efa })
    }

    @Test
    fun rmvIsOnOnlyWithAKey() {
        assertFalse(rmvOverlayOn("", emptySet()))
        assertFalse(rmvOverlayOn("   ", emptySet()))
        assertTrue(rmvOverlayOn("abc-123", emptySet()))
        assertFalse(rmvOverlayOn("abc-123", setOf(RMV_OVERLAY_KEY)))
        // The RMV switch stays among the sources off without being one of them.
        assertTrue(RMV_OVERLAY_KEY in disabledOverlays(setOf(RMV_OVERLAY_KEY), emptySet()))
    }
}
