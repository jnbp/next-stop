package io.github.jnbp.nextstop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.EstimateBasis
import io.github.jnbp.nextstop.data.WhyLine
import io.github.jnbp.nextstop.data.WhyPart
import io.github.jnbp.nextstop.data.estimateExplanation
import io.github.jnbp.nextstop.data.estimatedClockText
import io.github.jnbp.nextstop.ui.theme.AppColors
import java.time.OffsetDateTime
import kotlinx.coroutines.delay

/*
 * rv111: "Warum ~09:20?" A tap on a time the app estimated opens a small sheet from below that
 * says what the estimate rests on (see EstimateBasis, estimateExplanation). The time itself
 * stays as it was laid out: only a click with its label is added to it; Compose takes a touch
 * within 48 dp of a small clickable as one on it, so the target is large enough without the
 * row moving. One sheet for the whole app (see EstimateWhyHost in MainActivity); the request
 * holds the state of the tapped time, so on the live trip the sheet follows its updates.
 */

/** What a tapped estimated time asks to explain: [time] as shown, its [basis], on the [live] trip or not. */
data class WhyRequest(val time: OffsetDateTime, val basis: EstimateBasis?, val live: Boolean)

/** The open sheet "Why ~09:20?": the state of the tapped time, null while closed. */
object EstimateWhy {
    var request by mutableStateOf<State<WhyRequest>?>(null)

    fun open(state: State<WhyRequest>) {
        request = state
    }

    fun close() {
        request = null
    }
}

/**
 * This time made tappable where it is [estimated]: role Button, the click label "Why
 * estimated?", the tag [UiTags.ESTIMATED_TIME]. [time] and [basis] are read again while the
 * sheet is open ([live]: the live trip, whose estimates move). Itself for any other time.
 */
@Composable
fun Modifier.estimateWhy(time: OffsetDateTime?, basis: EstimateBasis?, estimated: Boolean, live: Boolean = false): Modifier {
    if (!estimated || time == null) return this
    val request = rememberUpdatedState(WhyRequest(time, basis, live))
    // The sheet of this time closes once the time is no longer shown as an estimate (or not shown
    // at all): it would go on explaining a time that is gone and no longer follow its updates.
    DisposableEffect(request) {
        onDispose { if (EstimateWhy.request === request) EstimateWhy.close() }
    }
    val label = stringResource(R.string.rv111_why_action)
    return this
        .testTag(UiTags.ESTIMATED_TIME)
        .clickable(role = Role.Button, onClickLabel = label) { EstimateWhy.open(request) }
}

/** The sheet of [EstimateWhy] where one is open; nothing else. Put once over the app. */
@Composable
fun EstimateWhyHost() {
    val request = EstimateWhy.request ?: return
    EstimateWhySheet(request = request.value, onDismiss = { EstimateWhy.close() })
}

