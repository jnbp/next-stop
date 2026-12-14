package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/**
 * The summary of a recurring trip ("Mo–Fr · Ankunft bis 08:00") as the strings give it in both
 * languages: whole words for departure and arrival, not the timetable shorthand "ab"/"an".
 */
class RepeatSummaryWordingTest {
    private val main: File = listOf("src/main", "app/src/main").map(::File).first { it.isDirectory }

    private fun string(folder: String, name: String): String {
        val text = File(main, "res/$folder").listFiles().orEmpty()
            .filter { it.name.startsWith("strings") }
            .joinToString("\n") { it.readText() }
        val raw = Regex("<string name=\"$name\">([^<]*)</string>").find(text)!!.groupValues[1]
        return raw.replace("\\'", "'")
    }

    private fun summary(folder: String, name: String, days: String): String =
        String.format(string(folder, name), days, "08:00")

    @Test
    fun germanSummaryReadsAnkunftBisAndAbfahrt() {
        assertEquals("Mo–Fr · Ankunft bis 08:00", summary("values-de", "rv88_repeat_summary_arrive", "Mo–Fr"))
        assertEquals("Mo–Fr · Abfahrt 08:00", summary("values-de", "rv88_repeat_summary_depart", "Mo–Fr"))
    }

    @Test
    fun englishSummaryReadsArriveByAndDepart() {
        assertEquals("Mon–Fri · Arrive by 08:00", summary("values", "rv88_repeat_summary_arrive", "Mon–Fri"))
        assertEquals("Mon–Fri · Depart 08:00", summary("values", "rv88_repeat_summary_depart", "Mon–Fri"))
    }
}
