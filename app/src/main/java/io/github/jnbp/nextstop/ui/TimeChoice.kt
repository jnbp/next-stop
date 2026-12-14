package io.github.jnbp.nextstop.ui

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.em
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerLayoutType
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import io.github.jnbp.nextstop.data.StopZones
import io.github.jnbp.nextstop.data.zonedPick
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.ui.theme.AppColors

/**
 * A time the user picked for a search instead of "now". With [arrival] the journey
 * must be there by that time; otherwise it leaves at that time.
 */
data class TimeChoice(val time: OffsetDateTime, val arrival: Boolean = false)

/** The day this moment falls on in Berlin. */
fun OffsetDateTime.berlinDate(): LocalDate = atZoneSameInstant(BERLIN).toLocalDate()

/**
 * rv106: true when [time] falls on the same day as [now] on the clocks [time] is shown in (its
 * stop's, see StopTimeZones.kt): a departure in Tokyo is "today" by Tokyo's calendar. At home,
 * where both carry Berlin's offset, the same as comparing [berlinDate]s.
 */
fun sameClockDay(time: OffsetDateTime, now: OffsetDateTime, device: ZoneId = ZoneId.systemDefault()): Boolean {
    // The zone with its rules, not the bare offset of [time]: in the night the clocks change,
    // [now] and [time] carry different offsets of one zone (00:30 +02:00 and 23:30 +01:00 on
    // 25 October are one day in Berlin). The phone's or Berlin's zone where it fits, else the one
    // known for that offset abroad.
    val instant = time.toInstant()
    val zone: ZoneId = when (time.offset) {
        device.rules.getOffset(instant) -> device
        BERLIN.rules.getOffset(instant) -> BERLIN
        else -> io.github.jnbp.nextstop.data.zoneForOffset(time, device)
    }
    return time.atZoneSameInstant(zone).toLocalDate() == now.atZoneSameInstant(zone).toLocalDate()
}

/** Short weekday, day and month in the order and spelling of the device language. */
fun LocalDate.dayLabel(): String {
    val locale = Locale.getDefault()
    return try {
        format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "EEEdMMM"), locale))
    } catch (e: IllegalArgumentException) {
        // A pattern of the system that java.time does not know: fall back to a plain one.
        format(DateTimeFormatter.ofPattern("EEE d MMM", locale))
    }
}

/** Day and clock time of a moment, such as "Thu 12 Nov, 08:30". */
@Composable
fun dateTimeLabel(time: OffsetDateTime): String =
    stringResource(R.string.date_and_clock, time.toLocalDate().dayLabel(), time.clock())

/** The chip that shows the time a search runs for and opens the sheet to change it. */
@Composable
fun TimeChip(choice: TimeChoice?, onClick: () -> Unit, modifier: Modifier = Modifier, minHeight: Dp = 48.dp) {
    val label = when {
        choice == null -> stringResource(R.string.time_now)
        choice.arrival -> stringResource(R.string.time_arrive_by, dateTimeLabel(choice.time))
        else -> dateTimeLabel(choice.time)
    }
    // rv166: a clock in front of the time ("Jetzt" alone did not read as something to tap), a
    // flag for an arrival time; read out as what a tap does.
    val glyph = timeChipGlyph(choice)
    val rich = remember(label) { timeChipText(label) }
    ChoiceChip(
        text = label,
        active = choice != null,
        onClick = onClick,
        modifier = modifier,
        description = stringResource(if (choice?.arrival == true) R.string.time_chip_arrival else R.string.time_chip_departure, label),
        minHeight = minHeight,
        rich = rich,
        inline = timeChipInline(glyph, AppColors.Ink),
    )
}

internal const val TIME_MARK = "time"

/** rv166: the sign in front of the time: a clock, or a flag when the journey must arrive by it. */
internal fun timeChipGlyph(choice: TimeChoice?): Glyph = if (choice?.arrival == true) Glyph.Flag else Glyph.Recent

/** rv166: [label] behind the sign of the time chip (inline content [TIME_MARK], read as nothing). */
internal fun timeChipText(label: String): AnnotatedString = buildAnnotatedString {
    appendInlineContent(TIME_MARK, " ")
    append(label)
}

@Composable
private fun timeChipInline(glyph: Glyph, color: Color): Map<String, InlineTextContent> {
    val size = with(LocalDensity.current) { 14.sp.toDp() }
    return remember(glyph, color, size) {
        mapOf(
            TIME_MARK to InlineTextContent(
                Placeholder(width = 1.4.em, height = 1.em, placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter),
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                    GlyphIcon(glyph, color = color, size = size)
                }
            },
        )
    }
}

