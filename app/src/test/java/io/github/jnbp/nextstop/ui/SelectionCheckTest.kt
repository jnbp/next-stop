package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.Stop
import io.github.jnbp.nextstop.data.TransferComfort
import java.io.File
import java.nio.file.Files
import java.time.OffsetDateTime
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r66: the analysis of the selection check (SelectionCheck) finds nothing in captures as the app
 * makes them, and finds each kind of fault put into one. Made-up stops and lines (as SelectionCaptureTest).
 */
class SelectionCheckTest {
    private val start: OffsetDateTime = OffsetDateTime.parse("2026-01-05T17:00:00+01:00")
    private fun at(minutes: Long) = start.plusMinutes(minutes)
    private fun stop(id: String, lat: Double) = Stop("90000020$id", "Stop $id", lat, 13.0, null)
    private val home = stop("0", 52.00)
    private val sStation = stop("2", 52.01)
    private val uChange = stop("3", 52.03)
    private val uEnd = stop("7", 52.06)
    private val dest = stop("9", 52.07)

    private fun ride(line: String, product: String, from: Stop, to: Stop, leaves: Long, arrives: Long, trip: String = "$line-$leaves") = Leg(
        line, product, false, from.name, to.name, at(leaves), at(leaves), at(arrives), at(arrives),
        null, null, null, false, fromPlace = from, toPlace = to, tripId = trip, realtime = true,
    )

    private fun walk(from: Stop, to: Stop, leaves: Long, arrives: Long) = Leg(
        null, "walk", true, from.name, to.name, at(leaves), at(leaves), at(arrives), at(arrives), null, null, null, false, fromPlace = from, toPlace = to,
    )

    // A walk to the S-Bahn at [s], 11' ride, [gap] minutes to the U-Bahn (6'), 8' on foot.
    private fun journey(s: Long, gap: Long = 8) = Journey(
        listOf(walk(home, sStation, s - 10, s), ride("SA", "suburban", sStation, uChange, s, s + 11), ride("UA", "subway", uChange, uEnd, s + 11 + gap, s + 17 + gap), walk(uEnd, dest, s + 17 + gap, s + 25 + gap)),
    )

    /** Every ten minutes for an hour, relaxed changes. */
    private val hour = (0L..60L step 10).map { journey(20 + it) }

    private fun capture(level: TransferComfort, journeys: List<Journey> = hour): String =
        selectionCaptureJson(journeys, SelectionCaptureArgs(level, relaxedBufferMinutes = 10, now = at(5)), "Start", "Ziel")

    private fun file(text: String, name: String = "sel-test-normal-1.nsgz", noted: Map<String, String> = emptyMap()) = SelectionCaptureFile(name, text, noted)

    // The phone's capture judged (as for captures of this very build): an edited capture stands for a phone that decided wrongly.
    private fun kinds(text: String): Set<String> = SelectionCheck.checkCapture(file(text), onReplay = false).filter { it.violation }.map { it.kind }.toSet()

    private fun edit(text: String, change: (JSONObject) -> Unit): String = JSONObject(text).also(change).toString()

    private fun shownOf(root: JSONObject): JSONArray = root.getJSONObject("result").getJSONArray("shown")

    @Test
    fun capturesAsTheAppMakesThemHaveNoViolations() {
        for (level in TransferComfort.entries) {
            val text = capture(level)
            assertEquals("at $level", emptyList<String>(), SelectionCheck.checkCapture(file(text)).filter { it.violation }.map { it.kind + ": " + it.text })
        }
        // Zipped as the walkthrough writes them, too.
        assertEquals(emptySet<String>(), kinds(selectionCaptureText(capture(TransferComfort.Normal) + " ".repeat(SELECTION_CAPTURE_ZIP_CHARS))))
    }

