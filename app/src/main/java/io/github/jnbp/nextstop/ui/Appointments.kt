package io.github.jnbp.nextstop.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.OffsetDateTime
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.Appointment
import io.github.jnbp.nextstop.data.appointmentLate
import io.github.jnbp.nextstop.ui.theme.AppColors

/**
 * What the tile of the next appointment shows. [appointments] is null until the calendar
 * was read; [shown] is the one in front; [leaveAt] is when to leave for it, once a journey
 * there was found; [placeMissing] is true when its location could not be found.
 */
data class AppointmentTileState(
    val granted: Boolean,
    val denied: Boolean,
    val appointments: List<Appointment>?,
    val shown: Appointment?,
    val leaveAt: OffsetDateTime?,
    val placeMissing: Boolean = false,
    val leaveStatus: LeaveStatus = if (leaveAt != null) LeaveStatus.Found else LeaveStatus.Searching,
)

/** rv79: what the tile shows on its right for the appointment in front: never nothing. */
enum class LeaveStatus { Searching, Found, Open }

/**
 * rv79: the right side of the appointment tile (for an appointment far from where the user is, it showed
 * nothing at all: the search took long, failed or found no journey there in time, and each of
 * these left the place empty). [leaveAt] is the time to leave once found; [searched] is true
 * once the search for the place and the way ended (with or without a journey); [canSearch] is
 * false where no search can run (no start place, the app in the background).
 * The time to leave where known; "Suche …" while the search runs; else the way to the
 * connections, which a tap opens.
 */
fun appointmentLeaveStatus(leaveAt: OffsetDateTime?, searched: Boolean, canSearch: Boolean): LeaveStatus = when {
    leaveAt != null -> LeaveStatus.Found
    searched || !canSearch -> LeaveStatus.Open
    else -> LeaveStatus.Searching
}

/**
 * rv79 review: whether the place found before for the appointment in front is used again: for the
 * same appointment ([sameAppointment]) where it was found ([placeKnown]) or found missing; not
 * where its search failed ([failed] without a place), so a network error is tried again instead
 * of staying "not found".
 */
fun appointmentPlaceReused(sameAppointment: Boolean, placeKnown: Boolean, failed: Boolean): Boolean =
    sameAppointment && (placeKnown || !failed)

/** What the card offers before the calendar may be read. */
enum class AppointmentAsk { Allow, NoThanks, Remove, Later }

/**
 * rv89: the buttons of the card without the calendar: "Kalender erlauben" or "Nein danke" (the
 * card goes for good; the settings bring it back) before asking; once refused, "Entfernen" or
 * "Später".
 */
fun appointmentAskActions(denied: Boolean): List<AppointmentAsk> =
    if (denied) listOf(AppointmentAsk.Remove, AppointmentAsk.Later) else listOf(AppointmentAsk.Allow, AppointmentAsk.NoThanks)

/**
 * rv197: the time of the search a tap on the appointment tile starts. The leave pill ("Los …")
 * searches for arrival by the appointment's start (or from now once that time has passed); a tap
 * anywhere else on the tile searches from now ([fromNow]): null is "Jetzt".
 */
fun appointmentTapTime(fromNow: Boolean, begin: OffsetDateTime, leaveAt: OffsetDateTime?, now: OffsetDateTime): TimeChoice? =
    if (fromNow || appointmentLate(begin, leaveAt, now)) null else TimeChoice(begin, arrival = true)

/** When an appointment starts, with its day where that is not today. */
@Composable
fun appointmentTime(appointment: Appointment, now: OffsetDateTime): String {
    // rv106: the day on the clocks the appointment carries (the phone's), not Berlin's.
    val day = appointment.begin.toLocalDate()
    return if (sameClockDay(appointment.begin, now)) {
        appointment.begin.clock()
    } else {
        stringResource(R.string.appointment_when, day.dayLabel(), appointment.begin.clock())
    }
}

/**
 * The next appointment of the device calendar with a place: title, start and when to
 * leave. The leave pill searches the way there for arrival by its start, a tap anywhere else
 * on the tile the way there from now (rv197). Below it the
 * following ones, to pick one of them instead. Without the permission it offers to ask
 * for it, or to go away for good ("Nein danke"; the settings bring it back); without
 * appointments it says so in one calm line.
 */
