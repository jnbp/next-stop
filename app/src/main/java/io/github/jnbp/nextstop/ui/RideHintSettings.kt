package io.github.jnbp.nextstop.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.RideHintChoice
import io.github.jnbp.nextstop.data.UxPrefs

/** rv179: "Hinweise zur Fahrt" as the app draws it now; changes are stored as well. */
object RideHintSetting {
    var choice by mutableStateOf(RideHintChoice())
        private set
    private var loaded = false

    /** Reads the stored choice once per process; cheap to call again. */
    fun load(context: Context) {
        if (loaded) return
        loaded = true
        choice = UxPrefs(context).rideHints
    }

    fun update(context: Context, value: RideHintChoice) {
        load(context)
        choice = value
        UxPrefs(context).rideHints = value
    }
}

/** rv179: the settings "Hinweise zur Fahrt": occupancy, bicycles and step-free, each a switch. */
@Composable
internal fun RideHintSettings() {
    val context = LocalContext.current
    RideHintSetting.load(context)
    val choice = RideHintSetting.choice
    SettingsGroup(label = stringResource(R.string.rv179_ride_hints_title)) {
        SwitchRow(
            shape = groupShape(0, 2),
            title = stringResource(R.string.rv179_ride_hint_occupancy),
            text = stringResource(R.string.rv179_ride_hint_occupancy_text),
            checked = choice.occupancy,
            onChange = { RideHintSetting.update(context, choice.copy(occupancy = it)) },
        )
        SwitchRow(
            shape = groupShape(1, 2),
            title = stringResource(R.string.rv179_ride_hint_bikes),
            text = stringResource(R.string.rv179_ride_hint_bikes_text),
            checked = choice.bikes,
            onChange = { RideHintSetting.update(context, choice.copy(bikes = it)) },
        )
        SwitchRow(
            shape = groupShape(2, 2),
            title = stringResource(R.string.rv179_ride_hint_step_free),
            text = stringResource(R.string.rv179_ride_hint_step_free_text),
            checked = choice.stepFree,
            onChange = { RideHintSetting.update(context, choice.copy(stepFree = it)) },
        )
    }
}
