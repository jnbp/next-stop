package io.github.jnbp.nextstop.ui.companion

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.PlanBAge
import io.github.jnbp.nextstop.data.PlanBAgeForm
import io.github.jnbp.nextstop.data.PlanBAgeUnit
import io.github.jnbp.nextstop.data.planBAge
import io.github.jnbp.nextstop.data.planBAgeNextTickMillis
import io.github.jnbp.nextstop.ui.SecondTicker
import io.github.jnbp.nextstop.ui.UiTags
import io.github.jnbp.nextstop.ui.rememberAnimationsOn
import io.github.jnbp.nextstop.ui.rememberIdleAnimationsOn
import io.github.jnbp.nextstop.ui.theme.AppColors
import kotlinx.coroutines.delay

/**
 * rv112: the age of the shown ways at [standAt] (wall clock, ms; null: nothing in yet), going on
 * on a 5-s grid ("jetzt", 5 s, 10 s, ..., from a minute on each minute, see planBAgeNextTickMillis)
 * only while [onScreen]. Driven by the shared SecondTicker, so it moves in step with the other ages
 * on the page and never stays behind a delay that missed its wake. The ticks are read where this is
 * called, so only that small composable recomposes with them.
 */
@Composable
private fun planBAgeNow(standAt: Long?, onScreen: Boolean): PlanBAge? {
    val owner = remember { Any() }
    LaunchedEffect(owner, standAt, onScreen) {
        if (!onScreen || standAt == null) return@LaunchedEffect
        SecondTicker.attend(owner) { now -> now + planBAgeNextTickMillis(now - standAt) }
    }
    // Off screen the age is taken once (when it went off or the data changed) and holds.
    val held = remember(standAt, onScreen) { System.currentTimeMillis() }
    val age by remember(standAt, onScreen) {
        derivedStateOf {
            if (standAt == null) {
                null
            } else if (onScreen) {
                // The ticker holds whole seconds; the age goes by the time read now.
                SecondTicker.seconds.longValue
                planBAge(System.currentTimeMillis() - standAt)
            } else {
                planBAge(held - standAt)
            }
        }
    }
    return age
}

/**
 * rv124 review: whether the age at [standAt] is a minute or more old (the head measures its room by
 * the unit). Changes once, at the minute, and only while [onScreen] (like the age itself).
 */
@Composable
internal fun planBAgeInMinutes(standAt: Long?, onScreen: Boolean): Boolean {
    fun now() = standAt != null && System.currentTimeMillis() - standAt >= 60_000L
    val minutes = produceState(initialValue = now(), standAt, onScreen) {
        value = now()
        if (standAt == null || value || !onScreen) return@produceState
        delay(60_000L - (System.currentTimeMillis() - standAt))
        value = true
    }
    return minutes.value
}

/**
 * rv132 (the owner 11.12.: the refresh button sat where the head is tapped to unfold, and its arrow
 * looked out of place): the age of the shown ways as plain quiet text at the right of the head row of
 * Plan B, before the arrow ("vor 10 s", from a minute on "vor 3 min"), folded and unfolded alike. It is
 * no button: the whole head folds on a tap, and a long press on the head reloads (see PlanBHead).
 * [standAt] when the oldest of the shown ways came in (wall clock, ms, see planBStandAt; null: nothing
 * in yet, then it is not there: the head says that it searches); the age goes on only while
 * [onScreen]. While a search of Plan B runs ([searching], a reload by a long press too) it dims, by a
 * short fade where animations are on, at once where they are off; it is read out with the head
 * ("Stand vor 10 Sekunden", ", lädt"), also where [form] leaves no room to show it (rv124 review:
 * planBHeadLayout).
 */
