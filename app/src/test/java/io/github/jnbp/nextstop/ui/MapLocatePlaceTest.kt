package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The floating "centre on me" button above what covers the bottom of the map (#165). */
class MapLocatePlaceTest {
    @Test
    fun stands_just_above_the_sheet_and_moves_with_it() {
        assertEquals(2000f - 30f - 130f, locateButtonTop(2000f, 400f, 2400f, 130f, 30f)!!, 0.01f)
        assertEquals(1500f - 30f - 130f, locateButtonTop(1500f, 400f, 2400f, 130f, 30f)!!, 0.01f)
    }

    @Test
    fun without_a_bottom_cover_it_stands_at_the_bottom() {
        assertEquals(2400f - 160f, locateButtonTop(Float.NaN, Float.NaN, 2400f, 130f, 30f)!!, 0.01f)
        assertEquals(2400f - 160f, locateButtonTop(5000f, Float.NaN, 2400f, 130f, 30f)!!, 0.01f)
    }

    @Test
    fun a_sheet_pulled_fully_up_hides_it() {
        assertNull(locateButtonTop(500f, 400f, 2400f, 130f, 30f))
        assertNull(locateButtonTop(100f, Float.NaN, 2400f, 130f, 30f))
    }

    @Test
    fun waits_for_the_map_to_come_in() {
        // At the start: the logo is up until the map begins to come in.
        assertTrue(mapStillCovered(visible = true, entering = false, resting = false, waking = false))
        assertFalse(mapStillCovered(visible = true, entering = true, resting = false, waking = false))
        // A map that comes back from a rest is under its plain ground until it has drawn its place.
        assertTrue(mapStillCovered(visible = true, entering = true, resting = true, waking = false))
        assertTrue(mapStillCovered(visible = true, entering = true, resting = false, waking = true))
        // A hidden map covers nothing (the button goes with the map anyway).
        assertFalse(mapStillCovered(visible = false, entering = false, resting = true, waking = false))
    }

    @Test
    fun marks_wait_for_the_map_each_time_it_is_covered() {
        // Before the map ever came in: nothing over the logo.
        assertFalse(mapMarksShown(mapIn = false, covered = true))
        // The map in and drawn: the dot and the markers show.
        assertTrue(mapMarksShown(mapIn = true, covered = false))
        // Back on the home page, the map made anew or woken under its ground: hidden again,
        // although it came in once before (the dot stood on the empty map).
        assertFalse(mapMarksShown(mapIn = true, covered = true))
    }

    @Test
    fun the_cards_of_the_plan_keep_the_button_above_them() {
        // The cards and the button of the plan cover the map from their top edge: the button
        // stands its gap above that, never on the big button at the foot.
        val cardsTop = coverEdgeOf(COVER_BOTTOM, left = 36f, top = 1700f, right = 1044f, bottom = 2100f)
        assertEquals(1700f, cardsTop, 0.01f)
        val top = locateButtonTop(cardsTop, Float.NaN, 2400f, 130f, 30f)!!
        assertTrue(top + 130f <= 1700f - 30f + 0.01f)
        // The header covers to its lower edge, a side panel to its right edge.
        assertEquals(320f, coverEdgeOf(COVER_TOP, 0f, 80f, 1080f, 320f), 0.01f)
        assertEquals(600f, coverEdgeOf(COVER_START, 0f, 0f, 600f, 1080f), 0.01f)
    }
}
