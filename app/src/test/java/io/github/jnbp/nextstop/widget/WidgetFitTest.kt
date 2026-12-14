package io.github.jnbp.nextstop.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetFitTest {
    // The heights inside the card at the size steps of the automatic widget (40 compact: 16 padding, else 24).
    private val heights = listOf(40f, 100f, 130f, 160f, 220f, 300f)
    private fun space(height: Float) = height - if (height < 80f) 16f else 24f

    @Test
    fun twoCellsWideNeverPutsTheButtonBesideTheConnection() {
        heights.forEach { height ->
            val place = connectionStartPlace(compact = height < 80f, wide = false, space = space(height))
            assertTrue("$height", place != ButtonPlace.Inline)
        }
    }

    @Test
    fun theLowFormsLeaveTheButtonOutOrBeside() {
        assertEquals(ButtonPlace.None, connectionStartPlace(compact = true, wide = false, space = space(40f)))
        assertEquals(ButtonPlace.None, connectionStartPlace(compact = false, wide = false, space = space(100f)))
        assertEquals(ButtonPlace.Inline, connectionStartPlace(compact = true, wide = true, space = space(40f)))
        assertEquals(ButtonPlace.Inline, connectionStartPlace(compact = false, wide = true, space = space(100f)))
    }

    @Test
    fun fromThreeRowsOnTheButtonHasARowOfItsOwn() {
        listOf(130f, 160f, 220f, 300f).forEach { height ->
            assertEquals("$height", ButtonPlace.Below, connectionStartPlace(compact = false, wide = false, space = space(height)))
            assertEquals("$height", ButtonPlace.Below, connectionStartPlace(compact = false, wide = true, space = space(height)))
        }
        // An unknown size keeps the basic layout.
        assertEquals(ButtonPlace.Below, connectionStartPlace(compact = false, wide = false, space = 0f))
    }

    @Test
    fun theAppointmentKeepsItsButtonsOnlyWithRoom() {
        assertFalse(appointmentHeaderStartShown(space(100f)))
        assertTrue(appointmentHeaderStartShown(space(130f)))
        assertTrue(appointmentHeaderStartShown(0f))
        assertFalse(appointmentRouteShown(wide = false))
        assertTrue(appointmentRouteShown(wide = true))
    }

    @Test
    fun theSmallTripRowStandsInTheMiddle() {
        // The small form (e.g. 2 x 2 cells): even room above and below the tile row.
        assertTrue(tripRowCentred(space(130f)))
        assertFalse(tripBig(space(130f)))
        // The big form keeps its fixed gap under the header; unknown sizes count as big.
        assertFalse(tripRowCentred(space(160f)))
        assertTrue(tripBig(0f))
        assertFalse(tripRowCentred(0f))
    }

    // r41: the automatic widget's appointment at narrow widths (inside the card, dp).
    private val start = widgetButtonWidth("Start", small = true)
    private val bigTile = 12f + widgetTextWidth("14:00", 20f)

    @Test
    fun twoCellsWideTheTimeOfTheCaptionWinsOverStart() {
        // About two cells wide and two to three high: "Termin um 14:00" and "Start" do not fit side by side.
        listOf(110f, 136f, 150f).forEach { width ->
            val place = appointmentStartPlace("Termin um 14:00", width, space(160f), start, bigTile)
            assertTrue("$width", place != AppointmentStartPlace.Header)
        }
        // Too narrow beside the tile as well: left out, the card opens the way.
        assertEquals(AppointmentStartPlace.None, appointmentStartPlace("Termin um 14:00", 136f, space(160f), start, bigTile))
    }

    @Test
    fun startStaysInTheHeaderWhereTheWholeCaptionFits() {
        assertEquals(AppointmentStartPlace.Header, appointmentStartPlace("Termin um 14:00", 230f, space(160f), start, bigTile))
        // A larger font scale needs more room.
        assertTrue(AppointmentStartPlace.Header != appointmentStartPlace("Termin um 14:00", 160f, space(160f), start, bigTile, scale = 1.3f))
        // An unknown width keeps the former rule (height alone).
        assertEquals(AppointmentStartPlace.Header, appointmentStartPlace("Termin um 14:00", 0f, space(160f), start, bigTile))
        assertEquals(AppointmentStartPlace.None, appointmentStartPlace("Termin um 14:00", 0f, space(100f), start, bigTile))
    }

    @Test
    fun startMovesBesideTheTileWhereTheLinesKeepTheirRoom() {
        // A long caption that leaves no room for the button, on a wide widget: beside the tile.
        val caption = "Termin um 14:00 · Hauptversammlung"
        assertEquals(AppointmentStartPlace.BesideTile, appointmentStartPlace(caption, 230f, space(160f), start, bigTile))
        // ... unless "Route" there takes the room.
        val route = widgetButtonWidth("Route", small = false)
        assertEquals(AppointmentStartPlace.None, appointmentStartPlace(caption, 200f, space(160f), start, bigTile, routeWidth = route))
        // Too low for the taller header: beside the tile even where the caption would fit.
        assertEquals(AppointmentStartPlace.BesideTile, appointmentStartPlace("Termin um 9:00", 300f, space(100f), start, bigTile))
    }

    @Test
    fun aLongWordIsNeverBrokenInsideItself() {
        val fit = appointmentTitleFit("Mitgliederversammlung im Rathaus", 150f, maxLines = 2)
        // Smaller, so that the long word fits a line of its own; the text stays whole.
        assertTrue(fit.size < 16f)
        assertTrue(widgetTextWidth("Mitgliederversammlung", fit.size) <= 150f)
        assertEquals("Mitgliederversammlung im Rathaus", fit.text)
        // Where it fits at the largest size, nothing changes.
        assertEquals(TitleFit("Mitgliederversammlung", 16f, 2), appointmentTitleFit("Mitgliederversammlung", 200f, maxLines = 2))
    }

    @Test
    fun aTitleTooLongForItsLinesEndsWithAnEllipsisAfterAWholeWord() {
        val fit = appointmentTitleFit("Jahresversammlung des Vereins mit Wahl des Vorstands", 140f, maxLines = 2)
        assertTrue(fit.text, fit.text.endsWith("\u2026"))
        val words = fit.text.removeSuffix("\u2026").split(" ")
        val all = "Jahresversammlung des Vereins mit Wahl des Vorstands".split(" ")
        // Only whole words before the ellipsis.
        assertEquals(all.take(words.size), words)
        // One line only: the first words, then "…".
        val one = appointmentTitleFit("Probe für das Konzert am Abend", 100f, maxLines = 1)
        assertTrue(one.text, one.text.endsWith("\u2026") && !one.text.contains("Abend"))
        assertTrue(widgetTextWidth(one.text, one.size) <= 100f)
    }

    @Test
    fun aWordTooLongEvenSmallIsCutWithAnEllipsis() {
        val fit = appointmentTitleFit("Donaudampfschifffahrtsgesellschaftskapitän", 90f, maxLines = 2)
        assertEquals(13f, fit.size)
        assertTrue(fit.text.endsWith("\u2026"))
        assertTrue(widgetTextWidth(fit.text, 13f) <= 90f)
    }

    @Test
    fun linesMayBreakAfterAHyphen() {
        // "Mitglieder-" and "Versammlung" each fit at the largest size: no need to shrink.
        val fit = appointmentTitleFit("Mitglieder-Versammlung", 130f, maxLines = 2)
        assertEquals(TitleFit("Mitglieder-Versammlung", 16f, 2), fit)
        // An unknown width leaves the title as it is.
        assertEquals(TitleFit("Mitgliederversammlung", 16f, 1), appointmentTitleFit("Mitgliederversammlung", 0f, maxLines = 1))
    }
}
