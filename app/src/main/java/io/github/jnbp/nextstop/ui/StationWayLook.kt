package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.WalkSegmentKind

/*
 * How the parts of a way through a station look on the small map of a change (WalkMiniMap):
 * pure, so the runs and looks can be tested without a canvas.
 */

/** The look of a part: its width and dashes (on, off) in dp; no dashes for a solid line. */
enum class SegmentLook(val widthDp: Float, val dashDp: Pair<Float, Float>?) {
    Dashed(4f, 5f to 3.5f),
    Ticks(6f, 1.5f to 2.5f),
    Solid(4f, null),
}

/** The look of a part of [kind]; null for the dots of a way in the open air (and across a platform). */
fun segmentLook(kind: WalkSegmentKind): SegmentLook? = when (kind) {
    WalkSegmentKind.Open, WalkSegmentKind.Platform -> null
    WalkSegmentKind.Tunnel, WalkSegmentKind.Corridor -> SegmentLook.Dashed
    WalkSegmentKind.Steps -> SegmentLook.Ticks
    WalkSegmentKind.Escalator, WalkSegmentKind.Lift, WalkSegmentKind.Ramp, WalkSegmentKind.Bridge -> SegmentLook.Solid
}

/** A run of segments of one [kind], from the point [from] to the point [to] (indices of the points). */
data class SegmentRun(val kind: WalkSegmentKind, val from: Int, val to: Int)

/**
 * The runs of equal kinds of a way of [pointCount] points whose segment k (from point k to
 * k + 1) is [segments][k]; a segment beyond them (a target added at the end) is in the open air.
 */
fun segmentRuns(segments: List<WalkSegmentKind>, pointCount: Int): List<SegmentRun> {
    if (pointCount < 2) return emptyList()
    val runs = ArrayList<SegmentRun>()
    for (k in 0 until pointCount - 1) {
        val kind = segments.getOrNull(k) ?: WalkSegmentKind.Open
        val last = runs.lastOrNull()
        if (last != null && last.kind == kind) runs[runs.size - 1] = last.copy(to = k + 1) else runs.add(SegmentRun(kind, k, k + 1))
    }
    return runs
}
