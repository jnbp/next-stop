package io.github.jnbp.nextstop.wear.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.wear.compose.foundation.AmbientMode
import androidx.wear.compose.foundation.LocalAmbientModeManager

/**
 * The gentle pulse of "now" in a list of the watch (the board's capsules and rows, the start
 * page's departures and favourites, connections): alpha 1 → [WATCH_NOW_PULSE_LOW_ALPHA] → 1
 * every 1.6 s, eased in and out, in the layer of the whole item (the minutes disc with its
 * background, or the text where there is no disc), so a frame draws again without composing anew
 * (cheap on a Pixel Watch 1). The phase comes from the shared frame clock (watchNowPulseAlpha):
 * all "now"s pulse in sync, also one that scrolls in later. Only where [on]; static with
 * animations off (rememberWatchAnimationsOn) and in always-on mode. It reads the ambient state of
 * the page without turning always-on on. It runs only while the item is composed and shown: the
 * frame clock rests when the app is not, and a row scrolled out of a list leaves the composition
 * with its effect.
 */
@Composable
internal fun rememberWatchNowPulse(on: Boolean): Modifier {
    if (!on || !rememberWatchAnimationsOn()) return Modifier
    if (LocalAmbientModeManager.current?.currentAmbientMode is AmbientMode.Ambient) return Modifier
    val fade = remember { mutableFloatStateOf(1f) }
    LaunchedEffect(Unit) {
        while (true) withFrameMillis { fade.floatValue = watchNowPulseAlpha(it) }
    }
    return Modifier.graphicsLayer { alpha = fade.floatValue }
}
