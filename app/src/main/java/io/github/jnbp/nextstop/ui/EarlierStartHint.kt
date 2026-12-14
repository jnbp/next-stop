package io.github.jnbp.nextstop.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.ALT_CHANGE_SWITCH
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.changeGapMinutes
import io.github.jnbp.nextstop.data.earlierStartCatch
import io.github.jnbp.nextstop.data.earlierStartLeave
import io.github.jnbp.nextstop.data.journeyComfort
import io.github.jnbp.nextstop.data.rapidLineName
import io.github.jnbp.nextstop.ui.theme.AppColors
import java.time.OffsetDateTime

/*
 * r59: the twin of an earlier start (docs/journey-selection.md 3.9). At Normal the chart shows
 * the later start of two journeys that take the same lines to the same last rides and arrival;
 * the earlier one (a run of the first line before, with a more relaxed change) is no column of
 * its own. Its column names it, small and grey as "sonst 20:42" is: "Relaxed:" over "14:26 los"
 * (rv104; rv98 had "entspannt: schon 14:31", which read as a riddle): the level word as in the bar
 * and the time to leave, its first walk included (see earlierStartLeave), under the arrival
 * and the duration and level in the chart (two short lines: one would shrink below what can be read in a
 * column) and under the times in the list; the details of the column offer it under the change.
 */

/**
 * The small lines under the arrival of a chart column: "sonst 20:42" ([tail], see
 * ElseArrivalText) or the earlier start folded into the column ([start]), and the room every
 * column keeps while any column of the chart has such a line ([lines], see
 * JourneyMissView.hintLines), so total times and level words stand in one row.
 */
@Composable
internal fun ColumnHintLines(tail: OffsetDateTime?, start: Journey?, lines: Int) {
    when {
        tail != null -> {
            ElseArrivalText(tail)
            if (lines > 1) Spacer(Modifier.height(ELSE_LINE_HEIGHT * (lines - 1)))
        }
        start != null -> {
            // rv104 (the owner: "entspannt: schon 16:09" was a riddle): the level word as in the bar and
            // the time to leave (the start of the earlier journey, its first walk included).
            val word = stringResource(levelNameRes(journeyComfort(start)))
            val leave = earlierStartLeave(start).clock()
            val spoken = stringResource(R.string.rv104_level_if_leave, word, leave)
            val style = TextStyle(fontSize = 9.sp, lineHeight = 11.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
            Column(modifier = Modifier.testTag(UiTags.CHART_EARLIER_START).clearAndSetSemantics { contentDescription = spoken }) {
                ColumnLabelLine(text = stringResource(R.string.rv104_level_colon, word), style = style, ink = AppColors.Muted, height = ELSE_LINE_HEIGHT)
                ColumnLabelLine(text = stringResource(R.string.rv104_leave_short, leave), style = style, ink = AppColors.Muted, height = ELSE_LINE_HEIGHT)
            }
            if (lines > 2) Spacer(Modifier.height(ELSE_LINE_HEIGHT * (lines - 2)))
        }
        lines > 0 -> Spacer(Modifier.height(ELSE_LINE_HEIGHT * lines))
    }
}

/** The earlier start of a row of the list, under its times: "Relaxed, wenn du um 14:26 losgehst", as "sonst 20:42" stands there. */
@Composable
internal fun EarlierStartRowText(start: Journey) {
    Text(
        text = stringResource(R.string.rv104_level_if_leave, stringResource(levelNameRes(journeyComfort(start))), earlierStartLeave(start).clock()),
        color = AppColors.Muted,
        fontSize = 12.sp,
        lineHeight = 14.sp,
        maxLines = 1,
        modifier = Modifier.testTag(UiTags.LIST_EARLIER_START),
    )
}

/**
 * In the details of [journey], under its first change (the one before the leg [nextLeg]): the
 * earlier start folded into its column, as a link in the look of the other stops to change at
 * (see AltChangeOffers): "Relaxed: U2 schon um 14:31 nehmen · 9 min zum Umsteigen". A tap
 * opens that journey in place of this one ([onAdapt] with ALT_CHANGE_SWITCH picks a journey of
 * the search as it is), which makes it a column of its own while it is open. Nothing where the
 * column has no such start, and under any later change.
 */
@Composable
internal fun EarlierStartOffer(journey: Journey, nextLeg: Int, onAdapt: (Int, Journey) -> Unit) {
    val start = LocalMissView.current.earlierStart(journey.id) ?: return
    if (journey.legs.take(nextLeg).count { !it.walking } != 1) return
    val rides = start.legs.filter { !it.walking }
    val first = rides.getOrNull(0) ?: return
    val second = rides.getOrNull(1) ?: return
    val line = rapidLineName(first.line, first.product) ?: first.line.orEmpty()
    Text(
        text = stringResource(R.string.rv104_level_offer, stringResource(levelNameRes(journeyComfort(start))), line, earlierStartCatch(start).clock(), changeGapMinutes(first, second).toInt()),
        color = AppColors.Blue,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .padding(start = 76.dp, top = 2.dp, bottom = 2.dp)
            .clip(RoundedCornerShape(10.dp))
            .testTag(UiTags.DETAIL_EARLIER_START)
            .clickable(role = Role.Button) { onAdapt(ALT_CHANGE_SWITCH, start) }
            .padding(horizontal = 8.dp, vertical = 6.dp),
    )
}
