package io.github.jnbp.nextstop.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.ui.theme.AppColors
import java.time.Instant
import java.time.ZoneId

/**
 * rv156 test form C (debug builds only, see PlanBRowStyle): each way a thin bar of its rides on a
 * time axis all rows share, the departure left, the arrival and the gain right. Delete with A
 * and D once picked.
 */
@Composable
internal fun PlanBRowC(row: CompactRow, axis: CompactAxis) {
    val rides = row.journey.rides
    val colors = rides.map { lineColor(it) }
    val walk = AppColors.Muted
    val spoken = rides.joinToString(" → ") { badgeLine(it.line) ?: it.product }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = row.journey.departure.clock(),
            color = if (row.gone) AppColors.Muted else AppColors.Ink,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            maxLines = 1,
            softWrap = false,
            textAlign = TextAlign.End,
            modifier = Modifier.width(C_TIME_WIDTH),
        )
        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(14.dp)
                .semantics { contentDescription = spoken },
        ) {
            val from = axis.at(row.journey.departure.toEpochSecond()) * size.width
            val to = axis.at(row.journey.arrival.toEpochSecond()) * size.width
            // The whole way thin and dashed (the walks), the rides as bars over it.
            drawLine(
                color = walk,
                start = Offset(from, size.height / 2),
                end = Offset(to, size.height / 2),
                strokeWidth = 1.5.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx())),
            )
            rides.forEachIndexed { i, ride ->
                val x0 = axis.at(ride.departure.toEpochSecond()) * size.width
                val x1 = maxOf(axis.at(ride.arrival.toEpochSecond()) * size.width, x0 + 3.dp.toPx())
                val h = 10.dp.toPx()
                drawRoundRect(
                    color = if (row.gone) walk else colors[i],
                    topLeft = Offset(x0, (size.height - h) / 2),
                    size = Size(x1 - x0, h),
                    cornerRadius = CornerRadius(h / 2, h / 2),
                )
            }
        }
        Column(horizontalAlignment = Alignment.End, modifier = Modifier.widthIn(min = C_END_WIDTH)) {
            Text(
                text = row.journey.arrival.clock(),
                color = if (row.gone) AppColors.Muted else AppColors.Ink,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                lineHeight = 15.sp,
                maxLines = 1,
                softWrap = false,
            )
            row.markText?.let { mark ->
                Text(
                    text = mark,
                    color = if (row.pill == CompactPill.Earlier) AppColors.Early else AppColors.Muted,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 10.sp,
                    lineHeight = 13.sp,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

/** The shared axis of form C above its rows: its start, middle and end. */
@Composable
internal fun PlanBAxisC(axis: CompactAxis) {
    val zone = ZoneId.systemDefault()
    fun label(seconds: Long) = Instant.ofEpochSecond(seconds).atZone(zone).toOffsetDateTime().clock()
    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Spacer(Modifier.width(C_TIME_WIDTH))
        Box(modifier = Modifier.weight(1f)) {
            listOf(Alignment.CenterStart to axis.start, Alignment.Center to (axis.start + axis.end) / 2, Alignment.CenterEnd to axis.end).forEach { (where, at) ->
                Text(
                    text = label(at),
                    color = AppColors.Muted,
                    fontSize = 10.sp,
                    lineHeight = 13.sp,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.align(where),
                )
            }
        }
        Spacer(Modifier.width(C_END_WIDTH))
    }
}

private val C_TIME_WIDTH = 40.dp
private val C_END_WIDTH = 64.dp