    @Test
    fun aColumnToHurryForIsANoteNotAViolation() {
        // rv134: at 17:12 the walk of the first journey (17:10, S-Bahn 17:20) was due 2 minutes ago; brisk, it is made.
        val text = selectionCaptureJson(hour, SelectionCaptureArgs(TransferComfort.Normal, relaxedBufferMinutes = 10, now = at(12)), "Start", "Ziel")
        val findings = SelectionCheck.checkCapture(file(text))
        assertEquals(emptyList<String>(), findings.filter { it.violation }.map { it.kind + ": " + it.text })
        assertTrue(findings.map { it.kind }.toString(), findings.any { it.kind == "hurry" && !it.violation })
    }

    @Test
    fun aDominatedColumnToHurryForIsStillAViolation() {
        // rv134 review: at 17:12 the 17:20 S-Bahn is one to hurry for (its walk was due 17:10); its twin
        // with a change five minutes longer leaves with it and arrives later: still "dominated".
        val slower = journey(20, gap = 13)
        val text = selectionCaptureJson(hour + slower, SelectionCaptureArgs(TransferComfort.Normal, relaxedBufferMinutes = 10, now = at(12)), "Start", "Ziel")
        val shownSlower = edit(text) { root ->
            shownOf(root).put(slower.id)
            val list = root.getJSONArray("journeys")
            for (index in 0 until list.length()) list.getJSONObject(index).let { if (it.getString("id") == slower.id) it.put("decision", "shown") }
        }
        assertTrue("dominated" in kinds(shownSlower))
    }

    @Test
    fun theSameColumnTwiceIsFound() {
        val text = edit(capture(TransferComfort.Normal)) { root -> shownOf(root).put(shownOf(root).getString(0)) }
        val found = kinds(text)
        assertTrue(found.toString(), "twice" in found && "replay" in found)
    }

    @Test
    fun aWrongPlusNIsFound() {
        val text = edit(capture(TransferComfort.Normal)) { root -> root.getJSONObject("result").put("nextLevel", "Risky").put("nextCount", 4) }
        val found = kinds(text)
        assertTrue(found.toString(), "plus" in found && "replay" in found)
        // And the level bar that says another "+N" than the capture (r68: read from the segments' states, "levelOffers").
        val bar = mapOf("levelOffers" to "Relaxed= | Normal= | Risky=+2 | VeryRisky=", "level" to "Normal")
        assertTrue(SelectionCheck.checkCapture(file(capture(TransferComfort.Normal), noted = bar)).any { it.violation && it.kind == "plus" })
        assertTrue(SelectionCheck.checkCapture(file(capture(TransferComfort.Normal), noted = bar), onReplay = false).any { it.violation && it.kind == "plus" })
        // The names alone ("levelTexts": the "+N" is drawn without semantics) say nothing about it: not judged.
        val names = mapOf("levelTexts" to "Relaxed=Relaxed | Normal=Normal | Risky=Knapp | VeryRisky=Sprint", "level" to "Normal")
        val plain = capture(TransferComfort.Normal)
        val plainRoot = org.json.JSONObject(selectionCaptureUnzipped(plain)).getJSONObject("result")
        if (plainRoot.optInt("nextCount") > 0) assertTrue(SelectionCheck.checkCapture(file(plain, noted = names)).none { it.violation && it.kind == "plus" })
    }

    @Test
    fun judgedOnThisBuildsReplayWhatOnlyThePhoneDidIsANote() {
        // rv127: a capture whose columns this build would not make (here: edited, as after a change of
        // the logic): the replay that differs and the phone's findings are notes; the replay is judged.
        val text = edit(capture(TransferComfort.Normal)) { root -> shownOf(root).put(shownOf(root).getString(0)) }
        val findings = SelectionCheck.checkCapture(file(text))
        assertEquals(emptyList<String>(), findings.filter { it.violation }.map { it.kind + ": " + it.text })
        assertTrue(findings.any { it.kind == "replay" && it.text.startsWith(REPLAY_DIFFERS) })
        assertTrue(findings.any { it.kind == "twice" && it.text.endsWith("[on the phone only: this build's replay does not show it]") })
        // A capture that cannot be replayed stays a violation.
        val broken = edit(capture(TransferComfort.Normal)) { root -> root.put("level", "Nowhere") }
        assertTrue(SelectionCheck.checkCapture(file(broken)).any { it.violation })
    }

