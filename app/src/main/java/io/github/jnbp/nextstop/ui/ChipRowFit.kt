package io.github.jnbp.nextstop.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/*
 * rv102 (the owner, after rv99/rv100): the chips of a search (above the chart and the map, on the plan
 * page) are one row again that scrolls sideways, as before rv99: two rows took room from the chart
 * and the map. What rv99 meant to fix, the last chip ending at a hard edge mid-word, is met by a
 * soft fade: only where the row is wider than its room, at the end the hidden chips lie beyond
 * (and at the start too once it is scrolled), longer than the old 20 dp so it reads as "more",
 * not as a cut. With nothing hidden there is no fade and no extra layer. The chips stay centred
 * on the row's line. Alternatives considered: the wrapping rows of rv99 (rejected by the owner), a
 * "more" arrow at the end (one more control in a crowded row).
 */

// How far the fade reaches into the row at a side with hidden chips.
private val CHIP_ROW_FADE = 32.dp

/**
 * How deep the fade at the start and at the end of a scrolling row is, 0 (none) to 1 (full), for a
 * row scrolled [value] of [max] px with a fade of [fade] px. Each grows with what is hidden on its
 * side, from nothing to full over [fade] px, so it never pops in as scrolling starts or stops.
 */
fun chipRowFadeDepths(value: Int, max: Int, fade: Float): Pair<Float, Float> {
    if (max <= 0 || fade <= 0f) return 0f to 0f
    val start = (value / fade).coerceIn(0f, 1f)
    val end = ((max - value) / fade).coerceIn(0f, 1f)
    return start to end
}

/** The chips of a search: one row, scrolling sideways where they do not fit, with a soft fade where chips are hidden ([gap] between them). */
@Composable
internal fun SearchChipRow(modifier: Modifier = Modifier, gap: Dp = 8.dp, content: @Composable () -> Unit) {
    val scroll = rememberScrollState()
    Row(
        modifier = modifier
            .fillMaxWidth()
            // The fade erases what is drawn: in a layer of its own only while something is hidden.
            .graphicsLayer {
                compositingStrategy = if (scroll.maxValue > 0) CompositingStrategy.Offscreen else CompositingStrategy.Auto
            }
            .drawWithContent {
                drawContent()
                val fade = CHIP_ROW_FADE.toPx()
                if (size.width <= fade * 2f) return@drawWithContent
                val (start, end) = chipRowFadeDepths(scroll.value, scroll.maxValue, fade)
                if (start <= 0f && end <= 0f) return@drawWithContent
                // The row starts at the right in a right-to-left layout.
                val rtl = layoutDirection == LayoutDirection.Rtl
                val left = if (rtl) end else start
                val right = if (rtl) start else end
                val share = fade / size.width
                drawRect(
                    brush = Brush.horizontalGradient(
                        0f to Color.Black.copy(alpha = 1f - left),
                        share to Color.Black,
                        1f - share to Color.Black,
                        1f to Color.Black.copy(alpha = 1f - right),
                    ),
                    blendMode = BlendMode.DstIn,
                )
            }
            .horizontalScroll(scroll),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(gap),
    ) {
        content()
    }
}
