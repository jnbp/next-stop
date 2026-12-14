package io.github.jnbp.nextstop.ui

import android.content.Context
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.ui.theme.AppColors
import io.github.jnbp.nextstop.data.AppPrefs
import io.github.jnbp.nextstop.data.StartOnOpen
import io.github.jnbp.nextstop.data.Stop
import io.github.jnbp.nextstop.data.FarStartOffer
import io.github.jnbp.nextstop.data.startHint
import io.github.jnbp.nextstop.data.startHintDue
import io.github.jnbp.nextstop.data.stopChipFollows
import io.github.jnbp.nextstop.data.groundDistance
import io.github.jnbp.nextstop.data.resetStartOnOpen
import io.github.jnbp.nextstop.data.shortStopName
import kotlinx.coroutines.delay

/*
 * "Startort beim Öffnen" (rv71): a start the user fixed in "Von" (a place, or a stop picked by
 * hand) used to stay even when the app was opened again hours later somewhere else. Opening
 * the app now decides by the setting (see StartOnOpen, resetStartOnOpen) whether "Von" goes
 * back to the own position; then a quiet line says so, with "Rückgängig". A start kept far
 * away offers the stop the user is at, or the own location, instead (see startHint, rv136). The state lives here, so the
 * root passes only what it knows and the start page reads it without new parameters.
 */

/** The settings "Startort beim Öffnen" and its hint while the app runs (stored in AppPrefs). */
object StartOnOpenSetting {
    private var mode: MutableState<StartOnOpen>? = null
    private var hint: MutableState<Boolean>? = null

    private fun mode(context: Context) = mode ?: mutableStateOf(AppPrefs(context).startOnOpen).also { mode = it }
    private fun hint(context: Context) = hint ?: mutableStateOf(AppPrefs(context).startFarHint).also { hint = it }

    fun value(context: Context): StartOnOpen = mode(context).value
    fun hintOn(context: Context): Boolean = hint(context).value

    fun update(context: Context, value: StartOnOpen) {
        AppPrefs(context).startOnOpen = value
        mode(context).value = value
    }

    fun updateHint(context: Context, value: Boolean) {
        AppPrefs(context).startFarHint = value
        hint(context).value = value
    }
}

/** A line under "Von" on the start page: the start went back to the own position, or a far start could. */
sealed class StartNotice {
    /** "Start wieder dein Standort" with "Rückgängig" ([undo]). */
    class Reset(val undo: () -> Unit) : StartNotice()

    /**
     * rv136: "Start: [stop · 120 m] [Mein Standort] ✕": the [stop] the user is at (null: none
     * near) by [takeStop], the own location by [takeHere]; one tap sets it (see takeStartChip).
     */
    class Far(val stop: Stop?, val takeStop: () -> Unit, val takeHere: () -> Unit) : StartNotice()
}

/** rv136: the two chips of the hint under "Von". */
enum class StartChip { Stop, Here }

/** rv136: a tap on a [chip] of the hint [notice]: the hint goes and the start is set at once (no second "Nehmen"). */
fun takeStartChip(notice: StartNotice.Far, chip: StartChip) {
    if (StartOpen.notice.value === notice) StartOpen.notice.value = null
    when (chip) {
        StartChip.Stop -> notice.takeStop()
        StartChip.Here -> notice.takeHere()
    }
}

/** What the start page shows of the start beyond its name. */
object StartOpen {
    /** The line under "Von"; null: none. */
    val notice = mutableStateOf<StartNotice?>(null)

    /** The line over "Von": "Mein Standort" while it follows the own position, "Statt deines Standorts" on the fallback point (rv89). */
    val label = mutableStateOf(io.github.jnbp.nextstop.data.FromLabel.From)

    // Where and which start was fixed last, and when the app went to the background (elapsed clock).
    internal var fixedKey: String? = null
    internal var fixedAt: Pair<Double, Double>? = null
    internal var stoppedAt: Long? = null

    // Opened again, with the position of the device then (elapsed clock, last known position):
    // the walk elsewhere is judged once a new position comes in (see StartOnOpenWatch).
    internal var awaitFix: Pair<Long, Pair<Double, Double>?>? = null

    // The far-start hint is offered once per fixed start and place (rv136: again for the same
    // start once the user is far from where it came last, see startHintDue).
    internal var hintedKey: String? = null
    internal var hintedAt: Pair<Double, Double>? = null

    // rv136 review: the hint of the start [hintedKey] was closed with "✕" since the app came to the front.
    internal var hintClosed = false

