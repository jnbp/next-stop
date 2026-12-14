package io.github.jnbp.nextstop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.DelayDisplay
import io.github.jnbp.nextstop.data.DelayTone
import io.github.jnbp.nextstop.data.EtaExtra
import io.github.jnbp.nextstop.data.EtaExtraKind
import io.github.jnbp.nextstop.data.ShownTime
import io.github.jnbp.nextstop.data.estimatedClockText
import io.github.jnbp.nextstop.data.shownTimeText
import io.github.jnbp.nextstop.data.spokenEstimatedTimes
import io.github.jnbp.nextstop.ui.theme.AppColors
import io.github.jnbp.nextstop.ui.theme.readableOn
import java.time.Duration
import java.time.OffsetDateTime
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/*
 * rv139: the line under getting off in the blue box of the live trip. Before, it showed only the
 * GPS estimate as a clock time ("laut GPS ca. 18:39") while the countdown and the notification
 * ("Aussteigen 18:42 +9′") went by the provider's live time, which read as a contradiction. Now
 * the main time comes first, the time the countdown counts to, as the notification shows it
 * (the delay setting, "+9′" in the delay colour, "~18:39" in italics where it is the app's
 * estimate), and the GPS estimate (or why the estimate leads) follows: "an 18:42 +9′ · laut GPS
 * ca. 18:39". Without a second time, or one within a minute of the main one, only "an 18:42".
 * A step to board (and the change line "ab Gleis 6 · 7′ Umstieg") keeps its own words: its clock
 * times are the step's time, which the countdown counts to already.
 */

/** rv139: the line under getting off: the main time [shown] (the countdown's), [estimated] the app's own, then [extra] or nothing. */
internal data class ArrivalLine(
    val shown: ShownTime,
    val estimated: Boolean,
    val extra: EtaExtra?,
)

// The kinds of the extra line that only name another time: left out within a minute of the main one.
private val TIME_ONLY_KINDS = setOf(EtaExtraKind.ByGps, EtaExtraKind.Timetable, EtaExtraKind.Live)

/**
 * Whether the second time [extra] says the same as the main time [main] (the clock times at
 * most a minute apart): then the line shows the main time alone. A reason ("Echtzeit 18:42
 * hängt hinterher", "Umleitung") always stays.
 */
internal fun sameAsMain(extra: EtaExtra, main: OffsetDateTime): Boolean {
    if (extra.kind !in TIME_ONLY_KINDS) return false
    val time = extra.time ?: return false
    val apart = Duration.between(main.truncatedTo(ChronoUnit.MINUTES), time.truncatedTo(ChronoUnit.MINUTES)).toMinutes()
    return abs(apart) <= 1
}

/**
 * rv139: the line under the step [step] of the blue box of the live trip with the extra line
 * [extra] of the ride on board (see etaExtra), as [display] shows delays; null where the step
 * is not getting off (a step to board keeps its own words). The main time is the step's time,
 * the one the countdown counts to, shown as the notification shows it (see stepShownTime): an
 * estimate without a delay.
 */
internal fun arrivalLine(step: TripStep, extra: EtaExtra?, display: DelayDisplay): ArrivalLine? {
    if (step.kind != StepKind.GetOff) return null
    val estimated = step.estimated
    // The notification's own function, so both show the same for every delay setting.
    val shown = stepShownTime(display, step)
    val second = stepEtaExtra(step, extra)?.takeUnless { sameAsMain(it, step.time) }
    return ArrivalLine(shown, estimated, second)
}

/** The two parts of [ArrivalLine] as plain text: "an 18:42 +9′" and "laut GPS ca. 18:39" (null for none). */
internal data class ArrivalTexts(val main: String, val extra: String?)

/**
 * [line] in words: the main time in [at] ("an %s"), with the delay by [delayText] ("+9′") as
 * the notification writes it, "~18:39" for an estimate; the second part by [extraText].
 */
internal fun arrivalTexts(
    line: ArrivalLine,
    at: (String) -> String,
    delayText: (Long) -> String,
    extraText: (EtaExtra) -> String,
): ArrivalTexts {
    val time = if (line.estimated) {
        estimatedClockText(line.shown.clock.clock())
    } else {
        shownTimeText(line.shown, { it.clock() }, delayText)
    }
    return ArrivalTexts(at(time), line.extra?.let(extraText))
}

/**
 * The room in px for the second part beside the main time of [mainWidth] in [available]: what
 * is left, or none where less than [minExtra] is left. The main time never gives way (a large
 * font, a narrow phone): the GPS part is cut with an ellipsis first, and left out where only a
 * stub of it would show.
 */
internal fun arrivalExtraRoom(available: Int, mainWidth: Int, minExtra: Int): Int {
    val room = available - mainWidth
    return if (room >= minExtra) room else 0
}

// Below this room the second part is left out rather than shown as a stub ("· la…").
private val MIN_EXTRA_ROOM = 44.dp

/**
 * rv139: the line under getting off in the blue box of the live trip (see [arrivalLine]):
 * small and quiet, the main time whole, the second part cut first. Read out as one: "an 18:42,
 * 9 Minuten später, laut GPS ca. 18:39". Nothing for a step to board.
 */
@Composable
internal fun LiveArrivalLine(step: TripStep, etaExtra: EtaExtra?, modifier: Modifier = Modifier) {
    val line = arrivalLine(step, etaExtra, LocalDelayDisplay.current)
    val content = line?.let { arrivalContent(it) }
    FadeSwap(target = content, modifier = modifier) { shown ->
        if (shown != null) ArrivalLineRow(shown)
    }
}