    @Test
    fun aHoleIsFound() {
        // Three columns in the middle hidden by a rule: 40 minutes without a column.
        val text = edit(capture(TransferComfort.Normal)) { root ->
            val shown = shownOf(root)
            val ids = (0 until shown.length()).map { shown.getString(it) }
            val gone = ids.subList(2, 5).toSet()
            root.getJSONObject("result").put("shown", JSONArray(ids.filter { it !in gone }))
            val list = root.getJSONArray("journeys")
            for (index in 0 until list.length()) list.getJSONObject(index).let { if (it.getString("id") in gone) it.put("decision", "pass:Outrun:" + ids[1]) }
        }
        assertTrue("hole" in kinds(text))
    }

    @Test
    fun aJourneyOutrunByTheColumnAtTheHolesEndIsNoHole() {
        // rv121: the same three hidden by the outrun rule behind the column at the end of the gap
        // (it leaves later, gets there no later): no column is missing.
        fun hiddenBy(hider: (List<String>) -> String) = edit(capture(TransferComfort.Normal)) { root ->
            val shown = shownOf(root)
            val ids = (0 until shown.length()).map { shown.getString(it) }
            val gone = ids.subList(2, 5).toSet()
            root.getJSONObject("result").put("shown", JSONArray(ids.filter { it !in gone }))
            val list = root.getJSONArray("journeys")
            for (index in 0 until list.length()) list.getJSONObject(index).let { if (it.getString("id") in gone) it.put("decision", "pass:Outrun:" + hider(ids)) }
        }
        assertTrue("hole" !in kinds(hiddenBy { it[5] }))
        // By a column further on (not at the end of the gap) it still is one.
        assertTrue("hole" in kinds(hiddenBy { it[6] }))
    }

    @Test
    fun theDresdenCaptureOf11DecemberHasNoHole() {
        // rv121, sel-p17dresden-normal-1 (wide run of 11 Dec): 35 minutes between the columns of 13:32
        // and 14:07; the only journey hidden inside, 14:04 (a walk to the very S1 of 14:07, then the
        // same FEX, under another name and trip id, and IC 2179), was outrun by the column of 14:07.
        // At Risky the 14:04 still counts for the headway of the gap 13:15 to 14:07 (as in fillHoles):
        // with the hidden 13:32, two departures 32 minutes apart, so 52 minutes are no hole there.
        for (name in listOf("sel-p17dresden-normal-1.nsgz", "sel-p17dresden-risky-1.nsgz")) {
            val text = javaClass.classLoader!!.getResourceAsStream("selection-captures/$name")?.bufferedReader()?.readText()
                ?: File("src/test/resources/selection-captures/$name").takeIf { it.isFile }?.readText()
                ?: File("app/src/test/resources/selection-captures/$name").readText()
            // rv123: the code now takes the 14:04 out as the same rides as the 14:07 from another source
            // (duplicateRides, no longer outrun): the replay differs on purpose, a note (rv127), nothing else may.
            val findings = SelectionCheck.checkCapture(file(text, name))
            assertEquals(name, emptyList<String>(), findings.filter { it.violation }.map { it.kind + ": " + it.text })
            assertTrue(name, findings.any { !it.violation && it.kind == "replay" && it.text.startsWith(REPLAY_DIFFERS) })
            val now = SelectionCheck.recaptured(file(text, name))
            assertEquals(name, emptyList<String>(), SelectionCheck.checkCapture(now).filter { it.violation }.map { it.kind + ": " + it.text })
        }
    }

    @Test
    fun aDominatedColumnIsFound() {
        // The 17:20 journey again, with a change five minutes longer: it leaves with it and arrives later.
        val slower = journey(20, gap = 13)
        val text = capture(TransferComfort.Normal, hour + slower)
        val shownSlower = edit(text) { root ->
            shownOf(root).put(slower.id)
            val list = root.getJSONArray("journeys")
            for (index in 0 until list.length()) list.getJSONObject(index).let { if (it.getString("id") == slower.id) it.put("decision", "shown") }
        }
        assertTrue("dominated" in kinds(shownSlower))
    }

