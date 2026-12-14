package io.github.jnbp.nextstop.ui

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

/** rv166: the time chip shows a clock (a flag for an arrival time) in front of "Jetzt" or the time. */
class TimeChipSignTest {
    private val time = OffsetDateTime.parse("2026-12-14T16:21:00+01:00")

    @Test
    fun aClockForNowAndForADepartureAFlagForAnArrival() {
        assertEquals(Glyph.Recent, timeChipGlyph(null))
        assertEquals(Glyph.Recent, timeChipGlyph(TimeChoice(time)))
        assertEquals(Glyph.Flag, timeChipGlyph(TimeChoice(time, arrival = true)))
    }

    @Test
    fun theSignStandsInFrontOfTheLabel() {
        val text = timeChipText("Jetzt")
        assertEquals(" Jetzt", text.text.replace("�", " "))
        assertEquals(1, text.getStringAnnotations(0, text.length).size)
    }
}
