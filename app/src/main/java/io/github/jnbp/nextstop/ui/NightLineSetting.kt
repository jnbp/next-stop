package io.github.jnbp.nextstop.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.jnbp.nextstop.data.AppPrefs
import io.github.jnbp.nextstop.data.OsmLine
import io.github.jnbp.nextstop.data.shownOsmLines
import java.time.LocalTime

/**
 * The setting "Nachtlinien nur nachts" while the app runs: whether the map leaves out the night
 * lines ("N9") of the stop positions from OpenStreetMap by day (see shownOsmLines). Stored in
 * [AppPrefs.nightLinesOnlyAtNight], off by default: then every line is shown, as before.
 */
object NightLineSetting {
    var nightOnly by mutableStateOf(false)
        private set
    private var loaded = false

    /** Reads the stored setting once per process. */
    fun load(context: Context) {
        if (loaded) return
        loaded = true
        nightOnly = AppPrefs(context).nightLinesOnlyAtNight
    }

    fun update(context: Context, value: Boolean) {
        nightOnly = value
        AppPrefs(context).nightLinesOnlyAtNight = value
    }
}

/** The OSM [lines] of a stop position as the map shows them now (see [NightLineSetting]). */
internal fun mapOsmLines(lines: List<OsmLine>): List<OsmLine> =
    if (!NightLineSetting.nightOnly || lines.isEmpty()) lines else shownOsmLines(lines, true, LocalTime.now().hour)
