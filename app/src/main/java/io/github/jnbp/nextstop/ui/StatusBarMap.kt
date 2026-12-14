package io.github.jnbp.nextstop.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * What lies under the status bar for its icons (see statusBarOnDark): set by AppRoot while a
 * page on the map is shown, read by MainActivity, which gives the bar light icons over a dark
 * map style (Dunkel, Dunkelblau) and dark ones over a light style, whatever the app's own look.
 */
object StatusBarMap {
    /** True while the page shown (or coming) lies on the map. */
    var under by mutableStateOf(false)

    /** True when the style the map shows is dark. */
    var dark by mutableStateOf(false)
}
