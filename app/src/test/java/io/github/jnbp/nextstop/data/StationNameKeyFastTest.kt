package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * [stationNameKey] tries each of its patterns only where it can match: the keys are the same as
 * those of all patterns applied (the reference below, as it was), and so are [normalStationId]
 * and [normalLine] with their quick paths. Made-up names.
 */
class StationNameKeyFastTest {
    private fun reference(name: String): String {
        var text = name.lowercase()
            .replace(Regex("\\(.*?\\)"), " ")
            .replace("straße", "str").replace("strasse", "str")
            .replace(Regex("[^a-z0-9äöüß]+"), " ")
            .trim()
        text = text.replace(Regex("^(s u|s|u)\\s+"), "")
        text = text.replace(Regex("(\\s+(s|u|re|rb)\\d+)+$"), "")
        text = text.removePrefix("berlin ").removeSuffix(" berlin").removeSuffix(" bhf").trim()
        return text.replace(" ", "")
    }

    private val names = listOf(
        "", " ", "Hauptbahnhof", "S+U Musterstadt Hbf", "S Beispielweg", "U Teststraße (Nord)", "s u", "S", "u ",
        "S+U Ostkreuz Bhf (Berlin)", "Musterplatz S2 U7", "Feldweg RE1", "Am Hang rb 12", "Linie 5", "Zentrum 12",
        "Berlin Musterbahnhof", "Musterdorf, Berlin", "Ährenfeld–Süd / Ost", "A  -  B", "(nur Klammer)", "Ufer (A) (B) Mitte",
        "Ölmühle Strasse 3", "S  U  Doppelt", "Großer Weg\tOst", "U Ü-Bahn", "s-bahn u5", "Weg 😀 Ende", "Bhf Nord bhf",
        "İstasyon", "ẞ Groß", "U2", "S1 S2", "Ring S41 S42", "Neu (Bus) s1",
    )

    @Test
    fun keysAreThoseOfAllPatterns() {
        for (name in names) assertEquals(name, reference(name), stationNameKey(name))
    }

    @Test
    fun separatorsAsTheirPattern() {
        for (name in names.map { it.lowercase() }) assertEquals(name, name.replace(Regex("[^a-z0-9äöüß]+"), " "), separatorsToSpace(name))
        val plain = "abcäöüß09"
        assertSame(plain, separatorsToSpace(plain))
    }

    @Test
    fun stationIdsAndLinesAsBefore() {
        assertEquals("900100003", normalStationId("900000100003"))
        assertEquals("900100003", normalStationId("de:11000:900100003::2"))
        assertEquals("678", normalStationId("de:12345:678"))
        assertEquals("1234", normalStationId("1234"))
        assertEquals("S2", normalLine("S 2"))
        assertEquals("M41", normalLine("Bus  M41"))
        assertEquals("M41", normalLine(" Bus\tM41 "))
        assertEquals("U7", normalLine("U7"))
    }
}
