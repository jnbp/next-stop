package io.github.jnbp.nextstop.ui

import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import io.github.jnbp.nextstop.data.PackJob
import io.github.jnbp.nextstop.data.PackJobState
import io.github.jnbp.nextstop.ui.theme.AppColors

/*
 * rv130 (owner: the bar of a region that downloads did not move): the queue reports each block
 * that arrives, so the bar jumped from one block to the next and stood still in between, and
 * before the first block (the size not known yet) it was an empty track. Now it glides to each
 * new fraction, and while the size is unknown it runs as an indeterminate bar. With animations
 * off (system scale 0, the extreme battery saver: see rememberAnimationsOn) it jumps as before,
 * and an unknown size shows the plain track.
 */

/** The part of [total] that is [loaded] (0..1), or null while the size is not known yet. */
internal fun packProgressFraction(loaded: Long, total: Long): Float? =
    if (total > 0) (loaded.toFloat() / total).coerceIn(0f, 1f) else null

/** True when the bar of [job] runs indeterminate: it is downloading and its size is not known yet. */
internal fun packProgressIndeterminate(job: PackJob): Boolean =
    job.state == PackJobState.Downloading && packProgressFraction(job.loaded, job.total) == null

/** The time the bar takes to glide to a new fraction: about the time between two blocks. */
internal const val PACK_PROGRESS_GLIDE_MS = 450

/** The bar of a region pack that loads (the regions page, the setup's region step, the card of the region here). */
@Composable
internal fun PackProgressBar(job: PackJob, modifier: Modifier = Modifier) {
    val animate = rememberAnimationsOn()
    val fraction = packProgressFraction(job.loaded, job.total)
    val tagged = modifier.testTag(UiTags.PACK_PROGRESS)
    if (fraction == null) {
        if (animate && packProgressIndeterminate(job)) {
            LinearProgressIndicator(modifier = tagged, color = AppColors.Blue, trackColor = AppColors.Chip)
        } else {
            LinearProgressIndicator(progress = { 0f }, modifier = tagged, color = AppColors.Blue, trackColor = AppColors.Chip)
        }
        return
    }
    val shown by animateFloatAsState(
        targetValue = fraction,
        animationSpec = if (animate) tween(PACK_PROGRESS_GLIDE_MS, easing = LinearOutSlowInEasing) else snap(),
        label = "packProgress",
    )
    LinearProgressIndicator(progress = { shown }, modifier = tagged, color = AppColors.Blue, trackColor = AppColors.Chip)
}
