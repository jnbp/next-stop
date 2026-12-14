package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.OverlayKind
import io.github.jnbp.nextstop.data.OverlaySource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The built index of the settings search: what it holds, and that hidden rows are left out. */
class SettingsIndexEntriesTest {
    private val nothing = SettingsShown()
    private val everything = SettingsShown(developer = true, regions = true, pte = true, vbbTest = true, notificationLook = true, updateCheck = true, playOnWatch = true)

    private fun shown(now: SettingsShown): List<SettingEntry> = SETTINGS_INDEX.filter { it.shown(now) }

    @Test
    fun everyPlaceHasRowsAndEveryCategoryItsHeader() {
        SettingPlace.entries.forEach { place ->
            assertTrue(place.name, SETTINGS_INDEX.any { it.place == place && !it.isCategory })
        }
        val categories = SettingPlace.entries.filter { it.category != null }
        assertEquals(10, categories.size)
        categories.forEach { place ->
            assertEquals(place.name, 1, SETTINGS_INDEX.count { it.isCategory && it.place == place && it.title == place.title })
        }
        assertEquals(10, SETTINGS_INDEX.count { it.isCategory })
    }

    @Test
    fun everyEntryHasATitleAndKeywords() {
        SETTINGS_INDEX.forEach { entry ->
            assertTrue((entry.title != 0) != (entry.literal != null))
            assertTrue(entry.keywords.isNotBlank())
        }
    }

    @Test
    fun theDeveloperOptionsAreFoundOnlyWhenUnlocked() {
        val developer = SETTINGS_INDEX.filter { it.group == R.string.developer_options }
        assertTrue(developer.size >= 18)
        assertTrue(developer.none { it.shown(nothing) })
        assertTrue(developer.all { it.shown(SettingsShown(developer = true)) })
        // Locked, nothing of the search leads to a developer row.
        assertTrue(shown(nothing).none { it.title == R.string.developer_hide || it.title == R.string.r53_dev_preview })
    }

    @Test
    fun theRegionsAreFoundOnlyWhileTheyAreSwitchedOn() {
        // rv83: the entry is "Regionen & Daten" on the settings page itself (it was "Regionen" on Advanced).
        val regions = listOf(R.string.rv83_regions_entry, R.string.r53_auto)
        assertTrue(shown(nothing).none { it.title in regions })
        assertTrue(shown(SettingsShown(developer = true)).none { it.title in regions })
        assertEquals(regions.toSet(), shown(SettingsShown(regions = true)).map { it.title }.filter { it in regions }.toSet())
        assertTrue(SETTINGS_INDEX.filter { it.place == SettingPlace.REGIONS }.all { it.title in regions })
    }

    @Test
    fun rowsOfABuildOrASystemAreFoundOnlyThere() {
        fun there(now: SettingsShown, title: Int) = shown(now).any { it.title == title }
        assertFalse(there(nothing, R.string.r56vbb_test_title))
        assertTrue(there(SettingsShown(vbbTest = true), R.string.r56vbb_test_title))
        assertFalse(there(nothing, R.string.pte_key_title))
        assertTrue(there(SettingsShown(pte = true), R.string.pte_key_title))
        assertFalse(there(nothing, R.string.notification_look_title))
        assertTrue(there(SettingsShown(notificationLook = true), R.string.notification_look_title))
        // rv145: "Nach Updates suchen" only in the GitHub build.
        assertFalse(there(nothing, R.string.update_check_title))
        assertTrue(there(SettingsShown(updateCheck = true), R.string.update_check_title))
        // rv187: "Im Play Store auf der Uhr öffnen" only in the Play build.
        assertFalse(there(nothing, R.string.rv187_watch_play_title))
        assertTrue(there(SettingsShown(playOnWatch = true), R.string.rv187_watch_play_title))
        // The EFA servers exist only in builds with public-transport-enabler.
        val efa = OverlaySource.entries.filter { it.kind == OverlayKind.Efa }.map { it.title }
        assertTrue(efa.isNotEmpty())
        assertTrue(shown(nothing).none { it.literal in efa })
        assertTrue(efa.all { name -> shown(SettingsShown(pte = true)).any { it.literal == name } })
        // Every other realtime source is always there.
        OverlaySource.entries.filter { it.kind != OverlayKind.Efa }.forEach { source ->
            assertTrue(source.title, shown(nothing).any { it.literal == source.title })
        }
    }

    @Test
    fun theNewRowsOfThisVersionAreThere() {
        val titles = shown(everything).map { it.title }
        listOf(R.string.r44_fold_title, R.string.r56vbb_test_title, R.string.rv83_regions_entry, R.string.r53_auto, R.string.source_vbb)
            .forEach { assertTrue(it in titles) }
        // What is always there stays there whatever else shows.
        assertTrue(shown(nothing).size < shown(everything).size)
        assertTrue(shown(everything).containsAll(shown(nothing)))
    }

    @Test
    fun aRowShownUnderAnotherIsShownWheneverThatOneIs() {
        SETTINGS_INDEX.filter { it.under != 0 }.forEach { entry ->
            val above = SETTINGS_INDEX.single { it.place == entry.place && it.title == entry.under }
            listOf(nothing, everything).forEach { now -> if (entry.shown(now)) assertTrue(above.shown(now)) }
        }
    }

    @Test
    fun noBlockOfTheIndexIsDroppedWhole() {
        val all = shown(everything)
        assertTrue(all.size >= 150)
        assertTrue(shown(nothing).size >= 115)
        assertTrue(all.count { it.place == SettingPlace.ADVANCED } >= 40)
    }
}
