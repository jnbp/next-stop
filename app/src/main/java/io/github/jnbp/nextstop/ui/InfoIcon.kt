package io.github.jnbp.nextstop.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp

/**
 * The info icon: an "i" in a ring, drawn rather than set as a letter, so it stands exactly in
 * the middle at every size (a letter "i" sat a little off with each font and size). Without
 * [ring] only the "i", for a round button that is its ring already.
 */
@Composable
fun InfoIcon(color: Color, size: Dp, modifier: Modifier = Modifier, ring: Boolean = true) {
    Canvas(modifier = modifier.size(size)) { drawInfoIcon(color, ring) }
}

/** Draws the info icon (see InfoIconShape) into the whole of this scope, centred. */
internal fun DrawScope.drawInfoIcon(color: Color, ring: Boolean = true) {
    val shape = InfoIconShape(size.minDimension)
    val middle = center
    if (ring) drawCircle(color, radius = shape.ringRadius, center = middle, style = Stroke(width = shape.ringStroke))
    drawCircle(color, radius = shape.dotRadius, center = Offset(middle.x, middle.y + shape.dotY))
    drawLine(
        color,
        start = Offset(middle.x, middle.y + shape.stemTop),
        end = Offset(middle.x, middle.y + shape.stemBottom),
        strokeWidth = shape.stemStroke,
        cap = StrokeCap.Round,
    )
}
