package io.github.jnbp.nextstop.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat

/*
 * rv103 (walkthrough of 10.12., 27/28): the full-screen suggestion is a dialog window of its own.
 * Its status bar kept the dialog's defaults: light icons, faint on the light ground, and the dim
 * of a dialog behind them, so the bar looked greyed out. The page under it set its bars by its
 * ground (see MainActivity.followBars); a full-screen dialog now does the same, with no dim.
 */

/** True where the icons of the system bars over [ground] are drawn dark (a light ground). */
fun darkBarIconsOver(ground: Color): Boolean = ground.luminance() > 0.5f

/** Inside a full-screen Dialog: the system bars' icons as on a page of [ground], and no dim behind it. */
@Composable
fun DialogBarsLike(ground: Color) {
    val view = LocalView.current
    val window = (view.parent as? DialogWindowProvider)?.window ?: return
    val dark = darkBarIconsOver(ground)
    SideEffect {
        window.setDimAmount(0f)
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = dark
            isAppearanceLightNavigationBars = dark
        }
    }
}
