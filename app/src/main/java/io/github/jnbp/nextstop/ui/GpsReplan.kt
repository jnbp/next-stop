package io.github.jnbp.nextstop.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.AppPrefs
import io.github.jnbp.nextstop.data.DiagLog
import io.github.jnbp.nextstop.data.GpsReplanGate
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.RideStage
import io.github.jnbp.nextstop.data.RideState
import io.github.jnbp.nextstop.data.byRide
import io.github.jnbp.nextstop.data.gpsReplanFrom
import io.github.jnbp.nextstop.data.plainStopName
import io.github.jnbp.nextstop.data.plausible
import io.github.jnbp.nextstop.data.shown
import io.github.jnbp.nextstop.ui.companion.OtherWaysList
import io.github.jnbp.nextstop.ui.companion.OtherWaysNote
import io.github.jnbp.nextstop.ui.companion.OtherWaysPart
import io.github.jnbp.nextstop.ui.companion.OtherWaysSearch
import io.github.jnbp.nextstop.ui.theme.AppColors
import java.time.OffsetDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext

/*
 * r65: "Anschluss neu berechnen (ab ca. 17:06 laut GPS)". On board before a change, when the
 * own GPS arrival there is 2 minutes or more later than shown (or the change breaks by it
 * alone), the live trip offers to search the ways on from that change at the GPS arrival, with
 * the machinery of "Andere Wege ab Umstieg" (#164, OtherWaysSearch): the ways show at the
 * change, as from Plan B / "Ändern", and nothing is switched until one is taken. With the
 * setting "Anschluss automatisch nach GPS-Ankunft prüfen" the trip service checks once by
 * itself (GpsReplanCheck) and says so in a quiet line of the trip's notification.
 */

/** The offer: the change after the ride on board (of the shown journey) and the own arrival there. */
data class GpsReplanAt(val change: TripChange, val from: OffsetDateTime)

/**
 * The offer of [gpsReplanFrom] for the ride state [state] of the journey with the plausible
 * times [plain] at [now]; [shown] is that journey as the trip shows it (see [RideState.shown]).
 * Whether the change works is judged by the own arrival ([RideState.time], as the reminders
 * have it) against the shown one. Null without a change right after the ride on board.
 */
fun gpsReplanAt(plain: Journey, state: RideState, shown: Journey, now: OffsetDateTime): GpsReplanAt? {
    if (state.stage != RideStage.OnBoard || !state.byPosition) return null
    val keep = state.legIndex + 1
    val byOwn = journeyChanges(plain.byRide(state, now)).firstOrNull { it.keepLegs == keep } ?: return null
    val byShown = journeyChanges(shown).firstOrNull { it.keepLegs == keep } ?: return null
    val from = gpsReplanFrom(state, changeAfter = true, changeWorksByOwn = byOwn.time.possible, changeWorksByProvider = byShown.time.possible)
        ?: return null
    return GpsReplanAt(byShown, from)
}

/** What the notification of the trip says of an automatic check (see [GpsReplanCheck]). */
data class GpsReplanNote(val journeyId: String, val keepLegs: Int, val from: OffsetDateTime)

/**
 * The automatic check ("Anschluss automatisch nach GPS-Ankunft prüfen"): called by the trip
 * service after each refresh of the followed trip, so only during an active live trip (the
 * battery rule). Searches once per change as the offer appears ([GpsReplanGate]: again only
 * after 2 minutes and a GPS arrival 2 minutes later still), never with the battery saver at
 * Extreme; switches nothing.
 */
object GpsReplanCheck {
    private const val TAG = "GpsReplanCheck"
    private val gate = GpsReplanGate()

    /** The offer the notification names quietly; null without one or with the setting off. */
    val note = MutableStateFlow<GpsReplanNote?>(null)

