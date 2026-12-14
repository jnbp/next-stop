package io.github.jnbp.nextstop.ui

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

/** The geometry of the dashed outlines (see DashedOutlineGeometry.kt). */
class DashedOutlineGeometryTest {
    private val eps = 1e-3f

    @Test
    fun cornerRadiusIsTheShapesLessTheDistanceToTheStroke() {
        // A 20 dp column, stroke 1.5 at its edge: the middle of the stroke 0.75 inside.
        assertEquals(19.25f, outlineCornerRadius(20f, 0.75f, 100f, 300f), eps)
        // A 24 dp row, 3 dp inset: 24 − 3 − 0.75.
        assertEquals(20.25f, outlineCornerRadius(24f, 3.75f, 300f, 80f), eps)
    }

    @Test
    fun cornerRadiusIsNeverNegativeNorMoreThanHalfASide() {
        assertEquals(0f, outlineCornerRadius(2f, 3.75f, 100f, 100f), eps)
        assertEquals(0f, outlineCornerRadius(0f, 0.75f, 100f, 100f), eps)
        assertEquals(5f, outlineCornerRadius(20f, 0.75f, 10f, 100f), eps)
        assertEquals(0f, outlineCornerRadius(20f, 0.75f, -4f, 100f), eps)
    }

    @Test
    fun rowCornersFollowTheGroup() {
        assertEquals(listOf(24.dp, 24.dp, 24.dp, 24.dp), rowShapeCorners(0, 0, 24.dp))
        assertEquals(listOf(24.dp, 24.dp, 8.dp, 8.dp), rowShapeCorners(0, 3, 24.dp))
        assertEquals(listOf(8.dp, 8.dp, 8.dp, 8.dp), rowShapeCorners(1, 3, 24.dp))
        assertEquals(listOf(8.dp, 8.dp, 24.dp, 24.dp), rowShapeCorners(3, 3, 24.dp))
    }

    @Test
    fun roundRectRunsMakeThePerimeter() {
        val l = 1f; val t = 2f; val r = 101f; val b = 52f
        val radii = floatArrayOf(10f, 4f, 0f, 7f)
        val runs = roundRectRuns(l, t, r, b, radii)
        assertEquals(4, runs.size)
        val straight = 2 * (r - l) + 2 * (b - t) - 2 * radii.sum()
        val arcs = radii.sum() * PI.toFloat() / 2f
        assertEquals(straight + arcs, runs.sumOf { it.length.toDouble() }.toFloat(), 1e-2f)
        // A square corner adds no arc.
        assertTrue(runs[1].segs.none { it is ArcSeg && it.r == 0f })
    }

    @Test
    fun runsJoinAtTheMiddleOfEachCorner() {
        val runs = roundRectRuns(0f, 0f, 80f, 40f, floatArrayOf(10f, 10f, 10f, 10f))
        for (i in runs.indices) {
            val end = runs[i].segs.last() as ArcSeg
            val start = runs[(i + 1) % runs.size].segs.first() as ArcSeg
            assertEquals(end.cx, start.cx, eps)
            assertEquals(end.cy, start.cy, eps)
            assertEquals((end.startDeg + end.sweepDeg) % 360f, start.startDeg % 360f, eps)
        }
    }

    @Test
    fun capIsOpenAtTheBottomAndRoundAtTheTop() {
        val runs = capRuns(0.75f, 0.75f, 39.25f, 12f, 13.25f)
        val first = runs.first().segs.first() as LineSeg
        val last = runs.last().segs.last() as LineSeg
        assertEquals(12f, first.y0, eps)
        assertEquals(12f, last.y1, eps)
        assertTrue(runs.first().fullStart && runs.last().fullEnd)
        // A cap lower than its corners: the corners shrink to its height, the sides never run up.
        val arc = runs[1].segs.first() as ArcSeg
        assertEquals(11.25f, arc.r, eps)
        assertTrue(first.y1 <= first.y0 + eps)
    }

