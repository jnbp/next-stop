package io.github.jnbp.nextstop.wear.ui

import io.github.jnbp.nextstop.wear.data.placeSubline
import io.github.jnbp.nextstop.wear.data.SyncedPlace
import io.github.jnbp.nextstop.wear.data.fitBand
import io.github.jnbp.nextstop.wear.data.badgeCategory
import io.github.jnbp.nextstop.wear.data.journeyLevel
import io.github.jnbp.nextstop.wear.data.levelArgb
import io.github.jnbp.nextstop.wear.data.BandLeg
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.Layout
import io.github.jnbp.nextstop.wear.data.watchCountdownMinutes
import android.Manifest
import android.app.Activity
import android.app.RemoteInput
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.speech.RecognizerIntent
import android.text.format.DateUtils
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.ScalingLazyListScope
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.Button
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import io.github.jnbp.nextstop.wear.data.badgeLine
import io.github.jnbp.nextstop.wear.data.bandShares
import io.github.jnbp.nextstop.wear.data.lineArgb
import io.github.jnbp.nextstop.wear.data.onLineArgb
import io.github.jnbp.nextstop.wear.data.StopLine
import io.github.jnbp.nextstop.wear.data.boardNotices
import io.github.jnbp.nextstop.wear.data.boardSpan
import io.github.jnbp.nextstop.wear.data.showsAllDepartures
import io.github.jnbp.nextstop.wear.data.uniqueKeys
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CompactButton
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.ScrollIndicator
import androidx.wear.compose.material3.Text
import androidx.wear.input.RemoteInputIntentHelper
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import io.github.jnbp.nextstop.wear.R
import io.github.jnbp.nextstop.wear.data.BvgClient
import io.github.jnbp.nextstop.wear.data.BvgException
import io.github.jnbp.nextstop.wear.data.BvgFailure
import io.github.jnbp.nextstop.wear.data.CachedDepartures
import io.github.jnbp.nextstop.wear.data.LoadFailure
import io.github.jnbp.nextstop.wear.data.ContactUsage
import io.github.jnbp.nextstop.wear.data.DepartureCache
import io.github.jnbp.nextstop.wear.data.Journey
import io.github.jnbp.nextstop.wear.data.LOG_TAG
import io.github.jnbp.nextstop.wear.data.LocalFollow
import io.github.jnbp.nextstop.wear.data.PhoneLink
import io.github.jnbp.nextstop.wear.data.PhoneSetup
import io.github.jnbp.nextstop.wear.data.Departure
import io.github.jnbp.nextstop.wear.data.Place
import io.github.jnbp.nextstop.wear.data.PlaceKind
import io.github.jnbp.nextstop.wear.data.RouteUnavailableException
import io.github.jnbp.nextstop.wear.data.TransitRouter
import io.github.jnbp.nextstop.wear.data.UsualLines
import io.github.jnbp.nextstop.wear.data.TransferComfort
import io.github.jnbp.nextstop.wear.data.SyncedAppointment
import io.github.jnbp.nextstop.wear.data.SyncedContact
import io.github.jnbp.nextstop.wear.data.WatchStore
import io.github.jnbp.nextstop.wear.data.currentPosition
import io.github.jnbp.nextstop.wear.data.hasLocationPermission
import io.github.jnbp.nextstop.wear.data.locationGrants
import io.github.jnbp.nextstop.wear.data.stationLookupSize
import io.github.jnbp.nextstop.wear.data.wholeNearbyStations
import io.github.jnbp.nextstop.wear.data.listedStopName
import io.github.jnbp.nextstop.wear.data.shownPlaceName
import io.github.jnbp.nextstop.wear.data.platformWithoutLine
import io.github.jnbp.nextstop.wear.data.plausibleWatchPlatform
import io.github.jnbp.nextstop.wear.data.watchPlatformAndTrack
import io.github.jnbp.nextstop.wear.data.isBayProduct
import io.github.jnbp.nextstop.wear.tile.TileData

private val client = BvgClient()

private sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data object NoPosition : Load<Nothing>
    data object Failed : Load<Nothing>
    data class Done<T>(val value: T) : Load<T>
}

/**
 * What "Allow location" does: asks for the location permission; once it was refused, the
 * next tap opens the settings of the app instead, where Android no longer shows the dialog.
 * A grant counts up [locationGrants], so screens without a position load again.
 */
@Composable
fun rememberLocationRequest(): LocationRequest {
    val context = LocalContext.current
    var refused by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (hasLocationPermission(context)) locationGrants.value++ else refused = true
    }
    return LocationRequest(refused) {
        if (refused) {
            openAppSettings(context)
        } else {
            launcher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
    }
}

/** See [rememberLocationRequest]; [refused] tells that the button opens the settings now. */
class LocationRequest(val refused: Boolean, val ask: () -> Unit)

private fun openAppSettings(context: Context) {
    try {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    } catch (e: ActivityNotFoundException) {
        // No settings page for apps on this watch: nothing more to offer.
    }
}

/**
 * What a screen shows without a position: without the permission a button to allow it,
 * with it (no fix yet) a retry; and, when the phone could not help either, the state of the
 * connection to the phone.
 */
internal fun ScalingLazyListScope.noPositionItems(
    permitted: Boolean,
    request: LocationRequest,
    phone: PhoneLink,
    onRetry: () -> Unit,
    onReconnect: () -> Unit,
) {
    if (!permitted) {
        item { Note(stringResource(R.string.no_position_permission)) }
        item {
            SmallAction(
                text = stringResource(if (request.refused) R.string.open_settings else R.string.allow_location),
                onClick = request.ask,
                icon = R.drawable.ic_place,
                primary = true,
            )
        }
    } else {
        item { Note(stringResource(R.string.no_position_fix)) }
        item { SmallAction(stringResource(R.string.retry), onClick = onRetry, icon = R.drawable.ic_refresh) }
    }
    phoneNoteItems(phone, synced = true, onReconnect = onReconnect)
}

/**
 * The state of the connection to the phone, when it is not fine: no phone, no Next Stop on
 * it, or (with [synced] false) a connected phone that has not sent anything yet. With a
 * button that opens Next Stop on the phone (or its download page when it is not there),
 * and one that checks again and asks the phone for its places.
 */
fun ScalingLazyListScope.phoneNoteItems(phone: PhoneLink, synced: Boolean, onReconnect: () -> Unit, openButton: Boolean = true) {
    val text = when (phone) {
        PhoneLink.NotConnected -> R.string.phone_not_connected
        PhoneLink.NoApp -> R.string.phone_no_app
        PhoneLink.Connected -> if (synced) return else R.string.phone_waiting
        PhoneLink.Unknown -> return
    }
    item { Note(stringResource(text)) }
    // [openButton] false: the page has the edge button that opens the phone (PhoneEdgeButton, r30wear).
    if (phone != PhoneLink.NotConnected && openButton) {
        item {
            val context = LocalContext.current
            val opened by PhoneSetup.opened.collectAsState()
            SmallAction(
                text = stringResource(
                    when {
                        opened -> R.string.look_at_phone
                        phone == PhoneLink.NoApp -> R.string.install_on_phone
                        else -> R.string.open_on_phone
                    },
                ),
                onClick = { PhoneSetup.open(context, installed = phone == PhoneLink.Connected) },
                icon = R.drawable.ic_phone,
            )
        }
    }
    item {
        SmallAction(stringResource(R.string.reconnect), onClick = onReconnect, icon = R.drawable.ic_refresh)
    }
}

