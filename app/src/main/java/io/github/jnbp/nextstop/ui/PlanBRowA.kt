package io.github.jnbp.nextstop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.ui.theme.AppColors

/**
 * rv156 test form A (debug builds only, see PlanBRowStyle): one line per way, "12:56 → 13:14",
 * the lines as small chips, the pill and the level. Where the column is too narrow for all the
 * chips they wrap under each other in their place, never cut. Delete with C and D once picked.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlanBRowA(row: CompactRow) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = journeySpanText(row.journey, R.string.rv156_way_span, AppColors.Ink),
            color = if (row.gone) AppColors.Muted else AppColors.Ink,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            lineHeight = 17.sp,
            maxLines = 1,
            softWrap = false,
            textDecoration = if (row.journey.cancelled) TextDecoration.LineThrough else null,
        )
        FlowRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            row.journey.rides.forEach { ride -> CompactLineChip(ride) }
        }
        if (row.warn) WarningMark(size = 14.dp)
        row.markText?.let { CompactPillText(it, row.pill) }
        CompactLevelTag(row)
    }
}