    @Test
    fun dashesFillARunEvenlyWithHalfDashesAtCorners() {
        val dash = 5f; val gap = 3.5f
        val d = dashRun(100f, dash, gap)
        assertEquals(0f, d[0], eps)
        assertEquals(dash / 2f, d[1], eps)
        assertEquals(100f - dash / 2f, d[d.size - 2], eps)
        assertEquals(100f, d[d.size - 1], eps)
        val gaps = (0 until d.size / 2 - 1).map { d[2 * it + 2] - d[2 * it + 1] }
        gaps.forEach { assertEquals(gaps.first(), it, eps) }
        assertTrue(gaps.first() >= gap / 2f && gaps.first() <= gap * 1.6f)
        for (i in 1 until d.size / 2 - 1) assertEquals(dash, d[2 * i + 1] - d[2 * i], eps)
    }

    @Test
    fun openEndsGetWholeDashes() {
        val d = dashRun(40f, 5f, 3.5f, fullStart = true, fullEnd = true)
        assertEquals(5f, d[1] - d[0], eps)
        assertEquals(5f, d[d.size - 1] - d[d.size - 2], eps)
    }

    @Test
    fun aShortRunKeepsHalfAGap() {
        val d = dashRun(4f, 5f, 3.5f)
        assertEquals(4, d.size)
        assertEquals(1.75f, d[2] - d[1], eps)
        assertEquals(d[1] - d[0], d[3] - d[2], eps)
        assertEquals(0, dashRun(0f, 5f, 3.5f).size)
    }

    @Test
    fun circleClosesWithoutAStub() {
        val run = circleRuns(10f, 10f, 4.25f).single()
        val d = dashRun(run.length, 5f, 3.5f)
        // The last half dash and the first make one whole dash at the top.
        assertEquals(5f, (d[1] - d[0]) + (d[d.size - 1] - d[d.size - 2]), eps)
        assertEquals(run.length, d.last(), eps)
    }

    @Test
    fun piecesFollowLinesAndArcs() {
        val runs = roundRectRuns(0f, 0f, 80f, 40f, floatArrayOf(10f, 10f, 10f, 10f))
        val lines = ArrayList<FloatArray>()
        val arcs = ArrayList<FloatArray>()
        // The first run: an eighth of the corner (≈7.85), the top (60), an eighth again.
        val eighth = (10.0 * PI / 4).toFloat()
        runPieces(runs[0], eighth - 2f, eighth + 3f, { x0, y0, x1, y1 -> lines += floatArrayOf(x0, y0, x1, y1) }, { cx, cy, r, s, w -> arcs += floatArrayOf(cx, cy, r, s, w) })
        assertEquals(1, arcs.size)
        assertEquals(270f - 45f * 2f / eighth, arcs[0][3], 1e-2f)
        assertEquals(45f * 2f / eighth, arcs[0][4], 1e-2f)
        assertEquals(1, lines.size)
        assertEquals(10f, lines[0][0], eps)
        assertEquals(13f, lines[0][2], eps)
        assertEquals(0f, lines[0][1], eps)
    }

    @Test
    fun pickedFrameFollowsTheClipOfTheColumn() {
        // rv107 review: the picked column's frame (1.5 wide) inside its 20 rounded clip: the middle
        // of the stroke 0.75 inside, so its outer edge has the clip's own 20.
        val corner = edgeStrokeCorner(20f, 1.5f, 120f, 600f)
        assertEquals(19.25f, corner, eps)
        assertEquals(20f, corner + 1.5f / 2f, eps)
        // A column too narrow for its corners: at most half its side.
        assertEquals(9.25f, edgeStrokeCorner(20f, 1.5f, 20f, 600f), eps)
    }

    @Test
    fun everyCornerOfARoundRectMeetsTheMiddleOfAWholeDash() {
        // A chart column (20 rounded, stroke 1.5 at its edge, 3 px a dp): each corner is met by the
        // tail of one side and the head of the next, half a dash each, so all corners look alike.
        val px = 3f
        val d = 0.75f * px
        val r = 20f * px - d
        val runs = roundRectRuns(d, d, 120f * px - d, 600f * px - d, floatArrayOf(r, r, r, r))
        val dashes = runs.map { dashRun(it.length, 5f * px, 3.5f * px) }
        for (i in runs.indices) {
            val a = dashes[i]
            val b = dashes[(i + 1) % runs.size]
            val tail = a[a.size - 1] - a[a.size - 2]
            val head = b[1] - b[0]
            assertEquals(5f * px / 2f, tail, eps)
            assertEquals(tail, head, eps)
        }
    }
}
