package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.ChangeCapMemory
import io.github.jnbp.nextstop.data.ChangeRatings
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.MissInputs
import io.github.jnbp.nextstop.data.Stop
import io.github.jnbp.nextstop.data.TransferComfort
import io.github.jnbp.nextstop.data.journeyChangesOf
import io.github.jnbp.nextstop.data.journeyComfort
import java.time.OffsetDateTime
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r68: a replay rates the changes as the phone noted them in the capture. The phone measures a
 * change by its station data (walks of OpenStreetMap, platform positions), which a replay on
 * another machine lacks: at one station it needed 3 minutes more there, so twins were
 * "dominated" on the phone and "clearlyWorse" in the replay. Made-up stops and lines.
 */
class SelectionCaptureRatingsTest {
    private val start: OffsetDateTime = OffsetDateTime.parse("2026-01-05T17:00:00+01:00")
    private fun at(minutes: Long) = start.plusMinutes(minutes)
    private fun stop(id: String, lat: Double) = Stop("90000020$id", "Stop $id", lat, 13.0, null)
    private val a = stop("1", 52.00)
    private val b = stop("2", 52.01)
    private val c = stop("3", 52.03)

    private fun ride(line: String, from: Stop, to: Stop, leaves: Long, arrives: Long) = Leg(
        line, "suburban", false, from.name, to.name, at(leaves), at(leaves), at(arrives), at(arrives),
        null, null, null, false, fromPlace = from, toPlace = to, tripId = "$line-$leaves", realtime = true,
    )

    // SA at [s] to the middle (10'), a change of [gap] minutes to SB (10').
    private fun journey(s: Long, gap: Long) = Journey(listOf(ride("SA", a, b, s, s + 10), ride("SB", b, c, s + 10 + gap, s + 20 + gap)))

    private val journeys = listOf(journey(0, 12), journey(10, 12), journey(20, 12))

    /** The capture of [journeys] at Normal, with the first change of the second journey noted as [spare] / [rating]. */
    private fun capture(spare: Long, rating: String, next: Int? = null): Pair<String, String> {
        ChangeRatings.clear()
        ChangeCapMemory.clear()
        val root = JSONObject(selectionCaptureUnzipped(selectionCaptureJson(journeys, SelectionCaptureArgs(TransferComfort.Normal, now = at(-5)), "A", "C")))
        val entry = root.getJSONArray("journeys").getJSONObject(1)
        val change = entry.getJSONArray("changes").getJSONObject(0)
        change.put("spare", spare).put("rating", rating)
        if (next != null) change.put("next", next)
        ChangeRatings.clear()
        return root.toString() to entry.getString("id")
    }

    @Test
    fun theReplayRatesAsThePhoneNoted() {
        val (text, id) = capture(-4, "VeryRisky")
        val (parsed, _) = selectionCaptureOf(text)!!
        assertTrue(selectionCaptureSeedRatings(text, parsed).isEmpty())
        val journey = parsed.first { it.id == id }
        assertEquals(-4L, journeyChangesOf(journey).single().spare)
        assertEquals(TransferComfort.VeryRisky, journeyComfort(journey))
        // The replay at Normal leaves it out by its level, as the phone's rating says (this machine rates it Relaxed).
        val replay = selectionCaptureReplay(text)
        assertNotNull(replay)
        assertEquals("level", replay!!.second[id])
        assertTrue(id !in replay.first.shown.orEmpty().map { it.id })
    }

    @Test
    fun otherChangesThanNotedAreRatedHere() {
        val (text, id) = capture(-4, "VeryRisky", next = 7)
        val (parsed, _) = selectionCaptureOf(text)!!
        assertEquals(setOf(id), selectionCaptureSeedRatings(text, parsed))
        assertEquals(TransferComfort.Relaxed, journeyComfort(parsed.first { it.id == id }))
    }

    /** rv72: the capture of [journeys] with [page] as a connecting search, their changes noted VeryRisky/-4 (the page's as [pageRating], or none). */
    private fun captureWithPage(page: List<Journey>, pageRating: String?): String {
        ChangeRatings.clear()
        ChangeCapMemory.clear()
        val args = SelectionCaptureArgs(TransferComfort.Normal, now = at(-5), missInputs = MissInputs(emptyMap(), mapOf("k" to page)))
        val root = JSONObject(selectionCaptureUnzipped(selectionCaptureJson(journeys, args, "A", "C")))
        val captured = root.getJSONArray("journeys")
        for (at in 0 until captured.length()) captured.getJSONObject(at).getJSONArray("changes").getJSONObject(0).put("spare", -4).put("rating", "VeryRisky")
        val entries = root.getJSONObject("pages").getJSONArray("k")
        for (at in 0 until entries.length()) {
            val entry = entries.getJSONObject(at)
            if (pageRating == null) entry.remove("changes") else entry.getJSONArray("changes").getJSONObject(0).put("spare", -4).put("rating", pageRating)
        }
        ChangeRatings.clear()
        return root.toString()
    }

    @Test
    fun theJourneysOfConnectingSearchesAreRatedAsThePhoneNoted() {
        val text = captureWithPage(listOf(journey(30, 12)), "VeryRisky")
        val (parsed, args) = selectionCaptureOf(text)!!
        selectionCaptureSeedRatings(text, parsed)
        assertEquals(0, selectionCaptureSeedPageRatings(text, parsed, args.missInputs))
        // This machine rates its 12 minutes Relaxed; the phone noted Sprint.
        assertEquals(TransferComfort.VeryRisky, journeyComfort(args.missInputs.pages.getValue("k").single()))
    }

    @Test
    fun anOlderCaptureRatesAPageChangeLikeItsCapturedTwin() {
        // No ratings with the page: the change of 12 minutes from SA to SB at the middle is the very
        // change the phone rated Sprint in the second journey; one of 9 minutes has no twin.
        val text = captureWithPage(listOf(journey(30, 12), journey(40, 9)), null)
        val (parsed, args) = selectionCaptureOf(text)!!
        selectionCaptureSeedRatings(text, parsed)
        assertEquals(1, selectionCaptureSeedPageRatings(text, parsed, args.missInputs))
        val page = args.missInputs.pages.getValue("k")
        assertEquals(TransferComfort.VeryRisky, journeyComfort(page[0]))
        assertEquals(TransferComfort.Relaxed, journeyComfort(page[1]))
    }
}
