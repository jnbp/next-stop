package io.github.jnbp.nextstop.ui

import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * rv107: the geometry of every dashed outline of the app (see DashedOutline.kt), kept free of
 * Android and Compose so it can be tested. An outline follows the shape it belongs to: its
 * stroke runs concentric with the shape's edge, [inset] inside it, so each corner radius is the
 * shape's own less the distance to the middle of the stroke (never below 0). The outline is cut
 * into runs from one corner to the next; the dashes of each run are spaced evenly so that every
 * corner is met by the middle of a dash (and the open ends of an outline by a whole dash): all
 * corners look the same, and no stub of a dash is left where the path closes.
 */

/** One stretch of an outline: a straight line, or an arc of a circle (degrees, clockwise from 3 o'clock as in Compose). */
internal sealed interface OutlineSeg {
    val length: Float
}

internal data class LineSeg(val x0: Float, val y0: Float, val x1: Float, val y1: Float) : OutlineSeg {
    override val length: Float get() = hypot(x1 - x0, y1 - y0)
}

internal data class ArcSeg(val cx: Float, val cy: Float, val r: Float, val startDeg: Float, val sweepDeg: Float) : OutlineSeg {
    override val length: Float get() = (r * sweepDeg * PI / 180.0).toFloat()
}

/**
 * A run of an outline between two anchors: a corner (met by the middle of a dash, [fullStart] or
 * [fullEnd] false) or an open end of the outline (met by a whole dash).
 */
internal data class OutlineRun(val segs: List<OutlineSeg>, val fullStart: Boolean = false, val fullEnd: Boolean = false) {
    val length: Float get() = segs.sumOf { it.length.toDouble() }.toFloat()
}

/**
 * The corner radius of the middle of a stroke [distance] inside the edge of a shape whose corner
 * has [radius] (distance = the inset of the outline plus half its stroke), so the two curves are
 * concentric; never below 0, and never more than half of the side of the outline ([width] ×
 * [height], the rectangle of the stroke's middle).
 */
internal fun outlineCornerRadius(radius: Float, distance: Float, width: Float, height: Float): Float =
    (radius - distance).coerceAtLeast(0f).coerceAtMost((min(width, height) / 2f).coerceAtLeast(0f))

/**
 * rv107 review: the corner radius of a solid frame [stroke] wide drawn along the inner edge of a
 * shape [width] × [height] with corners [radius] (as the picked column of the chart inside its
 * clip): the middle of the stroke half its width inside, concentric with the edge.
 */
internal fun edgeStrokeCorner(radius: Float, stroke: Float, width: Float, height: Float): Float =
    outlineCornerRadius(radius, stroke / 2f, width - stroke, height - stroke)

/**
 * The runs of a closed rounded rectangle ([left], [top], [right], [bottom] of the stroke's middle;
 * [radii] top left, top right, bottom right, bottom left), clockwise from the middle of the top
 * left corner: top, right side, bottom, left side, each from the middle of one corner to the next.
 */
internal fun roundRectRuns(left: Float, top: Float, right: Float, bottom: Float, radii: FloatArray): List<OutlineRun> {
    val (tl, tr, br, bl) = radii.toList()
    fun arc(cx: Float, cy: Float, r: Float, start: Float): List<OutlineSeg> = if (r > 0f) listOf(ArcSeg(cx, cy, r, start, 45f)) else emptyList()
    return listOf(
        OutlineRun(arc(left + tl, top + tl, tl, 225f) + LineSeg(left + tl, top, right - tr, top) + arc(right - tr, top + tr, tr, 270f)),
        OutlineRun(arc(right - tr, top + tr, tr, 315f) + LineSeg(right, top + tr, right, bottom - br) + arc(right - br, bottom - br, br, 0f)),
        OutlineRun(arc(right - br, bottom - br, br, 45f) + LineSeg(right - br, bottom, left + bl, bottom) + arc(left + bl, bottom - bl, bl, 90f)),
        OutlineRun(arc(left + bl, bottom - bl, bl, 135f) + LineSeg(left, bottom - bl, left, top + tl) + arc(left + tl, top + tl, tl, 180f)),
    )
}

/**
 * The runs of a cap: the top of a rounded rectangle, open at [bottom] where the shape it belongs
 * to goes on (up the left side, over the top, down the right side), corners [radius] (at most
 * half its width and its height).
 */
