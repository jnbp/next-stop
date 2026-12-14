package io.github.jnbp.nextstop.ui

import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.ESTIMATED_MARK
import io.github.jnbp.nextstop.data.estimatedClockText
import io.github.jnbp.nextstop.data.spokenEstimatedTimes

/*
 * rv110: what a Text with an estimated time ("~09:20", see estimatedClockText) needs beside its
 * look: to be read out with "ca." as before, and room for the mark in a column of times.
 */

/** For the Text showing [text]: read out with "ca." in place of the mark where it holds one (see spokenEstimatedTimes); nothing otherwise. */
@Composable
internal fun estimatesSpoken(text: CharSequence): Modifier {
    if (!text.contains(ESTIMATED_MARK)) return Modifier
    val spoken = spokenEstimatedTimes(text.toString(), stringResource(R.string.estimated_prefix))
    return Modifier.semantics { contentDescription = spoken }
}

/**
 * The width of the widest estimated time ("~00:00", bold, italic, in [fontSize]) at the font
 * size of the phone: a column of times at least this wide never cuts or wraps one. Measured
 * once per density and font size for the whole app, not again in every row of a list.
 */
@Composable
internal fun estimatedTimeWidth(fontSize: TextUnit = 14.sp): Dp {
    val density = LocalDensity.current
    val key = Triple(density.density, density.fontScale, fontSize.value)
    EstimatedTimeWidths.known[key]?.let { return it }
    val base = LocalTextStyle.current
    val measurer = rememberTextMeasurer(cacheSize = 0)
    return remember(measurer, key) {
        val style = base.merge(TextStyle(fontSize = fontSize, fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic, fontFeatureSettings = "tnum"))
        // A little more for the slant of the last figure.
        val width = with(density) { measurer.measure(estimatedClockText("00:00"), style, softWrap = false, maxLines = 1).size.width.toDp() } + 2.dp
        EstimatedTimeWidths.known[key] = width
        width
    }
}

private object EstimatedTimeWidths {
    val known = HashMap<Triple<Float, Float, Float>, Dp>()
}
