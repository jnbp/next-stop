package io.github.jnbp.nextstop.ui

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerLayoutType
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.PlannedRepeat
import io.github.jnbp.nextstop.data.PlannedRepeats
import io.github.jnbp.nextstop.data.PlannedTrip
import io.github.jnbp.nextstop.data.PlannedTrips
import io.github.jnbp.nextstop.data.RepeatAnchor
import io.github.jnbp.nextstop.data.Stop
import io.github.jnbp.nextstop.data.nextRepeatOccurrence
import io.github.jnbp.nextstop.data.repeatDaysText
import io.github.jnbp.nextstop.data.repeatSkipNext
import io.github.jnbp.nextstop.data.repeatSkipShown
import io.github.jnbp.nextstop.data.repeatUnskipped
import io.github.jnbp.nextstop.data.routeId
import io.github.jnbp.nextstop.data.shortStopName
import io.github.jnbp.nextstop.ui.theme.AppColors
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/*
 * rv88plan: "Wiederholen" of a saved route (and of a planned trip): days of the week and a time
 * to depart at or arrive by; the app plans each next trip by itself (see RepeatPlanner). The
 * sheet also leaves out the next trip ("Diesmal nicht") and stops the repeat.
 */

private val REPEAT_HHMM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

/** "Mo–Fr · Abfahrt 07:40" or "Mo–Fr · Ankunft bis 08:00" of [repeat]. */
fun repeatSummary(context: Context, repeat: PlannedRepeat): String {
    val days = repeatDaysText(repeat.days, weekdayShort(context), context.getString(R.string.rv88_repeat_every_day))
    val time = repeat.time.format(REPEAT_HHMM)
    return context.getString(if (repeat.anchor == RepeatAnchor.Depart) R.string.rv88_repeat_summary_depart else R.string.rv88_repeat_summary_arrive, days, time)
}

internal fun dayTime(context: Context, date: LocalDate, time: LocalTime?): String {
    val day = weekdayShort(context)(date.dayOfWeek) + " " + date.format(DateTimeFormatter.ofPattern("d.M."))
    return if (time == null) day else context.getString(R.string.rv88_repeat_day_time, day, time.format(REPEAT_HHMM))
}

// The planned trips of [id] still ahead, soonest first.
private fun plannedOf(id: String): List<PlannedTrip> =
    PlannedTrips.trips.value.filter { it.repeatId == id && !it.offered }.sortedBy { it.leaveAt }

/**
 * The small button "Wiederholen" of a saved route from [from] to [to] (none from "Mein Standort":
 * there is no place to search from in the evening before), filled while it repeats.
 */
@Composable
fun RepeatButton(from: Stop, to: Stop) {
    if (from.id == CURRENT_LOCATION_ID || to.id == CURRENT_LOCATION_ID) return
    val context = LocalContext.current
    val repeats by PlannedRepeats.repeats.collectAsState()
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { PlannedRepeats.load(context.applicationContext) } }
    val id = routeId(from, to)
    val repeat = repeats.firstOrNull { it.id == id }
    var open by remember { mutableStateOf(false) }
    RoundButton(
        glyph = Glyph.Refresh,
        description = if (repeat != null) repeatSummary(context, repeat) else stringResource(R.string.rv88_repeat),
        onClick = { open = true },
        modifier = Modifier.testTag(UiTags.ROUTE_REPEAT),
        size = 40.dp,
        solid = repeat != null,
    )
    if (open) RepeatSheet(from, to, onDismiss = { open = false })
}