/** Why a load came back without (new) data; each with a short text for the screen. */
internal enum class Problem(val text: Int) {
    NoPosition(R.string.no_position_fix),
    NoNetwork(R.string.problem_no_network),
    BvgUnreachable(R.string.problem_bvg_unreachable),
    BvgBadAnswer(R.string.problem_bvg_bad_answer),
    NoStops(R.string.problem_no_stops),
    Unexpected(R.string.problem_unexpected),
    NoRoute(R.string.problem_no_route),
    NoRoutePhoneAway(R.string.problem_no_route_phone),
    NoDepartures(R.string.problem_no_departures_loaded),
    NoDeparturesPhoneAway(R.string.problem_no_departures_phone),
    ServicesOffline(R.string.r6s2w_services_offline),
    ServicesDown(R.string.r6s2w_services_down),
}

/**
 * The problem to show for [e]. Where neither the phone nor the watch found anything
 * ([RouteUnavailableException]) it says so, for [departures] in the words of a departure board.
 */
internal fun problemOf(e: Exception, departures: Boolean = false): Problem {
    if (e is RouteUnavailableException) {
        return when {
            // Nothing reached at all is not "nothing found" (#196).
            e.failure == LoadFailure.NoNetwork -> Problem.ServicesOffline
            e.failure == LoadFailure.ServicesDown -> Problem.ServicesDown
            departures && e.phoneReached -> Problem.NoDepartures
            departures -> Problem.NoDeparturesPhoneAway
            e.phoneReached -> Problem.NoRoute
            else -> Problem.NoRoutePhoneAway
        }
    }
    return when ((e as? BvgException)?.failure) {
        BvgFailure.NoNetwork -> Problem.NoNetwork
        BvgFailure.Unreachable -> Problem.BvgUnreachable
        BvgFailure.BadAnswer -> Problem.BvgBadAnswer
        null -> Problem.Unexpected
    }
}

/** The user's own position as a place to search from ("address:lat,lon", as the phone names positions). */
internal fun positionPlace(latitude: Double, longitude: Double, name: String): Place =
    Place("address:$latitude,$longitude", name, latitude, longitude, PlaceKind.Address)

/** A loaded value and when it was loaded (epoch milliseconds). */
private class Snapshot<T>(val value: T, val timeMillis: Long)

/**
 * The last good list of stops nearby while the app runs, so the screen opened again (or
 * one whose next request fails) shows it with its age instead of an empty page. Only
 * touched on the main thread. Departures are kept in [DepartureCache].
 */
private object LastGood {
    var stops: Snapshot<List<Place>>? = null
    var stopsFromPhone = false
}

private const val NEARBY_RESULTS = 10

/** The reason of a failed load and a button that tries again. */
internal fun ScalingLazyListScope.problemItems(problem: Problem, onRetry: () -> Unit) {
    item { Note(stringResource(problem.text)) }
    item {
        SmallAction(stringResource(R.string.retry), onClick = onRetry, icon = R.drawable.ic_refresh)
    }
}

/**
 * The stops near the position of the watch (or of the phone), nearest first, each with its
 * distance and lines; the nearest is highlighted. A tap opens its departures ([onStop]).
 * Without a fresh answer the last good list stays with its time.
 */
@Composable
fun NearbyStopsScreen(onStop: (Place) -> Unit) {
    val context = LocalContext.current
    var stops by remember { mutableStateOf(LastGood.stops) }
    var fromPhone by remember { mutableStateOf(LastGood.stopsFromPhone) }
    var loading by remember { mutableStateOf(true) }
    var problem by remember { mutableStateOf<Problem?>(null) }
    var round by remember { mutableIntStateOf(0) }
    val grants by locationGrants.collectAsState()
    val phone by WatchStore.phone.collectAsState()
    val scope = rememberCoroutineScope()
    val request = rememberLocationRequest()
    // A position the phone sends later (after "Connect again") ends the wait.
    val phoneTime = WatchStore.places.collectAsState().value.phoneLocationTime
    LaunchedEffect(phoneTime) {
        if (problem == Problem.NoPosition && phoneTime > 0) round++
    }
    LaunchedEffect(round, grants) {
        loading = true
        problem = null
        Log.d(LOG_TAG, "nearby: load #$round")
        try {
            val position = currentPosition(context)
            if (position == null) {
                Log.d(LOG_TAG, "nearby: failed at step position")
                problem = Problem.NoPosition
                return@LaunchedEffect
            }
            // rv190/rv194: the parts of one station as one stop, as on the phone, made whole (see completedStations).
            val found = wholeNearbyStations(client, client.nearbyStops(position.latitude, position.longitude, results = stationLookupSize(NEARBY_RESULTS)), position.latitude, position.longitude, NEARBY_RESULTS)
            Log.d(LOG_TAG, "nearby: ${found.size} stops (position from ${if (position.fromPhone) "phone" else "watch"})")
            val snapshot = Snapshot(found, System.currentTimeMillis())
            stops = snapshot
            fromPhone = position.fromPhone
            LastGood.stops = snapshot
            LastGood.stopsFromPhone = position.fromPhone
            if (found.isEmpty()) problem = Problem.NoStops
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(LOG_TAG, "nearby: failed at step stops: $e")
            problem = problemOf(e)
        } finally {
            loading = false
        }
    }
    if (loading && problem == null && stops?.value.isNullOrEmpty()) {
        LoadingPage(stringResource(R.string.nearby_departures), stringResource(R.string.loading))
        return
    }
    val listState = rememberScalingLazyListState(initialCenterItemIndex = 0)
    ScreenScaffold(scrollInfoProvider = rememberTimeStays(listState), scrollIndicator = { ScrollIndicator(listState) }) { contentPadding ->
        ScalingLazyColumn(state = listState, contentPadding = contentPadding, modifier = Modifier.fillMaxSize().fadeUnderTimeText(contentPadding.calculateTopPadding()).crownFocus()) {
            item { ListHeader { Text(stringResource(R.string.nearby_departures), maxLines = 2, overflow = TextOverflow.Ellipsis) } }
            if (loading) item { LoadingNote(stringResource(R.string.loading)) }
            problem?.let { current ->
                if (current == Problem.NoPosition) {
                    noPositionItems(
                        permitted = hasLocationPermission(context),
                        request = request,
                        phone = phone,
                        onRetry = { round++ },
                        onReconnect = {
                            scope.launch {
                                WatchStore.refresh(context)
                                round++
                            }
                        },
                    )
                } else {
                    problemItems(current, onRetry = { round++ })
                }
            }
            val shown = stops
            if (shown != null && shown.value.isNotEmpty()) {
                if (loading || problem != null) item { Note(lastLoadedText(shown.timeMillis)) }
                if (fromPhone) item { Note(stringResource(R.string.from_phone_position)) }
                if (fromPhone && !hasLocationPermission(context)) {
                    // The phone helped out, but the watch could still find the stops itself with the permission.
                    item {
                        SmallAction(
                            text = stringResource(if (request.refused) R.string.open_settings else R.string.allow_location),
                            onClick = request.ask,
                            icon = R.drawable.ic_place,
                        )
                    }
                }
                // Keyed by stop (r32wear): a stop keeps its row when the list is loaded again.
                val stopKeys = uniqueKeys(shown.value.map { "stop|" + it.id })
                shown.value.forEachIndexed { index, stop ->
                    item(key = stopKeys[index]) { Box(modifier = Modifier.watchSlide(index).watchAppear()) { StopButton(stop, nearest = index == 0, onClick = { onStop(stop) }) } }
                }
            }
        }
    }
}