    suspend fun check(context: Context, followed: Journey) {
        if (!AppPrefs(context).gpsReplanAuto) {
            note.value = null
            return
        }
        val now = OffsetDateTime.now()
        val state = currentRideState(followed, now)
        val plain = followed.plausible()
        val shown = plain.byRide(state.shown(), now)
        val offer = gpsReplanAt(plain, state, shown, now)
        if (offer == null) {
            note.value = null
            return
        }
        // Never at Extreme, and then the notification says nothing of a check either.
        if (BatterySaver.extreme) {
            note.value = null
            return
        }
        val key = "${followed.id}|${offer.change.keepLegs}"
        note.value = GpsReplanNote(followed.id, offer.change.keepLegs, offer.from)
        if (!gate.take(key, offer.from, System.currentTimeMillis())) return
        DiagLog.i(TAG) { "ways on searched from the GPS arrival at a change" }
        withContext(Dispatchers.Main) { OtherWaysSearch.searchFrom(context, shown, offer.change, offer.from) }
    }

    /** Forgets the checks made (the trip ended). */
    fun clear() {
        gate.clear()
        note.value = null
    }
}

/** The quiet line of the trip's notification for an automatic check of [journey]; null without one. */
fun gpsReplanHint(context: Context, journey: Journey): String? {
    val note = GpsReplanCheck.note.value?.takeIf { it.journeyId == journey.id } ?: return null
    return context.getString(R.string.r65_replan_gps_checked, note.from.clock())
}

/** What a tap on the offer starts, in every view: the search of the ways on from the GPS arrival of [offer]. */
internal fun startGpsReplan(context: Context, journey: Journey, offer: GpsReplanAt) {
    OtherWaysSearch.searchFrom(context, journey, offer.change, offer.from)
}

/**
 * The offer in the classic view ("Klassisch"), whose changes have no "Andere Wege": the same
 * card, and below it, once searched, the ways found from the GPS arrival as the same list the
 * new views show at the change ("Vorschau", "Übernehmen"), folding in softly.
 */
@Composable
internal fun ClassicGpsReplan(offer: GpsReplanAt, journey: Journey, now: OffsetDateTime, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        GpsReplanCard(offer) { startGpsReplan(context, journey, offer) }
        OtherWaysPart(journey = journey, change = offer.change, now = now, onTake = null) { view ->
            MapFold(open = view.on) {
                Column(modifier = Modifier.softSize().then(view.trackView), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OtherWaysList(view)
                    OtherWaysNote(view)
                }
            }
        }
    }
}

/** The offer in the live trip: a calm row, one tap searches the ways on from the GPS arrival. */
@Composable
internal fun GpsReplanCard(offer: GpsReplanAt, onTap: () -> Unit) {
    val title = stringResource(R.string.r65_replan_gps, offer.from.clock())
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(AppColors.CalmContainer)
            .clickable(role = Role.Button, onClick = onTap)
            .testTag(UiTags.REPLAN_FROM_GPS)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        GlyphIcon(Glyph.Route, color = AppColors.CalmInk, size = 18.dp)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = title, color = AppColors.CalmInk, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            Text(
                text = stringResource(R.string.r65_replan_gps_text, offer.change.stop.name.plainStopName()),
                color = AppColors.CalmInk.copy(alpha = 0.8f),
                fontSize = 12.sp,
            )
        }
    }
}

/** "Anschluss automatisch nach GPS-Ankunft prüfen" as a row of the settings (off by default). */
@Composable
internal fun GpsReplanAutoRow(shape: Shape) {
    val context = LocalContext.current
    val prefs = remember(context) { AppPrefs(context) }
    var on by remember { mutableStateOf(prefs.gpsReplanAuto) }
    Box(modifier = Modifier.testTag(UiTags.REPLAN_GPS_AUTO)) {
        SwitchRow(
            shape = shape,
            title = stringResource(R.string.r65_replan_auto_title),
            text = stringResource(R.string.r65_replan_auto_text),
            checked = on,
            onChange = { value ->
                on = value
                prefs.gpsReplanAuto = value
                if (!value) GpsReplanCheck.note.value = null
            },
        )
    }
}
