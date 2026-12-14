package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.ProgressKind
import io.github.jnbp.nextstop.ui.companion.progressGlyph
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** rv99: small fixes of the UI walkthrough of 10 Dec: the settings search line, the start sheet, "Wo bin ich?". */
class Rv99MiscTest {
    @Test
    fun aSettingsHitShowsTheValueOfItsLine() {
        val raw = "The watch searches with the change time of the phone: %1\$s. Change it under “Connections & changes”."
        assertEquals(
            "The watch searches with the change time of the phone: Normal. Change it under “Connections & changes”.",
            shownSettingText(raw, "Normal"),
        )
        // Without a value no ": ." stays behind.
        assertEquals(
            "The watch searches with the change time of the phone. Change it under “Connections & changes”.",
            shownSettingText(raw, null),
        )
        assertEquals("Die Uhr sucht mit der Umstiegszeit des Handys: Knapp.", shownSettingText("Die Uhr sucht mit der Umstiegszeit des Handys: %1\$s.", "Knapp"))
        // A value with a sign of its own ("$") is put in as it is.
        assertEquals("Costs: 5 \$.", shownSettingText("Costs: %1\$s.", "5 \$"))
        assertEquals("No argument here.", shownSettingText("No argument here.", "x"))
    }

    @Test
    fun theMiddleStageEndsWithASliceOfTheCardItWouldCut() {
        // Cards from 0 to 300, 310 to 500 and 510 to 700 (pixels); the stage would end at 560.
        val spans = listOf(0f to 300f, 310f to 500f, 510f to 700f)
        assertEquals(524f, halfStageFit(560f, spans, slice = 14f, least = 56f), 0.01f)
        // Between two cards nothing is cut: the stage stays.
        assertEquals(505f, halfStageFit(505f, spans, slice = 14f, least = 56f), 0.01f)
        // Below every card: the stage stays.
        assertEquals(900f, halfStageFit(900f, spans, slice = 14f, least = 56f), 0.01f)
        // The first card itself is cut: pulling the stage up to its top would leave it empty.
        assertEquals(200f, halfStageFit(200f, spans, slice = 14f, least = 56f), 0.01f)
        // Only a sliver of the card shows already: never more than proposed.
        assertEquals(515f, halfStageFit(515f, spans, slice = 14f, least = 56f), 0.01f)
        assertEquals(560f, halfStageFit(560f, emptyList(), slice = 14f, least = 56f), 0.01f)
    }

    @Test
    fun aCardThatLeftTheSheetNoLongerSetsTheMiddleStage() {
        // Review of rv99: the appointment card (index 2) was removed, or the page swapped for a
        // place; its old place must not pull the middle stage up to where nothing lies any more.
        val spans = CardSpans()
        spans.spans[1] = 0f to 300f
        spans.spans[2] = 310f to 700f
        assertEquals(324f, halfStageFit(560f, spans.spans.values, slice = 14f, least = 56f), 0.01f)
        spans.forget(2)
        assertEquals(560f, halfStageFit(560f, spans.spans.values, slice = 14f, least = 56f), 0.01f)
    }

    @Test
    fun whereAmIChoicesHaveIconsOfTheirOwn() {
        val glyphs = ProgressKind.entries.map { progressGlyph(it) }
        assertEquals(glyphs.size, glyphs.toSet().size)
        assertNotEquals(Glyph.Walk, progressGlyph(ProgressKind.NotBoarded))
        assertNotEquals(Glyph.Walk, progressGlyph(ProgressKind.GotOff))
    }
}
