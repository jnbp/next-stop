package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.File

/**
 * rv141: the size of station data, in both languages. Once loaded it is what lies on the phone
 * ("1,8 von 4,2 MB auf dem Handy"); before loading it stays the download ("Stationsdaten zum
 * Laden · 1,8 MB"). Checked on every place that shows it: the page "Regionen & Daten" (country
 * line, the list of what is downloaded, a region's state), the entry in the settings, and the
 * card of the region you are in (setup and start page).
 */
class RegionsSizeWordingTest {
    private val main: File = listOf("src/main", "app/src/main").map(::File).first { it.isDirectory }

    private fun strings(folder: String): String = File(main, "res/$folder").listFiles().orEmpty()
        .filter { it.name.startsWith("strings") }
        .joinToString("\n") { it.readText() }

    private fun string(folder: String, name: String): String =
        Regex("<string name=\"$name\">([^<]*)</string>").find(strings(folder))!!.groupValues[1].replace("\\'", "'")

    private fun de(name: String, vararg args: Any) = String.format(string("values-de", name), *args)
    private fun en(name: String, vararg args: Any) = String.format(string("values", name), *args)

    @Test
    fun loadedSizesSayOnThePhone() {
        assertEquals("1,8 von 4,2 MB auf dem Handy", de("r61_country_loaded", "1,8", "4,2"))
        assertEquals("1.8 of 4.2 MB on the phone", en("r61_country_loaded", "1.8", "4.2"))
        assertEquals("1 Region · 1,8 MB auf dem Handy", de("r61_manager_one", "1,8"))
        assertEquals("1 region · 1.8 MB on the phone", en("r61_manager_one", "1.8"))
        assertEquals("3 Regionen · 5,4 MB auf dem Handy", de("r61_manager_many", 3, "5,4"))
        assertEquals("3 regions · 5.4 MB on the phone", en("r61_manager_many", 3, "5.4"))
        assertEquals("1,8 MB auf dem Handy · Stand 1.12.", de("r53_state_installed", "1,8", "1.12."))
        assertEquals("1.8 MB on the phone · data of Dec 1", en("r53_state_installed", "1.8", "Dec 1"))
        assertEquals("1,8 MB auf dem Handy", de("rv141_state_on_phone", "1,8"))
        assertEquals("1.8 MB on the phone", en("rv141_state_on_phone", "1.8"))
        assertEquals("2 geladen · 3,6 MB auf dem Handy", de("r53_regions_summary_installed", 2, "3,6"))
        assertEquals("2 downloaded · 3.6 MB on the phone", en("r53_regions_summary_installed", 2, "3.6"))
        assertEquals("Alle Regionen · 3,6 MB auf dem Handy", de("r53_regions_list", "3,6"))
        assertEquals("All regions · 3.6 MB on the phone", en("r53_regions_list", "3.6"))
    }

    @Test
    fun sizesBeforeLoadingStayTheDownload() {
        assertEquals("Stationsdaten zum Laden · 1,8 MB", de("r61_country_available", "1,8"))
        assertEquals("Station data to load · 1.8 MB", en("r61_country_available", "1.8"))
        assertEquals("Laden (1,8 MB)", de("r61_here_load", "1,8"))
        assertEquals("1,8 MB", de("rv70_mb", "1,8"))
    }

    @Test
    fun noSizeIsCalledLoadedAnyMore() {
        for ((folder, word) in listOf("values-de" to "MB geladen", "values" to "MB loaded", "values" to "MB downloaded")) {
            assertFalse("$folder still says '$word'", strings(folder).contains(word))
        }
    }

    @Test
    fun theRegionCardSaysOnThePhoneOnlyOnceLoaded() {
        val card = File(main, "java/io/github/jnbp/nextstop/ui/RegionDetected.kt").readText()
        assertEquals(true, card.contains("R.string.rv141_state_on_phone"))
    }
}
