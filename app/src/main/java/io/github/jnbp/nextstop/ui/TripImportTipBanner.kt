package io.github.jnbp.nextstop.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.ui.theme.AppColors

/*
 * rv169 (the owner picked A3 of the drafts): the tip "Neu in 0.4" as a slim band instead of a
 * block of text. One line, "Neu: Fahrten aus anderen Apps übernehmen", with a small share mark
 * in front and "Mehr" behind; "Mehr" unfolds the one sentence of how and the two buttons
 * "Verstanden" (the tip retires, as before) and "Ausprobieren" (the page "Reise importieren",
 * as the old "Importieren"). The unfolding follows the system's animation scale.
 */

/** How long the band takes to unfold, in milliseconds at animation scale 1. */
internal const val TIP_UNFOLD_MILLIS = 280

/** The label of the band's own button: "Mehr" while folded, "Weniger" once open. */
internal fun tipToggleLabel(open: Boolean): Int = if (open) R.string.rv169_tip_less else R.string.rv169_tip_more

/** The tip of [TripImportTip] as a slim band that unfolds; nothing once it is done. */
@Composable
fun TripImportTipLine(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val done = TripImportTip.done ?: remember { TripImportTip.load(context) }
    if (done) return
    var open by rememberSaveable { mutableStateOf(false) }
    // rv181: the same glass as the place tiles below it (it had a flat card with an outline of its own).
    val shape = RoundedCornerShape(22.dp)
    GlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .testTag(UiTags.TRIP_IMPORT_TIP),
        shape = shape,
    ) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ShareMark()
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(stringResource(R.string.rv169_tip_new)) }
                    append(" ")
                    append(stringResource(R.string.rv169_tip_line))
                },
                fontSize = 13.5.sp,
                lineHeight = 18.sp,
                color = AppColors.Ink,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { open = !open }, modifier = Modifier.testTag(UiTags.TRIP_IMPORT_TIP_MORE)) {
                Text(text = stringResource(tipToggleLabel(open)), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = AppColors.Blue)
            }
        }
        AnimatedVisibility(
            visible = open,
            enter = expandVertically(tween(TIP_UNFOLD_MILLIS), expandFrom = Alignment.Top) + fadeIn(tween(TIP_UNFOLD_MILLIS)),
            exit = shrinkVertically(tween(TIP_UNFOLD_MILLIS), shrinkTowards = Alignment.Top) + fadeOut(tween(TIP_UNFOLD_MILLIS / 2)),
        ) {
            Column(modifier = Modifier.padding(start = 14.dp, end = 4.dp, bottom = 2.dp)) {
                Text(
                    text = stringResource(R.string.trip_import_tip),
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = AppColors.Muted,
                    modifier = Modifier.padding(end = 10.dp),
                )
                Row(modifier = Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    TextButton(onClick = { TripImportTip.finish(context) }) {
                        Text(text = stringResource(R.string.trip_import_tip_close), fontSize = 13.sp, color = AppColors.Muted)
                    }
                    TextButton(
                        onClick = {
                            TripImportTip.finish(context)
                            TripImportPage.open = true
                        },
                        modifier = Modifier.testTag(UiTags.TRIP_IMPORT_TIP_OPEN),
                    ) { Text(text = stringResource(R.string.trip_import_tip_open), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = AppColors.Blue) }
                }
            }
        }
    }
    }
}

/** A small rounded square with a share mark: a tray and an arrow up out of it, in the accent. */
@Composable
private fun ShareMark() {
    val ink = AppColors.Blue
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(AppColors.Chip),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(17.dp)) {
            val w = size.width
            val h = size.height
            val stroke = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            val tray = Path().apply {
                moveTo(w * 0.17f, h * 0.52f)
                lineTo(w * 0.17f, h * 0.86f)
                lineTo(w * 0.83f, h * 0.86f)
                lineTo(w * 0.83f, h * 0.52f)
            }
            drawPath(tray, ink, style = stroke)
            val arrow = Path().apply {
                moveTo(w * 0.5f, h * 0.64f)
                lineTo(w * 0.5f, h * 0.12f)
                moveTo(w * 0.29f, h * 0.32f)
                lineTo(w * 0.5f, h * 0.12f)
                lineTo(w * 0.71f, h * 0.32f)
            }
            drawPath(arrow, ink, style = stroke)
        }
    }
}
