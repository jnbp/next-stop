package io.github.jnbp.nextstop.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.AppPrefs
import io.github.jnbp.nextstop.data.DataSource
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.LiveOrigin
import io.github.jnbp.nextstop.data.TimeTone
import io.github.jnbp.nextstop.data.estimatedClockText
import io.github.jnbp.nextstop.data.foreignOffsets
import io.github.jnbp.nextstop.data.journeyClockTimes
import io.github.jnbp.nextstop.data.journeyShowsEstimates
import io.github.jnbp.nextstop.data.journeySources
import io.github.jnbp.nextstop.ui.theme.AppColors

/*
 * #277b: the small footer of a journey, at the end of the detail and of the Live-Fahrt (calm
 * view and sheet over the map): what the colours of the times mean and where the data and the
 * live times of this journey come from right now.
 * rv110 (design B): the legend is one quiet row "So liest du die Zeiten" that unfolds into a
 * card, each example time on the left beside what it means on the right.
 */

// The example times of the legend: the same clock in every language.
private const val LEGEND_PLANNED = "09:00"
private const val LEGEND_ON_TIME = "09:00"
private const val LEGEND_LATE = "09:17"
private const val LEGEND_ESTIMATED = "09:20"

/**
 * The footer of [journey]: the folded legend of the times, then "Daten: … · Echtzeit: …" (see
 * journeySources). [live]: at the end of the Live-Fahrt, where the app estimates from the
 * phone's position, so the estimate is always explained; on the page of a journey only where
 * the journey shows an estimate (see journeyShowsEstimates).
 */
@Composable
fun TimesFooter(journey: Journey, modifier: Modifier = Modifier, live: Boolean = false) {
    val sources = journeySourcesText(journey)
    val estimates = live || remember(journey) { journeyShowsEstimates(journey) }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        // The plain times of the page: dark on the page of a journey, grey in the Live-Fahrt (see LegTime, Companion).
        TimesLegend(
            estimates = estimates,
            live = live,
            plain = if (live) AppColors.Muted else AppColors.Ink,
            modifier = Modifier.testTag(UiTags.TIMES_LEGEND),
        )
        if (sources != null) {
            // Who answers here leads to what the app can do here: the page "Regionen", where it is on (see RegionsPage).
            val regionsOn = RegionPacks.state.collectAsState().value.featureOn
            val open = stringResource(R.string.r61_source_hint_open)
            Text(
                text = sources,
                color = AppColors.Muted,
                fontSize = 11.sp,
                modifier = if (regionsOn) Modifier.testTag(UiTags.TIMES_SOURCES).clickable(onClickLabel = open) { RegionsPage.open = true } else Modifier,
            )
        }
        // Stops on another clock than the phone's: the times above are theirs (see data/StopTimeZones.kt).
        val foreign = remember(journey) { foreignOffsets(journeyClockTimes(journey), java.time.ZoneId.systemDefault()) }
        if (foreign.isNotEmpty()) {
            Text(text = stringResource(R.string.r53_times_local, foreign.joinToString(", ")), color = AppColors.Muted, fontSize = 11.sp)
        }
    }
}

/**
 * rv110: "ⓘ So liest du die Zeiten ˅", folded at first; a tap unfolds the card of the example
 * times (kept while the page is kept, also over a turn of the phone). The row is one button
 * of at least 48 dp, read out with its state; [estimates]: with the line of the estimated time.
 */
@Composable
private fun TimesLegend(estimates: Boolean, live: Boolean, plain: Color, modifier: Modifier = Modifier) {
    var open by rememberSaveable { mutableStateOf(false) }
    val animate = rememberAnimationsOn()
    val title = stringResource(R.string.rv110_legend_title)
    val state = stringResource(if (open) R.string.r61_unfolded else R.string.r61_folded)
    val action = stringResource(if (open) R.string.rv110_legend_hide else R.string.rv110_legend_show)
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClickLabel = action) { open = !open }
                .semantics {
                    contentDescription = title
                    stateDescription = state
                }
                .testTag(UiTags.TIMES_LEGEND_TOGGLE)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            InfoIcon(color = AppColors.Muted, size = 16.dp, modifier = Modifier.clearAndSetSemantics { })
            Text(
                text = title,
                color = AppColors.Muted,
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp,
                modifier = Modifier.weight(1f).clearAndSetSemantics { },
            )
            Chevron(open = open, modifier = Modifier.clearAndSetSemantics { })
        }
        AnimatedVisibility(
            visible = open,
            enter = if (animate) expandVertically(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)) + fadeIn() else EnterTransition.None,
            exit = if (animate) shrinkVertically(spring(stiffness = Spring.StiffnessMedium)) + fadeOut() else ExitTransition.None,
        ) {
            LegendCard(estimates = estimates, live = live, plain = plain)
        }
    }
}

