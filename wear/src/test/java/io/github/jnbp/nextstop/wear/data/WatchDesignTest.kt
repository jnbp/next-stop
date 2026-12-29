package io.github.jnbp.nextstop.wear.data

import io.github.jnbp.nextstop.wear.ui.cookieShareOf
import io.github.jnbp.nextstop.wear.ui.cookieTextShare
import io.github.jnbp.nextstop.wear.ui.favoritesItem
import io.github.jnbp.nextstop.wear.ui.recentBeside
import io.github.jnbp.nextstop.wear.ui.platformParts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The setting "Design der Uhr": the new look by default, the classic one kept and synced as every setting. */
class WatchDesignTest {
    private fun classic(settings: Map<String, SyncedSetting>) = settingFlag(settings, WatchSettingKeys.CLASSIC_DESIGN, default = false)

    @Test
    fun theNewLookIsTheDefault() {
        assertFalse(classic(emptyMap()))
    }

    @Test
    fun theClassicLookStaysAfterStoring() {
        val chosen = withSetting(emptyMap(), WatchSettingKeys.CLASSIC_DESIGN, "true", 1L)
        assertTrue(classic(parseSettings(settingsJson(chosen))))
    }

    @Test
    fun theLaterChoiceOfPhoneAndWatchHolds() {
        val watch = withSetting(emptyMap(), WatchSettingKeys.CLASSIC_DESIGN, "true", 1L)
        val phone = withSetting(emptyMap(), WatchSettingKeys.CLASSIC_DESIGN, "false", 2L)
        assertFalse(classic(mergeSettings(watch, phone)))
        assertTrue(classic(mergeSettings(watch, emptyMap())))
    }

    @Test
    fun thePlatformSplitsIntoWordAndName() {
        assertEquals("Gl." to "11", platformParts("Gl. 11"))
        assertEquals("Pos." to "17", platformParts("Pos. 17"))
        assertEquals(null to "A-B", platformParts("A-B"))
        // Two words of their own ("Bstg. 2, Gl. 3") stay whole.
        assertEquals(null to "Bstg. 2, Gl. 3", platformParts("Bstg. 2, Gl. 3"))
    }

    @Test
    fun longerTextIsSmallerInItsShape() {
        val shares = (1..6).map { cookieTextShare(it) }
        assertEquals(shares.sortedDescending(), shares)
        // A word as "jetzt" (about 0.6 of its height a letter) stays inside the shape.
        assertTrue(5 * 0.6f * cookieTextShare(5) < 0.9f)
        assertTrue(2 * 0.72f * cookieTextShare(2) < 0.9f)
        // Wide letters ("now", "jetzt") take up to 0.85 of their height each.
        assertTrue(3 * 0.85f * cookieShareOf("now") < 0.85f)
        // The minute sign makes the number a little smaller, not as small as another figure would.
        assertTrue(cookieShareOf("6′") < cookieShareOf("6") && cookieShareOf("6′") > cookieShareOf("66") * 0.99f)
    }

    @Test
    fun theFavouritesButtonFindsThem() {
        // Ten items, the settings last (9), three favourites before them: the first is item 6.
        assertEquals(6, favoritesItem(items = 10, favorites = 3))
        // None: their note stands right before the settings.
        assertEquals(8, favoritesItem(items = 10, favorites = 0))
        assertEquals(0, favoritesItem(items = 0, favorites = 0))
    }

    @Test
    fun aPlannedTripMovesUpInItsLastHour() {
        val now = 1_000_000_000_000L
        fun leavingIn(minutes: Long) = SyncedPlanned("Airport", now + minutes * 60_000, null, 0, emptyList())
        assertTrue(plannedSoon(leavingIn(14), now))
        assertTrue(plannedSoon(leavingIn(60), now))
        assertFalse(plannedSoon(leavingIn(61), now))
        // Time to leave has passed, or nothing is planned.
        assertFalse(plannedSoon(leavingIn(0), now))
        assertFalse(plannedSoon(null, now))
    }

    @Test
    fun theHomeButtonNeedsAHome() {
        fun saved(icon: String?) = SyncedPlace(Place(id = "1", name = "Main Street", latitude = 1.0, longitude = 2.0), "Label", icon)
        assertEquals("1", WatchStore.homePlace(SyncedPlaces(saved = listOf(saved("Work"), saved("Home"))))?.id)
        assertEquals(null, WatchStore.homePlace(SyncedPlaces(saved = listOf(saved("Work"), saved(null)))))
    }

    @Test
    fun homeAndWorkAreNotRepeatedAmongTheRecentPlaces() {
        fun place(id: String, icon: String? = null) = SyncedPlace(Place(id = id, name = id, latitude = 1.0, longitude = 2.0), id, icon)
        val recent = listOf(place("home"), place("a"), place("b"), place("work"), place("c"))
        val quick = listOf(place("home", "Home"), place("work", "Work"))
        assertEquals(listOf("a", "b", "c"), recentBeside(recent, quick, 4).map { it.label })
        assertEquals(listOf("a", "b"), recentBeside(recent, quick, 2).map { it.label })
        assertEquals(listOf("home", "a"), recentBeside(recent, emptyList(), 2).map { it.label })
    }
}
