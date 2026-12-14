package io.github.jnbp.nextstop.wear.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RunNoticesTest {
    private fun dep(warnings: List<String> = emptyList(), notices: List<RunNotice> = emptyList()) =
        Departure("M10", "tram", "Hbf", 1L, 0, null, false, warnings = warnings, notices = notices)

    @Test
    fun theHeadlineAloneIsNotTheWholeNotice() {
        // BVG: "summary" is the headline, "text" says what happens.
        val notice = runNotice("Störung.", "Wegen eines Polizeieinsatzes <br/>fahren die Busse eine Umleitung. <a href=\"https://x\">[MEHR/MORE]</a>")
        assertEquals("Störung.", notice!!.title)
        assertEquals("Wegen eines Polizeieinsatzes\nfahren die Busse eine Umleitung.", notice.body)
    }

    @Test
    fun aTextThatRepeatsTheHeadlineIsDropped() {
        assertEquals(RunNotice("Bauarbeiten", ""), runNotice("Bauarbeiten", "Bauarbeiten."))
        assertEquals(RunNotice("", "Nur Text"), runNotice(null, "Nur Text"))
        assertNull(runNotice(" ", "<br>"))
    }

    @Test
    fun entitiesAndSpacesArePlain() {
        assertEquals("A & B <C>\nD", noticePlainText("A &amp;  B &lt;C&gt;<p>D</p>"))
        // A name in brackets stays.
        assertEquals("S+U Alexanderplatz [Grunerstr.]", noticePlainText("S+U Alexanderplatz [Grunerstr.] [KARTE/MAPS]"))
    }

    @Test
    fun theBoardShowsEachNoticeOnceInBoardOrder() {
        val a = RunNotice("Störung.", "Umleitung über X.")
        val b = RunNotice("Bauarbeiten", "Ersatzverkehr.")
        val board = listOf(dep(notices = listOf(a)), dep(notices = listOf(b, a)), dep(warnings = listOf("Störung.")))
        // The headline alone of the third run gives way to the full notice of the same title.
        assertEquals(listOf(a, b), boardNotices(board))
    }

    @Test
    fun headlinesAloneStillShowFromAnOlderSource() {
        assertEquals(listOf(RunNotice("Aufzug defekt", "")), boardNotices(listOf(dep(warnings = listOf("Aufzug defekt")))))
        assertEquals(emptyList<RunNotice>(), boardNotices(listOf(dep())))
    }

    @Test
    fun thePhoneSendsEachNoticeOnceForTheBoard() {
        val table = parseNoticeTable(JSONArray().put(JSONObject().put("title", "Störung.").put("body", "Umleitung.")).put(JSONObject()))
        assertEquals(listOf(RunNotice("Störung.", "Umleitung."), null), table)
        assertEquals(listOf(RunNotice("Störung.", "Umleitung.")), noticesAt(JSONArray().put(0).put(0).put(1).put(7), table))
        // An older phone sends neither: nothing breaks.
        assertEquals(emptyList<RunNotice>(), noticesAt(null, parseNoticeTable(null)))
    }

    @Test
    fun liftNoticesLeaveTheBoardAndItsCountUnlessThePhoneShowsThem() {
        // rv196: "Aufzug außer Betrieb (+1)" only for step-free travel, as on the phone.
        val board = listOf(dep(warnings = listOf("Aufzug außer Betrieb", "Umleitung")))
        assertEquals(listOf(RunNotice("Umleitung", "")), boardNotices(board, liftNotices = false))
        assertEquals(2, boardNotices(board, liftNotices = true).size)
        assertEquals("Umleitung" to 0, boardDisruption(board, liftNotices = false))
        assertEquals("Aufzug außer Betrieb" to 1, boardDisruption(board, liftNotices = true))
    }
}