/** The unfolded legend: each example time in its style on the left, at one width, what it means on the right. */
@Composable
private fun LegendCard(estimates: Boolean, live: Boolean, plain: Color) {
    val about = stringResource(R.string.estimated_prefix)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp, bottom = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(AppColors.Chip)
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag(UiTags.TIMES_LEGEND_CARD),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LegendLine(plainTime(LEGEND_PLANNED, timeToneColor(TimeTone.Scheduled, plain)), LEGEND_PLANNED, stringResource(R.string.rv110_legend_planned))
        LegendLine(plainTime(LEGEND_ON_TIME, timeToneColor(TimeTone.OnTime, plain)), LEGEND_ON_TIME, stringResource(R.string.rv110_legend_on_time))
        LegendLine(plainTime(LEGEND_LATE, timeToneColor(TimeTone.Late, plain)), LEGEND_LATE, stringResource(R.string.rv110_legend_late))
        if (estimates) {
            LegendLine(
                sample = buildAnnotatedString {
                    withStyle(estimatedTimeStyle(timeToneColor(TimeTone.Estimated, plain))) { append(estimatedClockText(LEGEND_ESTIMATED)) }
                },
                // Read out as "ca. 09:20", not with the sign.
                spokenSample = "$about $LEGEND_ESTIMATED",
                meaning = stringResource(if (live) R.string.rv110_legend_estimated_live else R.string.rv110_legend_estimated),
                tag = UiTags.TIMES_LEGEND_ESTIMATED,
            )
        }
    }
}

/** One line of the card: [sample] in a column of its own, [meaning] beside it; read out as one. */
@Composable
private fun LegendLine(sample: AnnotatedString, spokenSample: String, meaning: String, tag: String? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // rv122: the tag before clearAndSetSemantics, which also clears what comes after it in the
            // chain (the walkthrough never found the line of the estimate, though it was on screen).
            .then(if (tag != null) Modifier.testTag(tag) else Modifier)
            .clearAndSetSemantics { contentDescription = "$spokenSample, $meaning" },
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // As wide as "~00:00" at the phone's font size, so the times stay whole (a width in sp
        // would not do: large text sizes grow less than 14 sp does, see the nonlinear font scale).
        Text(text = sample, fontWeight = FontWeight.Bold, fontSize = 14.sp, lineHeight = 18.sp, maxLines = 1, softWrap = false, modifier = Modifier.width(estimatedTimeWidth(14.sp)))
        Text(text = meaning, color = AppColors.Ink, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.weight(1f))
    }
}

private fun plainTime(time: String, color: Color): AnnotatedString = buildAnnotatedString {
    withStyle(SpanStyle(color = color)) { append(time) }
}

/** "Daten: Transitous · Echtzeit: BVG" for [journey]; the second part only with live data; null where nothing is known. */
@Composable
private fun journeySourcesText(journey: Journey): String? {
    val context = LocalContext.current
    val sources = remember(journey) { journeySources(journey) }
    // The HAFAS source the app asks for live times of Transitous rides: the first one in use (see RideKindCheck).
    val hafas = remember { AppPrefs(context).sourceChoice.inUse.firstOrNull { it.family == DataSource.Bvg } }
    val estimate = stringResource(R.string.r9last_live_estimate)
    val data = sources.provider?.let { context.getString(R.string.source_hint, backendName(context, it)) }
    val origins = sources.live.flatMap { origin ->
        when (origin) {
            LiveOrigin.Provider -> listOfNotNull(sources.provider?.let { backendName(context, it) })
            LiveOrigin.Hafas -> listOf(hafas?.let { backendName(context, it) } ?: "HAFAS")
            // The realtime overlays that were fresher, by their short names (see RealtimeOverlay).
            LiveOrigin.Overlay -> sources.overlays.map { it.shortName }
            LiveOrigin.Estimate -> listOf(estimate)
        }
    }.distinct()
    val live = origins.takeIf { it.isNotEmpty() }?.let { context.getString(R.string.r9last_live_from, it.joinToString(", ")) }
    return listOfNotNull(data, live).joinToString(" · ").ifEmpty { null }
}