@Composable
fun AppointmentTile(
    state: AppointmentTileState,
    now: OffsetDateTime,
    onEnable: () -> Unit,
    onOpen: (Appointment) -> Unit,
    onPick: (Appointment) -> Unit,
    modifier: Modifier = Modifier,
    // rv197: a tap on the tile beside the leave pill: the way there from now.
    onOpenNow: (Appointment) -> Unit = onOpen,
    onRemove: () -> Unit = {},
    onLater: () -> Unit = {},
) {
    val shown = state.shown
    GlassSurface(modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp)) {
        if (!state.granted) {
            // Without the calendar the card asks once, with a clear button; once refused, it
            // offers to go away for good (the settings bring it back) or for now.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(if (state.denied) R.string.appointment_remove_ask else R.string.appointment_ask),
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    lineHeight = 18.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    appointmentAskActions(state.denied).forEach { action ->
                        when (action) {
                            AppointmentAsk.Allow -> PrimaryButton(
                                text = stringResource(R.string.appointment_allow),
                                onClick = onEnable,
                                minHeight = 40.dp,
                            )
                            // rv89: a calm way out before asking at all: the card goes for good, as "Entfernen"
                            // after a refusal; the settings bring it back ("Nächster Termin auf der Startseite").
                            AppointmentAsk.NoThanks -> SecondaryButton(
                                text = stringResource(R.string.appointment_no_thanks),
                                onClick = onRemove,
                                ground = AppColors.Chip,
                                minHeight = 40.dp,
                                modifier = Modifier.testTag(UiTags.APPOINTMENT_NO_THANKS),
                            )
                            AppointmentAsk.Remove -> PrimaryButton(
                                text = stringResource(R.string.appointment_remove),
                                onClick = onRemove,
                                minHeight = 40.dp,
                            )
                            AppointmentAsk.Later -> SecondaryButton(
                                text = stringResource(R.string.appointment_later),
                                onClick = onLater,
                                ground = AppColors.Chip,
                                minHeight = 40.dp,
                            )
                        }
                    }
                }
            }
        } else if (shown == null) {
            val text = when {
                !state.granted && state.denied -> stringResource(R.string.appointment_denied)
                !state.granted -> stringResource(R.string.appointment_enable)
                state.appointments == null -> stringResource(R.string.appointment_loading)
                else -> stringResource(R.string.appointment_none)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (!state.granted) Modifier.clickable(onClick = onEnable) else Modifier)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.appointment_title),
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    maxLines = 1,
                )
                if (state.granted && state.appointments == null) {
                    // Still being read: the little train, as everywhere content is on its way.
                    LoadingRow(text = text, compact = true, modifier = Modifier.weight(1f))
                } else {
                    Text(
                        text = text,
                        color = if (!state.granted && !state.denied) AppColors.Blue else AppColors.Muted,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        } else {
            // The following appointments wait behind one small "+N" chip, so the card stays short.
            var othersOpen by remember(shown.key) { mutableStateOf(false) }
            val others = state.appointments.orEmpty().filter { it.key != shown.key }.take(3)
            val fromNowLabel = stringResource(R.string.rv197_appointment_from_now)
            val onTimeLabel = stringResource(R.string.rv197_appointment_on_time)
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        // rv197: the tile itself searches from now; the leave pill on its right
                        // (and "Verbindungen ansehen") for arrival by the appointment's start.
                        .clickable(onClickLabel = fromNowLabel) { onOpenNow(shown) }
                        .padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // Left: a tiny label, the title, and when and where with the "+N" chip at its end.
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.appointment_title),
                            color = AppColors.Muted,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            lineHeight = 12.sp,
                            maxLines = 1,
                        )
                        Text(
                            text = shown.title.ifBlank { shown.location },
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            lineHeight = 18.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = if (state.placeMissing) {
                                    stringResource(R.string.appointment_place_missing)
                                } else {
                                    stringResource(R.string.appointment_line, appointmentTime(shown, now), shown.location)
                                },
                                color = if (state.placeMissing) AppColors.DelayRed else AppColors.Muted,
                                fontSize = 12.sp,
                                lineHeight = 15.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (others.isNotEmpty()) {
                                Spacer(modifier = Modifier.width(6.dp))
                                MoreChip(count = others.size, open = othersOpen, onClick = { othersOpen = !othersOpen })
                            }
                        }
                    }
                    // Right: when to leave, in the accent colour; never cut short. It comes once the
                    // connection is known: it grows in from the right edge and pops up, the title
                    // making room for it; its last time stays while it goes again.
                    val leave = state.leaveAt
                    // A plain holder, not state: kept for the exit only, read in the same pass.
                    val lastLeave = remember { arrayOfNulls<OffsetDateTime>(1) }
                    if (leave != null) lastLeave[0] = leave
                    // rv79: while there is no time to leave, a quiet word instead of an empty place.
                    if (!state.placeMissing && leave == null) {
                        LeaveHint(state.leaveStatus, onClick = { onOpen(shown) }, onClickLabel = onTimeLabel)
                    }
                    AnimatedVisibility(
                        visible = leave != null && !state.placeMissing,
                        enter = expandHorizontally(LEAVE_PILL_SPRING, expandFrom = Alignment.End) +
                            scaleIn(LEAVE_PILL_SCALE, initialScale = 0.6f) + fadeIn(),
                        exit = shrinkHorizontally(LEAVE_PILL_SPRING, shrinkTowards = Alignment.End) +
                            scaleOut(targetScale = 0.6f) + fadeOut(),
                    ) {
                        val pill = lastLeave[0] ?: return@AnimatedVisibility
                        Text(
                            // Once the time to leave has passed, never a time gone by: "Jetzt los".
                            text = if (appointmentLate(shown.begin, pill, now)) {
                                stringResource(R.string.r35t_leave_now)
                            } else {
                                stringResource(R.string.leave_pill, pill.clock())
                            },
                            color = AppColors.OnBlue,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 14.sp,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier
                                .testTag(UiTags.APPOINTMENT_LEAVE)
                                .clip(RoundedCornerShape(18.dp))
                                .background(AppColors.Blue)
                                // rv197: its own tap, so the tile around it does not search too.
                                .clickable(onClickLabel = onTimeLabel) { onOpen(shown) }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                        )
                    }
                }
                AnimatedVisibility(
                    visible = othersOpen && others.isNotEmpty(),
                    enter = expandVertically(APPOINTMENT_SPRING) + fadeIn(),
                    exit = shrinkVertically(APPOINTMENT_SPRING) + fadeOut(),
                ) {
                    Row(
                        modifier = Modifier
                            .horizontalScroll(rememberScrollState())
                            .padding(start = 10.dp, end = 10.dp, bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        others.forEach { other ->
                            key(other.key) {
                                ChoiceChip(
                                    text = stringResource(
                                        R.string.appointment_chip,
                                        appointmentTime(other, now),
                                        other.title.ifBlank { other.location },
                                    ),
                                    active = false,
                                    onClick = { onPick(other) },
                                    minHeight = 32.dp,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * rv79: the right side of the tile while no time to leave is known: "Suche …" in the muted ink
 * while the way is searched, and "Verbindungen ansehen" as a calm chip where none was found in
 * time or the search failed; a tap on it searches for arrival by the start, like the leave pill
 * (rv197; the tile around it searches from now).
 */
@Composable
private fun LeaveHint(status: LeaveStatus, onClick: () -> Unit, onClickLabel: String) {
    when (status) {
        LeaveStatus.Found -> Unit
        LeaveStatus.Searching -> Text(
            text = stringResource(R.string.rv79_leave_searching),
            color = AppColors.Muted,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.testTag(UiTags.APPOINTMENT_SEARCHING),
        )
        LeaveStatus.Open -> {
            val spoken = stringResource(R.string.rv79_leave_open_spoken)
            Text(
                text = stringResource(R.string.rv79_leave_open),
                color = AppColors.Ink,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .testTag(UiTags.APPOINTMENT_OPEN)
                    .semantics { contentDescription = spoken }
                    .clip(RoundedCornerShape(18.dp))
                    .background(AppColors.Chip)
                    .clickable(onClickLabel = onClickLabel, onClick = onClick)
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            )
        }
    }
}

// The leave pill grows in with a slight bounce (see AppointmentCard).
private val LEAVE_PILL_SPRING = spring<IntSize>(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow)
private val LEAVE_PILL_SCALE = spring<Float>(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow)

// The further appointments open and close with the spring of the other folding parts of the app;
// the card, and the sheet around it, grow and shrink with them.
private val APPOINTMENT_SPRING = spring<IntSize>(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)

/** The small "+N" chip that opens and closes the further appointments. */
@Composable
private fun MoreChip(count: Int, open: Boolean, onClick: () -> Unit) {
    val description = stringResource(R.string.appointment_more, count)
    Text(
        text = "+$count",
        color = if (open) AppColors.OnBlueContainer else AppColors.Ink,
        fontWeight = FontWeight.Bold,
        fontSize = 11.sp,
        lineHeight = 13.sp,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier
            .semantics { contentDescription = description }
            .clip(RoundedCornerShape(9.dp))
            .background(if (open) AppColors.BlueContainer else AppColors.Chip)
            .clickable(onClick = onClick)
            .padding(horizontal = 7.dp, vertical = 2.dp),
    )
}
