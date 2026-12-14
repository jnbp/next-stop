package io.github.jnbp.nextstop.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.BuildConfig
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.AppPrefs
import io.github.jnbp.nextstop.data.PlanBRowStyle
import io.github.jnbp.nextstop.data.planBRowStyleInUse
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.TransferComfort
import io.github.jnbp.nextstop.data.alertingWarnings
import io.github.jnbp.nextstop.ui.theme.AppColors
import java.time.OffsetDateTime

/** rv156: the tone of the small pill at the right of a compact Plan B row. */
internal enum class CompactPill { Plan, Earlier, Other }

/** The pill of the row of [journeyId]: the plan's neutral "Dein Plan", green where a way gets there earlier. */
internal fun compactPill(marks: ChartMarks, journeyId: String): CompactPill = when {
    marks.dashedId == journeyId -> CompactPill.Plan
    marks.notes[journeyId]?.tone == ChartMarkTone.Sooner -> CompactPill.Earlier
    else -> CompactPill.Other
}

/** The largest text of a compact row: the departure and arrival, well below the 22 sp of the connections list. */
internal val COMPACT_TIME_SP = 15

/**
 * rv156 (the owner found the cards of the connections list too bulky inside the trip): Plan B's
 * list as compact rows of two lines. Line one: "12:56 → 13:14" (delays small, as everywhere) and a
 * small pill ("8′ früher", the plan's "Dein Plan" in a dashed row); line two: the lines as small
 * chips, the changes, and the level. In a debug build the rows may take one of the test forms
 * A, C or D instead (see PlanBRowStyle, its own file each). A tapped row is tinted and opens [pickedContent] (the
 * "Nehmen" row) under it; held, it shows the connection in a peek card, as the list does.
 * The chips wrap onto another line rather than being cut where there are many.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlanBCompactList(
    journeys: List<Journey>,
    selectedId: String?,
    levels: Map<String, TransferComfort>?,
    now: OffsetDateTime,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    rowTag: String? = null,
    pickedContent: (@Composable (String) -> Unit)? = null,
) {
    val marks = LocalChartMarks.current
    val stepFree = rememberStepFree()
    val levelsShown = LocalLevelsShown.current
    val animate = rememberAnimationsOn()
    val peek = remember { PeekState() }
    val ticks = rememberTicks()
    val peekLabel = stringResource(R.string.connection_peek)
    ConnectionPeek(peek, now)
    val scroll = rememberScrollState()
    val context = LocalContext.current
    // rv156: the form of the rows; only a debug build may show another than B (see planBRowStyleInUse).
    val style = remember { planBRowStyleInUse(BuildConfig.DEBUG, AppPrefs(context).planBRowStyleTest) }
    val axis = remember(journeys) { compactAxis(journeys) }
    Column(
        modifier = modifier
            .peekScrub(peek, vertical = true) { ticks.tick() }
            .fadeEdges(scroll, horizontal = false)
            .verticalScroll(scroll),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        when (style) {
            PlanBRowStyle.C -> PlanBAxisC(axis)
            PlanBRowStyle.D -> PlanBHeaderD()
            else -> Unit
        }
        journeys.forEach { journey ->
            key(journey.id) {
                val placed = remember { arrayOfNulls<LayoutCoordinates>(1) }
                PeekScrubTarget(peek, journey, placed)
                val missed = remember(journey) { journeyMissed(journey) }
                val gone = missed || journey.cancelled
                val pill = compactPill(marks, journey.id)
                val picked = journey.id == selectedId
                val shape = RoundedCornerShape(ROW_CORNER)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(
                            when {
                                picked -> AppColors.BlueContainer
                                pill == CompactPill.Plan -> Color.Transparent
                                // On the page under Plan B's head (and in its sheet) the rows are cards.
                                else -> AppColors.Card
                            },
                        )
                        .chartMarkDashedRow(pill == CompactPill.Plan, 0, 0, outer = ROW_CORNER, inset = 1.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .onPlaced { placed[0] = it }
                            .then(if (rowTag != null) Modifier.testTag(rowTag) else Modifier)
                            .fillMaxWidth()
                            .semantics { selected = picked }
                            .closePeekOnRelease(peek)
                            .combinedClickable(
                                onLongClickLabel = peekLabel,
                                onLongClick = {
                                    ticks.tick()
                                    peek.show(journey, placed[0]?.takeIf { it.isAttached }?.boundsInWindow())
                                },
                                hapticFeedbackEnabled = false,
                            ) { onSelect(journey.id) }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        val row = CompactRow(
                            journey = journey,
                            pill = pill,
                            markText = marks.notes[journey.id]?.text,
                            missed = missed,
                            gone = gone,
                            level = levels?.get(journey.id),
                            levelsShown = levelsShown,
                            warn = alertingWarnings(journey.warnings, stepFree).isNotEmpty(),
                        )
                        when (style) {
                            PlanBRowStyle.A -> PlanBRowA(row)
                            PlanBRowStyle.B -> PlanBRowB(row)
                            PlanBRowStyle.C -> PlanBRowC(row, axis)
                            PlanBRowStyle.D -> PlanBRowD(row)
                        }
                    }
                    if (pickedContent != null && pill != CompactPill.Plan) {
                        AnimatedVisibility(
                            visible = picked,
                            enter = if (animate) expandVertically(tween(PICK_MILLIS)) + fadeIn(tween(PICK_MILLIS)) else EnterTransition.None,
                            exit = if (animate) shrinkVertically(tween(PICK_MILLIS)) + fadeOut(tween(PICK_MILLIS / 2)) else ExitTransition.None,
                        ) {
                            Box(modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 8.dp, bottom = 8.dp)) {
                                pickedContent(journey.id)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Form B (the app's): line one "12:56 → 13:14" (delays small) and the small pill; line two the
 * lines as small chips (wrapping, never cut), the changes, and the level.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlanBRowB(row: CompactRow) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = journeySpanText(row.journey, R.string.rv156_way_span, AppColors.Ink),
            color = if (row.gone) AppColors.Muted else AppColors.Ink,
            fontWeight = FontWeight.SemiBold,
            fontSize = COMPACT_TIME_SP.sp,
            lineHeight = 19.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDecoration = if (row.journey.cancelled) TextDecoration.LineThrough else null,
            modifier = Modifier.weight(1f),
        )
        if (row.warn) WarningMark(size = 14.dp)
        row.markText?.let { CompactPillText(it, row.pill) }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            row.journey.rides.forEach { ride -> CompactLineChip(ride) }
            Text(
                text = changesText(row.journey),
                color = AppColors.Muted,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.align(Alignment.CenterVertically),
            )
        }
        CompactLevelTag(row)
    }
}

/** The small pill of a row: green for a way that gets there earlier, neutral otherwise. */
@Composable
internal fun CompactPillText(text: String, pill: CompactPill) {
    val (ground, ink) = when (pill) {
        CompactPill.Earlier -> AppColors.CalmContainer to AppColors.Early
        else -> AppColors.Chip to AppColors.Muted
    }
    Text(
        text = text,
        color = ink,
        fontWeight = FontWeight.Bold,
        fontSize = 12.sp,
        lineHeight = 15.sp,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(ground)
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

/** A line as a small chip in its own colour (as the take row's chip, a size smaller). */
@Composable
internal fun CompactLineChip(ride: Leg) {
    val ground = lineColor(ride)
    Text(
        text = badgeLine(ride.line) ?: ride.product,
        color = lineInk(ride, ground),
        fontWeight = FontWeight.ExtraBold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(ground)
            .padding(horizontal = 5.dp, vertical = 1.dp),
    )
}

/** The level (or "zu spät") at the end of the second line. */
@Composable
internal fun CompactTag(text: String, ground: Color, ink: Color) {
    Text(
        text = text,
        color = ink,
        fontSize = 11.sp,
        lineHeight = 13.sp,
        fontWeight = FontWeight.ExtraBold,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(ground)
            .padding(horizontal = 7.dp, vertical = 2.dp),
    )
}


/** rv156: what a row of any form shows, worked out once by the list. */
internal class CompactRow(
    val journey: Journey,
    val pill: CompactPill,
    /** The mark of the row ("8′ früher", "Dein Plan"); null where it has none. */
    val markText: String?,
    val missed: Boolean,
    /** Missed or cancelled: greyed. */
    val gone: Boolean,
    val level: TransferComfort?,
    val levelsShown: Boolean,
    val warn: Boolean,
)

/** The time axis the rows of form C share: from the first departure to the last arrival (epoch seconds). */
internal class CompactAxis(val start: Long, val end: Long) {
    /** Where [seconds] lies on the axis, 0 to 1. */
    fun at(seconds: Long): Float = if (end <= start) 0f else ((seconds - start).toFloat() / (end - start)).coerceIn(0f, 1f)
}

/** The axis of [journeys] (see [CompactAxis]); a minute wide where there is nothing. */
internal fun compactAxis(journeys: List<Journey>): CompactAxis {
    if (journeys.isEmpty()) return CompactAxis(0, 60)
    val start = journeys.minOf { it.departure.toEpochSecond() }
    val end = journeys.maxOf { it.arrival.toEpochSecond() }
    return CompactAxis(start, maxOf(end, start + 60))
}

/** "direkt", "1 Umstieg", "2 Umstiege". */
@Composable
internal fun changesText(journey: Journey): String =
    if (journey.transfers <= 0) stringResource(R.string.rv156_direct)
    else pluralStringResource(R.plurals.rv156_changes, journey.transfers, journey.transfers)

/** The level of the row ("zu spät" where missed) at its end, while the levels are a choice. */
@Composable
internal fun CompactLevelTag(row: CompactRow) {
    when {
        row.missed -> CompactTag(stringResource(R.string.choice_gone), AppColors.DelayRed, AppColors.OnDelayRed)
        row.levelsShown -> row.level?.let { level ->
            val (ground, ink) = levelColors(level)
            CompactTag(stringResource(levelTagRes(level)), ground, ink)
        }
    }
}

private val ROW_CORNER = 14.dp
private const val PICK_MILLIS = 220