    @Test
    fun anEarlierStartAwayFromNormalIsFound() {
        val text = edit(capture(TransferComfort.Risky)) { root ->
            val list = root.getJSONArray("journeys")
            list.getJSONObject(1).put("earlierStart", list.getJSONObject(0).getString("id"))
        }
        assertTrue("earlierStart" in kinds(text))
    }

    @Test
    fun aSonstTimeBeforeTheArrivalIsFound() {
        val text = edit(capture(TransferComfort.VeryRisky)) { root -> root.getJSONArray("journeys").getJSONObject(0).put("tail", at(0).toString()) }
        assertTrue("sonst" in kinds(text))
    }

    @Test
    fun aColumnThatGoesAndComesBackWithoutAnyChangeIsFound() {
        val calm = capture(TransferComfort.Normal)
        val without = edit(calm) { root ->
            val shown = shownOf(root)
            root.getJSONObject("result").put("shown", JSONArray((1 until shown.length()).map { shown.getString(it) }))
        }
        val series = listOf(calm, without, calm).mapIndexed { index, text -> file(text, "sel-test-normal-${index + 1}.nsgz", mapOf("kind" to "held", "n" to "${index + 1}")) }
        val found = SelectionCheck.checkSeries(series, onReplay = false)
        assertTrue(found.any { it.kind == "flicker" && it.violation && it.file == "sel-test-normal-2.nsgz" })
        // rv127: judged on this build's replay the column stays: the phone's flicker is a note.
        val replayed = SelectionCheck.checkSeries(series)
        assertTrue(replayed.toString(), replayed.none { it.violation })
        assertTrue(replayed.any { it.kind == "flicker" && !it.violation && it.file == "sel-test-normal-2.nsgz" })
        // Three captures of the same selection: nothing to say.
        assertEquals(emptyList<SelectionFinding>(), SelectionCheck.checkSeries(listOf(calm, calm, calm).mapIndexed { index, text -> file(text, "sel-test-normal-${index + 1}.nsgz") }))
    }

