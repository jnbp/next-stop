package io.github.jnbp.nextstop.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.CountdownWords
import io.github.jnbp.nextstop.data.PLANNED_COUNTDOWN_IN_MINUTES
import io.github.jnbp.nextstop.data.PlannedStateKind
import io.github.jnbp.nextstop.data.PlannedStateWords
import io.github.jnbp.nextstop.data.PlannedTrip
import io.github.jnbp.nextstop.data.PlannedTripState
import io.github.jnbp.nextstop.data.plainStopName
import io.github.jnbp.nextstop.data.plannedCountdown
import io.github.jnbp.nextstop.data.plannedCountdownText
import io.github.jnbp.nextstop.data.plannedStartOffered
import io.github.jnbp.nextstop.data.plannedStateText
import io.github.jnbp.nextstop.data.plannedTripState
import io.github.jnbp.nextstop.ui.theme.AppColors
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/*
 * rv88plan: the countdown of the next planned trip on the start page ("Geplant · pünktlich",
 * "Potsdam Hbf · los in 1 h 20 min"), its words for the widget too. Read from the stored trip
 * only (the background checks keep it fresh); the minutes come from the local clock.
 */

private val HHMM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

/** The short name of [day] ("Mo"), from the app's own list (no dot as the system's has). */
fun weekdayShort(context: Context): (DayOfWeek) -> String {
    val names = context.resources.getStringArray(R.array.rv88_weekdays_short)
    return { day -> names.getOrNull(day.value - 1) ?: day.name.take(2) }
}

private fun countdownWords(context: Context) = CountdownWords(
    now = context.getString(R.string.rv88_cd_now),
    inMinutes = context.getString(R.string.rv88_cd_in_min),
    inHours = context.getString(R.string.rv88_cd_in_h),
    inHoursMinutes = context.getString(R.string.rv88_cd_in_hm),
    at = context.getString(R.string.rv88_cd_at),
    atTomorrow = context.getString(R.string.rv88_cd_tomorrow),
    atDay = context.getString(R.string.rv88_cd_day),
)

/** "los in 1 h 20 min" / "los um 07:40" for [leaveAt] at [now]; the minutes up to [inUpTo] minutes ahead. */
fun plannedCountdownLabel(context: Context, leaveAt: OffsetDateTime, now: OffsetDateTime, inUpTo: Long = PLANNED_COUNTDOWN_IN_MINUTES): String =
    plannedCountdownText(
        plannedCountdown(leaveAt, now, ZoneId.systemDefault(), inUpTo),
        countdownWords(context),
        { time: LocalTime -> time.format(HHMM) },
        weekdayShort(context),
    )

/** "pünktlich", "+4", "Plan B verfügbar", ... */
fun plannedStateLabel(context: Context, state: PlannedTripState): String = plannedStateText(
    state,
    PlannedStateWords(
        onTime = context.getString(R.string.rv88_st_on_time),
        late = context.getString(R.string.rv88_st_late),
        planB = context.getString(R.string.rv88_st_planb),
        fails = context.getString(R.string.rv88_st_fails),
        broken = context.getString(R.string.rv88_st_broken),
    ),
)

/** True for a state that wants a look (late, cancelled, a broken change). */
fun PlannedTripState.troubled(): Boolean = kind == PlannedStateKind.Late || kind == PlannedStateKind.Fails || kind == PlannedStateKind.Broken

/** "Starten" of a planned trip from its card: the live trip now, its page in front. */
internal fun startPlannedNow(context: Context, trip: PlannedTrip) {
    PlannedTripAlarms.start(context, trip)
    PlannedTripAlarms.schedule(context)
    if (TripState.journey.value?.id == trip.journey.id) TripState.openRequested.value = true
}

/**
 * The card of the next planned trip at the top of the start page's sheet: what the last check
 * found in its first line, where to and the countdown in its second; a tap opens the trip,
 * "Starten" from an hour before leaving, the cross cancels it (a recurring one: this time only).
 * Same look as the other cards of planned trips.
 */
@Composable
internal fun PlannedNextCard(trip: PlannedTrip, now: OffsetDateTime) {
    val context = LocalContext.current
    val state = plannedTripState(trip)
    val head = stringResource(R.string.rv88_planned) + (state?.let { " · " + plannedStateLabel(context, it) } ?: "")
    Row(
        modifier = Modifier
            .testTag(UiTags.PLANNED_NEXT)
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(AppColors.BlueContainer)
            .clickable(onClickLabel = stringResource(R.string.r3_planned_open)) { PlannedTripActions.open(trip) }
            .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        GlyphIcon(if (trip.repeatId != null) Glyph.Refresh else Glyph.Calendar, color = AppColors.Blue, size = 20.dp)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = head,
                color = if (state?.troubled() == true) AppColors.DelayRed else AppColors.OnBlueContainer,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = trip.toName.plainStopName() + " · " + plannedCountdownLabel(context, trip.leaveAt, now),
                color = AppColors.OnBlueContainer,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (plannedStartOffered(trip.leaveAt, now)) {
            Row(
                modifier = Modifier
                    .testTag(UiTags.PLANNED_NEXT_START)
                    .clip(RoundedCornerShape(20.dp))
                    .background(AppColors.Blue)
                    .clickable(role = Role.Button) { startPlannedNow(context, trip) }
                    .heightIn(min = 40.dp)
                    .padding(start = 10.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                GlyphIcon(Glyph.Play, color = AppColors.OnBlue, size = 16.dp)
                Text(
                    text = stringResource(R.string.rv88_start),
                    color = AppColors.OnBlue,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 14.sp,
                    maxLines = 1,
                )
            }
        }
        RoundButton(
            glyph = Glyph.Close,
            description = stringResource(if (trip.repeatId != null) R.string.rv88_skip_once else R.string.planned_cancel),
            onClick = { PlannedTripActions.cancel(context, trip) },
            size = 40.dp,
        )
    }
}
