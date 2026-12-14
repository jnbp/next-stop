package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.MissInputs
import io.github.jnbp.nextstop.data.NextRun
import io.github.jnbp.nextstop.data.Stop
import io.github.jnbp.nextstop.data.Stopover
import io.github.jnbp.nextstop.data.TransferComfort
import io.github.jnbp.nextstop.data.missChanges
import java.time.OffsetDateTime
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** r47: "Diagramm-Auswahl kopieren": the capture of a selection replays to the same decisions. Made-up stops and lines (as JourneySelectionR47Test). */
class SelectionCaptureTest {
    private val start: OffsetDateTime = OffsetDateTime.parse("2026-01-05T17:00:00+01:00")
    private fun at(minutes: Long) = start.plusMinutes(minutes)
    private fun stop(id: String, lat: Double) = Stop("90000010$id", "Stop $id", lat, 13.0, null)
    private val home = stop("0", 52.00)
    private val busStop = stop("1", 52.002)
    private val sStation = stop("2", 52.01)
    private val uChange = stop("3", 52.03)
    private val ring1 = stop("4", 52.025)
    private val ring2 = stop("5", 52.04)
    private val reStation = stop("6", 52.012)
    private val uEnd = stop("7", 52.06)
    private val dest = stop("9", 52.07)

    private fun ride(line: String, product: String, from: Stop, to: Stop, leaves: Long, arrives: Long, trip: String = "$line-$leaves", late: Long = 0) = Leg(
        line, product, false, from.name, to.name, at(leaves + late), at(leaves), at(arrives + late), at(arrives),
        null, null, null, false, fromPlace = from, toPlace = to, tripId = trip, realtime = true,
    )
    private fun walk(from: Stop, to: Stop, leaves: Long, arrives: Long) = Leg(
        null, "walk", true, from.name, to.name, at(leaves), at(leaves), at(arrives), at(arrives), null, null, null, false, fromPlace = from, toPlace = to,
    )

    // A walk of 11' to the S-Bahn, the S-Bahn [s] minutes after 17:00 (11' ride), a 3' change to the U-Bahn (6'), 8' on foot.
    private fun walkS(s: Long, line: String = "SA", late: Long = 0) = Journey(
        listOf(walk(home, sStation, s - 10, s), ride(line, "suburban", sStation, uChange, s, s + 11, late = late), ride("UA", "subway", uChange, uEnd, s + 14, s + 20), walk(uEnd, dest, s + 20, s + 28)),
    )

    // The bus 2' earlier to the same S-Bahn (2' change: Sprint), then as [walkS].
    private fun busS(s: Long, late: Long = 0) = Journey(
        listOf(walk(home, busStop, s - 8, s - 6), ride("X1", "bus", busStop, sStation, s - 6, s - 2), ride("SA", "suburban", sStation, uChange, s, s + 11, late = late), ride("UA", "subway", uChange, uEnd, s + 14, s + 20), walk(uEnd, dest, s + 20, s + 28)),
    )

    // The bus to the same S-Bahn, off at the ring (2'), the ring (2'), another U-Bahn: three changes, the same arrival.
    private fun busRing(s: Long) = Journey(
        listOf(walk(home, busStop, s - 8, s - 6), ride("X1", "bus", busStop, sStation, s - 6, s - 2), ride("SA", "suburban", sStation, ring1, s, s + 7), ride("SR", "suburban", ring1, ring2, s + 9, s + 13), ride("UB", "subway", ring2, uEnd, s + 15, s + 21), walk(uEnd, dest, s + 21, s + 28)),
    )

    // 17:27: 10' on foot, a regional train, the ring (6'), a U-Bahn (6'): Normal, two changes, 18:09.
    private val re1727 = Journey(
        listOf(walk(home, reStation, 27, 37), ride("RE9", "regional", reStation, ring1, 37, 40), ride("SR", "suburban", ring1, ring2, 46, 49), ride("UB", "subway", ring2, uEnd, 55, 61), walk(uEnd, dest, 61, 69)),
    )

