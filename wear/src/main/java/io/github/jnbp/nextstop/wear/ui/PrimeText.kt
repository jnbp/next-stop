package io.github.jnbp.nextstop.wear.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.wear.compose.material3.LocalContentColor
import androidx.wear.compose.material3.LocalTextStyle
import androidx.wear.compose.material3.Text

/*
 * The minute sign after a number ("2′", r31wear): the fonts of the big numbers set it as a mark
 * of its own, with room before it and high up, so beside a big number it stood off to the
 * right and above. Drawn a little smaller on the same baseline and pulled in to the number,
 * the two read as one unit. The same everywhere the watch writes minutes with the sign.
 *
 * r39wui: the prime of the watch's fonts leans like an italic mark. Where the text is drawn by
 * [PrimeText] or [FittingText] the glyph stays in the text (so it keeps its width and TalkBack
 * reads the text as before) but is transparent, and an upright tick is drawn in its place,
 * from the cap height down (see primeTick).
 */

// How much smaller the sign is than its number, and how far the two close up (each half of the gap).
private val PRIME_SIZE = 0.8.em
private val PRIME_PULL = (-0.05).em

/**
 * [text] with every number and its minute sign drawn as one tight unit (see primeDigits); with
 * [drawnSign] the sign itself transparent, for a text that draws the upright tick ([PrimeText]).
 */
fun primeTight(text: String, drawnSign: Boolean = false): AnnotatedString {
    val digits = primeDigits(text)
    if (digits.isEmpty()) return AnnotatedString(text)
    val styles = digits.flatMap { digit ->
        listOf(
            AnnotatedString.Range(SpanStyle(letterSpacing = PRIME_PULL), digit, digit + 1),
            AnnotatedString.Range(
                if (drawnSign) {
                    SpanStyle(fontSize = PRIME_SIZE, letterSpacing = PRIME_PULL, color = Color.Transparent)
                } else {
                    SpanStyle(fontSize = PRIME_SIZE, letterSpacing = PRIME_PULL)
                },
                digit + 1,
                digit + 2,
            ),
        )
    }
    return AnnotatedString(text, spanStyles = styles)
}

/** This text with each minute sign after a number transparent, for [drawPrimeTicks] (FittingAnnotatedText). */
fun AnnotatedString.withDrawnSigns(): AnnotatedString {
    val digits = primeDigits(text)
    if (digits.isEmpty()) return this
    val hidden = digits.map { AnnotatedString.Range(SpanStyle(color = Color.Transparent), it + 1, it + 2) }
    return AnnotatedString(text, spanStyles = spanStyles + hidden, paragraphStyles = paragraphStyles)
}

/**
 * Draws the upright tick of each minute sign of [layout] (made transparent with [primeTight] or
 * [withDrawnSigns]) in [color]; a sign cut off by an ellipsis is left out.
 */
fun DrawScope.drawPrimeTicks(layout: TextLayoutResult, color: Color) {
    val text = layout.layoutInput.text.text
    val digits = primeDigits(text)
    if (digits.isEmpty() || color.alpha == 0f) return
    val style = layout.layoutInput.style
    val weight = (style.fontWeight ?: FontWeight.Normal).weight
    digits.forEach { digit ->
        val sign = digit + 1
        val line = layout.getLineForOffset(sign)
        if (sign >= layout.getLineEnd(line, visibleEnd = true)) return@forEach
        val box = layout.getBoundingBox(sign)
        val baseline = layout.getLineBaseline(line)
        val em = if (style.fontSize.isSp) {
            with(layout.layoutInput.density) { style.fontSize.toPx() }
        } else {
            // Unknown size: the line's ascent stands in for it.
            (baseline - layout.getLineTop(line)) * 0.95f
        }
        val tick = primeTick(box.left, box.right, baseline, em, weight)
        // In the colour of its number where a span colours it (a coloured time of FittingAnnotatedText).
        val ink = layout.layoutInput.text.spanStyles
            .lastOrNull { it.start <= digit && digit < it.end && it.item.color.isSpecified && it.item.color.alpha > 0f }
            ?.item?.color ?: color
        drawLine(ink, Offset(tick.x, tick.top), Offset(tick.x, tick.bottom), strokeWidth = tick.width, cap = StrokeCap.Round)
    }
}

/**
 * A [Text] whose minute signs ("4′") are tight to their numbers and drawn upright (see the note
 * above); TalkBack reads [text] as it is. A drop-in for Text(primeTight(text), ...).
 */
@Composable
fun PrimeText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontWeight: FontWeight? = null,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    style: TextStyle = LocalTextStyle.current,
) {
    val annotated = remember(text) { primeTight(text, drawnSign = true) }
    // The colour Text gives the text: its own, else the style's, else the content colour.
    val ink = when {
        color.isSpecified -> color
        style.color.isSpecified -> style.color
        else -> LocalContentColor.current
    }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val signs = annotated.spanStyles.isNotEmpty()
    Text(
        text = annotated,
        modifier = if (signs) {
            modifier.drawWithContent {
                drawContent()
                layout?.takeIf { it.layoutInput.text.text == annotated.text }?.let { drawPrimeTicks(it, ink) }
            }
        } else {
            modifier
        },
        color = color,
        fontSize = fontSize,
        fontWeight = fontWeight,
        textDecoration = textDecoration,
        textAlign = textAlign,
        lineHeight = lineHeight,
        overflow = overflow,
        softWrap = softWrap,
        maxLines = maxLines,
        onTextLayout = { layout = it },
        style = style,
    )
}
