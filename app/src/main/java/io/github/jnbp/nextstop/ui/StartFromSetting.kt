package io.github.jnbp.nextstop.ui

import android.content.Context
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import io.github.jnbp.nextstop.data.AppPrefs
import io.github.jnbp.nextstop.data.StartFrom

/**
 * The setting "Start „Von“ beim App-Start" while the app runs: what the field "Von" holds when
 * the app starts (see startFromNow). Stored in [AppPrefs.startFrom], the nearest stop by default.
 */
object StartFromSetting {
    private var state: MutableState<StartFrom>? = null

    private fun state(context: Context): MutableState<StartFrom> =
        state ?: mutableStateOf(AppPrefs(context).startFrom).also { state = it }

    fun value(context: Context): StartFrom = state(context).value

    fun update(context: Context, value: StartFrom) {
        AppPrefs(context).startFrom = value
        state(context).value = value
    }
}