    @Test
    fun theReportHasALinePerPairAndLevel() {
        val dir = Files.createTempDirectory("selcheck").toFile()
        try {
            File(dir, "sel-test-normal-1.nsgz").writeText(selectionCaptureText(capture(TransferComfort.Normal) + " ".repeat(SELECTION_CAPTURE_ZIP_CHARS)))
            File(dir, "sel-test-risky-1.nsgz").writeText(capture(TransferComfort.Risky))
            File(dir, "manifest.tsv").writeText("file\tpair\tlevel\tn\tkind\tscreenshot\nsel-test-normal-1.nsgz\ttest\tNormal\t1\tsingle\tsel-test-normal-1.png\n")
            val report = SelectionCheck.report(dir)
            assertTrue(report, report.contains("| test | Normal | 1 |") && report.contains("| test | Risky | 1 |") && report.contains("sel-test-normal-1.png"))
            assertTrue(report, report.contains("- violations: 0,"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun poolPairsComeApartWithHowTheRunPickedThem() {
        val dir = Files.createTempDirectory("selcheck").toFile()
        try {
            File(dir, "sel-01direct-normal-1.nsgz").writeText(capture(TransferComfort.Normal))
            File(dir, "sel-p05u8-risky-1.nsgz").writeText(capture(TransferComfort.Risky))
            File(dir, "report.json").writeText(
                JSONObject().put("mode", "day").put("runDate", "2026-12-11").put("pairs", JSONArray(listOf("01direct", "p05u8")))
                    .put("poolPick", JSONArray(listOf("p05u8"))).put("worldPairs", JSONArray()).toString(),
            )
            val report = SelectionCheck.report(dir)
            assertTrue(report, report.contains("- violations: 0,"))
            assertTrue(report, report.contains("- run: day, 2026-12-11, pool pick: p05u8"))
            assertTrue(report, report.contains("pool pairs: violations 0"))
            val fixedAt = report.indexOf("| 01direct | Normal |")
            val poolHead = report.indexOf("### Pool pairs")
            val poolAt = report.indexOf("| p05u8 | Risky |")
            assertTrue(report, fixedAt in 0 until poolHead && poolHead < poolAt)
            // An older folder (no report.json, no pool): as before, without the lines of the pool.
            File(dir, "report.json").delete()
            File(dir, "sel-p05u8-risky-1.nsgz").delete()
            assertTrue(SelectionCheck.report(dir).let { !it.contains("Pool pairs") && !it.contains("- run:") })
        } finally {
            dir.deleteRecursively()
        }
    }

    // Every ride of every journey of the capture cancelled (the capture keeps the flag only where set).
    private fun cancelAll(journeys: JSONArray) {
        for (index in 0 until journeys.length()) {
            val legs = journeys.getJSONObject(index).getJSONObject("journey").getJSONArray("legs")
            for (at in 0 until legs.length()) legs.getJSONObject(at).let { leg -> if (!leg.optBoolean("walking")) leg.put("cancelled", true) }
        }
    }

    /** rv131 (New York, 11.12.): every column of a pair abroad "Fällt aus" is a violation; one column that goes is not. */
    @Test
    fun aPairAbroadWithEveryColumnCancelledIsAViolation() {
        val text = capture(TransferComfort.Normal)
        val cancelled = edit(text) { root -> cancelAll(root.getJSONArray("journeys")) }
        val found = SelectionCheck.allCancelledAbroad(file(cancelled, "sel-p24nyc-normal-1.nsgz"))
        assertTrue(found?.text, found != null && found.violation && found.kind == "cancelled")
        assertTrue(SelectionCheck.checkCapture(file(cancelled, "sel-p24nyc-normal-1.nsgz"), world = true).any { it.kind == "cancelled" && it.violation })
        assertEquals(null, SelectionCheck.allCancelledAbroad(file(text, "sel-p24nyc-normal-1.nsgz")))
        assertTrue(SelectionCheck.checkCapture(file(text, "sel-p24nyc-normal-1.nsgz"), world = true).none { it.kind == "cancelled" })
    }

    @Test
    fun aPairAbroadMissingItsDataIsANote() {
        // A search abroad that found nothing: nothing to judge, at home as abroad.
        val empty = edit(capture(TransferComfort.Normal)) { root -> root.put("journeys", JSONArray()).getJSONObject("result").put("shown", JSONArray()) }
        assertTrue(SelectionCheck.checkCapture(file(empty, "sel-p20paris-normal-1.nsgz"), world = true).none { it.violation })
        // A capture without its journeys: a violation at home, a note abroad.
        val cut = "{\"level\":\"Normal\"}"
        val home = SelectionCheck.checkCapture(file(cut, "sel-01direct-normal-1.nsgz"))
        assertTrue(home.joinToString { it.text }, home.any { it.violation })
        val abroad = SelectionCheck.checkCapture(file(cut, "sel-p20paris-normal-1.nsgz"), world = true)
        assertTrue(abroad.joinToString { it.text }, abroad.isNotEmpty() && abroad.none { it.violation })
        // In the report: a note there, and no end to the report.
        val dir = Files.createTempDirectory("selcheck").toFile()
        try {
            File(dir, "sel-p20paris-normal-1.nsgz").writeText("{\"level\":\"Normal\"}")
            File(dir, "sel-p21wien-normal-1.nsgz").writeText(capture(TransferComfort.Normal))
            File(dir, "report.json").writeText(JSONObject().put("mode", "wide").put("worldPairs", JSONArray(listOf("p20paris", "p21wien"))).toString())
            val report = SelectionCheck.report(dir)
            assertTrue(report, report.contains("- violations: 0,") && report.contains("## Pool pairs: notes") && report.contains("pairs abroad"))
            // A fixed pair with the same capture: a violation.
            File(dir, "report.json").delete()
            File(dir, "sel-p20paris-normal-1.nsgz").renameTo(File(dir, "sel-01direct-normal-1.nsgz"))
            assertTrue(SelectionCheck.report(dir).contains("## Violations"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun poolPairIds() {
        assertTrue(isPoolPair("p01spandau") && isPoolPair("p24nyc"))
        assertTrue(!isPoolPair("01direct") && !isPoolPair("11dresden") && !isPoolPair("test") && !isPoolPair("pairs"))
    }

    // rv86: the level bar read while the search still paged in journeys (9 Dec, 03two Risky: bar +6, capture +5).
    private val barRisky2 = "Relaxed= | Normal= | Risky=+2 | VeryRisky="

    private fun barFindings(noted: Map<String, String>, next: SelectionCaptureFile? = null): List<SelectionFinding> =
        SelectionCheck.checkCapture(file(capture(TransferComfort.Normal), "sel-test-normal-1.nsgz", noted), next).filter { it.kind == "plus" }

    @Test
    fun aLevelBarOfALongerListIsANote() {
        // The walkthrough noted the journeys when it read the bar: more than the capture holds, a note.
        val grew = barFindings(mapOf("levelOffers" to barRisky2, "journeysAtRead" to "${hour.size + 4}"))
        assertTrue(grew.joinToString { it.text }, grew.isNotEmpty() && grew.none { it.violation } && grew.all { "grew" in it.text })
        // The same list at the read: the bar is wrong, a violation.
        assertTrue(barFindings(mapOf("levelOffers" to barRisky2, "journeysAtRead" to "${hour.size}")).any { it.violation })
    }

    @Test
    fun anOlderFolderJudgesTheBarByTheNextCapture() {
        val held = mapOf("levelOffers" to barRisky2, "kind" to "held", "n" to "1")
        fun next(journeys: List<Journey>, count: Int) = file(
            edit(capture(TransferComfort.Normal, journeys)) { root -> root.getJSONObject("result").put("nextLevel", "Risky").put("nextCount", count) },
            "sel-test-normal-2.nsgz", mapOf("kind" to "held", "n" to "2"),
        )
        val longer = hour + journey(90)
        // A longer list next whose "+N" at the bar's level reaches the bar's: a note.
        assertTrue(barFindings(held, next(longer, 3)).let { found -> found.isNotEmpty() && found.none { it.violation } })
        assertTrue(barFindings(held, next(longer, 2)).none { it.violation })
        // The same list next, or one that offers fewer than the bar said: still a violation.
        assertTrue(barFindings(held, next(hour, 3)).any { it.violation })
        assertTrue(barFindings(held, next(longer, 1)).any { it.violation })
        // No capture after it: a violation, as before.
        assertTrue(barFindings(held).any { it.violation })
    }

    @Test
    fun theReportPairsEachHeldCaptureWithTheNext() {
        val captures = listOf(3, 1, 2).map { n -> file(capture(TransferComfort.Normal), "sel-test-normal-$n.nsgz", mapOf("kind" to "held", "n" to "$n", "pair" to "test")) } +
            file(capture(TransferComfort.Risky), "sel-test-risky-1.nsgz", mapOf("kind" to "single", "n" to "1", "pair" to "test"))
        val next = SelectionCheck.nextInSeries(captures).mapValues { it.value.file }
        assertEquals(mapOf("sel-test-normal-1.nsgz" to "sel-test-normal-2.nsgz", "sel-test-normal-2.nsgz" to "sel-test-normal-3.nsgz"), next)
    }

    @Test
    fun theAnalysisNeverOverwritesTheWalkthroughsReport() {
        val dir = Files.createTempDirectory("selcheck").toFile()
        try {
            File(dir, "report.md").writeText("walkthrough")
            assertEquals(null, selectionReportTarget(dir, File(dir, "report.md").path))
            assertEquals(null, selectionReportTarget(dir, File(File(dir, "."), "report.md").path))
            assertEquals(File(dir, "sc-report.md"), selectionReportTarget(dir, null))
            assertEquals(File(dir, "other.md"), selectionReportTarget(dir, File(dir, "other.md").path))
            assertEquals("walkthrough", File(dir, "report.md").readText())
        } finally {
            dir.deleteRecursively()
        }
    }
}
