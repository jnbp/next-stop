package io.github.jnbp.nextstop.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.SuggestionDiff
import io.github.jnbp.nextstop.data.plainStopName
import io.github.jnbp.nextstop.data.suggestionDiff
import io.github.jnbp.nextstop.data.suggestionIsPlan
import io.github.jnbp.nextstop.data.suggestionWalkMinutes
import io.github.jnbp.nextstop.ui.theme.AppColors
import java.time.Duration
import kotlinx.coroutines.launch

/*
 * rv81 (the owner: "Vorschau des schnelleren Weges … checke ich nicht"): tapping a faster way (the
 * card or the notification) opens a suggestion, not the full detail of a connection. On top what
 * changes and why ("4′ früher am Ziel", "Statt S9 um 10:26: U4 um 10:16", "An 10:30 statt
 * 10:34", what to do), then the part that changes, highlighted (the new legs, and the legs of the
 * plan given up, muted and struck through), the common part folded ("Gleich wie bisher: 3
 * Abschnitte"), then "Ignorieren" and "Übernehmen". In the words and colours of Plan B (its
 * delta words, its card ground, the early colour for a sooner arrival); calm, no new colours.
 * Alternatives considered: the plan and the suggestion as two bars on one time axis (Plan B,
 * variant E) - more to read than one sentence; keeping the full detail below the summary - the
 * long list was what made it hard to understand.
 */

/**
 * The suggestion [offer] over the whole screen against [plan], the followed journey it was found
 * for (null: the offer alone, without the part given up). Back or the close button go back.
 */
@Composable
internal fun SuggestionDialog(offer: FasterOffer, plan: Journey?, onTake: () -> Unit, onIgnore: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val animate = rememberAnimationsOn()
    val latestClose by rememberUpdatedState(onClose)
    val scope = rememberCoroutineScope()
    val exit = remember { Animatable(0f) }
    val close: () -> Unit = close@{
        if (!animate) {
            latestClose()
            return@close
        }
        if (exit.isRunning || exit.value > 0f) return@close
        scope.launch {
            exit.animateTo(1f, tween(PREVIEW_EXIT_MILLIS, easing = FastOutLinearInEasing))
            latestClose()
        }
    }
    val diff = remember(offer.journey, plan) { plan?.let { suggestionDiff(it, offer.journey) } }
    // rv99: a "suggestion" that rides the plan's very vehicles is no suggestion (see suggestionIsPlan): never shown.
    if (plan != null && remember(offer.journey, plan) { suggestionIsPlan(plan, offer.journey) }) {
        LaunchedEffect(offer.key) { latestClose() }
        return
    }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        BackHandler(onBack = close)
        // rv103: the status bar as on the page under it, not greyed (see DialogBars.kt).
        DialogBarsLike(AppColors.PlainGround)
        Column(
            modifier = Modifier
                .testTag(UiTags.SUGGESTION_VIEW)
                .uiTagsAsIds()
                .fillMaxSize()
                .graphicsLayer {
                    val progress = exit.value
                    alpha = previewExitAlpha(progress)
                    scaleX = previewExitScale(progress)
                    scaleY = previewExitScale(progress)
                }
                .background(AppColors.PlainGround)
                .safeDrawingPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                RoundButton(glyph = Glyph.Close, description = stringResource(R.string.back), onClick = close, solid = true)
                Text(
                    text = stringResource(R.string.rv81_suggestion).let { if (offer.simulated) context.getString(R.string.faster_simulation, it) else it },
                    color = AppColors.Muted,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    maxLines = 1,
                )
            }
            // rv99: as tall as its content (scrolling where it is taller), the answers right below it, no empty screen between.
            Column(
                modifier = Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SuggestionHead(offer, diff)
                if (diff != null && (diff.added.isNotEmpty() || diff.dropped.isNotEmpty())) SuggestionChange(diff, offer.journey.legs, plan?.legs.orEmpty())
                if (diff != null && diff.common.isNotEmpty()) SuggestionCommon(diff, offer.journey.legs)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SecondaryButton(
                    text = stringResource(R.string.faster_ignore_action),
                    onClick = onIgnore,
                    shape = RoundedCornerShape(16.dp),
                    minHeight = 48.dp,
                    modifier = Modifier.testTag(UiTags.SUGGESTION_IGNORE),
                )
                PrimaryButton(
                    text = stringResource(R.string.faster_take_action),
                    onClick = onTake,
                    shape = RoundedCornerShape(16.dp),
                    minHeight = 48.dp,
                    modifier = Modifier.testTag(UiTags.SUGGESTION_TAKE),
                )
            }
        }
    }
}

/** "4′ früher am Ziel", "Statt S9 um 10:26: U4 um 10:16", "An 10:30 statt 10:34" and what to do. */
@Composable
private fun SuggestionHead(offer: FasterOffer, diff: SuggestionDiff?) {
    val context = LocalContext.current
    Column(modifier = Modifier.semantics(mergeDescendants = true) { heading() }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = stringResource(R.string.rv76_goal_earlier, offer.gainMinutes.toInt().coerceAtLeast(1)),
            color = AppColors.Early,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 22.sp,
        )
        val given = diff?.givenUp
        val taken = diff?.taken
        if (given != null && taken != null) {
            Text(
                text = stringResource(R.string.rv81_instead, rideName(given), given.departure.clock(), rideName(taken), taken.departure.clock()),
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
            )
        }
        Text(
            text = stringResource(R.string.rv81_arrive_instead, offer.arrival.clock(), offer.before.clock()),
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
        )
        Text(text = FasterWatch.offerText(context, offer), color = AppColors.Muted, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    }
}

