package io.github.jnbp.nextstop.ui.companion

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.ProgressChoice
import io.github.jnbp.nextstop.data.ProgressKind
import io.github.jnbp.nextstop.data.TripProgressPin
import io.github.jnbp.nextstop.data.plainStopName
import io.github.jnbp.nextstop.data.progressChoices
import io.github.jnbp.nextstop.ui.Glyph
import io.github.jnbp.nextstop.ui.TripState
import io.github.jnbp.nextstop.ui.UiTags
import io.github.jnbp.nextstop.ui.badgeLine
import io.github.jnbp.nextstop.ui.clock
import io.github.jnbp.nextstop.ui.currentRideState
import java.time.OffsetDateTime

/*
 * rv81: "Wo bin ich?" of the live trip (in its ⋯): the traveller says where they are when the
 * detection is wrong ("Schon eingestiegen: RE1", "Ich bin noch nicht eingestiegen",
 * "Ich bin ausgestiegen"); "Wieder automatisch" hands back to the detection. Each choice names
 * the ride it is about (line, stop, time). The sheet of the ⋯ of the bar, as its other entries.
 */

/** The sheet of "Wo bin ich?" for the followed trip; closes on a choice ([onDismiss]). */
@Composable
internal fun TripProgressSheet(onDismiss: () -> Unit) {
    val journey by TripState.journey.collectAsState()
    val pin by TripProgressPin.pin.collectAsState()
    val followed = journey ?: return
    val now = OffsetDateTime.now()
    val state = currentRideState(followed, now)
    val entries = buildList {
        for (choice in progressChoices(followed, state)) {
            val leg = followed.legs[choice.legIndex]
            add(
                BarSheetEntry(
                    glyph = progressGlyph(choice.kind),
                    title = choiceTitle(choice, leg),
                    text = rideText(leg),
                    tag = UiTags.TRIP_PROGRESS_CHOICE,
                ) { TripProgressPin.set(followed, choice.legIndex, choice.kind) },
            )
        }
        if (pin?.journeyId == followed.id) {
            add(BarSheetEntry(Glyph.Refresh, stringResource(R.string.rv81_unpin), stringResource(R.string.rv81_pinned), tag = UiTags.TRIP_PROGRESS_UNPIN) { TripProgressPin.clear() })
        }
    }
    BarSheet(title = stringResource(R.string.rv81_where_am_i), entries = entries, onDismiss = onDismiss)
}

@Composable
private fun choiceTitle(choice: ProgressChoice, leg: Leg): String = when (choice.kind) {
    ProgressKind.OnBoard -> stringResource(R.string.rv81_on_board_line, badgeLine(leg.line) ?: leg.line ?: leg.product)
    ProgressKind.NotBoarded -> stringResource(R.string.rv81_not_boarded)
    ProgressKind.GotOff -> stringResource(R.string.rv81_got_off)
}

/** "RE1 · Hafen 10:12 → Mitte 10:16": which ride a choice is about. */
private fun rideText(leg: Leg): String =
    "${badgeLine(leg.line) ?: leg.line ?: leg.product} · ${leg.from.plainStopName()} ${leg.departure.clock()} → ${leg.to.plainStopName()} ${leg.arrival.clock()}"

/** True while the traveller's own word holds for [journey] (the ⋯ entry says so). */
internal fun pinnedFor(journey: Journey?): Boolean = journey != null && TripProgressPin.pin.value?.journeyId == journey.id

/**
 * rv99: the icon of a choice of "Wo bin ich?", one of its own for each, so the rows tell apart at a
 * glance: on board the ride, still at the station (not boarded yet), got off (the ride is over).
 */
internal fun progressGlyph(kind: ProgressKind): Glyph = when (kind) {
    ProgressKind.OnBoard -> Glyph.Transfer
    ProgressKind.NotBoarded -> Glyph.Station
    ProgressKind.GotOff -> Glyph.Flag
}
