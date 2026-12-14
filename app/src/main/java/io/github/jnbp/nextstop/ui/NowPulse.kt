package io.github.jnbp.nextstop.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

/**
 * The gentle pulse ("Atmen") of "now" in a list (MinutesPill, outside the Live-Fahrt): the alpha
 * goes 1 → [NOW_PULSE_LOW_ALPHA] → 1 every 1.6 s, eased in and out (alpha only, no scale or
 * colour), in the layer of the whole pill, so a frame of it draws again without composing anew.
 * The phase is taken from the frame clock (nowPulseAlpha), which every composable of the window
 * shares: all "now"s pulse in sync, also one that scrolls into view later. Only where [on];
 * static while the system has animations off and while the battery saver is active (an idle
 * animation, see rememberIdleAnimationsOn). It runs only while the pill is composed and shown:
 * the frame clock rests with the app in the background, and a row scrolled out of a list leaves
 * the composition with its effect.
 */
@Composable
internal fun rememberNowPulse(on: Boolean): Modifier {
    if (!on || !rememberIdleAnimationsOn()) return Modifier
    val fade = remember { mutableFloatStateOf(1f) }
    LaunchedEffect(Unit) {
        while (true) withFrameMillis { fade.floatValue = nowPulseAlpha(it) }
    }
    return Modifier.graphicsLayer { alpha = fade.floatValue }
}
