package io.github.jnbp.nextstop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/*
 * rv135 (walkthrough 11.12., 14-plan "Oranienburg", 28-live-trip "Mönchmühle"): the names of the
 * map ran into the icons of the status bar. A soft veil of the map's own ground lies over the
 * map under the bar and fades out just below it, so a label there recedes behind the icons.
 * Drawn over the map only (the pages on it are above): the camera, its padding and what it
 * frames stay as they are.
 */

/** How far below the status bar the veil fades out. */
internal val MAP_STATUS_SCRIM_FADE: Dp = 14.dp

/** How strongly the veil covers the map right under the status bar (0 to 1). */
internal const val MAP_STATUS_SCRIM_ALPHA = 0.72f

/** The ground of the veil: that of the map style shown, light or dark (as StatusBarMap.dark says), ARGB. */
internal fun mapStatusScrimArgb(dark: Boolean): Long = if (dark) 0xFF1A1D23 else 0xFFF4F4F1

/** The veil over the top of the map, of the height of the status bar and [MAP_STATUS_SCRIM_FADE]; [dark]: a dark map style. */
@Composable
internal fun MapStatusScrim(dark: Boolean, modifier: Modifier = Modifier) {
    val bar = with(LocalDensity.current) { WindowInsets.statusBars.getTop(this).toDp() }
    if (bar <= 0.dp) return
    val ground = Color(mapStatusScrimArgb(dark))
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(bar + MAP_STATUS_SCRIM_FADE)
            .background(
                Brush.verticalGradient(
                    0f to ground.copy(alpha = MAP_STATUS_SCRIM_ALPHA),
                    0.62f to ground.copy(alpha = MAP_STATUS_SCRIM_ALPHA * 0.75f),
                    1f to ground.copy(alpha = 0f),
                ),
            ),
    )
}
