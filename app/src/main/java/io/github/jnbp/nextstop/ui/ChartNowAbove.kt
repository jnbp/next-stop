package io.github.jnbp.nextstop.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.ui.theme.AppColors

/** How far above the top of the window the pill of "now above" begins (see NowAbovePill). */
val NOW_ABOVE_RISE = 33.dp

/**
 * rv132 (the owner's live trip and the walkthrough of 11.12.: in Plan B, whose ways start now, the
 * line of now ran along the tops of the columns and through their departure times, so the pills there
 * looked cut): whether the line of now at [nowY] is drawn across the plot. Not where it lies within
 * [band] above the top of the first stretch of any of the [count] columns ([topAt], dp: where their
 * departure time stands) down to [below] under it (along its top edge); then the pill on the axis
 * alone says the time of now. All in dp.
 */
internal inline fun nowLineClear(nowY: Float, band: Float, below: Float, count: Int, topAt: (Int) -> Float): Boolean {
    for (index in 0 until count) {
        val top = topAt(index)
        if (!top.isNaN() && nowY > top - band && nowY < top + below) return false
    }
    return true
}

/**
 * Whether the axis label of a tick at [tickY] gives way to the pill of "now above" whose break mark
 * ends at [pillBottom] (null: no pill). A label is placed 7 dp above its tick and its digits begin
 * a little below that, so one whose tick lies less than 2 dp under the mark would meet it: the
 * first tick when it falls at the start of the window, and more of them with a larger font.
 */
internal fun givesWayToNowAbove(tickY: Dp, pillBottom: Dp?): Boolean =
    pillBottom != null && tickY < pillBottom + 2.dp

/**
 * rv87: "now" while it lies above the window of the chart (see ChartSpan.kt): the time in a tonal
 * pill at the top of the axis, the filled one's quiet sibling, with a break mark centred under it
 * that says the axis skips the time in between. [top] is read while placing.
 * rv98 (the owner: the outlined pill looked rough and was cut, "10:", on a narrow screen): a tonal pill
 * (blue container) as the app's quiet blue chips are, its time fitted to the axis (see NowTimePill).
 */
@Composable
internal fun NowAbovePill(time: String, top: () -> Dp, modifier: Modifier = Modifier) {
    val said = stringResource(R.string.chart_now_above, time)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
        modifier = modifier
            .offset { IntOffset(0, top().roundToPx()) }
            .testTag(UiTags.CHART_NOW_ABOVE)
            .clearAndSetSemantics { contentDescription = said },
    ) {
        NowTimePill(time, ground = AppColors.BlueContainer, ink = AppColors.OnBlueContainer)
        // Two short slanted strokes: the axis is broken here.
        Canvas(modifier = Modifier.width(14.dp).height(6.dp)) {
            val stroke = 1.5.dp.toPx()
            val color = AppColors.Muted
            val shift = 4.dp.toPx()
            for (k in 0..1) {
                val x = size.width / 2f - shift / 2f + k * shift - size.height / 2f
                drawLine(color, Offset(x, size.height), Offset(x + size.height, 0f), stroke, cap = StrokeCap.Round)
            }
        }
    }
}

// The largest font scale the time of "now" on the axis follows; above it the pill keeps its size.
internal const val NOW_PILL_MAX_FONT_SCALE = 1.3f

// The sizes the time of "now" is set in: 11 sp where it fits, down to 7 sp in a narrow axis.
private const val NOW_PILL_MAX_SP = 11f
internal const val NOW_PILL_MIN_SP = 7f

// The room the pill keeps beside its time, each side.
internal val NOW_PILL_PAD_X = 4.dp

/**
 * The width of a pill of the time of "now" for a time [textWidthAtOneSp] wide per sp (measured or
 * estimated) at [fontSp] and [fontScale] (capped at [NOW_PILL_MAX_FONT_SCALE]): the smallest size
 * of the range keeps it inside an axis 46 dp wide at any font scale (see NowPillFitTest).
 */
internal fun nowPillWidth(textWidthAtOneSp: Dp, fontSp: Float, fontScale: Float): Dp =
    textWidthAtOneSp * fontSp * fontScale.coerceAtMost(NOW_PILL_MAX_FONT_SCALE) + NOW_PILL_PAD_X * 2

/**
 * The time of "now" in a pill on the axis of the chart, filled ([ground] blue) or tonal: one line,
 * as wide as the axis allows. It shrinks (11 to 7 sp) rather than being cut, and follows the
 * system's font scale only up to [NOW_PILL_MAX_FONT_SCALE], so it is whole at any font scale.
 */
@Composable
internal fun NowTimePill(time: String, ground: Color, ink: Color, modifier: Modifier = Modifier) {
    val screen = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(screen.density, screen.fontScale.coerceAtMost(NOW_PILL_MAX_FONT_SCALE))) {
        Box(
            modifier = modifier
                .clip(RoundedCornerShape(9.dp))
                .background(ground)
                .padding(horizontal = NOW_PILL_PAD_X, vertical = 1.dp),
        ) {
            BasicText(
                text = time,
                style = TextStyle(fontSize = NOW_PILL_MAX_SP.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold),
                color = { ink },
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
                autoSize = TextAutoSize.StepBased(minFontSize = NOW_PILL_MIN_SP.sp, maxFontSize = NOW_PILL_MAX_SP.sp, stepSize = 0.5.sp),
            )
        }
    }
}

/**
 * rv98 (the owner: the number of "Normal +1" should read clearly): what a level adds to the chart, as a
 * small filled badge after its name ("+1", blue with white digits, as the count badges of the app),
 * not as blue text run into the name. Fades in and out with [alpha].
 */
@Composable
internal fun LevelOfferBadge(text: String, alpha: () -> Float, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .graphicsLayer { this.alpha = alpha() }
            .clip(RoundedCornerShape(7.dp))
            .background(AppColors.Blue)
            .padding(horizontal = 4.dp),
    ) {
        BasicText(
            text = text,
            style = TextStyle(fontSize = 10.sp, lineHeight = 13.sp, fontWeight = FontWeight.ExtraBold),
            color = { AppColors.OnBlue },
            maxLines = 1,
            softWrap = false,
        )
    }
}