/**
 * What [LiveArrivalLine] draws: the main time styled, its delay ("+9′" in [delayTone]) and the
 * words after the time, the second part, and the words read out.
 */
private data class ArrivalContent(
    val main: AnnotatedString,
    val delay: String?,
    val delayTone: DelayTone,
    val tail: String,
    val extra: String?,
    val spoken: String,
)

@Composable
private fun arrivalContent(line: ArrivalLine): ArrivalContent {
    val ink = AppColors.OnBlue
    val atFormat = stringResource(R.string.rv139_arrival_at, ARRIVAL_SLOT)
    val extra = line.extra?.let { " · " + etaExtraText(it) }
    val delay = line.shown.delay?.takeIf { !line.estimated }
    val slot = atFormat.indexOf(ARRIVAL_SLOT)
    val main = buildAnnotatedString {
        append(atFormat.substring(0, slot.coerceAtLeast(0)))
        line.shown.struck?.takeIf { !line.estimated }?.let { struck ->
            withStyle(SpanStyle(color = ink.copy(alpha = 0.6f), textDecoration = TextDecoration.LineThrough)) {
                append(struck.clock())
            }
            append(" ")
        }
        if (line.estimated) {
            // "~18:39" in italics, as every estimate (rv110); on the blue in its own ink.
            appendEstimatedTime(line.shown.clock, ink)
        } else {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(line.shown.clock.clock()) }
        }
    }
    // "+9′" as in the notification, beside the time in a small badge of the delay colour (see ArrivalMain).
    val delayText = delay?.let { stringResource(R.string.delay_minutes, it.toInt()) }
    val tone = if ((delay ?: 0L) < 0L) DelayTone.Early else DelayTone.Late
    val tail = if (slot >= 0) atFormat.substring(slot + ARRIVAL_SLOT.length) else ""
    val about = stringResource(R.string.estimated_prefix)
    val clockWords = if (line.estimated) spokenEstimatedTimes(estimatedClockText(line.shown.clock.clock()), about) else line.shown.clock.clock()
    val delayWords = delay?.let {
        val n = abs(it).toInt()
        if (it > 0) pluralStringResource(R.plurals.rv139_delay_late_spoken, n, n) else pluralStringResource(R.plurals.rv139_delay_early_spoken, n, n)
    }
    val spoken = listOfNotNull(
        stringResource(R.string.rv139_arrival_at, clockWords),
        delayWords,
        line.extra?.let { spokenEstimatedTimes(etaExtraText(it), about) },
    ).joinToString(", ")
    return ArrivalContent(main, delayText, tone, tail, extra, spoken)
}

// Where the time goes in "an %1$s": split so the words around it stay plain.
private const val ARRIVAL_SLOT = "\u0000"

/** The main time measured first and kept whole; the second part takes what is left (see [arrivalExtraRoom]). */
@Composable
private fun ArrivalLineRow(content: ArrivalContent) {
    val color = AppColors.OnBlue.copy(alpha = 0.85f)
    val minExtra = with(LocalDensity.current) { (MIN_EXTRA_ROOM * fontScale).roundToPx() }
    Layout(
        content = {
            ArrivalMain(content, color)
            if (content.extra != null) {
                Text(
                    text = content.extra,
                    color = AppColors.OnBlue.copy(alpha = 0.75f),
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        modifier = Modifier.clearAndSetSemantics {
            contentDescription = content.spoken
            testTag = UiTags.ARRIVAL_LINE
        },
    ) { measurables, constraints ->
        val available = if (constraints.hasBoundedWidth) constraints.maxWidth else Constraints.Infinity
        val main = measurables[0].measure(constraints.copy(minWidth = 0))
        val room = if (available == Constraints.Infinity) Constraints.Infinity else arrivalExtraRoom(available, main.width, minExtra)
        val extra = measurables.getOrNull(1)?.takeIf { room > 0 }?.measure(Constraints(maxWidth = room, maxHeight = constraints.maxHeight))
        val width = (main.width + (extra?.width ?: 0)).coerceAtMost(available)
        val height = maxOf(main.height, extra?.height ?: 0)
        layout(width, height) {
            main.placeRelative(0, (height - main.height) / 2)
            extra?.placeRelative(main.width, (height - extra.height) / 2)
        }
    }
}

/**
 * The main time of [content]: "an 18:42", then its delay "+9′" in a small badge of the delay
 * colour, as the setting "Verspätungen" shows a delay ("+2" on red). On the blue a red or green
 * letter alone would have to be lightened to near white to be read (rv139 review), so the colour
 * is the badge's and its ink the one made for it.
 */
@Composable
private fun ArrivalMain(content: ArrivalContent, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = content.main,
            color = color,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
        if (content.delay != null) {
            val ground = delayToneColor(content.delayTone)
            val ink = if (content.delayTone == DelayTone.Late) AppColors.OnDelayRed else readableOn(ground, AppColors.OnBlue)
            Text(
                text = content.delay,
                color = ink,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .padding(start = 4.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(ground)
                    .padding(horizontal = 4.dp),
            )
        }
        if (content.tail.isNotEmpty()) {
            Text(text = content.tail, color = color, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, maxLines = 1, softWrap = false)
        }
    }
}
