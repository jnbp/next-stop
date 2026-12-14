package io.github.jnbp.nextstop.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import io.github.jnbp.nextstop.R

/**
 * The sign of "my position" in front of a name: a start or destination that is where the user
 * is shows the address found for it ("Example Street"), which reads like a stop of that name
 * without the sign. It is part of the text (inline content), so the name is still cut with an
 * ellipsis where it does not fit.
 */
internal const val HERE_MARK = "here"

/** How wide the sign with its gap is, in em of the text it stands in. */
internal const val HERE_MARK_EM = 1.3f

/** [label] with the sign at [offsets] (see [hereMarkOffsets]); [alternate] is read out in its place. */
fun hereMarked(label: String, offsets: List<Int>, alternate: String): AnnotatedString = buildAnnotatedString {
    hereMarkParts(label, offsets).forEachIndexed { index, part ->
        if (index > 0) appendInlineContent(HERE_MARK, alternate.ifEmpty { "\uFFFD" })
        append(part)
    }
}

/** [label] with the sign in front of [name] inside it where [here] is set; the plain label otherwise. */
@Composable
fun hereText(label: String, name: String, here: Boolean): AnnotatedString {
    val word = stringResource(R.string.current_location)
    // Not read twice while the name is still "Current location" itself (no address found yet).
    val alternate = if (name == word) " " else "$word "
    return remember(label, name, here, alternate) {
        if (here) hereMarked(label, hereMarkOffsets(label, listOf(name)), alternate) else AnnotatedString(label)
    }
}

/** The inline content that draws the sign in [color] for a text of [fontSize]. */
@Composable
fun hereInline(color: Color, fontSize: TextUnit): Map<String, InlineTextContent> {
    val size = with(LocalDensity.current) { fontSize.toDp() }
    return remember(color, size) {
        mapOf(
            HERE_MARK to InlineTextContent(
                Placeholder(width = HERE_MARK_EM.em, height = 1.em, placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter),
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                    GlyphIcon(Glyph.Locate, color = color, size = size)
                }
            },
        )
    }
}
