package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.WalkSegmentKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** How the parts of a way through a station are drawn on the small map of a change. */
class StationWayLookTest {
    @Test
    fun runsJoinEqualKindsAndEndInTheOpen() {
        val o = WalkSegmentKind.Open
        val t = WalkSegmentKind.Tunnel
        val s = WalkSegmentKind.Steps
        assertEquals(
            listOf(SegmentRun(o, 0, 1), SegmentRun(t, 1, 3), SegmentRun(s, 3, 4)),
            segmentRuns(listOf(o, t, t, s), 5),
        )
        // A target added after the way: its segment in the open air.
        assertEquals(SegmentRun(o, 4, 5), segmentRuns(listOf(o, t, t, s), 6).last())
        assertTrue(segmentRuns(listOf(o), 1).isEmpty())
        assertEquals(listOf(SegmentRun(o, 0, 2)), segmentRuns(emptyList(), 3))
    }

    @Test
    fun looksByKind() {
        assertNull(segmentLook(WalkSegmentKind.Open))
        assertNull(segmentLook(WalkSegmentKind.Platform))
        assertEquals(SegmentLook.Dashed, segmentLook(WalkSegmentKind.Tunnel))
        assertEquals(SegmentLook.Dashed, segmentLook(WalkSegmentKind.Corridor))
        assertEquals(SegmentLook.Ticks, segmentLook(WalkSegmentKind.Steps))
        assertEquals(SegmentLook.Solid, segmentLook(WalkSegmentKind.Lift))
        assertNull(SegmentLook.Solid.dashDp)
    }
}
