package io.github.jnbp.nextstop.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/*
 * rv107 (the owner: the dashed outlines had other corners than the shapes they belong to): the one
 * look of a dashed outline in the app, and the drawing of it. Every dashed outline (the plan in
 * Plan B's chart, list and bars, the planned part of a late ride in the chart, the hidden
 * journeys of the relaxed buffer setting) is drawn here: concentric with its shape (see
 * DashedOutlineGeometry.kt), dashes of one length and evenly spaced, the stroke wholly inside
 * the shape so no clip cuts it. Dashed lines that are no outline (walks, tracks, ways on maps)
 * keep their own dashes.
 */
internal object DashedOutline {
    /** The width of the stroke. */
    val STROKE: Dp = 1.5.dp

    /** The length of a dash. */
    val DASH: Dp = 5.dp

    /** The gap between two dashes, before it is evened out along each side. */
    val GAP: Dp = 3.5.dp
}

/**
 * The path of [runs] dashed (see dashRun), as one path: the two halves of a dash at a corner join
 * without a seam ([closed]: the outline ends where it began, so the first half dash goes on from
 * the last). Made once per size where it can be (see Modifier.dashedRoundRectOver, dashedCap):
 * it allocates.
 */
internal fun Density.dashedRunsPath(runs: List<OutlineRun>, closed: Boolean): Path {
    val dash = DashedOutline.DASH.toPx()
    val gap = DashedOutline.GAP.toPx()
    val path = Path()
    // Where the pen is: a piece that starts there goes on, any other starts a new dash.
    var penX = Float.NaN
    var penY = Float.NaN
    fun near(x: Float, y: Float) = kotlin.math.abs(x - penX) < 0.05f && kotlin.math.abs(y - penY) < 0.05f
    fun piece(run: OutlineRun, from: Float, to: Float) = runPieces(
        run, from, to,
        line = { x0, y0, x1, y1 ->
            if (!near(x0, y0)) path.moveTo(x0, y0)
            path.lineTo(x1, y1)
            penX = x1
            penY = y1
        },
        arc = { cx, cy, r, start, sweep ->
            val a = Math.toRadians(start.toDouble())
            val x0 = cx + r * kotlin.math.cos(a).toFloat()
            val y0 = cy + r * kotlin.math.sin(a).toFloat()
            if (!near(x0, y0)) path.moveTo(x0, y0)
            path.arcTo(Rect(cx - r, cy - r, cx + r, cy + r), start, sweep, false)
            val e = Math.toRadians((start + sweep).toDouble())
            penX = cx + r * kotlin.math.cos(e).toFloat()
            penY = cy + r * kotlin.math.sin(e).toFloat()
        },
    )
    var firstFrom = 0f
    var firstTo = 0f
    runs.forEachIndexed { index, run ->
        val dashes = dashRun(run.length, dash, gap, run.fullStart, run.fullEnd)
        var i = 0
        while (i < dashes.size) {
            if (closed && index == 0 && i == 0) {
                firstFrom = dashes[0]
                firstTo = dashes[1]
            } else {
                piece(run, dashes[i], dashes[i + 1])
            }
            i += 2
        }
    }
    if (closed && runs.isNotEmpty() && firstTo > firstFrom) piece(runs[0], firstFrom, firstTo)
    return path
}

/** The stroke of every dashed outline. */
internal fun Density.dashedOutlineStroke(): Stroke = Stroke(DashedOutline.STROKE.toPx())

/**
 * The dashed outline of a rounded rectangle [width] × [height] (or [left]..[bottom]) whose own
 * corners are [radii] (top left, top right, bottom right, bottom left, px), [inset] px inside its
 * edge: the stroke's middle runs [inset] + half the stroke inside, with each corner that much
 * smaller. Null where nothing is left to draw.
 */
internal fun Density.dashedRoundRectPath(
    radii: FloatArray,
    inset: Float,
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
): Path? {
    val d = inset + DashedOutline.STROKE.toPx() / 2f
    val l = left + d
    val t = top + d
    val r = right - d
    val b = bottom - d
    if (r <= l || b <= t) return null
    val corners = FloatArray(4) { outlineCornerRadius(radii[it], d, r - l, b - t) }
    return dashedRunsPath(roundRectRuns(l, t, r, b, corners), closed = true)
}

/**
 * The dashed cap of a shape that goes on below a box [width] × [height]: up the left side, over
 * the top with corners [radius] px (the shape's own), down the right side, open at the bottom
 * where the shape's square top meets it. Null where nothing is left to draw.
 */
internal fun Density.dashedCapPath(width: Float, height: Float, radius: Float): Path? {
    val d = DashedOutline.STROKE.toPx() / 2f
    val l = d
    val r = width - d
    if (r <= l || height <= d) return null
    return dashedRunsPath(capRuns(l, d, r, height, (radius - d).coerceAtLeast(0f)), closed = false)
}

/**
 * rv107 review: the dashed outline of a rounded rectangle filling this element (see
 * dashedRoundRectPath), over its content. The path is made once per size and corners (the cache
 * is rebuilt only when the size or a state read in [radii] changes), not each time the layer
 * draws: the columns of the chart redraw with "now" and their ground.
 */
internal fun Modifier.dashedRoundRectOver(color: () -> Color, inset: Dp = 0.dp, radii: Density.() -> FloatArray): Modifier =
    drawWithCache {
        val path = dashedRoundRectPath(radii(), inset.toPx(), 0f, 0f, size.width, size.height)
        val stroke = dashedOutlineStroke()
        onDrawWithContent {
            drawContent()
            if (path != null) drawPath(path, color(), style = stroke)
        }
    }

/**
 * rv107 review: the dashed cap (see dashedCapPath) behind this element, its path made once per
 * size and [radius] (a state read in [radius] rebuilds it), not each frame the chart draws.
 */
internal fun Modifier.dashedCap(color: Color, radius: Density.() -> Float): Modifier = drawWithCache {
    val path = dashedCapPath(size.width, size.height, radius())
    val stroke = dashedOutlineStroke()
    onDrawBehind { if (path != null) drawPath(path, color, style = stroke) }
}

/** The dashed outline of a circle of [radius] px around [center], [inset] px inside its edge (made as it is drawn: for small sketches only). */
internal fun DrawScope.drawDashedCircle(color: Color, center: Offset, radius: Float, inset: Float = 0f) {
    val r = radius - inset - DashedOutline.STROKE.toPx() / 2f
    if (r <= 0f) return
    drawPath(dashedRunsPath(circleRuns(center.x, center.y, r), closed = true), color, style = dashedOutlineStroke())
}