/** The line of a saved route that repeats: "Mo–Fr · ab 07:40"; nothing for one that does not. */
@Composable
fun RepeatLine(from: Stop, to: Stop) {
    val context = LocalContext.current
    val repeats by PlannedRepeats.repeats.collectAsState()
    val repeat = repeats.firstOrNull { it.id == routeId(from, to) } ?: return
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        GlyphIcon(Glyph.Refresh, color = AppColors.Muted, size = 14.dp)
        Text(text = repeatSummary(context, repeat), color = AppColors.Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * The recurring trips of routes that are not saved (set from a planned trip), on "Meine Wege":
 * one row each with its days and time; a tap opens its sheet. Nothing without one.
 */
@Composable
fun RecurringTripsSection(savedRouteIds: Set<String>) {
    val context = LocalContext.current
    val repeats by PlannedRepeats.repeats.collectAsState()
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { PlannedRepeats.load(context.applicationContext) } }
    val shown = repeats.filter { it.id !in savedRouteIds }
    if (shown.isEmpty()) return
    var open by remember { mutableStateOf<PlannedRepeat?>(null) }
    Column(modifier = Modifier.testTag(UiTags.REPEAT_SECTION), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionLabel(stringResource(R.string.rv88_repeat_section))
        GlassSurface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp)) {
            Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                shown.forEachIndexed { index, repeat ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(groupShape(index, shown.size - 1))
                            .background(AppColors.Card)
                            .clickable { open = repeat }
                            .defaultMinSize(minHeight = 60.dp)
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        GlyphIcon(Glyph.Refresh, color = AppColors.Blue, size = 20.dp)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.route_pair, repeat.from.name.shortStopName(), repeat.to.name.shortStopName()),
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(text = repeatSummary(context, repeat), color = AppColors.Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
    open?.let { repeat -> RepeatSheet(repeat.from, repeat.to, onDismiss = { open = null }) }
}

/**
 * The sheet of the recurring trip from [from] to [to]: the days, the time and whether to depart
 * at or arrive by it; "Speichern". For one that repeats already, also the next trip with
 * "Diesmal nicht" (or "Doch fahren" for one left out) and "Wiederholung beenden". A new one
 * starts from [initialDay] and [initialTime] (a planned trip's), else from weekdays at 07:30.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RepeatSheet(from: Stop, to: Stop, onDismiss: () -> Unit, initialDay: DayOfWeek? = null, initialTime: LocalTime? = null, adopt: PlannedTrip? = null) {
    val context = LocalContext.current
    val id = routeId(from, to)
    val repeats by PlannedRepeats.repeats.collectAsState()
    val planned by PlannedTrips.trips.collectAsState()
    val existing = repeats.firstOrNull { it.id == id }
    val zone = ZoneId.systemDefault()
    var days by remember {
        mutableStateOf(existing?.days ?: initialDay?.let { setOf(it) } ?: setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY))
    }
    var arrive by remember { mutableStateOf(existing?.anchor == RepeatAnchor.Arrive) }
    val start = existing?.time ?: initialTime ?: LocalTime.of(7, 30)
    val clock = rememberTimePickerState(initialHour = start.hour, initialMinute = start.minute, is24Hour = true)
    val names = weekdayShort(context)
    Dialog(onDismissRequest = onDismiss) {
        CompositionLocalProvider(LocalBackdrop provides null) {
            GlassSurface(shape = RoundedCornerShape(32.dp)) {
                Column(
                    modifier = Modifier
                        .uiTagsAsIds()
                        .testTag(UiTags.REPEAT_SHEET)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(text = stringResource(R.string.rv88_repeat_title), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text(
                        text = stringResource(R.string.route_pair, from.name.shortStopName(), to.name.shortStopName()),
                        color = AppColors.Muted,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                    )
                    // The days, Monday first, as round chips.
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (day in DayOfWeek.values()) {
                            val on = day in days
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(if (on) AppColors.Blue else AppColors.Chip)
                                    .semantics { selected = on }
                                    .clickable(role = Role.Checkbox) { days = if (on) days - day else days + day },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(text = names(day), color = if (on) AppColors.OnBlue else AppColors.Ink, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
                            }
                        }
                    }
                    SegmentedToggle(
                        labels = listOf(stringResource(R.string.rv88_repeat_depart), stringResource(R.string.rv88_repeat_arrive)),
                        selected = if (arrive) 1 else 0,
                        onSelect = { arrive = it == 1 },
                        minHeight = 40.dp,
                    )
                    TimePicker(state = clock, layoutType = TimePickerLayoutType.Vertical)
                    if (existing != null) {
                        // Only while that day's trip is still ahead: "Doch fahren" after it would do nothing.
                        val skipped = repeatSkipShown(existing, OffsetDateTime.now(), zone)
                        val nextTrip = planned.firstOrNull { it.repeatId == id && !it.offered }
                        val next = nextTrip?.leaveAt?.atZoneSameInstant(zone)
                            ?: nextRepeatOccurrence(existing, OffsetDateTime.now(), zone)
                        if (skipped != null) {
                            Text(text = stringResource(R.string.rv88_repeat_skipped, dayTime(context, skipped, null)), color = AppColors.Muted, fontSize = 14.sp)
                            SheetButton(stringResource(R.string.rv88_repeat_unskip), primary = false) {
                                PlannedRepeats.update(context, id) { repeatUnskipped(it) }
                                RepeatPlanner.changed(context)
                            }
                        }
                        if (next != null) {
                            Text(text = stringResource(R.string.rv88_repeat_next, dayTime(context, next.toLocalDate(), next.toLocalTime())), color = AppColors.Muted, fontSize = 14.sp)
                            if (skipped == null) {
                                SheetButton(stringResource(R.string.rv88_skip_once), primary = false, tag = UiTags.REPEAT_SKIP) {
                                    skipNext(context, existing)
                                }
                            }
                        }
                    }
                    Text(text = stringResource(R.string.rv88_repeat_note), color = AppColors.Muted, fontSize = 13.sp, textAlign = TextAlign.Center)
                    SheetButton(stringResource(if (days.isEmpty()) R.string.rv88_repeat_no_days else R.string.rv88_repeat_save), primary = true, enabled = days.isNotEmpty(), tag = UiTags.REPEAT_SAVE) {
                        saveRepeat(context, from, to, existing, days, LocalTime.of(clock.hour, clock.minute), if (arrive) RepeatAnchor.Arrive else RepeatAnchor.Depart, adopt)
                        onDismiss()
                    }
                    if (existing != null) {
                        SheetButton(stringResource(R.string.rv88_repeat_stop), primary = false, tag = UiTags.REPEAT_STOP) {
                            stopRepeat(context, id)
                            onDismiss()
                        }
                    }
                    // rv99: a plain way out that saves nothing, as the other sheets have it.
                    SheetButton(stringResource(R.string.cancel), primary = false, tag = UiTags.REPEAT_CANCEL, onClick = onDismiss)
                }
            }
        }
    }
}

@Composable
private fun SheetButton(text: String, primary: Boolean, enabled: Boolean = true, tag: String? = null, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .then(if (tag != null) Modifier.testTag(tag) else Modifier)
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(if (primary && enabled) AppColors.Blue else AppColors.Chip)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .defaultMinSize(minHeight = if (primary) 56.dp else 48.dp)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (primary && enabled) AppColors.OnBlue else if (enabled) AppColors.Ink else AppColors.Muted,
            fontWeight = if (primary) FontWeight.ExtraBold else FontWeight.SemiBold,
            fontSize = 16.sp,
            maxLines = 1,
        )
    }
}

/**
 * Saves the recurring trip: new, or changed (another day, time or kind of time: the trips planned
 * for the old ones go and the next is planned anew); then plans what is due.
 */
private fun saveRepeat(context: Context, from: Stop, to: Stop, existing: PlannedRepeat?, days: Set<DayOfWeek>, time: LocalTime, anchor: RepeatAnchor, adopt: PlannedTrip? = null) {
    val changed = existing == null || existing.days != days || existing.time != time || existing.anchor != anchor
    if (!changed) return
    val base = existing ?: PlannedRepeat(from.copy(distanceMeters = null), to.copy(distanceMeters = null), days, time, anchor)
    if (existing != null) plannedOf(existing.id).forEach { PlannedTripAlarms.cancel(context, it.id) }
    // A new repeat from a planned trip takes that trip as its trip of that day (not planned twice).
    val zone = ZoneId.systemDefault()
    val adopted = adopt?.takeIf { existing == null && it.leaveAt.atZoneSameInstant(zone).dayOfWeek in days }
    adopted?.let { trip -> PlannedTrips.update(context, trip.id) { it.copy(repeatId = base.id, repeatDay = trip.leaveAt.atZoneSameInstant(zone).toLocalDate()) } }
    PlannedRepeats.put(context, base.copy(days = days, time = time, anchor = anchor, plannedUpTo = adopted?.leaveAt?.atZoneSameInstant(zone)?.toLocalDate()))
    Toast.makeText(context, R.string.rv88_repeat_saved, Toast.LENGTH_SHORT).show()
    RepeatPlanner.changed(context)
}

/** "Diesmal nicht": the next trip goes (planned already: cancelled), the one after comes as usual. */
private fun skipNext(context: Context, repeat: PlannedRepeat) {
    val zone = ZoneId.systemDefault()
    val planned = plannedOf(repeat.id).firstOrNull()
    val day = if (planned != null) {
        PlannedTripAlarms.cancel(context, planned.id)
        planned.leaveAt.atZoneSameInstant(zone).toLocalDate()
    } else {
        repeatSkipNext(repeat, OffsetDateTime.now(), zone).skip
    } ?: return
    PlannedRepeats.update(context, repeat.id) { it.copy(skip = day) }
    Toast.makeText(context, context.getString(R.string.rv88_repeat_skipped_toast, dayTime(context, day, null)), Toast.LENGTH_SHORT).show()
    RepeatPlanner.changed(context)
}

/** "Wiederholung beenden": no more trips; one planned already goes too. */
private fun stopRepeat(context: Context, id: String) {
    plannedOf(id).forEach { PlannedTripAlarms.cancel(context, it.id) }
    PlannedRepeats.remove(context, id)
    Toast.makeText(context, R.string.rv88_repeat_stopped, Toast.LENGTH_SHORT).show()
    RepeatPlanner.changed(context)
}

/**
 * "Wiederholen" of a planned trip: the sheet for the route from its start to its destination,
 * a new repeat starting from the trip's day of the week and time to leave.
 */
@Composable
fun PlannedTripRepeatSheet(trip: PlannedTrip, onDismiss: () -> Unit) {
    val from = trip.journey.legs.firstOrNull()?.fromPlace
    val to = trip.journey.legs.lastOrNull()?.toPlace
    if (from == null || to == null) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }
    val leave = trip.leaveAt.atZoneSameInstant(ZoneId.systemDefault())
    RepeatSheet(from, to, onDismiss, initialDay = leave.dayOfWeek, initialTime = leave.toLocalTime(), adopt = trip)
}
