package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsResetTest {
    @Test
    fun onlyTheSettingsGoUserDataStays() {
        val stored = listOf("favorites", "delayDisplay", "savedPlaces", "relaxedBufferMinutes", "haptics", "setupDone", "searchHistory", "routes")
        assertEquals(listOf("delayDisplay", "relaxedBufferMinutes", "haptics"), settingsKeysToReset(stored))
    }

    @Test
    fun keptKeysWinOverTheSettings() {
        assertEquals(listOf("b"), settingsKeysToReset(listOf("a", "b", "c"), settings = setOf("a", "b"), kept = setOf("a")))
    }

    @Test
    fun unknownKeysStay() {
        assertTrue(settingsKeysToReset(listOf("somethingNew", "rmvAccessId", "vbbAccessId", "sourceOrder")).isEmpty())
    }

    @Test
    fun theStylesOfAutomaticMapStyleAreSettings() {
        assertEquals(listOf("mapStyle", "mapStyleAutoLight", "mapStyleAutoDark"), settingsKeysToReset(listOf("mapStyle", "mapStyleAutoLight", "mapStyleAutoDark")))
    }

    @Test
    fun theListsDoNotOverlap() {
        assertTrue((SETTINGS_RESET_KEYS intersect SETTINGS_RESET_KEPT).isEmpty())
    }

    @Test
    fun noPlaceRouteOrHistoryIsASetting() {
        val data = setOf("home", "work", "favorites", "favoriteStopGroups", "favoritePlaces", "savedPlaces", "searchHistory", "routes", "recentRoutes", "savedPatterns")
        assertTrue((data intersect SETTINGS_RESET_KEYS).isEmpty())
        assertTrue(SETTINGS_RESET_KEPT.containsAll(data))
    }

    @Test
    fun dataSourcesStayUnlessAsked() {
        val stored = listOf("delayDisplay", "sourceOrder", "sourcesEnabled", "overlayOff", "overlayOn", "ownServer", "sources", "sourcesAutomatic")
        assertEquals(listOf("delayDisplay"), settingsKeysToReset(stored))
        assertEquals(stored, settingsKeysToReset(stored, withSources = true))
    }

    @Test
    fun accessKeysUserDataAndLiveLinkStayEvenWithSources() {
        val stored = listOf(
            "rmvAccessId", "vbbAccessId", "pteAuthorization", "liveBaseUrl", "liveName", "liveNameAsked",
            "home", "work", "favorites", "favoriteStopGroups", "favoritePlaces", "savedPlaces", "searchHistory",
            "routes", "recentRoutes", "savedPatterns", "setupDone", "somethingNew",
        )
        assertTrue(settingsKeysToReset(stored, withSources = true).isEmpty())
    }

    @Test
    fun keptWinsOverTheSources() {
        assertEquals(listOf("s2"), settingsKeysToReset(listOf("s1", "s2"), withSources = true, settings = emptySet(), sources = setOf("s1", "s2"), kept = setOf("s1")))
    }

    @Test
    fun aSourceKeyListedAsSettingStillWaitsForTheCheckbox() {
        assertTrue(settingsKeysToReset(listOf("x"), settings = setOf("x"), sources = setOf("x"), kept = emptySet()).isEmpty())
    }

    @Test
    fun theSourceListOverlapsNeitherOtherList() {
        assertTrue((SETTINGS_RESET_SOURCE_KEYS intersect SETTINGS_RESET_KEPT).isEmpty())
        assertTrue((SETTINGS_RESET_SOURCE_KEYS intersect SETTINGS_RESET_KEYS).isEmpty())
    }
}
