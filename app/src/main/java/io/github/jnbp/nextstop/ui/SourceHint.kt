package io.github.jnbp.nextstop.ui

import androidx.compose.ui.platform.testTag
import android.content.Context
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.Backend
import io.github.jnbp.nextstop.data.SourceHealth
import io.github.jnbp.nextstop.data.SourceHintGate
import io.github.jnbp.nextstop.ui.theme.AppColors
import kotlinx.coroutines.delay

/** The short name of a data backend, as the hint and error lines show it ("BVG"). */
fun backendName(context: Context, backend: Backend): String = context.getString(
    when (backend) {
        Backend.Vbb -> R.string.source_vbb_short
        Backend.Bvg -> R.string.source_bvg_short
        Backend.Pte -> R.string.source_pte_short
        Backend.Transitous -> R.string.source_transitous_short
    },
)

/**
 * "Daten: Transitous" for a moment when another backend than the first choice starts to
 * answer, because the first one failed (see SourceChain), then it fades: a note, not a state
 * (see SourceHintGate; the footer of the times names the source for as long as it answers).
 * Never while something is typed or [covered] is set (a search with its field on top).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SourceHint(modifier: Modifier = Modifier, covered: Boolean = false) {
    val answered by SourceHealth.shared.answered.collectAsState()
    // The backend named, kept while the hint fades out.
    var named by remember { mutableStateOf<Backend?>(null) }
    var shown by remember { mutableStateOf(false) }
    // Counts the notes: each one runs its own time out, whatever is answered meanwhile.
    var round by remember { mutableIntStateOf(0) }
    val context = LocalContext.current
    val regionsOn = RegionPacks.state.collectAsState().value.featureOn
    val regionsLabel = context.getString(R.string.r61_source_hint_open)
    val hidden = covered || WindowInsets.isImeVisible
    LaunchedEffect(answered, hidden) {
        val backend = answered ?: return@LaunchedEffect
        // Nobody could read it now (a search is open, something is typed): it waits, and is not
        // counted as shown. Typing a stop's name is often the first request a stand-in answers;
        // announced unseen, the hint was not due again for the quiet time and never showed.
        if (hidden) return@LaunchedEffect
        if (!SourceHintGate.shared.due(backend, SystemClock.elapsedRealtime())) return@LaunchedEffect
        named = backend
        round++
    }
    LaunchedEffect(round) {
        if (round == 0) return@LaunchedEffect
        // Not cut short where the first choice answers another kind of request in between
        // (it was not due again then, so it would have flashed for a moment and gone).
        shown = true
        delay(SourceHintGate.SHOWN_MILLIS)
        shown = false
    }
    AnimatedVisibility(
        visible = shown && !hidden,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier,
    ) {
        val backend = named ?: return@AnimatedVisibility
        Text(
            text = context.getString(R.string.source_hint, backendName(context, backend)),
            color = AppColors.Muted,
            fontSize = 12.sp,
            maxLines = 1,
            modifier = Modifier
                .testTag(UiTags.SOURCE_HINT)
                .semantics { liveRegion = LiveRegionMode.Polite }
                .clip(RoundedCornerShape(12.dp))
                .background(AppColors.Chip)
                // What the source that answers can do here: the page "Regionen", where it is on (see RegionsPage).
                .then(if (regionsOn) Modifier.clickable(onClickLabel = regionsLabel) { RegionsPage.open = true } else Modifier)
                .padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

/** The name of a data backend as the settings list shows it ("Berlin – BVG"). */
fun backendTitle(context: Context, backend: Backend): String = context.getString(
    when (backend) {
        Backend.Vbb -> R.string.source_vbb
        Backend.Bvg -> R.string.source_bvg
        Backend.Pte -> R.string.source_pte
        Backend.Transitous -> R.string.source_transitous
    },
)
