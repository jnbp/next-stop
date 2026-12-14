package io.github.jnbp.nextstop.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.ui.theme.AppColors
import java.time.OffsetDateTime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/*
 * #120: "Vorschau" of a shortcut. The card in the companion and the notification of a faster way
 * offer, besides taking it and putting it aside, a look at the offered way first: the normal
 * detail of a connection, with "Nehmen" and "Ignorieren" below it.
 */

/** The shortcut whose preview is asked for (its key), by the card or the notification; null for none. */
object ShortcutPreview {
    val requested = MutableStateFlow<String?>(null)

    /** Asks for the preview of the offer [key]. */
    fun open(key: String) {
        requested.value = key
    }

    /** Closes the preview. */
    fun close() {
        requested.value = null
    }
}

/**
 * The preview of [offer] over the whole screen, as a suggestion against the followed journey
 * (see SuggestionDialog): what changes and why, the changing part, the common part folded, and
 * its two answers. Back or the close button go back to the companion.
 */
@Composable
internal fun ShortcutPreviewDialog(offer: FasterOffer, now: OffsetDateTime, onTake: () -> Unit, onIgnore: () -> Unit, onClose: () -> Unit) {
    // rv81: a suggestion (what changes and why) instead of the full detail of the offered way.
    val plan by TripState.journey.collectAsState()
    SuggestionDialog(offer = offer, plan = plan?.takeIf { it.id == offer.basedOn }, onTake = onTake, onIgnore = onIgnore, onClose = onClose)
}

/**
 * A journey over the whole screen before it is taken (#120, #164): [caption] and [title] on
 * top, the detail of [journey] as the connection list shows it, "Übernehmen" and, where given,
 * "Ignorieren" below. Back or the close button go back, the preview fading out on its way
 * (see PreviewExit.kt); at once with animations off.
 */
@Composable
internal fun JourneyPreviewDialog(
    caption: String,
    title: String,
    journey: io.github.jnbp.nextstop.data.Journey,
    now: OffsetDateTime,
    onTake: () -> Unit,
    onIgnore: (() -> Unit)?,
    onClose: () -> Unit,
) {
    val animate = rememberAnimationsOn()
    val latestClose by rememberUpdatedState(onClose)
    val scope = rememberCoroutineScope()
    // 0 while shown, up to 1 on the way out; once it runs, further closes wait for it.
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
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        BackHandler(onBack = close)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    // Read while drawing: the way out does not compose the detail again.
                    val progress = exit.value
                    alpha = previewExitAlpha(progress)
                    scaleX = previewExitScale(progress)
                    scaleY = previewExitScale(progress)
                }
                .background(AppColors.PlainGround)
                .safeDrawingPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                RoundButton(glyph = Glyph.Close, description = stringResource(R.string.back), onClick = close, solid = true)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = caption,
                        color = AppColors.Muted,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                    )
                    Text(
                        text = title,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 18.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                JourneyPreview(journey = journey, now = now, onStart = onTake, modifier = Modifier.fillMaxSize())
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onIgnore != null) {
                    SecondaryButton(
                        text = stringResource(R.string.faster_ignore_action),
                        onClick = onIgnore,
                        shape = RoundedCornerShape(16.dp),
                        minHeight = 48.dp,
                    )
                }
                PrimaryButton(
                    text = stringResource(R.string.faster_take_action),
                    onClick = onTake,
                    shape = RoundedCornerShape(16.dp),
                    minHeight = 48.dp,
                )
            }
        }
    }
}
