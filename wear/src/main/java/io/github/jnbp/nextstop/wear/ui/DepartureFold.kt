package io.github.jnbp.nextstop.wear.ui

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.wear.compose.material3.ButtonColors
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CompactButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.Text
import io.github.jnbp.nextstop.wear.R
import io.github.jnbp.nextstop.wear.data.Departure
import io.github.jnbp.nextstop.wear.data.inkOnArgb
import io.github.jnbp.nextstop.wear.data.keptRow
import io.github.jnbp.nextstop.wear.data.lineArgb
import io.github.jnbp.nextstop.wear.data.lineToneArgb
import io.github.jnbp.nextstop.wear.data.sevLineOf
import io.github.jnbp.nextstop.wear.data.toggledRow

/*
 * A departure that unfolds in place (r33wear, "Uhr: Abfahrt antippen", variant B): a tap on its
 * capsule opens two actions inside it, "Abfahrtsposition" (where exactly it leaves, on a map) and
 * "Linienverlauf" (the stops of its run); another tap, or a tap on another row, folds it again.
 */

/**
 * Which row of a list is unfolded: one at a time, by its key. It folds when its row leaves the
 * list ([keys]) and in always-on mode ([ambient]), and stays folded after it.
 */
class FoldedRows internal constructor() {
    var open by mutableStateOf<String?>(null)
        private set

    /** A tap on the row [key]: it opens, or closes when it was open; another open row closes. */
    fun toggle(key: String) {
        open = toggledRow(open, key)
    }

    internal fun keep(shown: String?) {
        if (open != shown) open = shown
    }
}

/** The unfolded row of a list whose rows are [keys] now; a new one for each [scope] (another stop). */
@Composable
fun rememberFoldedRows(scope: Any?, keys: Collection<String>, ambient: Boolean): FoldedRows {
    val rows = remember(scope) { FoldedRows() }
    val shown = keptRow(rows.open, keys, ambient)
    SideEffect { rows.keep(shown) }
    return rows
}

/**
 * The actions of an unfolded departure: "Abfahrtsposition" first, in the accent with a map pin;
 * "Linienverlauf" below in a darker tone of the line's colour, only where the run is known
 * ([onCourse] null without its handle).
 */
@Composable
fun ColumnScope.DepartureFoldActions(departure: Departure, onPosition: () -> Unit, onCourse: (() -> Unit)?) {
    if (Look.expressive) {
        ExpressiveFoldActions(departure, onPosition, onCourse)
        return
    }
    FoldActionButton(R.string.r33wear_departure_position, R.drawable.ic_place, brandButtonColors(), onPosition)
    if (onCourse != null) {
        // On a grey capsule (a cancelled run, a rail replacement) the tonal button of the app.
        val plain = departure.cancelled || sevLineOf(departure.line, departure.product) != null
        val tone = lineToneArgb(lineArgb(departure.line, departure.product, departure.color))
        val ink = Color(inkOnArgb(tone))
        FoldActionButton(
            R.string.r33wear_line_course,
            R.drawable.ic_course,
            if (plain) {
                brandTonalButtonColors()
            } else {
                ButtonDefaults.filledTonalButtonColors(containerColor = Color(tone), contentColor = ink, iconColor = ink)
            },
            onCourse,
        )
    }
}

/**
 * One action inside an unfolded row (a departure, a stop of a line's route): a slim full-width
 * pill with its icon and a one-line label (r36wear: the two-line buttons were too big there).
 */
@Composable
internal fun FoldActionButton(label: Int, icon: Int, colors: ButtonColors, onClick: () -> Unit) {
    val press = rememberWatchPress()
    CompactButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().then(press.modifier),
        interactionSource = press.source,
        colors = colors,
        icon = { Icon(painterResource(icon), contentDescription = null) },
        label = { Text(stringResource(label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
    )
}