internal fun capRuns(left: Float, top: Float, right: Float, bottom: Float, radius: Float): List<OutlineRun> {
    // A cap lower than its corners gets smaller corners: its sides never run upwards.
    val r = radius.coerceAtMost(min((right - left) / 2f, bottom - top)).coerceAtLeast(0f)
    fun arc(cx: Float, cy: Float, start: Float): List<OutlineSeg> = if (r > 0f) listOf(ArcSeg(cx, cy, r, start, 45f)) else emptyList()
    return listOf(
        OutlineRun(listOf<OutlineSeg>(LineSeg(left, bottom, left, top + r)) + arc(left + r, top + r, 180f), fullStart = true),
        OutlineRun(arc(left + r, top + r, 225f) + LineSeg(left + r, top, right - r, top) + arc(right - r, top + r, 270f)),
        OutlineRun(arc(right - r, top + r, 315f) + LineSeg(right, top + r, right, bottom), fullEnd = true),
    )
}

/** The run of a circle (radius [r] of the stroke's middle), clockwise from the top. */
internal fun circleRuns(cx: Float, cy: Float, r: Float): List<OutlineRun> = listOf(OutlineRun(listOf(ArcSeg(cx, cy, r, 270f, 360f))))

/**
 * The dashes of a run of [length] as (start, end) pairs along it: at each end half a [dash] (a
 * corner, see OutlineRun) or a whole one ([fullStart], [fullEnd]), and whole dashes in between,
 * with the gaps stretched or squeezed from [gap] so they are all the same. A run too short for
 * two dashes and half a gap draws its dashes shorter.
 */
internal fun dashRun(length: Float, dash: Float, gap: Float, fullStart: Boolean = false, fullEnd: Boolean = false): FloatArray {
    if (length <= 0f || dash <= 0f) return FloatArray(0)
    var head = if (fullStart) dash else dash / 2f
    var tail = if (fullEnd) dash else dash / 2f
    val period = dash + max(gap, 0f)
    var n = max(1, ((length - head - tail + dash) / period).roundToInt())
    fun gapOf(k: Int) = (length - head - tail - (k - 1) * dash) / k
    while (n > 1 && gapOf(n) < gap / 2f) n--
    var g = gapOf(n)
    if (n == 1 && g < gap / 2f) {
        // Too short: the two ends shrink alike, so half a gap stays between them.
        val k = ((length - gap / 2f) / (head + tail)).coerceIn(0f, 1f)
        head *= k
        tail *= k
        g = length - head - tail
    }
    val out = FloatArray(2 * (n + 1))
    out[0] = 0f
    out[1] = head
    for (i in 1 until n) {
        val start = head + i * g + (i - 1) * dash
        out[2 * i] = start
        out[2 * i + 1] = start + dash
    }
    out[2 * n] = length - tail
    out[2 * n + 1] = length
    return out
}

/**
 * Hands the parts of [run] between [from] and [to] (along it) to [line] and [arc]: a dash that
 * runs over the end of a straight stretch into a corner comes out as a line and an arc.
 */
internal inline fun runPieces(
    run: OutlineRun,
    from: Float,
    to: Float,
    line: (x0: Float, y0: Float, x1: Float, y1: Float) -> Unit,
    arc: (cx: Float, cy: Float, r: Float, startDeg: Float, sweepDeg: Float) -> Unit,
) {
    var at = 0f
    for (seg in run.segs) {
        val len = seg.length
        val a = max(from, at) - at
        val b = min(to, at + len) - at
        if (len > 0f && b - a > 0.01f) {
            when (seg) {
                is LineSeg -> {
                    val fa = a / len
                    val fb = b / len
                    line(
                        seg.x0 + (seg.x1 - seg.x0) * fa, seg.y0 + (seg.y1 - seg.y0) * fa,
                        seg.x0 + (seg.x1 - seg.x0) * fb, seg.y0 + (seg.y1 - seg.y0) * fb,
                    )
                }
                is ArcSeg -> arc(seg.cx, seg.cy, seg.r, seg.startDeg + seg.sweepDeg * a / len, seg.sweepDeg * (b - a) / len)
            }
        }
        at += len
    }
}
