package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.HURRY_EARLIER_DEFAULT_MINUTES
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.SLOWER_WALK_FACTOR
import io.github.jnbp.nextstop.data.Stop
import io.github.jnbp.nextstop.data.TransferComfort
import io.github.jnbp.nextstop.data.hurryMayRun
import io.github.jnbp.nextstop.data.hurryPace
import java.io.File
import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv143 (owner): the columns of "Frühere Verbindungen zeigen" say "jetzt los" (a brisk pace makes
 * it) and "hopp hopp" (it only just does) in every mode, never "rennen"; with "Langsamer
 * unterwegs" or step-free walks nobody is assumed to run: a brisk version of the user's own pace
 * is the most, and a journey that needs more is not shown. Made-up stops and lines; times in
 * minutes after 18:00, a walk of 10 minutes to the first ride (searched at the user's pace).
 */
class HurryNoRunTest {
    private val start: OffsetDateTime = OffsetDateTime.parse("2026-01-05T18:00:00+01:00")
    private fun at(minutes: Long, seconds: Long = 0) = start.plusMinutes(minutes).plusSeconds(seconds)
    private fun stop(id: String, lat: Double) = Stop("90000032$id", "Halt $id", lat, 13.0, null)
    private val door = stop("0", 52.00)
    private val first = stop("1", 52.006)
    private val last = stop("4", 52.08)

    private fun way(u: Long) = Journey(
        listOf(
            Leg(null, "walk", true, door.name, first.name, at(u - 10), at(u - 10), at(u), at(u), null, null, null, false, fromPlace = door, toPlace = first),
            Leg("UB", "subway", false, first.name, last.name, at(u), at(u), at(u + 16), at(u + 16), null, null, null, false, fromPlace = first, toPlace = last, tripId = "UB-$u", realtime = true),
        ),
    )

    private val early = way(23)
    private val next = way(31)
    private val list = listOf(early, next)

    private fun request(now: OffsetDateTime, mayRun: Boolean) =
        SelectionRequest(list, TransferComfort.Normal, now = now, search = "s", dropLeft = true, hurryMinutes = HURRY_EARLIER_DEFAULT_MINUTES, hurryMayRun = mayRun)
    private fun ids(result: SessionResult) = result.selection.shown.orEmpty().map { it.id }

    @Test
    fun runningOnlyAtTheUsualPaceAndWithSteps() {
        assertTrue(hurryMayRun(1.0, false))
        // A faster factor without "Langsamer unterwegs" is no slower pace.
        assertTrue(hurryMayRun(0.9, false))
        // rv143 review: "Langsamer unterwegs" chosen with an own factor of 1 or less still means no running.
        assertFalse(hurryMayRun(0.9, false, slower = true))
        assertFalse(hurryMayRun(1.0, false, slower = true))
        assertFalse(hurryMayRun(SLOWER_WALK_FACTOR, false))
        assertFalse(hurryMayRun(1.05, false))
        assertFalse(hurryMayRun(1.0, true))
        assertFalse(hurryMayRun(SLOWER_WALK_FACTOR, true))
    }

    @Test
    fun slowerOrStepFreeKnowsNoSprint() {
        // 18:14 and 18:15: 9 and 8 minutes for 10 at the own pace, 8 briskly: "jetzt los" either way.
        assertEquals(TransferComfort.Risky, hurryPace(early, at(14), 3, mayRun = false))
        assertEquals(TransferComfort.Risky, hurryPace(early, at(15), 3, mayRun = false))
        // 18:15:01 on: only running would make it, so for someone slower or step-free nothing.
        assertNull(hurryPace(early, at(15, 1), 3, mayRun = false))
        assertNull(hurryPace(early, at(16), 3, mayRun = false))
        // At the usual pace the same minutes are Sprint ("hopp hopp").
        assertEquals(TransferComfort.VeryRisky, hurryPace(early, at(16), 3, mayRun = true))
        // Never more than every mode: the walk not due yet, or off.
        assertNull(hurryPace(early, at(13), 3, mayRun = false))
        assertNull(hurryPace(early, at(14), 0, mayRun = false))
    }

    @Test
    fun theReachableSets() {
        // 18:14:30: a brisk pace makes it in both modes.
        val brisk = SelectionSession().select(request(at(14, 30), mayRun = false), 0L)
        assertEquals(listOf(early.id, next.id), ids(brisk))
        assertEquals(mapOf(early.id to TransferComfort.Risky), brisk.selection.hurry)
        // 18:16: only running would: shown (Sprint) at the usual pace, not for someone slower or step-free.
        val usual = SelectionSession().select(request(at(16), mayRun = true), 0L)
        assertEquals(listOf(early.id, next.id), ids(usual))
        assertEquals(TransferComfort.VeryRisky, usual.selection.hurry[early.id])
        val slower = SelectionSession().select(request(at(16), mayRun = false), 0L)
        assertEquals(listOf(next.id), ids(slower))
        assertTrue(slower.selection.hurry.isEmpty())
        // Shown briskly, then the time for a brisk pace runs out: it goes, and does not turn Sprint.
        val session = SelectionSession()
        assertTrue(early.id in ids(session.select(request(at(14, 30), mayRun = false), 0L)))
        val later = session.select(request(at(15, 30), mayRun = false), 60_000L)
        assertFalse(early.id in ids(later))
        assertTrue(later.selection.hurry.isEmpty())
        // Turning "Langsamer unterwegs" on while a Sprint column shows takes it away.
        val turned = SelectionSession()
        assertTrue(early.id in ids(turned.select(request(at(16), mayRun = true), 0L)))
        assertFalse(early.id in ids(turned.select(request(at(16), mayRun = false), 1_000L)))
    }

    @Test
    fun theWordsAreTheSameInEveryMode() {
        fun strings(folder: String): Map<String, String> {
            // From the root of the project, else from app/ (Gradle runs the unit tests there).
            val xml = listOf(File("app/src/main/res/$folder/strings_rv134hurry.xml"), File("src/main/res/$folder/strings_rv134hurry.xml")).first { it.isFile }.readText()
            return Regex("<string name=\"(\\w+)\">([^<]*)</string>").findAll(xml).associate { it.groupValues[1] to it.groupValues[2] }
        }
        val de = strings("values-de")
        assertEquals("jetzt los", de["rv134_hurry_word_brisk"])
        assertEquals("hopp hopp", de["rv134_hurry_word_run"])
        assertEquals("Nur wenn du dich beeilst: jetzt los · %1\$s", de["rv134_hurry_row_level_brisk"])
        assertEquals("Nur wenn du dich beeilst: hopp hopp · %1\$s", de["rv134_hurry_row_level_run"])
        // With the levels off: the same words.
        assertEquals("Nur wenn du dich beeilst: jetzt los", de["rv134_hurry_row_brisk"])
        assertEquals("Nur wenn du dich beeilst: hopp hopp", de["rv134_hurry_row_run"])
        for ((name, text) in de) assertFalse("$name: $text", text.contains("renn", ignoreCase = true))
        val en = strings("values")
        assertEquals("go now", en["rv134_hurry_word_brisk"])
        assertEquals("quick!", en["rv134_hurry_word_run"])
        assertEquals("Only if you hurry: go now", en["rv134_hurry_row_brisk"])
        assertEquals("Only if you hurry: quick, quick", en["rv134_hurry_row_run"])
        assertTrue(en.getValue("rv134_hurry_row_level_brisk").startsWith("Only if you hurry: go now · "))
        assertTrue(en.getValue("rv134_hurry_row_level_run").startsWith("Only if you hurry: quick, quick · "))
        for ((name, text) in en) assertFalse("$name: $text", Regex("\\brun").containsMatchIn(text))
        // The chart word and the list line by pace (the same for every mode: they name no pace of their own).
        assertEquals(io.github.jnbp.nextstop.R.string.rv134_hurry_word_brisk, hurryWordRes(TransferComfort.Risky))
        assertEquals(io.github.jnbp.nextstop.R.string.rv134_hurry_word_run, hurryWordRes(TransferComfort.VeryRisky))
    }
}