/** The part that changes: the new legs, highlighted; below, "Bisher", the legs of the plan given up, muted. */
@Composable
private fun SuggestionChange(diff: SuggestionDiff, legs: List<Leg>, planLegs: List<Leg>) {
    Column(
        modifier = Modifier
            .testTag(UiTags.SUGGESTION_CHANGE)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(AppColors.Card)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(text = stringResource(R.string.rv81_what_changes), fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.semantics { heading() })
        for (leg in diff.added) SuggestionLegRow(leg, legs, mark = AppColors.Early, faded = false)
        if (diff.dropped.any { !it.walking }) {
            Text(text = stringResource(R.string.rv81_so_far), color = AppColors.Muted, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            for (leg in diff.dropped) SuggestionLegRow(leg, planLegs, mark = AppColors.Divider, faded = true)
        }
    }
}

/** The common part, folded: one row "Gleich wie bisher: 3 Abschnitte" that opens to its legs. */
@Composable
private fun SuggestionCommon(diff: SuggestionDiff, legs: List<Leg>) {
    var open by rememberSaveable { mutableStateOf(false) }
    val action = stringResource(if (open) R.string.rv76_close else R.string.rv76_open)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(AppColors.Card)
            .animateContentSize(),
    ) {
        Row(
            modifier = Modifier
                .testTag(UiTags.SUGGESTION_COMMON)
                .fillMaxWidth()
                .clickable(role = Role.Button, onClickLabel = action) { open = !open }
                .semantics(mergeDescendants = true) { stateDescription = action }
                .defaultMinSize(minHeight = 48.dp)
                .padding(start = 14.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = pluralStringResource(R.plurals.rv81_unchanged, diff.common.size, diff.common.size),
                color = AppColors.Muted,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                modifier = Modifier.weight(1f),
            )
            Chevron(open = open)
        }
        if (open) {
            Column(modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (leg in diff.common) SuggestionLegRow(leg, legs, mark = AppColors.Divider, faded = false)
            }
        }
    }
}

/**
 * One leg of [legs]: a bar on the left ([mark]), the line badge or "Fußweg, 4′" (rv99: a change
 * "Umstieg · 17′", both timed as on the journey page, see suggestionWalkMinutes), from → to and
 * its times; [faded] for the plan given up.
 */
@Composable
private fun SuggestionLegRow(leg: Leg, legs: List<Leg>, mark: Color, faded: Boolean) {
    val walkTime = remember(leg, legs) { suggestionWalkMinutes(leg, legs) }
    val change = walkTime?.first == true
    val index = legs.indexOf(leg)
    // A change runs from the arrival of the ride before it to the departure of the ride after it.
    val from = if (change) legs[index - 1].arrival else leg.departure
    val until = if (change) legs[index + 1].departure else leg.arrival
    val ink = if (faded) AppColors.Muted else AppColors.Ink
    val decoration = if (faded) TextDecoration.LineThrough else null
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(modifier = Modifier.width(4.dp).height(34.dp).clip(RoundedCornerShape(2.dp)).background(mark))
        if (!leg.walking) {
            val ground = lineColor(leg)
            Text(
                text = badgeLine(leg.line) ?: leg.product,
                color = if (faded) AppColors.Muted else lineInk(leg, ground),
                fontWeight = FontWeight.ExtraBold,
                fontSize = 12.sp,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .clip(RoundedCornerShape(7.dp))
                    .background(if (faded) AppColors.Chip else ground)
                    .padding(horizontal = 6.dp, vertical = 1.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            val title = if (leg.walking) {
                val minutes = (walkTime?.second ?: Duration.between(leg.departure, leg.arrival).toMinutes()).toInt()
                if (change) stringResource(R.string.r3_peek_change, minutes) else stringResource(R.string.walk_minutes, minutes.coerceAtLeast(1))
            } else {
                stringResource(R.string.rv81_ride_row, leg.from.plainStopName(), leg.to.plainStopName())
            }
            // rv99: a ride wraps to a second line rather than cutting its last stop ("S Adlersh…").
            Text(text = title, color = ink, textDecoration = decoration, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 18.sp, maxLines = if (leg.walking) 1 else 2, overflow = TextOverflow.Ellipsis)
            if (leg.walking) {
                Text(text = leg.to.plainStopName(), color = AppColors.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Text(
            text = stringResource(R.string.rv81_times, from.clock(), until.clock()),
            color = ink,
            textDecoration = decoration,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            maxLines = 1,
        )
    }
}

/** The short name of a ride for the sentence on top: its line ("S9"), else its product. */
private fun rideName(leg: Leg): String = badgeLine(leg.line) ?: leg.line ?: leg.product
