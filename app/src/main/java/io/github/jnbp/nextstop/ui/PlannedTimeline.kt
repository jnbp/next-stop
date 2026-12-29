package io.github.jnbp.nextstop.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import io.github.jnbp.nextstop.data.plannedFold
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.PlannedDayWords
import io.github.jnbp.nextstop.data.PlannedTrip
import io.github.jnbp.nextstop.data.plainStopName
import io.github.jnbp.nextstop.data.plannedDayLabel
import io.github.jnbp.nextstop.data.plannedDays
import io.github.jnbp.nextstop.data.plannedStackEdges
import io.github.jnbp.nextstop.ui.theme.AppColors
import java.time.Duration
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow

/*
 * rv153: several planned trips. The start page keeps its small card of the next one; thin
 * edges under it say that more are planned and open them on "Meine Wege", where they all stand
 * along a dashed line, grouped by day ("Heute", "Morgen", "Montag, 14.12.").
 */

/** A request to show "Meine Wege" (its first page); AppRoot takes it and clears it. */
object WaysRequests {
    val open = MutableStateFlow(false)
}

/**
 * The thin card edges under the start page's card of the next planned trip, one per further
 * trip (at most two); a tap opens them on "Meine Wege". Nothing for a single trip.
 */
@Composable
internal fun PlannedStackHint(more: Int, modifier: Modifier = Modifier) {
    val edges = plannedStackEdges(more + 1)
    if (edges == 0) return
    val description = pluralStringResource(R.plurals.rv153_more_planned, more, more)
    val action = stringResource(R.string.rv153_more_planned_open)
    Column(
        modifier = modifier
            .testTag(UiTags.PLANNED_STACK)
            .fillMaxWidth()
            .semantics { contentDescription = description }
            .clickable(role = Role.Button, onClickLabel = action) { WaysRequests.open.value = true }
            .heightIn(min = 20.dp),
    ) {
        for (index in 0 until edges) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = (14 + 12 * index).dp)
                    .height(5.dp)
                    .clip(RoundedCornerShape(bottomStart = 8.dp, bottomEnd = 8.dp))
                    .background(AppColors.BlueContainer.copy(alpha = if (index == 0) 0.75f else 0.45f)),
            )
        }
    }
}

/**
 * The planned trips of "Meine Wege" along a dashed line, a heading per day; the next one in
 * blue. A tap opens a trip, the cross cancels it (with "Undo", see PlannedTripActions).
 */
@Composable
internal fun PlannedTimeline(trips: List<PlannedTrip>, now: OffsetDateTime, modifier: Modifier = Modifier) {
    val zone = ZoneId.systemDefault()
    // Many trips fold to the soonest two and a row "N weitere geplant"; open for this session.
    val fold = plannedFold(trips, PlannedFoldState.open)
    val days = remember(fold.shown, now) { plannedDays(fold.shown, now, zone) }
    val pattern = stringResource(R.string.rv153_day_pattern)
    val formatter = remember(pattern) { DateTimeFormatter.ofPattern(pattern, Locale.getDefault()) }
    val words = PlannedDayWords(
        today = stringResource(R.string.rv153_day_today),
        tomorrow = stringResource(R.string.rv153_day_tomorrow),
        other = { date -> date.format(formatter).replaceFirstChar { it.titlecase(Locale.getDefault()) } },
    )
    val next = trips.minByOrNull { it.leaveAt }?.id
    val animate = rememberAnimationsOn()
    Column(
        modifier = modifier
            .testTag(UiTags.PLANNED_TIMELINE)
            .fillMaxWidth()
            .then(if (animate) Modifier.animateContentSize() else Modifier),
    ) {
        Text(
            text = stringResource(R.string.rv153_planned_head),
            fontWeight = FontWeight.Bold,
            fontSize = 17.sp,
            modifier = Modifier.padding(start = 4.dp, bottom = 2.dp),
        )
        for (day in days) {
            key(day.date) {
                Text(
                    text = plannedDayLabel(day, words),
                    color = AppColors.Muted,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    maxLines = 1,
                    modifier = Modifier.padding(start = 4.dp, top = 10.dp, bottom = 6.dp),
                )
                day.trips.forEachIndexed { index, trip ->
                    key(trip.id) {
                        PlannedTimelineRow(trip, now, isNext = trip.id == next, today = day.days == 0L, last = index == day.trips.lastIndex)
                    }
                }
            }
            if (fold.foldable) {
                PlannedFoldRow(hidden = fold.hidden, open = PlannedFoldState.open) { PlannedFoldState.open = !PlannedFoldState.open }
            }
        }
    }
}

