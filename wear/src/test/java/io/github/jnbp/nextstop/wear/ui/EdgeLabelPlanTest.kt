package io.github.jnbp.nextstop.wear.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The label of an edge button never ends in "…" where a smaller size or no icon makes it fit (r31wear). */
class EdgeLabelPlanTest {
    // About the room of a medium edge button on a 192 dp watch, and an icon of 24 dp with its 6 dp gap.
    private val room = 79f
    private val icon = 30f

    @Test
    fun aShortLabelKeepsItsIconAndSize() {
        assertEquals(EdgeLabelPlan(true, 1f), edgeLabelPlan(label = 45f, iconRoom = icon, available = room))
    }

    @Test
    fun aLabelANotchTooWideShrinksBesideItsIcon() {
        val plan = edgeLabelPlan(label = 54f, iconRoom = icon, available = room)
        assertTrue(plan.icon)
        assertTrue(plan.scale < 1f && plan.scale >= 0.85f)
        assertTrue(54f * plan.scale + icon <= room)
    }

    @Test
    fun theIconGoesBeforeTheLabelIsCut() {
        // "Am Handy" at full size: too wide beside the icon, fits alone.
        val plan = edgeLabelPlan(label = 68f, iconRoom = icon, available = room)
        assertFalse(plan.icon)
        assertEquals(1f, plan.scale, 0f)
    }

    @Test
    fun aLongLabelAloneShrinksUntilItFits() {
        // "Ich bin wach" in bold without an icon.
        val plan = edgeLabelPlan(label = 104f, iconRoom = 0f, available = room)
        assertFalse(plan.icon)
        assertTrue(104f * plan.scale <= room)
        assertTrue(plan.scale >= MIN_LABEL_SCALE)
    }

    @Test
    fun belowTheSmallestSizeItStaysAtTheSmallestSize() {
        val plan = edgeLabelPlan(label = 200f, iconRoom = icon, available = room)
        assertFalse(plan.icon)
        assertEquals(MIN_LABEL_SCALE, plan.scale, 0f)
    }

    @Test
    fun unknownWidthsLeaveTheLabelAsItIs() {
        assertEquals(EdgeLabelPlan(true, 1f), edgeLabelPlan(label = 68f, iconRoom = icon, available = 0f))
        assertEquals(EdgeLabelPlan(false, 1f), edgeLabelPlan(label = 0f, iconRoom = 0f, available = room))
    }
}
