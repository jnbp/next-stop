package io.github.jnbp.nextstop.ui

import android.content.Context
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import io.github.jnbp.nextstop.data.AppPrefs

/**
 * The setting "Haltestelle beim Öffnen vorauswählen" while the app runs: whether the stop the
 * app selects by itself (the nearest one) is also marked on the map, with its ring and its card
 * (see [stopMarkedAfterSelect]). Stored in [AppPrefs.preselectStop], on by default as before.
 */
object PreselectStopSetting {
    private var state: MutableState<Boolean>? = null

    private fun state(context: Context): MutableState<Boolean> =
        state ?: mutableStateOf(AppPrefs(context).preselectStop).also { state = it }

    fun on(context: Context): Boolean = state(context).value

    fun update(context: Context, value: Boolean) {
        AppPrefs(context).preselectStop = value
        state(context).value = value
    }
}