/** One stop nearby: name, then distance and up to [MAX_BADGES] line badges (or its products). */
@Composable
private fun StopButton(stop: Place, nearest: Boolean, onClick: () -> Unit) {
    val press = rememberWatchPress()
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().then(press.modifier),
        interactionSource = press.source,
        colors = if (nearest) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors(),
        // As the start page's header names it: without the town the watch is used in (see stopNameParts).
        label = { WordSafeLabel(listedStopName(stop.name)) },
        secondaryLabel = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                stop.distanceMeters?.let { meters ->
                    Text(stringResource(R.string.distance_m, meters), maxLines = 1)
                    Spacer(Modifier.width(4.dp))
                }
                // As many badges as fit, the rest as "+N" (r30wear): nothing is cut at the edge.
                BadgeRow(
                    if (stop.lines.isNotEmpty()) stop.lines else stop.products.map { StopLine(productLabel(it), it) },
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
        },
    )
}

/** A short badge text for a product, when a stop comes without its lines. */
private fun productLabel(product: String): String = when (product) {
    "suburban" -> "S"
    "subway" -> "U"
    "tram" -> "Tram"
    "bus" -> "Bus"
    "ferry" -> "F"
    "regional" -> "RE"
    "express" -> "IC"
    "coach" -> "FB"
    else -> "?"
}

/**
 * Departures of [stop], fresh every BOARD_REFRESH_MILLIS. The stop's name is the header (see
 * StopHeader: without the town the watch is used in, two lines, kept clear of the round top),
 * the departures are the rows of the start page with big minutes that count down on the
 * page's own clock, in two lines each (badge, platform and delay; the direction below; see
 * DepartureRow). When a request fails the last loaded board (also from an earlier run of the
 * app, see [DepartureCache]) stays with its age, under the reason and a retry. The header says
 * "Departures" above the stop's name, so the page says what it is. Two full-size buttons start
 * a route search from this stop ([onRouteFrom], the destination is chosen next) or to it
 * ([onRouteTo], from the user's position): below the departures, or for a [favorite] (usually
 * a destination) right under the header, "to here" first. Below the departures "Alle Abfahrten"
 * ([onAllDepartures], r41wear, as on the start page) opens the same board with [all] departures:
 * more of them over a longer time (see boardSpan), without that button.
 */