    /** rv136 review: "✕" on the hint: the hint goes and stays away for this start until the app is opened again. */
    fun closeHint() {
        notice.value = null
        hintClosed = true
    }
}

/**
 * Watches the app being opened again for "Startort beim Öffnen". [fixed]: the start the user
 * fixed (null: "Von" follows the own position, as [label] says over it); [own] the
 * position of the device; [nearest] the nearest stop with its distance; [busy] a trip running or
 * planned near. [reset] puts "Von" back to the own position and returns how to undo that.
 * [start] (rv136) makes a stop the start, or with null "Mein Standort" (the current-location
 * start that follows fresh positions, not a frozen point).
 */
@Composable
fun StartOnOpenWatch(
    fixed: Stop?,
    own: Pair<Double, Double>?,
    nearest: Stop?,
    busy: Boolean,
    label: io.github.jnbp.nextstop.data.FromLabel,
    reset: () -> (() -> Unit),
    start: (Stop?) -> Unit = {},
) {
    val context = LocalContext.current
    StartOpen.label.value = label
    val key = fixed?.let { it.id + "|" + it.name }
    // A newly fixed start remembers where the user was then; any notice of the one before goes.
    LaunchedEffect(key) {
        if (key != StartOpen.fixedKey) {
            StartOpen.fixedKey = key
            StartOpen.fixedAt = own
            if (key != null) (StartOpen.notice.value as? StartNotice.Far)?.let { StartOpen.notice.value = null }
        }
    }
    val now = rememberUpdatedState(StartState(fixed, own, nearest, busy, reset))
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> StartOpen.stoppedAt = SystemClock.elapsedRealtime()
                Lifecycle.Event.ON_START -> {
                    StartOpen.hintClosed = false
                    opened(context, now.value)
                }
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    // On opening, the position is the one from before the app went away (no location in the
    // background): "300 m elsewhere" is judged by the first new position after opening.
    LaunchedEffect(own) {
        val wait = StartOpen.awaitFix ?: return@LaunchedEffect
        if (SystemClock.elapsedRealtime() - wait.first > FIX_WAIT_MILLIS) {
            StartOpen.awaitFix = null
            return@LaunchedEffect
        }
        val here = own ?: return@LaunchedEffect
        if (here == wait.second) return@LaunchedEffect
        StartOpen.awaitFix = null
        val at = StartOpen.fixedAt ?: return@LaunchedEffect
        val state = now.value
        if (resetStartOnOpen(StartOnOpenSetting.value(context), state.fixed != null, 0L, groundDistance(at, here), state.busy)) resetStart(state)
    }
    // The far-start hint, once per fixed start and place, while it stays far away (see startHint, startHintDue).
    val starter = rememberUpdatedState(start)
    LaunchedEffect(key, own, nearest?.id, busy) {
        // rv136 review: a hint still shown goes once a trip runs, results open or a planned trip is near.
        if (busy) (StartOpen.notice.value as? StartNotice.Far)?.let { StartOpen.notice.value = null }
        val at = fixed?.position ?: return@LaunchedEffect
        val here = own ?: return@LaunchedEffect
        if (busy || StartOpen.notice.value != null) return@LaunchedEffect
        val offer = startHint(StartOnOpenSetting.hintOn(context), fixed = true, startMeters = groundDistance(at, here), nearestMeters = nearest?.distanceMeters?.toDouble())
        if (offer == FarStartOffer.None) return@LaunchedEffect
        if (!startHintDue(key == StartOpen.hintedKey, StartOpen.hintedAt?.let { groundDistance(it, here) }, StartOpen.hintClosed)) return@LaunchedEffect
        if (key != StartOpen.hintedKey) StartOpen.hintClosed = false
        StartOpen.hintedKey = key
        StartOpen.hintedAt = here
        val stop = nearest?.takeIf { offer == FarStartOffer.StopAndHere }
        StartOpen.notice.value = StartNotice.Far(
            stop = stop,
            takeStop = {
                val nearestNow = now.value.nearest?.id
                if (stop != null && stopChipFollows(StartFromSetting.value(context), stop.id, nearestNow)) reset() else stop?.let { starter.value(it) }
            },
            takeHere = { starter.value(null) },
        )
    }
}

/**
 * The current-location start ("Mein Standort", id [CURRENT_LOCATION_ID]) at [position]: the one
 * routing already knows; a fresh fix moves it along (see startFromPosition in AppRoot), so it is
 * no frozen point posing as an address.
 */