/** Whether the long list of planned trips on "My routes" is open; kept for the session (the process). */
internal object PlannedFoldState {
    var open by mutableStateOf(false)
}

/**
 * The row under the folded planned trips: "N weitere geplant" with a chevron down, or "Weniger
 * anzeigen" with it up once open. Quiet: muted ink on the card colour, as the rows above.
 */
@Composable
private fun PlannedFoldRow(hidden: Int, open: Boolean, onToggle: () -> Unit) {
    val text = if (open) stringResource(R.string.myways_planned_less) else pluralStringResource(R.plurals.myways_more_planned, hidden, hidden)
    val state = stringResource(if (open) R.string.myways_planned_expanded else R.string.myways_planned_collapsed)
    val ink = AppColors.Muted
    Row(
        modifier = Modifier
            .testTag(UiTags.PLANNED_FOLD)
            .padding(start = 30.dp, top = 6.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(AppColors.Card)
            .semantics { stateDescription = state }
            .clickable(role = Role.Button, onClick = onToggle)
            .heightIn(min = 44.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text = text, color = ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Box(
            modifier = Modifier
                .size(width = 12.dp, height = 8.dp)
                .graphicsLayer { rotationZ = if (open) 180f else 0f }
                .drawBehind {
                    val stroke = 1.8.dp.toPx()
                    drawLine(ink, Offset(0f, 0f), Offset(size.width / 2f, size.height), stroke, cap = StrokeCap.Round)
                    drawLine(ink, Offset(size.width / 2f, size.height), Offset(size.width, 0f), stroke, cap = StrokeCap.Round)
                },
        )
    }
}

@Composable
private fun PlannedTimelineRow(trip: PlannedTrip, now: OffsetDateTime, isNext: Boolean, today: Boolean, last: Boolean) {
    val context = LocalContext.current
    val lineColor = AppColors.Divider
    val dotColor = if (isNext) AppColors.Blue else AppColors.Muted
    val ink = if (isNext) AppColors.OnBlueContainer else AppColors.Ink
    val quiet = if (isNext) AppColors.OnBlueContainer.copy(alpha = 0.75f) else AppColors.Muted
    Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Box(
            modifier = Modifier
                .width(20.dp)
                .fillMaxHeight()
                .drawBehind {
                    val x = size.width / 2f
                    val dotY = 24.dp.toPx()
                    val end = if (last) dotY else size.height
                    drawLine(
                        color = lineColor,
                        start = Offset(x, 0f),
                        end = Offset(x, end),
                        strokeWidth = 2.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())),
                    )
                    drawCircle(color = dotColor, radius = 4.dp.toPx(), center = Offset(x, dotY))
                },
        )
        Row(
            modifier = Modifier
                .testTag(UiTags.PLANNED_TIMELINE_ROW)
                .weight(1f)
                .padding(start = 4.dp, bottom = 6.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(if (isNext) AppColors.BlueContainer else AppColors.Card)
                .clickable(role = Role.Button, onClickLabel = stringResource(R.string.r3_planned_open)) { PlannedTripActions.open(trip) }
                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(text = trip.leaveAt.clock(), color = ink, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.rv153_from_to, trip.fromName.plainStopName(), trip.toName.plainStopName()),
                    color = ink,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val lines = trip.lines.take(MAX_TIMELINE_LINES).joinToString(", ")
                Text(
                    text = stringResource(R.string.rv153_arrive, trip.journey.arrival.clock()) + if (lines.isEmpty()) "" else " · $lines",
                    color = quiet,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (today) {
                val minutes = Duration.between(now, trip.leaveAt).toMinutes().coerceAtLeast(0)
                Text(
                    text = leaveInText(minutes),
                    color = AppColors.OnLime,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(AppColors.Lime)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
            RoundButton(
                glyph = Glyph.Close,
                description = stringResource(if (trip.repeatId != null) R.string.rv88_skip_once else R.string.planned_cancel),
                onClick = { PlannedTripActions.cancel(context, trip) },
                size = 36.dp,
            )
        }
    }
}

// The lines named in a row of the timeline before it is cut.
private const val MAX_TIMELINE_LINES = 3