@Composable
fun DeparturesScreen(
    stop: Place?,
    onRouteFrom: (Place) -> Unit = {},
    onRouteTo: (Place) -> Unit = {},
    favorite: Boolean = false,
    onPosition: (Departure) -> Unit = {},
    onCourse: (Departure) -> Unit = {},
    all: Boolean = false,
    onAllDepartures: (Place) -> Unit = {},
) {
    val context = LocalContext.current
    val stopId = stop?.id
    // The cached board is read off the main thread, first thing of the loading below.
    var shown by remember(stopId) { mutableStateOf<CachedDepartures?>(null) }
    var loading by remember(stopId) { mutableStateOf(stop != null) }
    var problem by remember(stopId) { mutableStateOf<Problem?>(null) }
    var round by remember { mutableIntStateOf(0) }
    // A load asked for by pulling the list at its top: the indicator turns meanwhile.
    var pulledLoad by remember(stopId) { mutableStateOf(false) }
    // Always-on (r30wear): white outlines, and no loading meanwhile (low power); the minutes count on.
    val ambient = rememberPageAmbient()
    LaunchedEffect(stopId, round, ambient) {
        val asked = stop
        if (stopId == null || asked == null) {
            loading = false
            // Nothing to load: a pull here must not leave the indicator turning.
            pulledLoad = false
            return@LaunchedEffect
        }
        if (ambient) {
            pulledLoad = false
            return@LaunchedEffect
        }
        if (shown == null) shown = DepartureCache.get(context, stopId)
        while (true) {
            loading = true
            try {
                // BVG inside Berlin and Brandenburg, else the phone or Transitous (see TransitRouter).
                val span = boardSpan(all)
                val list = TransitRouter.departures(context, asked, results = span.results, minutes = span.minutes)
                Log.d(LOG_TAG, "departures $stopId: ${list.size}")
                // The full list stays out of the cache: the stop's own board opens with its own rows.
                if (!all) DepartureCache.put(context, stopId, list)
                shown = CachedDepartures(list, System.currentTimeMillis())
                problem = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.d(LOG_TAG, "departures $stopId: failed: $e")
                problem = problemOf(e, departures = true)
                // Departures that left meanwhile drop out of the cached board.
                if (!all) shown = DepartureCache.get(context, stopId) ?: shown
            } finally {
                loading = false
                // Not when this load gave way to a new one (a pull restarts it): that one is asked for.
                if (isActive) pulledLoad = false
            }
            delay(BOARD_REFRESH_MILLIS)
        }
    }
    // One clock for all countdowns of the board: it ticks when one of the minutes changes.
    val resumed by AppForeground.resumed.collectAsState()
    val times = remember(shown) { shown?.departures.orEmpty().mapNotNull { it.time } }
    val now by rememberCountdownClock(times, resumed)
    // The header at the top, whole (rv195): centred on the item after it, a tall header (a
    // station's name on two lines, its line dots, a notice below) slid under the clock and lost
    // the "S+U" of "S+U Alexanderplatz".
    val listState = rememberScalingLazyListState(initialCenterItemIndex = 0)
    val pull = rememberPullRefresh(refreshing = pulledLoad, busy = loading)
    val refresh: () -> Unit = {
        pulledLoad = true
        round++
    }
    val phone by WatchStore.phone.collectAsState()
    // rv196: notices about lifts only as the phone chose (its step-free travel).
    val liftNotices by WatchStore.liftNotices.collectAsState()
    val boardWarnings = remember(shown, liftNotices) { shown?.departures?.let { boardNotices(it, liftNotices) }.orEmpty() }
    val notices = rememberNoticeBanner(boardWarnings, animate = !ambient && rememberWatchAnimationsOn())
    // The departure unfolded by a tap (r33wear): one at a time; folds when it leaves the board or in always-on.
    val boardKeys = remember(shown) { departureKeys(shown?.departures.orEmpty()) }
    val folded = rememberFoldedRows(stopId, boardKeys, ambient)
    // The rows of the board, those of departures that have gone on their way out (r33wear).
    val leaving = rememberLeavingRows(stopId, boardKeys, shown?.departures.orEmpty(), animate = !ambient && rememberWatchAnimationsOn())
    ScreenScaffold(scrollInfoProvider = rememberTimeStays(listState), scrollIndicator = { ScrollIndicator(listState) }, edgeButton = { if (!ambient) PhoneEdgeButton(phone) }) { contentPadding ->
        // r37wear: no auto-centring above an edge button (Wear M3): the last item ends right above it, no gap.
        ScalingLazyColumn(
            state = listState,
            autoCentering = null,
            contentPadding = contentPadding,
            modifier = Modifier.fillMaxSize().fadeUnderTimeText(contentPadding.calculateTopPadding())
                .pullRefresh(listState, pull, enabled = !ambient, onRefresh = refresh).crownFocus(),
        ) {
            item(key = "header") {
                if (stop == null) {
                    ListHeader { Text(stringResource(R.string.nearby_departures), maxLines = 2, overflow = TextOverflow.Ellipsis) }
                } else {
                    StopHeader(
                        name = stop.name,
                        detail = stop.distanceMeters?.let { stringResource(R.string.distance_m, it) },
                        kicker = stringResource(if (all) R.string.all_departures else R.string.board_kicker),
                        lines = if (ambient) emptyList() else stop.lines,
                    )
                }
            }
            if (stop == null) {
                item { Note(stringResource(R.string.no_results)) }
                return@ScalingLazyColumn
            }
            // The disruptions of the stop on top (r30wear): the first warning of the board, "(+N)"
            // for more; it opens and closes softly, and a tap unfolds every notice in full (r32wear).
            noticeItems(notices, ambient)
            // Opened as a favourite (usually a destination): "Route to here" is the main action.
            if (favorite) {
                item(key = "route-to-top") { BoardAction(R.string.route_to_here, R.drawable.ic_place, onClick = { onRouteTo(stop) }, primary = true) }
                item(key = "route-from-top") { BoardAction(R.string.route_from_here, R.drawable.ic_route, onClick = { onRouteFrom(stop) }) }
            }
            val current = shown
            // Loading the first time: capsules in the shape of the real ones (r30wear).
            if (loading && current == null) items(SKELETON_ROWS) { Box(Modifier.testTag(WatchUiTags.DEPARTURES_LOADING)) { CapsuleSkeleton() } }
            problem?.let { reason -> problemItems(reason, onRetry = { round++ }) }
            if (current != null) {
                if (problem != null) item { Note(lastLoadedText(current.timeMillis)) }
                if (current.departures.isEmpty()) item { Note(stringResource(R.string.no_departures)) }
                // A kept board under a problem is pale (softly): its times may be old.
                val stale = problem != null
                // Each departure keeps its item while it is shown (r32wear, as on the start page):
                // when the first one has gone the others glide up, a new one fades in.
                // One that has gone fades and shrinks away (r33wear), the rows below glide up meanwhile.
                leaving.rows.forEachIndexed { slot, row ->
                    val key = row.key
                    val departure = row.item
                    item(key = key) {
                        LeavingRow(row, leaving) {
                            Box(modifier = Modifier.watchSlide(slot, collapsed = leaving.collapsed).watchAppear().watchSoftSize(ambient).watchAlpha(if (stale) STALE_ALPHA else 1f, ambient)) {
                                // A tap unfolds it in place (r33wear): its position and the route of its line.
                                DepartureCapsule(
                                    departure, now = now, details = true, ambient = ambient,
                                    expanded = folded.open == key,
                                    onToggle = { folded.toggle(key) },
                                    actions = {
                                        DepartureFoldActions(
                                            departure,
                                            onPosition = { onPosition(departure) },
                                            onCourse = departure.tripId?.let { { onCourse(departure) } },
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
                // r41wear: the full list of the stop, the same button as below the departures of the start page.
                if (showsAllDepartures(all, loaded = true)) {
                    item(key = "all-departures") { AllDeparturesButton(onClick = { onAllDepartures(stop) }) }
                }
            }
            if (!favorite) {
                item(key = "route-from") { BoardAction(R.string.route_from_here, R.drawable.ic_route, onClick = { onRouteFrom(stop) }) }
                item(key = "route-to") { BoardAction(R.string.route_to_here, R.drawable.ic_place, onClick = { onRouteTo(stop) }) }
            }
            // r41wear: no "Aktualisieren" button any more; pulling the list at its top (crown or finger) loads it again.
        }
        PullRefreshIndicator(pull, ambient)
    }
}

// The skeleton capsules while a board loads the first time.
private const val SKELETON_ROWS = 3

// How pale a kept board is while the newest load failed.
private const val STALE_ALPHA = 0.55f

// How often the board loads again while it is open.
private const val BOARD_REFRESH_MILLIS = 30_000L

/** A full-size tonal button below the departures of the board (a route from or to the stop), as the buttons of the start page. */
@Composable
private fun BoardAction(label: Int, icon: Int, onClick: () -> Unit, primary: Boolean = false) {
    val press = rememberWatchPress()
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().then(press.modifier),
        interactionSource = press.source,
        colors = if (primary) brandButtonColors() else brandTonalButtonColors(),
        icon = { Icon(painterResource(icon), contentDescription = null) },
        label = { WordSafeLabel(stringResource(label)) },
    )
}

/**
 * "Gl. 2" for plain numbers, "Stg. 13" for a tram or bus of [product]; texts such as "Pos. 11"
 * already say what they are. Without the [line] in brackets that some providers add ("1 (U7)"):
 * its badge beside it says it. Null where it is no plausible platform (see plausibleWatchPlatform).
 */
@Composable
internal fun platformText(platform: String?, line: String? = null, product: String? = null): String? {
    watchPlatformAndTrack(platform)?.let { (name, track) -> return stringResource(R.string.platform_and_track, name, track) }
    val (shown, numbered) = plausibleWatchPlatform(platformWithoutLine(platform, line), product) ?: return null
    return when {
        !numbered -> shown
        isBayProduct(product) -> stringResource(R.string.platform_bay, shown)
        shown.first().isDigit() -> stringResource(R.string.platform, shown)
        else -> shown
    }
}

/**
 * Where to go: typed or spoken (the input of Wear OS with keyboard and voice, else speech
 * recognition alone), then a pick among the matches; or one of the recent destinations,
 * favourites, saved places, appointments and contacts of the phone. Appointments and
 * contacts carry an address as text, which is searched like a typed destination. With
 * [origin] (a stop of the map) the search starts there, shown under the title. "Recent" and
 * "Contacts" show three entries each (the contacts used last, see [ContactUsage]) and open
 * their whole list on a page of its own ([onAllRecent], [onAllContacts]).
 * With [onPickOrigin] (r36wear) a small "Von: Hier ›" at the top opens the same page to choose
 * another start; with [onHere] the page is that choice ("Von wo?"), "Mein Standort" first.
 */
@Composable
fun RouteScreen(
    origin: Place? = null,
    onDestination: (Place) -> Unit,
    onAllRecent: () -> Unit = {},
    onAllContacts: () -> Unit = {},
    onPickOrigin: (() -> Unit)? = null,
    onHere: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val places by WatchStore.places.collectAsState()
    val phone by WatchStore.phone.collectAsState()
    val scope = rememberCoroutineScope()
    val listState = rememberScalingLazyListState(initialCenterItemIndex = 0)
    var matches by remember { mutableStateOf<Load<List<Place>>?>(null) }
    // The sections unfolded with "Show more", by the string id of their title.
    var expanded by rememberSaveable { mutableStateOf(setOf<Int>()) }
    val usedContacts = ContactUsage.used.collectAsState().value
    LaunchedEffect(Unit) { ContactUsage.load(context) }
    fun search(text: String) {
        if (text.isBlank()) return
        matches = Load.Loading
        scope.launch {
            // The matches show at the top, also after a tap far down the list.
            listState.animateScrollToItem(0)
        }
        scope.launch {
            matches = try {
                Load.Done(TransitRouter.searchPlaces(context, text, results = 4))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Load.Failed
            }
        }
    }
    val title = stringResource(if (onHere != null) R.string.r36wear_where_from else R.string.where_to)
    val typeOrSpeak = rememberTextInput(
        label = title,
        onText = { search(it) },
        onUnavailable = { matches = Load.Failed },
    )
    ScreenScaffold(scrollInfoProvider = rememberTimeStays(listState), scrollIndicator = { ScrollIndicator(listState) }) { contentPadding ->
        ScalingLazyColumn(state = listState, contentPadding = contentPadding, modifier = Modifier.fillMaxSize().fadeUnderTimeText(contentPadding.calculateTopPadding()).crownFocus()) {
            // The expressive look has the question, the start and the search in one (see ExpressiveRoute).
            val headed = Look.expressive && (onPickOrigin != null || onHere != null)
            if (headed) {
                item(key = "from-to") {
                    if (onHere != null) {
                        WhereFromHead(onHere = onHere, onSearch = { typeOrSpeak() })
                    } else if (onPickOrigin != null) {
                        FromToHead(origin?.let { shownPlaceName(it) } ?: stringResource(R.string.r36wear_from_here), onOrigin = onPickOrigin, onSearch = { typeOrSpeak() })
                    }
                }
            } else {
            // "Where to?" (r30wear): the question the page asks, speaking as its main action below.
            item { ListHeader { Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis) } }
            if (onPickOrigin != null) {
                // The start, discreet under the question (r36wear): the position unless chosen otherwise.
                item(key = "origin") {
                    OriginChip(origin?.let { shownPlaceName(it) } ?: stringResource(R.string.r36wear_from_here), onPickOrigin)
                }
            } else if (origin != null && onHere == null) {
                item { Note(stringResource(R.string.from_place, shownPlaceName(origin))) }
            }
            if (onHere != null) {
                item(key = "here") {
                    val press = rememberWatchPress()
                    Button(
                        onClick = onHere,
                        modifier = Modifier.fillMaxWidth().then(press.modifier),
                        interactionSource = press.source,
                        colors = brandTonalButtonColors(),
                        icon = { Icon(painterResource(R.drawable.ic_place), contentDescription = null) },
                        label = { Text(stringResource(R.string.my_position), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                }
            }
            }
            // Shown whenever the phone does not answer, even with places cached from earlier.
            phoneNoteItems(
                phone,
                synced = places.synced || !places.isEmpty,
                onReconnect = { scope.launch { WatchStore.refresh(context) } },
            )
            if (!headed) item {
                val press2 = rememberWatchPress()
                Button(
                    onClick = { typeOrSpeak() },
                    modifier = Modifier.fillMaxWidth().then(press2.modifier),
                    interactionSource = press2.source,
                    colors = brandButtonColors(),
                    icon = { Icon(painterResource(R.drawable.ic_mic), contentDescription = null) },
                    // r39wui: "Tippen oder sprechen" was cut to "Tippen oder s…": "Suchen" with how,
                    // in full where it fits, else short (TalkBack reads it in full).
                    label = { Text(stringResource(R.string.r39wui_search), maxLines = 1) },
                    secondaryLabel = {
                        FittingText(listOf(stringResource(R.string.type_or_speak), stringResource(R.string.r39wui_type_or_speak_short)))
                    },
                )
            }
            when (val found = matches) {
                null -> {}
                Load.Loading, Load.NoPosition -> item { LoadingNote(stringResource(R.string.loading)) }
                Load.Failed -> item { Note(stringResource(R.string.no_results)) }
                is Load.Done -> {
                    item { ListHeader { Text(stringResource(R.string.pick_match)) } }
                    if (found.value.isEmpty()) item { Note(stringResource(R.string.no_results)) }
                    items(found.value) { place ->
                        val press3 = rememberWatchPress()
                        Button(
                            onClick = { onDestination(place) },
                            modifier = Modifier.fillMaxWidth().then(press3.modifier),
                            interactionSource = press3.source,
                            label = { WordSafeLabel(shownPlaceName(place)) },
                        )
                    }
                }
            }
            fun toggle(section: Int) {
                expanded = if (section in expanded) expanded - section else expanded + section
            }
            // Two places beside each other in the expressive look; the same places in the same order.
            if (Look.expressive) {
                val pick: (SyncedPlace) -> Unit = { onDestination(it.place) }
                val quick = TileData.homeAndWork(places).toList().filterNotNull()
                if (quick.isNotEmpty()) item(key = "home-work") { SideBySide(quick) { place, modifier -> HomeOrWork(place, { pick(place) }, modifier) } }
                // Right under home and work the recent places need no title of their own.
                placePairs(recentBeside(places.recent, quick, SECTION_PREVIEW_PAIRED), R.string.recent.takeIf { quick.isEmpty() }, recentBeside(places.recent, quick, places.recent.size).size, { stringResource(R.string.show_all, places.recent.size) }, onAllRecent, pick)
                foldingPlaces(places.favorites, R.string.favorites, R.string.favorites in expanded, { toggle(R.string.favorites) }, pick)
                foldingPlaces(places.saved, R.string.saved, R.string.saved in expanded, { toggle(R.string.saved) }, pick)
            } else {
            previewSection(
                places.recent,
                R.string.recent,
                more = { stringResource(R.string.show_all, places.recent.size) },
                onMore = onAllRecent,
            ) { place ->
                PlaceButton(place, onClick = { onDestination(place.place) })
            }
            foldingSection(places.favorites, R.string.favorites, R.string.favorites in expanded, { toggle(R.string.favorites) }) { place ->
                PlaceButton(place, onClick = { onDestination(place.place) })
            }
            foldingSection(places.saved, R.string.saved, R.string.saved in expanded, { toggle(R.string.saved) }) { place ->
                PlaceButton(place, onClick = { onDestination(place.place) })
            }
            }
            foldingSection(
                upcoming(places.appointments),
                R.string.appointments,
                R.string.appointments in expanded,
                { toggle(R.string.appointments) },
            ) { appointment -> AppointmentButton(appointment, onSearch = { search(it) }) }
            // The contacts used last, filled up alphabetically.
            previewSection(
                ContactUsage.top(places.contacts, usedContacts, SECTION_PREVIEW),
                R.string.contacts,
                total = places.contacts.size,
                more = { stringResource(R.string.all_contacts, places.contacts.size) },
                onMore = onAllContacts,
            ) { contact ->
                ContactButton(
                    contact,
                    onSearch = {
                        ContactUsage.record(context, contact)
                        search(it)
                    },
                )
            }
        }
    }
}

/** The start of a route search as a slim pill of one line, "Von: Hier ›" (r36wear); a tap chooses another. */
@Composable
private fun OriginChip(name: String, onClick: () -> Unit) {
    val press = rememberWatchPress()
    val label = stringResource(R.string.r36wear_choose_start)
    CompactButton(
        onClick = onClick,
        modifier = Modifier.then(press.modifier).semantics { contentDescription = label + ": " + name },
        interactionSource = press.source,
        colors = brandTonalButtonColors(),
        label = { Text(stringResource(R.string.r36wear_from_chip, name), maxLines = 1, overflow = TextOverflow.Ellipsis) },
    )
}

// The key of the typed or spoken text in the result of the input of Wear OS.
private const val INPUT_KEY = "destination"

/**
 * What opens the input of Wear OS (keyboard and voice) for a short text, else speech
 * recognition alone (some emulator images have no input); [onText] gets the text, and
 * [onUnavailable] runs when the watch has neither.
 */
@Composable
internal fun rememberTextInput(label: String, onText: (String) -> Unit, onUnavailable: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (result.resultCode == Activity.RESULT_OK && !spoken.isNullOrBlank()) onText(spoken)
    }
    val typed = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val text = result.data?.let { RemoteInput.getResultsFromIntent(it) }?.getCharSequence(INPUT_KEY)?.toString()
        if (result.resultCode == Activity.RESULT_OK && !text.isNullOrBlank()) onText(text)
    }
    fun speak() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        try {
            speech.launch(intent)
        } catch (e: ActivityNotFoundException) {
            onUnavailable()
        }
    }
    return {
        val intent = RemoteInputIntentHelper.createActionRemoteInputIntent()
        RemoteInputIntentHelper.putRemoteInputsExtra(intent, listOf(RemoteInput.Builder(INPUT_KEY).setLabel(label).build()))
        if (intent.resolveActivity(context.packageManager) == null) {
            speak()
        } else {
            try {
                typed.launch(intent)
            } catch (e: ActivityNotFoundException) {
                speak()
            }
        }
    }
}

// Entries a section of the destination page shows before "Show more".
private const val SECTION_PREVIEW = 3

/**
 * A section of the destination page: its title, the first [SECTION_PREVIEW] entries, and
 * when there are more a button that unfolds the rest (animated) and folds it again.
 */
private fun <T> ScalingLazyListScope.foldingSection(
    list: List<T>,
    title: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
    row: @Composable (T) -> Unit,
) {
    if (list.isEmpty()) return
    item { ListHeader { Text(stringResource(title)) } }
    items(list.take(SECTION_PREVIEW)) { entry -> row(entry) }
    val rest = list.drop(SECTION_PREVIEW)
    if (rest.isEmpty()) return
    item {
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                rest.forEach { entry -> row(entry) }
            }
        }
    }
    item {
        SmallAction(
            text = if (expanded) stringResource(R.string.show_less) else stringResource(R.string.show_more, rest.size),
            onClick = onToggle,
        )
    }
}

/**
 * A section of the destination page that shows its first [SECTION_PREVIEW] entries of [list]
 * and, when there are more than that of [total], a button that opens them all on a page of
 * their own ([onMore]).
 */
private fun <T> ScalingLazyListScope.previewSection(
    list: List<T>,
    title: Int,
    total: Int = list.size,
    more: @Composable () -> String,
    onMore: () -> Unit,
    row: @Composable (T) -> Unit,
) {
    if (list.isEmpty()) return
    item { ListHeader { Text(stringResource(title)) } }
    items(list.take(SECTION_PREVIEW)) { entry -> row(entry) }
    if (total <= SECTION_PREVIEW) return
    item { SmallAction(text = more(), onClick = onMore) }
}

// Entries a paired section shows before "Show all": two rows of two.
private const val SECTION_PREVIEW_PAIRED = 4

@Composable
private fun PlaceHalf(place: SyncedPlace, onPick: (SyncedPlace) -> Unit, modifier: Modifier) =
    HalfCard(place.label, placeSubline(place.label, place.place), onClick = { onPick(place) }, modifier = modifier)

/** [previewSection] for places, two beside each other (the expressive look). */
private fun ScalingLazyListScope.placePairs(list: List<SyncedPlace>, title: Int?, total: Int, more: @Composable () -> String, onMore: () -> Unit, onPick: (SyncedPlace) -> Unit) {
    if (list.isEmpty()) return
    if (title != null) item { ListHeader { Text(stringResource(title)) } }
    items(list.chunked(2)) { row -> SideBySide(row) { place, modifier -> PlaceHalf(place, onPick, modifier) } }
    if (total > list.size) item { SmallAction(text = more(), onClick = onMore) }
}

/** [foldingSection] for places, two beside each other (the expressive look). */
private fun ScalingLazyListScope.foldingPlaces(list: List<SyncedPlace>, title: Int, expanded: Boolean, onToggle: () -> Unit, onPick: (SyncedPlace) -> Unit) {
    if (list.isEmpty()) return
    item { ListHeader { Text(stringResource(title)) } }
    val shown = if (expanded) list else list.take(SECTION_PREVIEW_PAIRED)
    items(shown.chunked(2)) { row -> SideBySide(row) { place, modifier -> PlaceHalf(place, onPick, modifier) } }
    val rest = list.size - SECTION_PREVIEW_PAIRED
    if (rest <= 0) return
    item { SmallAction(text = if (expanded) stringResource(R.string.show_less) else stringResource(R.string.show_more, rest), onClick = onToggle) }
}

/** One appointment of the phone: title, then day and time with the location. */
@Composable
private fun AppointmentButton(appointment: SyncedAppointment, onSearch: (String) -> Unit) {
    val context = LocalContext.current
    val time = if (appointment.begin > 0) {
        DateUtils.formatDateTime(
            context,
            appointment.begin,
            DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_WEEKDAY,
        ) + " · "
    } else {
        ""
    }
    val press4 = rememberWatchPress()
    Button(
        onClick = { onSearch(appointment.location) },
        modifier = Modifier.fillMaxWidth().then(press4.modifier),
        interactionSource = press4.source,
        label = { Text(appointment.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        secondaryLabel = { Text(time + appointment.location, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    )
}

/** One contact of the phone with an address: name, then the address (or [status] instead, while it is looked up). */
@Composable
internal fun ContactButton(contact: SyncedContact, onSearch: (String) -> Unit, status: String? = null) {
    val press5 = rememberWatchPress()
    Button(
        onClick = { onSearch(contact.address) },
        modifier = Modifier.fillMaxWidth().then(press5.modifier),
        interactionSource = press5.source,
        label = { Text(contact.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        secondaryLabel = {
            Text(
                status ?: listOfNotNull(contact.kind, contact.address).joinToString(" · "),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
    )
}

/** The coming appointments, soonest first; those without a time at the end. */
private fun upcoming(list: List<SyncedAppointment>): List<SyncedAppointment> =
    list.sortedBy { if (it.begin > 0) it.begin else Long.MAX_VALUE }

/**
 * Two or three journeys from [origin] (null: the position of the watch) to [destination], each
 * with one "Start": the trip runs on the phone when it is reachable and on the watch in any
 * case until the phone takes it over ([LocalFollow.startEverywhere]); [onStarted] opens it.
 */
@Composable
fun ResultsScreen(origin: Place? = null, destination: Place?, onStarted: () -> Unit, onDetails: (Journey) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val comfort by WatchStore.comfort.collectAsState()
    // The results of this search kept from before (r36wear): back from a journey they show at once.
    val searchKey = Triple(origin, destination, comfort)
    var state by remember {
        mutableStateOf<Load<List<Journey>>>(keptResultsFor(ResultsMemory.kept, searchKey)?.let { Load.Done(it.value) } ?: Load.Loading)
    }
    var problem by remember { mutableStateOf<Problem?>(null) }
    var round by remember { mutableIntStateOf(0) }
    // r42wear: a search started by a pull (crown or finger, or TalkBack's action): the results
    // stay while the spinner under the time turns, no skeletons.
    var pulledLoad by remember { mutableStateOf(false) }
    // r42rev: the search the results shown were found for (start, destination, level), so a pull
    // keeps only those of the same search (see resultsStayOverPull), and the problem of a pulled
    // search that failed, shown above the results it kept.
    var shownFor by remember { mutableStateOf<Any?>(if (state is Load.Done) searchKey else null) }
    var pullProblem by remember { mutableStateOf<Problem?>(null) }
    val myPosition = stringResource(R.string.my_position)
    val grants by locationGrants.collectAsState()
    val phone by WatchStore.phone.collectAsState()
    val request = rememberLocationRequest()
    // A position the phone sends later (after "Connect again") ends the wait.
    val phoneTime = WatchStore.places.collectAsState().value.phoneLocationTime
    LaunchedEffect(phoneTime) {
        if (state == Load.NoPosition && phoneTime > 0) {
            state = Load.Loading
            round++
        }
    }
    LaunchedEffect(origin, destination, round, grants, comfort) {
        // Kept results stay while a search runs in the background; fresh ones need none. A pull
        // or a retry (round > 0) always searches and shows that it does: a pull by the spinner
        // over the results it keeps meanwhile, a retry by the skeletons.
        val key = Triple(origin, destination, comfort)
        val kept = if (round == 0) keptResultsFor(ResultsMemory.kept, key) else null
        val shownDone = state as? Load.Done
        val pulledOver = shownDone?.takeIf { resultsStayOverPull(pulledLoad, shownFor, key, it.value.size) }
        // A pull whose results are not those of this search (a new level chosen meanwhile): the
        // skeletons show, without the spinner over them.
        if (pulledLoad && pulledOver == null) pulledLoad = false
        pullProblem = null
        try {
            if (kept != null) {
                state = Load.Done(kept.value)
                shownFor = key
                if (!keptResultsStale(kept.savedAt, System.currentTimeMillis())) return@LaunchedEffect
            } else if (pulledOver == null) {
                state = Load.Loading
            }
            if (destination == null) {
                state = Load.Done(emptyList())
                shownFor = key
                return@LaunchedEffect
            }
            // A chosen start (a stop of the map) needs no position.
            val from = if (origin != null) {
                origin
            } else {
                val position = currentPosition(context)
                if (position == null) {
                    // A pull keeps its results and says why it found nothing new (r42rev).
                    if (pulledOver != null) pullProblem = Problem.NoPosition else if (kept == null) state = Load.NoPosition
                    return@LaunchedEffect
                }
                positionPlace(position.latitude, position.longitude, myPosition)
            }
            state = try {
                // Through the phone when it is reachable (its sources cover all of Germany), else BVG or Transitous.
                val found = TransitRouter.journeys(context, from, destination, results = 3, comfort = comfort)
                ResultsMemory.kept = KeptResults(key, found, System.currentTimeMillis())
                shownFor = key
                Load.Done(found)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.d(LOG_TAG, "results: journeys failed: $e")
                if (kept != null) return@LaunchedEffect
                // r42rev: a pulled search that fails keeps the results it stayed over, the problem above them.
                if (pulledOver != null) {
                    pullProblem = problemOf(e)
                    return@LaunchedEffect
                }
                problem = problemOf(e)
                Load.Failed
            }
        } finally {
            // Not when this search gave way to a new one (another pull restarts it): that one is asked for.
            if (isActive) pulledLoad = false
        }
    }
    val listState = rememberScalingLazyListState(initialCenterItemIndex = 0)
    // r38wlevel: the picker of the transfer level over the list; while it is open it has the crown.
    var levelOpen by remember { mutableStateOf(false) }
    val ambient = rememberPageAmbient()
    // r42wear: pull to refresh as on the boards (crown and finger at the top of the list, TalkBack's action), no button.
    val pull = rememberPullRefresh(refreshing = pulledLoad, busy = state == Load.Loading)
    val refresh: () -> Unit = {
        pulledLoad = true
        round++
    }
    // r30wear: Wear's edge button opens the phone at the end of the list.
    ScreenScaffold(scrollInfoProvider = rememberTimeStays(listState), scrollIndicator = { ScrollIndicator(listState) }, edgeButton = { if (!levelOpen) PhoneEdgeButton(phone) }) { contentPadding ->
        // r37wear: no auto-centring above an edge button (Wear M3): the last item ends right above it, no gap.
        // The list takes the crown back as soon as the picker closes (crownFocus asks again when active);
        // while the picker has the crown the list is not pulled.
        ScalingLazyColumn(
            autoCentering = null,
            state = listState,
            contentPadding = contentPadding,
            modifier = Modifier.fillMaxSize().fadeUnderTimeText(contentPadding.calculateTopPadding())
                .pullRefresh(listState, pull, enabled = !ambient && !levelOpen, onRefresh = refresh).crownFocus(active = !levelOpen),
        ) {
            item {
                ListHeader {
                    Text(destination?.let { shownPlaceName(it) } ?: stringResource(R.string.results), maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            if (origin != null) item { Note(stringResource(R.string.from_place, shownPlaceName(origin))) }
            item { LevelChip(comfort, ambient, onClick = { levelOpen = true }) }
            when (val current = state) {
                // Skeleton cards while it searches (r30wear).
                Load.Loading -> items(RESULT_SKELETONS) { CapsuleSkeleton() }
                Load.NoPosition -> noPositionItems(
                    permitted = hasLocationPermission(context),
                    request = request,
                    phone = phone,
                    onRetry = { state = Load.Loading; round++ },
                    onReconnect = {
                        scope.launch {
                            WatchStore.refresh(context)
                            state = Load.Loading
                            round++
                        }
                    },
                )
                Load.Failed -> problemItems(problem ?: Problem.Unexpected, onRetry = { round++ })
                is Load.Done -> {
                    // r42rev: why a pull found nothing new, and a retry (by a pull: the results stay), above them.
                    pullProblem?.let { reason -> problemItems(reason, onRetry = refresh) }
                    if (current.value.isEmpty()) item { Note(stringResource(R.string.no_results)) }
                    items(current.value) { journey ->
                        JourneyCard(
                            journey = journey,
                            ambient = ambient,
                            onStart = {
                                startJourney(context, journey, destination)
                                onStarted()
                            },
                            onDetails = { onDetails(journey) },
                        )
                    }
                    // r42wear: no "Aktualisieren" button any more; pulling the list at its top (crown or finger) searches again.
                }
            }
        }
        PullRefreshIndicator(pull, ambient)
        // A new level searches again as the chip did (the search above is keyed by the comfort).
        LevelArcPicker(levelOpen, comfort, ambient, onDone = { picked ->
            levelOpen = false
            if (picked != comfort) WatchStore.chooseComfort(context, picked)
        })
    }
}

// The skeleton cards while the journeys load.
private const val RESULT_SKELETONS = 2

/** The results of the last route search while the app runs (r36wear, see KeptResults). */
private object ResultsMemory {
    var kept: KeptResults<List<Journey>>? = null
}

/**
 * Follows [journey] to [destination]: on the phone when it is reachable and on the watch in any
 * case until the phone takes it over ([LocalFollow.startEverywhere]). The lines of the journey
 * become the usual way there (the start page shows them).
 */
fun startJourney(context: Context, journey: Journey, destination: Place?) {
    LocalFollow.startEverywhere(context, journey, destination)
    destination?.let { UsualLines.record(context, it, journey) }
}

// The colour of a level wherever it is shown (chip, arc picker): the one of levelArgb (r42wear2).
internal fun comfortColor(comfort: TransferComfort): Color = journeyLevelInk(comfort)

/** The colour of a journey's level on its card (r42wear): the one of every level, see levelArgb. */
internal fun journeyLevelInk(level: TransferComfort): Color = Color(levelArgb(level))

// The figure of a journey's level on its card: as tall as the times, and its room beside them.
private val CARD_LEVEL_FIGURE = 14.dp
private val CARD_LEVEL_GAP = 4.dp

internal fun comfortLabel(comfort: TransferComfort): Int = when (comfort) {
    TransferComfort.Relaxed -> R.string.comfort_relaxed
    TransferComfort.Normal -> R.string.comfort_normal
    TransferComfort.Risky -> R.string.comfort_risky
    TransferComfort.VeryRisky -> R.string.comfort_very_risky
}

/**
 * One journey, compact (r30wear): departure in minutes and by the clock, a band of the colours
 * of its lines (each as long as it takes, walks dotted, see bandShares), the changes, and two
 * 40 dp pills side by side (#174): "Details" (outlined) opens its overview, start (the accent,
 * the play icon only) follows it. A tap anywhere else on the card opens the overview too; it
 * never starts the trip. r42wear: at the right of the times the small figure of the journey's own
 * level (its tightest change, see journeyLevel) in the level's colour and gait, read out as
 * "Umstieg Knapp"; the chip above the list only says which levels the search includes.
 */
@Composable
private fun JourneyCard(journey: Journey, ambient: Boolean, onStart: () -> Unit, onDetails: () -> Unit) {
    if (Look.expressive) {
        val level = remember(journey) { journeyLevel(journey) }
        ExpressiveJourneyCard(journey, level, ambient, onStart, onDetails) { JourneyBand(journey) }
        return
    }
    val cardPress = rememberWatchPress()
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(cardPress.modifier)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(interactionSource = cardPress.source, indication = LocalIndication.current, onClick = onDetails)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        val level = remember(journey) { journeyLevel(journey) }
        val levelSpoken = stringResource(R.string.r42wear_level_spoken, stringResource(comfortLabel(level)))
        // The row of countdown and times with the figure at its right end where both fit, else the
        // figure on a line under them at the right: the times are never cut (see levelBesideTimes).
        Layout(
            content = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // r38wlist: from an hour on the times beside it say it all (minutesLabel would repeat the departure).
                    if (watchCountdownMinutes(journey.departure, System.currentTimeMillis()) != null) {
                        val minutesText = minutesLabel(journey.departure)
                        PrimeText(
                            minutesText,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            // "now" breathes gently, as in the lists.
                            modifier = rememberWatchNowPulse(on = minutesText == stringResource(R.string.now)),
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    // The times as the phone's delay setting says (#227b).
                    val muted = MaterialTheme.colorScheme.onSurfaceVariant
                    Text(
                        shownTimesText("\u0000–\u0001", rememberDelayDisplay(), journeyTimes(journey), muted, muted),
                        style = MaterialTheme.typography.bodySmall,
                        color = muted,
                        maxLines = 1,
                    )
                }
                // Plays once each time it comes into view (as on the trip pages); rests in ambient.
                LevelFigure(
                    level,
                    if (ambient) Color.White else journeyLevelInk(level),
                    CARD_LEVEL_FIGURE,
                    ambient,
                    playOnAppear = false,
                    modifier = Modifier.semantics { contentDescription = levelSpoken },
                    playInView = true,
                )
            },
            modifier = Modifier.fillMaxWidth(),
        ) { measurables, constraints ->
            val loose = constraints.copy(minWidth = 0, minHeight = 0)
            val row = measurables[0].measure(loose)
            val figure = measurables[1].measure(loose)
            val width = constraints.maxWidth
            val beside = levelBesideTimes(row.width, figure.width, CARD_LEVEL_GAP.roundToPx(), width)
            val height = if (beside) maxOf(row.height, figure.height) else row.height + figure.height
            layout(width, height) {
                if (beside) {
                    row.placeRelative(0, (height - row.height) / 2)
                    figure.placeRelative(width - figure.width, (height - figure.height) / 2)
                } else {
                    row.placeRelative(0, 0)
                    figure.placeRelative(width - figure.width, row.height)
                }
            }
        }
        JourneyBand(journey)
        Text(
            if (journey.transfers == 0) stringResource(R.string.direct) else stringResource(R.string.changes, journey.transfers),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            PillButton(onClick = onDetails, primary = false, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.r6w2_details), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
            // Only the play icon, read out as "Start" (#283).
            val startLabel = stringResource(R.string.start)
            PillButton(onClick = onStart, primary = true, modifier = Modifier.weight(1f)) {
                Icon(painterResource(R.drawable.ic_play), contentDescription = startLabel, tint = Brand.OnBlue, modifier = Modifier.size(20.dp))
            }
        }
    }
}

// The least share of the band a ride gets, so its line name fits (about 26 dp of a card).
private const val BAND_RIDE_MIN_SHARE = 0.17f

/**
 * The legs of [journey] as one band: rides as pills in their line colour with the line's name
 * (ink as the phone, see onLineArgb), walks as dotted grey lines, each as long as it takes.
 * Read out as the lines one after another.
 *
 * r38wlist: no name is ever cut ("ICE 373" clipped, "IC" cut): every pill is at least as wide
 * as its name, trains drop to their category where the names do not fit ("ICE"), and the
 * last rides become "+N" where even that does not fit (see fitBand). A plain Layout as
 * BadgeRow: both forms of a name and every chip are composed, measuring picks what fits.
 */
@Composable
private fun JourneyBand(journey: Journey) {
    val legs = journey.legs
    val shares = remember(legs) {
        bandShares(legs.map { ((it.arrival - it.departure) / 60_000L) }, legs.map { !it.walking }, BAND_RIDE_MIN_SHARE)
    }
    val names = remember(legs) { legs.map { if (it.walking) null else badgeLine(it.line) ?: "" } }
    val categories = remember(legs) { legs.mapIndexed { index, leg -> if (leg.walking) null else badgeCategory(names[index], leg.product) } }
    val rideCount = legs.count { !it.walking }
    val spoken = journey.rides.mapNotNull { it.line }.joinToString(", ")
    val walk = MaterialTheme.colorScheme.outline
    Layout(
        content = {
            legs.forEachIndexed { index, leg ->
                if (leg.walking) {
                    Canvas(Modifier) {
                        drawLine(
                            walk, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), strokeWidth = size.height,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx())),
                        )
                    }
                } else {
                    BandPill(names[index].orEmpty(), lineArgb(leg.line, leg.product, leg.color))
                    categories[index]?.let { BandPill(it, lineArgb(leg.line, leg.product, leg.color)) }
                }
            }
            for (count in 1..rideCount) PlusChip(count)
        },
        modifier = Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = spoken },
    ) { measurables, constraints ->
        val pillHeight = 18.dp.roundToPx()
        val walkHeight = 2.dp.roundToPx()
        // Which measurables belong to which leg: a walk one, a ride its full name and its category.
        val fullAt = IntArray(legs.size)
        val shortAt = IntArray(legs.size) { -1 }
        var next = 0
        legs.forEachIndexed { index, leg ->
            fullAt[index] = next++
            if (!leg.walking && categories[index] != null) shortAt[index] = next++
        }
        val chipMeasurables = measurables.drop(next)
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val chips = HashMap<Int, Placeable>()
        fun chip(count: Int) = chips.getOrPut(count) { chipMeasurables[count - 1].measure(loose) }
        val gapPx = 2.dp.roundToPx()
        val gap = gapPx.toFloat()
        val bandLegs = legs.mapIndexed { index, leg ->
            val share = shares.getOrElse(index) { 0f }
            if (leg.walking) {
                BandLeg(share, null)
            } else {
                BandLeg(
                    share,
                    measurables[fullAt[index]].maxIntrinsicWidth(pillHeight).toFloat(),
                    shortAt[index].takeIf { it >= 0 }?.let { measurables[it].maxIntrinsicWidth(pillHeight).toFloat() },
                    longDistance = leg.product == "express",
                )
            }
        }
        val available = if (constraints.hasBoundedWidth) constraints.maxWidth.toFloat() else bandLegs.sumOf { (it.full ?: 0f).toDouble() }.toFloat() * 2f
        val fit = fitBand(bandLegs, available, gap, 6.dp.toPx()) { chip(it).width.toFloat() }
        val placed = ArrayList<Placeable>()
        for (index in 0 until fit.shown) {
            val width = fit.widths[index].toInt()
            if (width <= 0) continue
            val leg = legs[index]
            val at = if (!leg.walking && index in fit.shortened && shortAt[index] >= 0) shortAt[index] else fullAt[index]
            placed += measurables[at].measure(Constraints.fixed(width, if (leg.walking) walkHeight else pillHeight))
        }
        if (fit.hidden > 0) placed += chip(fit.hidden)
        val height = maxOf(pillHeight, placed.maxOfOrNull { it.height } ?: 0)
        layout((placed.sumOf { it.width } + gapPx * (placed.size - 1).coerceAtLeast(0)).coerceIn(constraints.minWidth, constraints.maxWidth), height) {
            var x = 0
            placed.forEach { item ->
                item.placeRelative(x, (height - item.height) / 2)
                x += item.width + gapPx
            }
        }
    }
}

/** One ride of the band: the line's [name] on a pill of its colour [argb], never cut (r38wlist). */
@Composable
private fun BandPill(name: String, argb: Long) {
    Box(
        modifier = Modifier.clip(RoundedCornerShape(9.dp)).background(Color(argb)).padding(horizontal = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            name,
            color = Color(onLineArgb(argb)),
            fontSize = 11.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** A pill of 40 dp for the actions of a card: outlined, or filled in the accent when [primary]. */
@Composable
private fun PillButton(onClick: () -> Unit, primary: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val press = rememberWatchPress()
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier = modifier
            .height(40.dp)
            .then(press.modifier)
            .clip(shape)
            .background(if (primary) Brand.Blue else Color.Transparent)
            .then(if (primary) Modifier else Modifier.border(1.5.dp, MaterialTheme.colorScheme.outline, shape))
            .clickable(interactionSource = press.source, indication = LocalIndication.current, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}
