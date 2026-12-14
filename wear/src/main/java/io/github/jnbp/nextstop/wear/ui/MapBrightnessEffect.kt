package io.github.jnbp.nextstop.wear.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.Window
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import io.github.jnbp.nextstop.wear.data.MapBrightnessController
import io.github.jnbp.nextstop.wear.data.WatchStore
import io.github.jnbp.nextstop.wear.data.mapBrightnessWanted
import java.util.WeakHashMap

/**
 * rv142: "Karte heller anzeigen" on a full-screen map (see MapBrightness.kt). Call it once in the
 * map's page: while the setting is on, the app is in front and the page is not [ambient], the
 * window is brighter; leaving the page, the background and always-on give back its brightness.
 */
@Composable
fun MapBrightnessEffect(ambient: Boolean) {
    val on by WatchStore.mapBrighten.collectAsState()
    val resumed by AppForeground.resumed.collectAsState()
    val view = LocalView.current
    // One controller per window, shared by every map in it (two can be composed during a page change).
    val controller = remember(view) { view.context.findWindow()?.let(::brightnessOf) }
    val holder = remember { Any() }
    LaunchedEffect(controller, on, resumed, ambient) {
        controller?.update(holder, mapBrightnessWanted(on = on, onMap = true, resumed = resumed, ambient = ambient))
    }
    DisposableEffect(controller) {
        onDispose { controller?.release(holder) }
    }
}

// The controllers of the windows (main thread only); a window that goes takes its own with it.
private val controllers = WeakHashMap<Window, MapBrightnessController>()

private fun brightnessOf(window: Window): MapBrightnessController = controllers.getOrPut(window) {
    MapBrightnessController(
        read = { window.attributes.screenBrightness },
        write = { value -> window.attributes = window.attributes.apply { screenBrightness = value } },
    )
}

/** The window of the activity behind [this] context, if there is one. */
private fun Context.findWindow(): Window? {
    var context: Context? = this
    while (context != null) {
        if (context is Activity) return context.window
        context = (context as? ContextWrapper)?.baseContext
    }
    return null
}
