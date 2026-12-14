package io.github.jnbp.nextstop.ui

import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.TextUnit
import io.github.jnbp.nextstop.data.tightNameWordings

/**
 * rv79: a stop's name in a row that may be too narrow for it: the fullest wording that fits in
 * [maxLines] (see tightNameWordings: "Dresden Bahnhof Neustadt", then "Dresden Neustadt"), and
 * only the shortest one is cut at its end, where nothing fits. Never "Dresden Bahnh…" while
 * "Dresden Neustadt" would fit. TalkBack reads the whole name. Its intrinsic sizes are those of
 * the wording it would show, so StopNameAndPlatform can choose between side by side and stacked.
 */
@Composable
fun FittedName(
    name: String,
    color: Color,
    fontSize: TextUnit,
    fontWeight: FontWeight?,
    maxLines: Int,
    modifier: Modifier = Modifier,
    lineHeight: TextUnit = TextUnit.Unspecified,
) {
    val wordings = remember(name) { tightNameWordings(name) }
    val style = LocalTextStyle.current.merge(TextStyle(color = color, fontSize = fontSize, fontWeight = fontWeight, lineHeight = lineHeight))
    val measurer = rememberTextMeasurer()
    val laid = remember { LaidName() }
    val policy = remember(wordings, style, maxLines, measurer) { FittedNamePolicy(wordings, style, maxLines, measurer, laid) }
    Layout(
        modifier = modifier
            .semantics { text = AnnotatedString(name) }
            .drawBehind { laid.result?.let { drawText(it) } },
        measurePolicy = policy,
    )
}

// The name as last laid out, for drawing it; state, so a new wording of the same size is drawn anew.
private class LaidName {
    var result by mutableStateOf<TextLayoutResult?>(null)
}

private class FittedNamePolicy(
    private val wordings: List<String>,
    private val style: TextStyle,
    private val maxLines: Int,
    private val measurer: TextMeasurer,
    private val laid: LaidName,
) : MeasurePolicy {
    private fun layoutOf(text: String, width: Int): TextLayoutResult = measurer.measure(
        text,
        style,
        overflow = TextOverflow.Ellipsis,
        softWrap = true,
        maxLines = maxLines,
        constraints = if (width == Constraints.Infinity) Constraints() else Constraints(maxWidth = width.coerceAtLeast(0)),
    )

    private fun chosen(width: Int): TextLayoutResult {
        var last: TextLayoutResult? = null
        for (wording in wordings) {
            val result = layoutOf(wording, width)
            if (!result.hasVisualOverflow) return result
            last = result
        }
        return last ?: layoutOf(wordings.first(), width)
    }

    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val result = chosen(if (constraints.hasBoundedWidth) constraints.maxWidth else Constraints.Infinity)
        laid.result = result
        return layout(constraints.constrainWidth(result.size.width), constraints.constrainHeight(result.size.height)) {}
    }

    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int =
        measurer.measure(wordings.first(), style, softWrap = false, maxLines = 1).size.width

    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int =
        measurer.measure(wordings.last(), style, softWrap = false, maxLines = 1).size.width

    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int = chosen(width).size.height

    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int = chosen(width).size.height
}