fun currentLocationStop(name: String, position: Pair<Double, Double>): Stop = Stop(
    id = CURRENT_LOCATION_ID,
    name = name,
    latitude = position.first,
    longitude = position.second,
    distanceMeters = null,
    kind = io.github.jnbp.nextstop.data.PlaceKind.Address,
)

private class StartState(val fixed: Stop?, val own: Pair<Double, Double>?, val nearest: Stop?, val busy: Boolean, val reset: () -> (() -> Unit))

private fun opened(context: Context, state: StartState) {
    val stopped = StartOpen.stoppedAt ?: return
    StartOpen.stoppedAt = null
    val opened = SystemClock.elapsedRealtime()
    val away = opened - stopped
    // The time away decides now; the walk elsewhere once a new position comes in (see StartOnOpenWatch).
    if (!resetStartOnOpen(StartOnOpenSetting.value(context), state.fixed != null, away, null, state.busy)) {
        StartOpen.awaitFix = if (state.fixed != null && StartOpen.fixedAt != null) opened to state.own else null
        return
    }
    StartOpen.awaitFix = null
    resetStart(state)
}

private fun resetStart(state: StartState) {
    val undo = state.reset()
    StartOpen.fixedKey = null
    StartOpen.notice.value = StartNotice.Reset {
        StartOpen.notice.value = null
        undo()
    }
}

/** How long after opening a new position may still put a start fixed elsewhere back. */
private const val FIX_WAIT_MILLIS = 60_000L

/** How long the line "Start wieder dein Standort" stays. */
private const val NOTICE_MILLIS = 12_000L