    @Test
    fun theCaptureReplaysToTheSameDecisions() {
        val a1 = walkS(31)
        val a2 = busS(31)
        val a3 = busRing(31)
        val all = listOf(a1, a2, a3, re1727) + listOf(41L, 51L).map { walkS(it) }
        // A board for A1's change: the next U-Bahn 10 minutes later, with its course.
        val change = missChanges(a1).first()
        val nextU = ride("UA", "subway", uChange, uEnd, 55, 61, trip = "UA-55")
        val board = listOf(NextRun(nextU, listOf(Stopover(uEnd.name, at(61), at(61), uEnd))))
        val inputs = MissInputs(mapOf(change.key to board), emptyMap())
        val args = SelectionCaptureArgs(TransferComfort.VeryRisky, emptySet(), 10, at(13), false, emptySet(), inputs, true)
        val text = selectionCaptureJson(all, args, "Start", "Ziel")
        // Zipped as for the clipboard where it is long, and read back the same.
        assertEquals(text, selectionCaptureUnzipped(selectionCaptureText(text + " ".repeat(SELECTION_CAPTURE_ZIP_CHARS))).trim())
        val root = JSONObject(text)
        assertEquals("VeryRisky", root.getString("level"))
        assertEquals(all.size, root.getJSONArray("journeys").length())
        assertEquals(1, root.getJSONObject("boards").length())
        val (selection, decisions) = selectionCaptureReplay(text)!!
        val direct = journeySelection(all, TransferComfort.VeryRisky, keep = emptySet(), relaxedBufferMinutes = 10, now = at(13), missInputs = inputs)
        assertEquals(direct.shown!!.map { it.id }, selection.shown!!.map { it.id })
        assertEquals(direct.tails, selection.tails)
        val captured = (0 until root.getJSONArray("journeys").length()).associate { index ->
            root.getJSONArray("journeys").getJSONObject(index).let { it.getString("id") to it.getString("decision") }
        }
        assertEquals(captured, decisions)
        assertTrue(decisions.getValue(a2.id).startsWith("pass:Simpler"))
        assertNotNull(direct.tails[a1.id])
    }

    @Test
    fun aCaptureTooLongForTheClipboardLosesDetailAndIsRefusedAtLast() {
        val a1 = walkS(31)
        val all = listOf(a1, busS(31), busRing(31), re1727)
        val change = missChanges(a1).first()
        val nextU = ride("UA", "subway", uChange, uEnd, 55, 61, trip = "UA-55")
        val inputs = MissInputs(mapOf(change.key to listOf(NextRun(nextU, listOf(Stopover(uEnd.name, at(61), at(61), uEnd))))), emptyMap())
        val args = SelectionCaptureArgs(TransferComfort.VeryRisky, emptySet(), 10, at(13), false, emptySet(), inputs, true)
        // The selection is made once; the text of every detail is written from that one run.
        val run = selectionCaptureRun(all, args)
        val lengths = (SELECTION_CAPTURE_FULL..SELECTION_CAPTURE_NO_BOARDS).map { captureJson(run, "Start", "Ziel", "", it).length }
        assertTrue(lengths.zipWithNext().all { (more, less) -> more >= less })
        assertTrue(lengths.last() < lengths[SELECTION_CAPTURE_NO_COURSES] && lengths[SELECTION_CAPTURE_NO_COURSES] < lengths.first())
        val whole = selectionCaptureClip(run, "Start", "Ziel")
        assertEquals(SELECTION_CAPTURE_FULL, whole.detail)
        assertEquals(1, JSONObject(whole.text!!).getJSONObject("boards").length())
        val less = selectionCaptureClip(run, "Start", "Ziel", maxChars = lengths.first() - 1)
        assertTrue(less.detail > SELECTION_CAPTURE_FULL && less.text!!.length < lengths.first())
        val least = selectionCaptureClip(run, "Start", "Ziel", maxChars = lengths.last())
        assertEquals(SELECTION_CAPTURE_NO_BOARDS, least.detail)
        val root = JSONObject(least.text!!)
        assertEquals(SELECTION_CAPTURE_NO_BOARDS, root.getInt("detail"))
        assertTrue(!root.has("boards") && !root.has("pages"))
        // Still a capture: the journeys, the arguments and the decisions of the phone.
        assertEquals(all.map { it.id }, selectionCaptureOf(least.text!!)!!.first.map { it.id })
        assertEquals(null, selectionCaptureClip(run, "Start", "Ziel", maxChars = lengths.last() - 1).text)
    }
}
