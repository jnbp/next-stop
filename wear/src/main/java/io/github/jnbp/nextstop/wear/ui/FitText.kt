package io.github.jnbp.nextstop.wear.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.isSpecified
import io.github.jnbp.nextstop.wear.data.stopNameWordings
import androidx.wear.compose.material3.LocalContentColor
import androidx.wear.compose.material3.LocalTextStyle

/**
 * One line in the first of [wordings] (the fullest first) that fits the width it is given
 * (r31wear, see firstFitting): on a FitColumn page that is the width of the round screen where
 * the line stands, so "normal · 6′ Umstieg" never ends in "Umst…" but says "6′ · normal" where
 * the screen is narrow. Minutes with their sign as in [primeTight]; TalkBack reads the fullest
 * wording. Where even the last wording is too wide, it shrinks down to [minScale] of its size
 * (r37wear: a station name on a round edge) before it ends in an ellipsis. Laid out and drawn
 * by hand (no subcomposition), so FitColumn can ask for its height.
 */
@Composable
fun FittingText(
    wordings: List<String>,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    modifier: Modifier = Modifier,
    minScale: Float = 1f,
) {
    FittingAnnotatedText(wordings.map { primeTight(it) }, style, color, modifier, minScale)
}

/** [FittingText] for wordings with styles of their own (coloured times). */
@Composable
fun FittingAnnotatedText(
    wordings: List<AnnotatedString>,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    modifier: Modifier = Modifier,
    minScale: Float = 1f,
) {
    if (wordings.isEmpty()) return
    // r39wui: minute signs drawn upright (see PrimeText); the text and its widths stay the same.
    val drawn = remember(wordings) { wordings.map { it.withDrawnSigns() } }
    val ink = if (color != Color.Unspecified) color else LocalContentColor.current
    val merged = style.merge(TextStyle(color = ink))
    val measurer = rememberTextMeasurer()
    val laid = remember { LaidFitting() }
    Spacer(
        modifier
            .semantics { this.text = AnnotatedString(wordings.first().text) }
            .layout { measurable, constraints ->
                val available = if (constraints.hasBoundedWidth) constraints.maxWidth.toFloat() else 0f
                val widths = drawn.map { measurer.measure(it, merged, maxLines = 1, softWrap = false).size.width.toFloat() }
                val pick = firstFitting(widths, available).coerceAtLeast(0)
                // The last wording still too wide: a little smaller, as far as minScale allows.
                val scale = if (minScale < 1f && available > 0f && widths[pick] > available) {
                    wordFitScale(widths[pick], available, minScale) ?: minScale
                } else {
                    1f
                }
                val sized = if (scale < 1f && merged.fontSize.isSpecified) {
                    merged.copy(
                        fontSize = merged.fontSize * scale,
                        lineHeight = if (merged.lineHeight.isSpecified) merged.lineHeight * scale else merged.lineHeight,
                    )
                } else {
                    merged
                }
                val result = measurer.measure(
                    drawn[pick],
                    sized,
                    overflow = TextOverflow.Ellipsis,
                    softWrap = false,
                    maxLines = 1,
                    constraints = if (constraints.hasBoundedWidth) Constraints(maxWidth = constraints.maxWidth) else Constraints(),
                )
                laid.result = result
                val width = constraints.constrainWidth(result.size.width)
                val height = constraints.constrainHeight(result.size.height)
                val placeable = measurable.measure(Constraints.fixed(width, height))
                layout(width, height) { placeable.place(0, 0) }
            }
            .drawBehind {
                laid.result?.let {
                    drawText(it)
                    drawPrimeTicks(it, ink)
                }
            },
    )
}

/**
 * A stop's name on one line (r37wear): as shown where it fits, else short (see
 * compactStopName: "S+U Berlin Hauptbahnhof" as "Berlin Hbf"), else a little smaller, and only
 * then with an ellipsis. TalkBack reads the full name.
 */
@Composable
fun StopNameLine(
    name: String,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    modifier: Modifier = Modifier,
    format: (String) -> String = { it },
) {
    val wordings = remember(name, format) { stopNameWordings(name).map(format) }
    FittingText(wordings, style, color, modifier, minScale = STOP_NAME_MIN_SCALE)
}

// How far a stop's name shrinks before it ends in an ellipsis.
private const val STOP_NAME_MIN_SCALE = 0.85f

// The line of a FittingText as last laid out, for drawing it. State, so a new wording or colour
// of the same size is drawn anew: a layout of the same size alone does not redraw the line.
private class LaidFitting {
    var result: TextLayoutResult? by mutableStateOf(null)
}
