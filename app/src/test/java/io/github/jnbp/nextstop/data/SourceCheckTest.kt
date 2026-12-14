package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceCheckTest {
    private val planned = OffsetDateTime.parse("2026-11-20T10:05:00+01:00")

    private fun row(key: String, ours: Int?, vbb: Int?) =
        CheckRow(key, "S7", "Ahrensfelde", planned, "VBB", listOf(CheckValue(TRANSITOUS_LIVE, ours), CheckValue("vbb-rt", vbb)))

    @Test
    fun theLagIsWhenTheSourceHadTheValueMinusWhenTransitousHadIt() {
        val check = SourceCheck()
        check.record(listOf(row("a", 60, 60)), 0)
        // VBB knows +3 at 30 s, Transitous at 90 s: VBB was 60 s earlier.
        check.record(listOf(row("a", 60, 180)), 30_000)
        check.record(listOf(row("a", 180, 180)), 90_000)
        check.record(listOf(row("a", 180, 180)), 120_000)
        val line = check.summary().single()
        assertEquals("VBB", line.region)
        assertEquals("vbb-rt", line.source)
        assertEquals(4, line.compared)
        assertEquals(1, line.mismatches)
        assertEquals(1, line.lagCount)
        assertEquals(-60L, line.medianLagSeconds)
        assertEquals(1, line.earlier)
    }

    @Test
    fun valuesBothHadAtTheStartAreNoLag() {
        val check = SourceCheck()
        check.record(listOf(row("a", 120, 120)), 0)
        check.record(listOf(row("a", 120, 120)), 30_000)
        val line = check.summary().single()
        assertEquals(0, line.lagCount)
        assertNull(line.medianLagSeconds)
        assertEquals(0, line.mismatches)
    }

    @Test
    fun aSourceWithoutValueIsNotCompared() {
        val check = SourceCheck()
        check.record(listOf(row("a", 60, null), row("b", null, 60)), 0)
        assertTrue(check.summary().isEmpty())
    }

    @Test
    fun theTextNamesEveryRowAndTheSummary() {
        val check = SourceCheck()
        check.record(listOf(row("a", 60, 240)), 0)
        val text = check.text("Prüfung", { if (it == TRANSITOUS_LIVE) "Transitous" else "VBB" }, listOf("VBB GTFS-RT: vor 3 s"))
        assertTrue(text, text.contains("10:05 S7 → Ahrensfelde [VBB]: Transitous +1 min · VBB +4 min (Δ +180 s)"))
        assertTrue(text, text.contains("VBB · VBB: 1 Vergleiche, 1 Abweichungen"))
        assertTrue(text, text.contains("VBB GTFS-RT: vor 3 s"))
        assertEquals(listOf(1L, 2L, 3L).let { SourceCheck.median(it) }, 2L)
        assertEquals(2L, SourceCheck.median(listOf(1L, 3L)))
    }
}