@Composable
internal fun PlanBAgeText(
    standAt: Long?,
    searching: Boolean,
    onScreen: Boolean,
    form: PlanBAgeForm = PlanBAgeForm.Full,
) {
    if (standAt == null) return
    val age = planBAgeNow(standAt, onScreen) ?: return
    val spokenAge = when (age.unit) {
        PlanBAgeUnit.Now -> stringResource(R.string.planb_age_head_now)
        PlanBAgeUnit.Seconds -> pluralStringResource(R.plurals.rv112_fresh_head_seconds, age.value.toInt(), age.value.toInt())
        PlanBAgeUnit.Minutes -> pluralStringResource(R.plurals.rv112_fresh_head_minutes, age.value.toInt(), age.value.toInt())
    }
    val loading = stringResource(R.string.rv112_fresh_head_loading)
    val spoken = if (searching) "$spokenAge, $loading" else spokenAge
    val short = when (form) {
        PlanBAgeForm.Full -> when (age.unit) {
            PlanBAgeUnit.Now -> stringResource(R.string.planb_age_short_now)
            PlanBAgeUnit.Seconds -> stringResource(R.string.rv112_fresh_short_seconds, age.value.toInt())
            PlanBAgeUnit.Minutes -> stringResource(R.string.rv112_fresh_short_minutes, age.value.toInt())
        }
        PlanBAgeForm.Short -> when (age.unit) {
            PlanBAgeUnit.Now -> stringResource(R.string.planb_age_short_now)
            PlanBAgeUnit.Seconds -> stringResource(R.string.rv124_age_short_seconds, age.value.toInt())
            PlanBAgeUnit.Minutes -> stringResource(R.string.rv124_age_short_minutes, age.value.toInt())
        }
        PlanBAgeForm.Hidden -> null
    }
    // Tagged for the walkthrough and Compose tests; read out with the head (merged), in full words.
    val said = Modifier.clearAndSetSemantics {
        testTag = UiTags.PLAN_B_FRESH
        contentDescription = spoken
    }
    if (short == null) {
        // No room to show it: still read out with the head.
        Box(modifier = said)
        return
    }
    val animate = rememberAnimationsOn()
    val dim by animateFloatAsState(
        targetValue = if (searching) PLAN_B_AGE_LOADING_ALPHA else 1f,
        animationSpec = if (animate) tween(durationMillis = 250) else snap(),
        label = "planBAgeDim",
    )
    // Each step of the age slides in softly from below while the old one fades up and out; at once
    // where idle animations are off (system setting, battery saver).
    val glide = rememberIdleAnimationsOn()
    AnimatedContent(
        targetState = short,
        transitionSpec = {
            if (glide) {
                (slideInVertically(tween(PLAN_B_AGE_STEP_ANIM_MILLIS)) { it / 2 } + fadeIn(tween(PLAN_B_AGE_STEP_ANIM_MILLIS)))
                    .togetherWith(slideOutVertically(tween(PLAN_B_AGE_STEP_ANIM_MILLIS)) { -it / 2 } + fadeOut(tween(PLAN_B_AGE_STEP_ANIM_MILLIS)))
                    .using(SizeTransform(clip = false))
            } else {
                EnterTransition.None togetherWith ExitTransition.None
            }
        },
        contentAlignment = Alignment.CenterEnd,
        label = "planBAgeStep",
        modifier = said.graphicsLayer { alpha = dim },
    ) { text ->
        Text(
            text = text,
            color = AppColors.Muted,
            fontSize = PLAN_B_AGE_SIZE,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** How long one step of the age (5 s, a minute) takes to slide in. */
private const val PLAN_B_AGE_STEP_ANIM_MILLIS = 250

/** rv132: how far the age dims while Plan B searches (a reload by a long press on the head too). */
private const val PLAN_B_AGE_LOADING_ALPHA = 0.45f

/** rv124 review: the spacing of the head row of Plan B (title, words, age, arrow). */
internal val PLAN_B_HEAD_GAP = 6.dp

/** rv124 review: the size of the age's words (also for planBHeadLayout). */
internal val PLAN_B_AGE_SIZE = 12.sp
