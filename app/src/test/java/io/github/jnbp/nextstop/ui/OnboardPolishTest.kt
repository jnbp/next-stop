package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** rv169: the slim tip "Neu: …" (A3) and the plain, coming-in pictures of the setup's list-or-chart choice (B5). */
class OnboardPolishTest {
    // Gradle runs unit tests from app/, the checks from the repo root: both find the files.
    private fun res(path: String): File = listOf(File("src/main/res/$path"), File("app/src/main/res/$path")).first { it.exists() }

    private fun strings(locale: String): String = res("values$locale/strings_rv119import.xml").readText()

    private fun text(xml: String, name: String): String? =
        Regex("<string name=\"$name\">(.*?)</string>").find(xml)?.groupValues?.get(1)

    @Test
    fun theTipsOwnButtonSaysMoreOrLess() {
        assertEquals(R.string.rv169_tip_more, tipToggleLabel(open = false))
        assertEquals(R.string.rv169_tip_less, tipToggleLabel(open = true))
    }

    @Test
    fun theTipIsShortInBothLanguages() {
        for (locale in listOf("", "-de")) {
            val xml = strings(locale)
            for (name in listOf("rv169_tip_new", "rv169_tip_line", "rv169_tip_more", "rv169_tip_less", "rv169_preview_until", "trip_import_tip", "trip_import_tip_open", "trip_import_tip_close")) {
                assertTrue("$name missing in values$locale", !text(xml, name).isNullOrBlank())
            }
            val line = text(xml, "rv169_tip_line")!!
            assertTrue("one short line: $line", line.length <= 40)
            val body = text(xml, "trip_import_tip")!!
            assertFalse("the long text of 0.4 is gone: $body", body.contains("0.4"))
            assertTrue("one or two sentences: $body", body.length <= 130)
        }
        assertEquals("Ausprobieren", text(strings("-de"), "trip_import_tip_open"))
        assertEquals("Mehr", text(strings("-de"), "rv169_tip_more"))
    }

    @Test
    fun picturesPlayOnFirstShowAndWhenPicked() {
        assertTrue(picturePlays(first = true, selected = false))
        assertTrue(picturePlays(first = true, selected = true))
        assertTrue(picturePlays(first = false, selected = true))
        assertFalse(picturePlays(first = false, selected = false))
    }

    @Test
    fun columnsComeInOneAfterAnother() {
        assertEquals(listOf(0L, 120L, 240L), (0..2).map { pictureDelay(it) })
        assertTrue(TIP_UNFOLD_MILLIS in 200..400)
    }
}