/**
 * The sheet "Why ~09:20?": a few plain sentences why the time is estimated, a small row of the
 * facts with their numbers, and one line on what would replace the estimate. The age of a
 * location and the clock count on while it is open (once a second, only then).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EstimateWhySheet(request: WhyRequest, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    // The clock counts on only while the sheet is open (it leaves the composition when closed): the
    // age of a location and "now" against a reported time that has passed.
    LaunchedEffect(Unit) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            delay(1_000)
        }
    }
    val explanation = estimateExplanation(request.basis, request.live, nowMillis)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = AppColors.PlainGround,
        contentColor = AppColors.Ink,
    ) {
        // A sheet is a window of its own: the picture of the map does not line up behind it.
        CompositionLocalProvider(LocalBackdrop provides null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    // A sheet is a window of its own: its tags are told to the walkthrough again.
                    .uiTagsAsIds()
                    .testTag(UiTags.WHY_SHEET)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val title = stringResource(R.string.rv111_why_title, estimatedClockText(request.time.clock()))
                Text(
                    text = title,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 18.sp,
                    // Read out "Why ca. 09:20?" (see estimatesSpoken).
                    modifier = Modifier.padding(start = 8.dp).then(estimatesSpoken(title)),
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(AppColors.Card)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = explanation.body.map { whyText(it) }.joinToString(" "),
                        fontSize = 15.sp,
                        lineHeight = 21.sp,
                        modifier = Modifier.testTag(UiTags.WHY_TEXT),
                    )
                    if (explanation.facts.isNotEmpty()) {
                        Text(
                            text = explanation.facts.map { whyText(it) }.joinToString(" · ").replaceFirstChar { it.uppercase() },
                            color = AppColors.Muted,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                        )
                    }
                }
                explanation.until?.let { until ->
                    Text(
                        text = whyText(until),
                        color = AppColors.Muted,
                        fontStyle = FontStyle.Normal,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun whyText(part: WhyPart): String = stringResource(whyStringRes(part.line), *part.args.toTypedArray())

/** The string of each [WhyLine]. */
fun whyStringRes(line: WhyLine): Int = when (line) {
    WhyLine.Implausible -> R.string.rv111_implausible
    WhyLine.ImplausibleFromEstimate -> R.string.rv111_implausible_from_estimate
    WhyLine.ImplausibleTooSoon -> R.string.rv111_implausible_too_soon
    WhyLine.AfterTimetableStop -> R.string.rv111_after_timetable
    WhyLine.StaySeated -> R.string.rv111_stay_seated
    WhyLine.StaySeatedNoLine -> R.string.rv111_stay_seated_no_line
    WhyLine.BeforeNextRide -> R.string.rv111_before_next_ride
    WhyLine.WalkAfterRide -> R.string.rv111_walk_after_ride
    WhyLine.WalkAfterRideNoLine -> R.string.rv111_walk_after_ride_no_line
    WhyLine.WalkFromNow -> R.string.rv111_walk_from_now
    WhyLine.Left -> R.string.rv111_left
    WhyLine.EndedBeforeNext -> R.string.rv111_ended_before_next
    WhyLine.Overdue -> R.string.rv111_overdue
    WhyLine.OverdueNoLine -> R.string.rv111_overdue_no_line
    WhyLine.PositionNoRealtime -> R.string.rv111_position_no_realtime
    WhyLine.PositionLiveOff -> R.string.rv111_position_live_off
    WhyLine.PositionAheadOfLive -> R.string.rv111_position_ahead_of_live
    WhyLine.PositionDiverted -> R.string.rv111_position_diverted
    WhyLine.PositionFinal -> R.string.rv111_position_final
    WhyLine.PositionPlain -> R.string.rv111_position_plain
    WhyLine.PositionPassed -> R.string.rv111_position_passed
    WhyLine.PositionBetween -> R.string.rv111_position_between
    WhyLine.PositionAhead -> R.string.rv111_position_ahead
    WhyLine.PositionLeft -> R.string.rv111_position_left
    WhyLine.Generic -> R.string.rv111_generic
    WhyLine.GenericLive -> R.string.rv111_generic_live
    WhyLine.FactPlanned -> R.string.rv111_fact_planned
    WhyLine.FactReported -> R.string.rv111_fact_reported
    WhyLine.FactNoLive -> R.string.rv111_fact_no_live
    WhyLine.FactNow -> R.string.rv111_fact_now
    WhyLine.FactProviderDelay -> R.string.rv111_fact_provider_delay
    WhyLine.FactKeptDelay -> R.string.rv111_fact_kept_delay
    WhyLine.FactFix -> R.string.rv111_fact_fix
    WhyLine.FactFixNow -> R.string.rv111_fact_fix_now
    WhyLine.FactBehind -> R.string.rv111_fact_behind
    WhyLine.FactNextLeaves -> R.string.rv111_fact_next_leaves
    WhyLine.UntilLive -> R.string.rv111_until_live
    WhyLine.UntilOwnVehicle -> R.string.rv111_until_own_vehicle
    WhyLine.UntilPosition -> R.string.rv111_until_position
    WhyLine.UntilRideArrives -> R.string.rv111_until_ride_arrives
    WhyLine.UntilDeparts -> R.string.rv111_until_departs
}
