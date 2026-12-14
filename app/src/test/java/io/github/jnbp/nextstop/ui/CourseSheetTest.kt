package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv137 (the owner's Pixel, line course of a long-distance train with its sheet of stops): the
 * arrow to the far end and the name of the start follow the free part of the map as the sheet
 * goes away or comes back, frame by frame; where the sheet will rest is known as it starts, so
 * the camera goes along at once; and the sheet moves calmly.
 */
class CourseSheetTest {
    private fun near(message: String, expected: Float, actual: Float, delta: Float) =
        assertEquals(message, expected.toDouble(), actual.toDouble(), delta.toDouble())

    private val width = 1080f
    private val height = 2200f
    private val top = 260f
    private val margin = 21f
    private val arrow = 58f
    private val labelWidth = 520f
    private val labelHeight = 60f

    private fun place(x: Float, y: Float, bottom: Float, out: FloatArray, label: FloatArray): Boolean =
        edgeMarkerSpot(x, y, arrow, labelWidth, labelHeight, width, top, freeSpanBottom(bottom, top, height), margin, gap = 10f, out = out, label = label)

    @Test
    fun theArrowToAnEndBelowFollowsTheSheetInEveryFrame() {
        val out = FloatArray(3)
        val label = FloatArray(2)
        var lastArrow = Float.NEGATIVE_INFINITY
        var lastLabel = Float.NEGATIVE_INFINITY
        // The sheet going away: its upper edge from 1250 down to 2100, in frames.
        var bottom = 1250f
        while (bottom <= 2100f) {
            assertTrue(place(900f, 3400f, bottom, out, label))
            // Pinned at the lower edge of the free part as it is now, never left behind.
            near("arrow at $bottom", bottom - margin - arrow / 2f, out[1], 1f)
            assertTrue(out[1] > lastArrow && label[1] > lastLabel)
            assertTrue("name within the free part at $bottom", label[1] + labelHeight <= bottom - margin + 0.01f && label[1] >= top + margin)
            assertTrue(label[0] >= margin && label[0] + labelWidth <= width - margin + 0.01f)
            lastArrow = out[1]
            lastLabel = label[1]
            bottom += 17f
        }
    }

    @Test
    fun theStartUnderTheSheetIsPointedAtThenNamedInPlaceOnceTheSheetIsAway() {
        val out = FloatArray(3)
        val label = FloatArray(2)
        // Under the sheet: an arrow at the edge.
        assertTrue(place(300f, 1600f, 1250f, out, label))
        // The sheet away: the stop lies in the free part, named beside its ring (no arrow).
        assertFalse(place(300f, 1600f, 2100f, out, label))
        // Brought back: pointed at again.
        assertTrue(place(300f, 1600f, 1250f, out, label))
    }

    @Test
    fun anUnknownEdgeFallsBackToTheMap() {
        assertEquals(height, freeSpanBottom(Float.NaN, top, height), 0f)
        assertEquals(height, freeSpanBottom(100f, top, height), 0f)
        assertEquals(1300f, freeSpanBottom(1300f, top, height), 0f)
        assertEquals(0f, freeSpanTop(Float.NaN, height), 0f)
        assertEquals(0f, freeSpanTop(-5f, height), 0f)
        assertEquals(top, freeSpanTop(top, height), 0f)
    }

    @Test
    fun whereTheSheetWillRestIsKnownAsItStarts() {
        // Put away: only its handle stays above its lower edge.
        assertEquals(2058f, sheetRestingTop(collapse = true, bottom = 2120f, collapsedHeight = 62f, expandedHeight = 900f), 0f)
        // Brought back: as high as it was with its content.
        assertEquals(1220f, sheetRestingTop(collapse = false, bottom = 2120f, collapsedHeight = 62f, expandedHeight = 900f), 0f)
        // Not measured yet: unknown (the camera then waits for the sheet to rest, as before).
        assertTrue(sheetRestingTop(collapse = false, bottom = 2120f, collapsedHeight = 62f, expandedHeight = Float.NaN).isNaN())
        assertTrue(sheetRestingTop(collapse = true, bottom = Float.NaN, collapsedHeight = 62f, expandedHeight = 900f).isNaN())
    }

    @Test
    fun aPixelBetweenTheForeseenAndTheMeasuredRoomFramesNothingAnew() {
        val foreseen = listOf(24.0, 140.0, 24.0, 80.0, 411.0, 840.0)
        assertTrue(roomsAlike(foreseen, listOf(24.0, 140.0, 24.0, 80.6, 411.0, 840.0)))
        assertFalse(roomsAlike(foreseen, listOf(24.0, 140.0, 24.0, 380.0, 411.0, 840.0)))
        assertFalse(roomsAlike(foreseen, null))
        assertTrue(roomsAlike(null, null))
    }

    @Test
    fun theSheetMovesCalmlyAndAtOnceWithoutAnimations() {
        assertTrue(COURSE_SHEET_MILLIS in 250..300)
        assertTrue(COURSE_SHEET_SETTLE_BACK_MILLIS <= COURSE_SHEET_MILLIS)
        val calm = courseSheetSpec<Float>(animationsOn = true)
        assertTrue(calm is androidx.compose.animation.core.TweenSpec<*>)
        assertEquals(COURSE_SHEET_MILLIS, (calm as androidx.compose.animation.core.TweenSpec<*>).durationMillis)
        assertTrue(courseSheetSpec<Float>(animationsOn = false) is androidx.compose.animation.core.SnapSpec<*>)
    }
}