/**
 * Asks for another time and day: quick choices that apply at once, or a date and a
 * clock time with Apply. [onApply] gets null for "now". Times are Berlin times.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeSheet(
    current: TimeChoice?,
    allowArrival: Boolean,
    onApply: (TimeChoice?) -> Unit,
    onDismiss: () -> Unit,
) {
    // The clock of the sheet is the origin's: of the place the journey search starts at, or of
    // the stop whose departures are shown (only the journey search can ask for an arrival);
    // the phone's where that is not known (r53; it was Berlin's for every place before).
    val zone = remember {
        val device = ZoneId.systemDefault()
        if (allowArrival) StopZones.journeyZone(device) else StopZones.departuresZone(device)
    }
    val opened = remember { OffsetDateTime.now().atZoneSameInstant(zone) }
    val start = remember { current?.time?.atZoneSameInstant(zone) ?: opened }
    val today = opened.toLocalDate()
    var arrival by remember { mutableStateOf(allowArrival && current?.arrival == true) }
    var date by remember { mutableStateOf(start.toLocalDate()) }
    var pickingDate by remember { mutableStateOf(false) }
    val clockState = rememberTimePickerState(
        initialHour = start.hour,
        initialMinute = start.minute,
        is24Hour = true,
    )

    Dialog(onDismissRequest = onDismiss) {
        // A dialog is a window of its own: the picture of the map does not line up behind it.
        CompositionLocalProvider(LocalBackdrop provides null) {
        GlassSurface(shape = RoundedCornerShape(32.dp)) {
            // The clock face is tall: on a small screen the sheet scrolls.
            Column(
                // A dialog is a window of its own: its tags too for the UI walkthrough (see UiTags).
                modifier = Modifier
                    .uiTagsAsIds()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (allowArrival) {
                    SegmentedToggle(
                        labels = listOf(
                            stringResource(R.string.time_departure),
                            stringResource(R.string.time_arrival),
                        ),
                        selected = if (arrival) 1 else 0,
                        onSelect = { index -> arrival = index == 1 },
                        minHeight = 40.dp,
                    )
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SheetChip(text = stringResource(R.string.time_now), onClick = { onApply(null) }, tag = UiTags.TIME_NOW)
                    SheetChip(
                        text = stringResource(R.string.time_plus_quarter),
                        onClick = { onApply(TimeChoice(fullMinute(OffsetDateTime.now().plusMinutes(15)), arrival)) },
                    )
                    SheetChip(
                        text = stringResource(R.string.time_plus_hour),
                        onClick = { onApply(TimeChoice(fullMinute(OffsetDateTime.now().plusHours(1)), arrival)) },
                        tag = UiTags.TIME_PLUS_HOUR,
                    )
                    SheetChip(
                        text = stringResource(R.string.time_tomorrow_morning),
                        onClick = {
                            val tomorrow = OffsetDateTime.now().atZoneSameInstant(zone).toLocalDate().plusDays(1)
                            onApply(TimeChoice(zonedPick(tomorrow, 8, 0, zone), arrival))
                        },
                    )
                }
                SheetChip(
                    text = stringResource(R.string.time_date, date.dayLabel()),
                    onClick = { pickingDate = true },
                )
                // Upright also on a screen held sideways, where the wide form would not fit the sheet.
                TimePicker(state = clockState, layoutType = TimePickerLayoutType.Vertical)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(28.dp))
                        .background(AppColors.Blue)
                        .clickable { onApply(TimeChoice(zonedPick(date, clockState.hour, clockState.minute, zone), arrival)) }
                        .defaultMinSize(minHeight = 56.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.time_apply),
                        color = AppColors.OnBlue,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 16.sp,
                    )
                }
            }
        }
        }
    }

    if (pickingDate) {
        // The calendar counts days in UTC. Yesterday is the first day on offer:
        // shortly after midnight the last rides of the evening before still matter.
        val firstDay = today.minusDays(1)
        val firstMillis = firstDay.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val dateState = rememberDatePickerState(
            initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            // The year of the shown day is always inside, also when it was picked long ago.
            yearRange = minOf(date.year, firstDay.year)..maxOf(date.year, today.year + 1),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean = utcTimeMillis >= firstMillis

                override fun isSelectableYear(year: Int): Boolean = year >= firstDay.year
            },
        )
        DatePickerDialog(
            onDismissRequest = { pickingDate = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val millis = dateState.selectedDateMillis
                        if (millis != null) date = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                        pickingDate = false
                    },
                ) {
                    Text(text = stringResource(R.string.time_apply))
                }
            },
            dismissButton = {
                TextButton(onClick = { pickingDate = false }) {
                    Text(text = stringResource(R.string.cancel))
                }
            },
        ) {
            DatePicker(state = dateState, title = null, headline = null, showModeToggle = false)
        }
    }
}

/** A chip inside the sheet; grey, because glass does not show on the light sheet. */
@Composable
private fun SheetChip(text: String, onClick: () -> Unit, tag: String? = null) {
    Box(
        modifier = Modifier
            .then(if (tag != null) Modifier.testTag(tag) else Modifier)
            .clip(RoundedCornerShape(20.dp))
            .background(AppColors.Chip)
            .clickable(onClick = onClick)
            .defaultMinSize(minHeight = 40.dp)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = AppColors.Ink,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            maxLines = 1,
        )
    }
}

private fun fullMinute(time: OffsetDateTime): OffsetDateTime = time.withSecond(0).withNano(0)