/** The quiet line under "Von" (see StartNotice); nothing without one. */
@Composable
fun StartNoticeLine(modifier: Modifier = Modifier) {
    val notice by StartOpen.notice
    SettingReveal(visible = notice != null, modifier = modifier) {
        val shown = notice ?: return@SettingReveal
        LaunchedEffect(shown) {
            if (shown is StartNotice.Reset) {
                delay(NOTICE_MILLIS)
                if (StartOpen.notice.value === shown) StartOpen.notice.value = null
            }
        }
        GlassSurface(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
            if (shown is StartNotice.Far) {
                StartHintRow(shown)
                return@GlassSurface
            }
            Row(
                modifier = Modifier
                    .defaultMinSize(minHeight = 44.dp)
                    .padding(start = 14.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GlyphIcon(Glyph.Locate, color = AppColors.Blue, size = 16.dp)
                Text(
                    text = stringResource(R.string.rv71_start_reset),
                    color = AppColors.Ink,
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    // rv99: three lines, so a long stop name and the question are read whole.
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(vertical = 6.dp),
                )
                Text(
                    text = stringResource(R.string.rv71_start_undo),
                    color = AppColors.Blue,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { (shown as? StartNotice.Reset)?.undo() }
                        .testTag(UiTags.START_NOTICE_ACTION)
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                )
            }
        }
    }
}

/*
 * rv136 (the owner, design C): the hint offers the stop the user is at and, new, the exact own
 * location, in about the room of the old line "Du bist jetzt am … Als Start nehmen? Nehmen ✕":
 * "Start:" with two chips, then "✕". One tap on a chip sets the start and the line goes. Where
 * the room is short (large fonts, a long stop name) the chips wrap to a second line and the
 * stop's name ends in "…"; "✕" always keeps its place. Each chip is one button for TalkBack
 * with a clear label. Alternatives: the old sentence with a second action word (longer, two
 * taps were asked for less), a menu behind "Nehmen" (one tap more).
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun StartHintRow(shown: StartNotice.Far) {
    Row(
        modifier = Modifier
            .defaultMinSize(minHeight = 44.dp)
            .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.rv136_start_hint_lead),
            color = AppColors.Muted,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            maxLines = 1,
        )
        FlowRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            shown.stop?.let { stop ->
                val name = stop.name.shortStopName()
                StartHintChip(
                    name = name,
                    meters = stop.distanceMeters?.let { formatDistance(it) },
                    description = stringResource(R.string.rv136_start_take_stop, name),
                    tag = UiTags.START_HINT_STOP,
                    onClick = { takeStartChip(shown, StartChip.Stop) },
                ) { PlaceSymbols(stop.copy(kind = io.github.jnbp.nextstop.data.PlaceKind.Stop), size = 18.dp) }
            }
            StartHintChip(
                name = stringResource(R.string.my_location),
                meters = null,
                description = stringResource(R.string.rv136_start_take_here),
                tag = UiTags.START_HINT_HERE,
                onClick = { takeStartChip(shown, StartChip.Here) },
            ) { GlyphIcon(Glyph.Locate, color = AppColors.Blue, size = 16.dp) }
        }
        // The hint can be put away without taking either.
        RoundButton(
            glyph = Glyph.Close,
            description = stringResource(R.string.rv71_start_dismiss),
            onClick = { StartOpen.closeHint() },
            size = 36.dp,
            modifier = Modifier.testTag(UiTags.START_HINT_CLOSE),
        )
    }
}

/** rv136: a chip of the hint: its sign, the name (ends in "…" where short of room) and a quiet distance; one button for TalkBack ([description]). */
@Composable
private fun StartHintChip(name: String, meters: String?, description: String, tag: String, onClick: () -> Unit, sign: @Composable () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(AppColors.Chip)
            .clickable(role = Role.Button, onClick = onClick)
            .testTag(tag)
            .clearAndSetSemantics { contentDescription = description }
            .defaultMinSize(minHeight = 40.dp)
            .padding(start = 8.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        sign()
        Text(
            text = name,
            color = AppColors.Ink,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (meters != null) {
            Text(text = "· $meters", color = AppColors.Muted, fontSize = 12.sp, maxLines = 1, softWrap = false)
        }
    }
}

/** "Startort beim Öffnen": Klug zurücksetzen, Immer mein Standort, Letzten behalten. */
@Composable
internal fun StartOnOpenRow(shape: Shape) {
    val context = LocalContext.current
    val choice = StartOnOpenSetting.value(context)
    val labels = listOf(
        stringResource(R.string.rv71_start_open_smart),
        stringResource(R.string.rv71_start_open_own),
        stringResource(R.string.rv71_start_open_keep),
    )
    val pick = { index: Int -> StartOnOpenSetting.update(context, StartOnOpen.entries[index]) }
    SettingsRow(
        shape = shape,
        title = stringResource(R.string.rv71_start_open_title),
        text = stringResource(R.string.rv71_start_open_text),
    ) {
        SegmentedToggle(labels = labels, selected = choice.ordinal, onSelect = pick, minHeight = 40.dp, ground = AppColors.Chip, twoLines = true)
    }
}

/** The switch of the hint "Du bist jetzt am … Als Start nehmen?". */
@Composable
internal fun StartFarHintRow(shape: Shape) {
    val context = LocalContext.current
    SwitchRow(
        shape = shape,
        title = stringResource(R.string.rv71_start_far_title),
        text = stringResource(R.string.rv71_start_far_text),
        checked = StartOnOpenSetting.hintOn(context),
        onChange = { StartOnOpenSetting.updateHint(context, it) },
    )
}

/** A planned trip leaving within this many minutes (or under way) counts as near. */
private const val PLANNED_NEAR_MINUTES = 120L

/**
 * True when "Von" must not go back by itself: a trip is followed ([tripRunning]), results of a
 * search are open ([resultsOpen]), or a planned trip leaves soon or is under way.
 */
fun startBusy(tripRunning: Boolean, resultsOpen: Boolean): Boolean {
    if (tripRunning || resultsOpen) return true
    val now = java.time.OffsetDateTime.now()
    return io.github.jnbp.nextstop.data.PlannedTrips.trips.value.any { trip ->
        trip.leaveAt.isBefore(now.plusMinutes(PLANNED_NEAR_MINUTES)) && trip.journey.arrival.isAfter(now)
    }
}

/**
 * The small line over the start's name in "Von": "Von"; the sign and "Mein Standort" while it
 * follows the user; "Statt deines Standorts" while it stands at the fallback point (rv89).
 */
@Composable
internal fun FromCaption(label: io.github.jnbp.nextstop.data.FromLabel) {
    val own = label == io.github.jnbp.nextstop.data.FromLabel.MyLocation
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        if (own) GlyphIcon(Glyph.Locate, color = AppColors.Muted, size = 11.dp)
        Text(
            text = stringResource(
                when (label) {
                    io.github.jnbp.nextstop.data.FromLabel.MyLocation -> R.string.my_location
                    io.github.jnbp.nextstop.data.FromLabel.StandIn -> R.string.rv89_from_stand_in
                    io.github.jnbp.nextstop.data.FromLabel.From -> R.string.from_short
                },
            ),
            color = AppColors.Muted,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
