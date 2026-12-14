package io.github.jnbp.nextstop.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.ui.theme.AppColors

/*
 * rv76: Plan B shows the real chart and list of the connections (small in the Live-Fahrt, whole
 * in its sheet) with two marks of its own: the current plan drawn dashed, and under every arrival
 * a short word ("jetzt", "4′ früher", "8′ später"). Elsewhere the marks are empty and nothing
 * changes (the chart keeps no room for them).
 */

/** How a mark reads: the plan now, sooner, or later. */
internal enum class ChartMarkTone { Now, Sooner, Later }

/** One mark: its words and tone. */
@Immutable
internal data class ChartMark(val text: String, val tone: ChartMarkTone)

/** The marks of the chart or list in view: by journey id, and the one drawn dashed. */
@Immutable
internal data class ChartMarks(val notes: Map<String, ChartMark> = emptyMap(), val dashedId: String? = null) {
    /** The lines the chart keeps under its arrivals for them. */
    val lines: Int get() = if (notes.isEmpty()) 0 else 1
}

internal val LocalChartMarks = staticCompositionLocalOf { ChartMarks() }

private fun ChartMarkTone.ink(): Color = when (this) {
    ChartMarkTone.Now -> AppColors.Ink
    ChartMarkTone.Sooner -> AppColors.Early
    ChartMarkTone.Later -> AppColors.Muted
}

/**
 * The dashed outline of the current plan, over its column or row: [radius] is the corner of the
 * shape it outlines (rv107: the column of the chart is clipped to 20 dp, so a 10 dp outline ran
 * into the clip at its corners and the top showed a short stub with square ends); the outline
 * runs concentric with it (see dashedRoundRectPath).
 */
internal fun Modifier.chartMarkDashed(on: Boolean, radius: Dp = 10.dp): Modifier = if (!on) this else dashedRoundRectOver({ AppColors.Muted }) {
    val r = radius.toPx()
    floatArrayOf(r, r, r, r)
}

/**
 * rv104: the dashed outline of the plan in Plan B's list, following the rounded shape of its row
 * in the group ([index] of [lastIndex], outer corners [outer], see groupShape) and [inset] inside
 * it, so the clip of the row never cuts its corners off (with a fixed 10 dp radius over the
 * 24 dp corners of the first row the dashes ran into the clip at the top). rv107: drawn by
 * dashedRoundRectOver, so its corners are concentric with the row's.
 */
internal fun Modifier.chartMarkDashedRow(on: Boolean, index: Int, lastIndex: Int, outer: Dp, inset: Dp = 3.dp): Modifier =
    if (!on) this else dashedRoundRectOver({ AppColors.Muted }, inset) {
        val corners = rowShapeCorners(index, lastIndex, outer)
        FloatArray(4) { corners[it].toPx() }
    }

/**
 * The corners (top left, top right, bottom right, bottom left) of a row of a group (see
 * groupShape): [outer] at the ends of the group, 8 dp between rows.
 */
internal fun rowShapeCorners(index: Int, lastIndex: Int, outer: Dp): List<Dp> {
    val inner = 8.dp
    val top = if (lastIndex <= 0 || index == 0) outer else inner
    val bottom = if (lastIndex <= 0 || index == lastIndex) outer else inner
    return listOf(top, top, bottom, bottom)
}

/** The mark under the arrival of a column, in the line the chart keeps for it (empty where the column has none). */
@Composable
internal fun ChartMarkLine(mark: ChartMark?) {
    if (mark == null) {
        androidx.compose.foundation.layout.Spacer(Modifier.height(ELSE_LINE_HEIGHT))
        return
    }
    ColumnLabelLine(
        text = mark.text,
        style = TextStyle(fontSize = 9.sp, lineHeight = 11.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
        ink = mark.tone.ink(),
        height = ELSE_LINE_HEIGHT,
    )
}

/** The mark of a row of the list, under its times. */
@Composable
internal fun ListMarkText(mark: ChartMark) {
    Text(
        text = mark.text,
        color = mark.tone.ink(),
        fontSize = 12.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        modifier = Modifier.fillMaxWidth(),
        textAlign = TextAlign.End,
    )
}
