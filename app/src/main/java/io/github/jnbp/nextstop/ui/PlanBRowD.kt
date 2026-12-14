package io.github.jnbp.nextstop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.ui.theme.AppColors

/**
 * rv156 test form D (debug builds only, see PlanBRowStyle): a table, Ab / An / Linien / Gewinn,
 * the gain in the colour of the way's level. Delete with A and C once picked.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlanBRowD(row: CompactRow) {
    val ink = if (row.gone) AppColors.Muted else AppColors.Ink
    val strike = if (row.journey.cancelled) TextDecoration.LineThrough else null
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(D_GAP)) {
        Text(row.journey.departure.clock(), color = ink, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 1, softWrap = false, textDecoration = strike, modifier = Modifier.width(D_TIME_WIDTH))
        Text(row.journey.arrival.clock(), color = ink, fontWeight = FontWeight.Bold, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 1, softWrap = false, textDecoration = strike, modifier = Modifier.width(D_TIME_WIDTH))
        FlowRow(modifier = Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            row.journey.rides.forEach { ride -> CompactLineChip(ride) }
        }
        if (row.warn) WarningMark(size = 14.dp)
        if (row.missed) {
            CompactLevelTag(row)
        } else {
            Text(
                text = row.markText.orEmpty(),
                color = when {
                    row.pill == CompactPill.Earlier -> row.level?.let { levelStrongColor(it) } ?: AppColors.Early
                    else -> AppColors.Muted
                },
                fontWeight = FontWeight.ExtraBold,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                maxLines = 1,
                softWrap = false,
                textAlign = TextAlign.End,
                modifier = Modifier.widthIn(min = D_GAIN_WIDTH),
            )
        }
    }
}

/** The head of form D's table. */
@Composable
internal fun PlanBHeaderD() {
    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(D_GAP)) {
        @Composable
        fun head(res: Int, modifier: Modifier, end: Boolean = false) = Text(
            text = stringResource(res),
            color = AppColors.Muted,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            lineHeight = 14.sp,
            maxLines = 1,
            softWrap = false,
            textAlign = if (end) TextAlign.End else TextAlign.Start,
            modifier = modifier,
        )
        head(R.string.rv156_col_dep, Modifier.width(D_TIME_WIDTH))
        head(R.string.rv156_col_arr, Modifier.width(D_TIME_WIDTH))
        head(R.string.rv156_col_lines, Modifier.weight(1f))
        head(R.string.rv156_col_gain, Modifier.widthIn(min = D_GAIN_WIDTH), end = true)
    }
}

private val D_GAP = 8.dp
private val D_TIME_WIDTH = 40.dp
private val D_GAIN_WIDTH = 66.dp
