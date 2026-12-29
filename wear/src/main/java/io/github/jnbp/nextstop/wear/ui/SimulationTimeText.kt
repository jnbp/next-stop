package io.github.jnbp.nextstop.wear.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.wear.compose.foundation.CurvedTextStyle
import androidx.wear.compose.material3.TimeText
import androidx.wear.compose.material3.timeTextCurvedText
import androidx.wear.compose.material3.timeTextSeparator
import io.github.jnbp.nextstop.wear.R
import io.github.jnbp.nextstop.wear.data.WatchStore

/**
 * rv116: the clock at the top of the watch, with "Simulation" beside it while the trip of the
 * phone is its simulated live trip (developer options, TripSnapshot.simulated), so it is never
 * taken for a real one; the plain clock otherwise. Chosen as the calmest mark: the curved line
 * of the clock is on every page of the trip and takes no room of its own; the alternatives were
 * a line on each trip page (it would push the big value) or a coloured ring (louder than delays).
 */
@Composable
internal fun SimulationTimeText() {
    val trip by WatchStore.trip.collectAsState()
    if (!(trip.active && trip.simulated)) {
        // On a page filled with a light colour (see Look.timeInk) the time is dark, without a ground of its own.
        val ink = Look.timeInk
        if (ink == null) {
            TimeText()
        } else {
            TimeText(backgroundColor = Color.Transparent) { time -> timeTextCurvedText(time, CurvedTextStyle(color = ink)) }
        }
        return
    }
    val label = stringResource(R.string.rv116_sim_label)
    TimeText { time ->
        timeTextCurvedText(label)
        timeTextSeparator()
        timeTextCurvedText(time)
    }
}
