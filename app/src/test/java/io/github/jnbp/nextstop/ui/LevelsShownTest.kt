package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.SETTINGS_RESET_KEYS
import io.github.jnbp.nextstop.data.Tightness
import io.github.jnbp.nextstop.data.TransferComfort
import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** rv130: without "Umstiegszeiten wählen" the app names no level (see LevelsShown.kt); the chart's total time is always pinned. */
class LevelsShownTest {
    private val earlier = Journey(legs = emptyList())
    private val tail = OffsetDateTime.parse("2026-12-11T20:42:00+01:00")

    @Test
    fun withoutTheChoiceNoColumnNamesItsLevel() {
        for (level in TransferComfort.entries) {
            assertNull(chartLevelWord(level, Tightness.Comfortable, cancelled = false, levelsShown = false))
            assertEquals(ChartLevelWord.Level(level), chartLevelWord(level, Tightness.Comfortable, cancelled = false, levelsShown = true))
        }
    }

    @Test
    fun warningsAndTooLateStayWithoutTheChoice() {
        assertEquals(ChartLevelWord.Warning(Tightness.Risky), chartLevelWord(TransferComfort.Normal, Tightness.Risky, cancelled = false, levelsShown = false))
        assertEquals(ChartLevelWord.Warning(Tightness.VeryRisky), chartLevelWord(null, Tightness.VeryRisky, cancelled = false, levelsShown = false))
        assertEquals(ChartLevelWord.Missed, chartLevelWord(TransferComfort.Relaxed, null, cancelled = false, missed = true, levelsShown = false))
        assertNull(chartLevelWord(TransferComfort.Relaxed, Tightness.Risky, cancelled = true, levelsShown = false))
    }

    @Test
    fun theEarlierStartHintGoesWithoutTheChoice() {
        val view = JourneyMissView(earlierStarts = mapOf("a" to earlier), earlierStartRoom = true)
        assertEquals(2, view.hintLines)
        val plain = view.forLevels(levelsShown = false)
        assertNull(plain.earlierStart("a"))
        assertEquals(0, plain.hintLines)
        assertSame(JourneyMissView.EMPTY, plain)
        assertSame(view, view.forLevels(levelsShown = true))
    }

    @Test
    fun elseArrivalStaysWithoutTheChoice() {
        val view = JourneyMissView(tails = mapOf("b" to tail), earlierStarts = mapOf("a" to earlier))
        val plain = view.forLevels(levelsShown = false)
        assertEquals(tail, plain.tails["b"])
        assertNull(plain.earlierStart("a"))
        assertEquals(1, plain.hintLines)
        assertTrue(plain.elseLine)
    }

    @Test
    fun theRetiredTotalTimeSettingIsNoSettingToReset() {
        assertFalse("chartTotalTime" in SETTINGS_RESET_KEYS)
    }
}
