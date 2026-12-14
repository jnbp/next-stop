package io.github.jnbp.nextstop.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos

/** rv98: the screen asked for now, from the setup and the screen "Deine Region" after an update. */
fun wantedAppScreen(): AppScreen = appScreen(SetupState.open, RegionUpgradeState.open)

/**
 * The screen MainActivity shows in place of the window (rv98, #284). Opening the setup or the
 * screen "Deine Region" over the running app took the app out of composition with its map still
 * drawing: the map view was detached while its render thread rendered (SIGSEGV in
 * MapRenderer::render, seen in the UI walkthrough). Now the map rests in the frame the other
 * screen is asked for (MapBackground reads [mapRestsFor]), and the switch follows a frame later.
 */
@Composable
fun rememberShownAppScreen(wanted: AppScreen): AppScreen {
    val shown = remember { mutableStateOf(wanted) }
    LaunchedEffect(wanted) {
        // The frame that hid the map is over: its render thread is paused.
        if (screenToShow(shown.value, wanted) != wanted) withFrameNanos { }
        shown.value = wanted
    }
    return screenToShow(shown.value, wanted)
}
