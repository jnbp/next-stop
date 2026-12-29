package io.github.jnbp.nextstop.wear.ui

import java.time.ZoneId
import io.github.jnbp.nextstop.wear.data.plannedShown
import io.github.jnbp.nextstop.wear.data.plannedSoon
import io.github.jnbp.nextstop.wear.data.headerVeil
import io.github.jnbp.nextstop.wear.data.plannedGlanceText
import io.github.jnbp.nextstop.wear.data.PlannedGlanceWords
import io.github.jnbp.nextstop.wear.data.SyncedPlanned
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.ScalingLazyListScope
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.ScrollIndicator
import androidx.wear.compose.material3.Text
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import io.github.jnbp.nextstop.wear.R
import io.github.jnbp.nextstop.wear.data.BvgClient
import io.github.jnbp.nextstop.wear.data.BoardRow
import io.github.jnbp.nextstop.wear.data.Departure
import io.github.jnbp.nextstop.wear.data.DepartureCache
import io.github.jnbp.nextstop.wear.data.NEARBY_GLANCE_REFRESH_MILLIS
import io.github.jnbp.nextstop.wear.data.NearbyGlance
import io.github.jnbp.nextstop.wear.data.NearbyGlanceResult
import io.github.jnbp.nextstop.wear.data.NearbyGlances
import io.github.jnbp.nextstop.wear.data.PhoneLink
import io.github.jnbp.nextstop.wear.data.Place
import io.github.jnbp.nextstop.wear.data.PlaceKind
import io.github.jnbp.nextstop.wear.data.RoundScreen
import io.github.jnbp.nextstop.wear.data.StopLine
import io.github.jnbp.nextstop.wear.data.SyncedPlace
import io.github.jnbp.nextstop.wear.data.UsualLines
import io.github.jnbp.nextstop.wear.data.uniqueKeys
import io.github.jnbp.nextstop.wear.data.WatchStore
import io.github.jnbp.nextstop.wear.data.LiveBoard
import io.github.jnbp.nextstop.wear.data.PhoneSetup
import io.github.jnbp.nextstop.wear.data.hasLocationPermission
import io.github.jnbp.nextstop.wear.data.liveBoard
import io.github.jnbp.nextstop.wear.data.locationGrants
import io.github.jnbp.nextstop.wear.data.nextCatchable
import io.github.jnbp.nextstop.wear.data.placeSubline
import io.github.jnbp.nextstop.wear.data.stopNameParts
import io.github.jnbp.nextstop.wear.data.upcomingDepartures

/*
 * The start page of the watch. From the top: the icon and name of Next Stop (scrolling away
 * with the list, as Wear OS headers do), the followed trip, the live departures of the nearest
 * stop as plain rows of the list (the rows of the departure board, with big minutes; five, four
 * on a small screen) under a header with the stop (shortened, see StopHeader) and its distance
 * and above a button to all its departures (or, with the setting off, the button "Departures
 * nearby" as before), the route search (the one filled
 * button), the map (its icon), the favourites (a
 * favourite stop with its next departure, any other with the lines of its usual connection)
 * and the settings. All buttons are full-size Wear buttons.
 *
 * Everything that loads does so only while the page is in front (AppForeground): the live
 * departures every NEARBY_GLANCE_REFRESH_MILLIS, the favourites from DepartureCache (refreshed
 * by its own prefetch, at most three stops), the minutes each time one of them changes. The
 * rows enter one after another when the page first opens (watchEnter), not when scrolled to.
 */

/** What the live departures show. */
private sealed interface GlanceState {
    data object Loading : GlanceState
    data object NoPosition : GlanceState
    data object Failed : GlanceState
    data class Shown(val glance: NearbyGlance) : GlanceState
}

// The rows enter only during this long after the page opened (see watchEnter).
private const val ENTRANCE_WINDOW_MILLIS = 1_200L

// Live departures shown: five from this screen height on (dp), four below it (a 192 dp Pixel
// Watch 1, where four rows and the header fill the screen); the list scrolls on to "All departures".
private const val FIVE_ROWS_MIN_HEIGHT_DP = 200
private const val LIVE_ROWS = 5
private const val LIVE_ROWS_SMALL = 4

// Favourite stops whose next departure is shown, and how often the kept departures are read again.
private const val FAVORITE_DEPARTURES_MAX = 3
private const val FAVORITE_READ_MILLIS = 30_000L

// The icon in the header and the name after it (milliseconds).
private val HEADER_MARK = 26.dp
private const val HEADER_NAME_DELAY_MILLIS = 120L

// r39wui: the extra room above the header of the nearby part while a trip runs.
private val NEARBY_SECTION_GAP = 8.dp

// r40wear: how far inside the round edge the trip card's corners stay.
private val TRIP_CARD_EDGE = 2.dp

// An adaptive launcher icon is 108 units of which the launcher shows the middle 72: the mark is
// drawn this much larger than the circle it shows in, as on the launcher.
private const val ADAPTIVE_ICON_SCALE = 108f / 72f


/**
 * The start page (see the comment at the top of this file). [onStop] opens the departure board
 * of a stop, [onPlace] a favourite: the departures of a stop, the connections to any other place.
 * [onAllDepartures] (r41wear): "Alle Abfahrten" below the live departures, the full list of the stop.
 */
@Composable
fun StartScreen(
    onTrip: () -> Unit,
    onNearby: () -> Unit,
    onRoute: () -> Unit,
    onMap: () -> Unit,
    onStop: (Place) -> Unit,
    onSettings: () -> Unit,
    onPlace: (Place) -> Unit,
    onWayTo: (Place) -> Unit = onPlace,
    onPosition: (Place, Departure) -> Unit = { _, _ -> },
    onCourse: (Place, Departure) -> Unit = { _, _ -> },
    onAllDepartures: (Place) -> Unit = onStop,
) {
    val trip by WatchStore.trip.collectAsState()
    val places by WatchStore.places.collectAsState()
    val phone by WatchStore.phone.collectAsState()
    val live by WatchStore.liveDepartures.collectAsState()
    val resumed by AppForeground.resumed.collectAsState()
    val usual by UsualLines.byPlace.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // The header first, the first content (trip or departures) in the middle of the screen.
    // In the expressive look the header holds the buttons of the four parts too: the page opens at its top.
    val listState = rememberScalingLazyListState(initialCenterItemIndex = if (Look.expressive) 0 else 1)
    var entering by rememberSaveable { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { UsualLines.load(context) }
        delay(ENTRANCE_WINDOW_MILLIS)
        entering = false
    }
    // Counts the taps on "try again" after a failed load: each one loads the live departures anew.
    var glanceRetry by remember { mutableIntStateOf(0) }
    // Counts the loads asked for by pulling the list at its top or "Refresh": the rows stay meanwhile.
    var glanceReload by remember { mutableIntStateOf(0) }
    // A load asked for by pulling the list at its top or "Refresh": the live departures and the
    // phone's data (favourites, trip) both; the indicator turns until both are back.
    var glanceAsked by remember { mutableStateOf(false) }
    var phoneAsked by remember { mutableStateOf(false) }
    val glance by rememberNearbyGlance(
        running = resumed && live, retry = glanceRetry, reload = glanceReload,
        onLoaded = { glanceAsked = false },
    )
    val pull = rememberPullRefresh(refreshing = glanceAsked || phoneAsked)
    val onRefresh: () -> Unit = {
        glanceAsked = resumed && live
        phoneAsked = true
        glanceReload++
        scope.launch {
            try {
                WatchStore.refresh(context)
            } finally {
                phoneAsked = false
            }
        }
    }
    // Never turning for good: a load that does not come back ends the indicator after a while.
    LaunchedEffect(glanceAsked, phoneAsked) {
        if (glanceAsked || phoneAsked) {
            delay(PULL_GIVE_UP_MILLIS)
            glanceAsked = false
            phoneAsked = false
        }
    }
    val favorites = (places.favorites + places.saved).distinctBy { it.place.id }
    val favoriteDepartures by rememberFavoriteDepartures(favorites, resumed)
    // The way home from here; without a home on the phone null, the buttons then offer the departures.
    val home = WatchStore.homePlace(places)
    val onHome: (() -> Unit)? = home?.let { { onWayTo(it) } }
    val onFavorites: () -> Unit = {
        scope.launch { listState.animateScrollToItem(favoritesItem(listState.layoutInfo.totalItemsCount, favorites.size)) }
    }
    // One clock for every countdown of the page: it ticks when one of the minutes changes.
    val shownGlance = (glance as? GlanceState.Shown)?.glance?.takeIf { live }
    val times = remember(shownGlance, favoriteDepartures, places.planned) {
        (shownGlance?.departures.orEmpty() + favoriteDepartures.values.flatten()).mapNotNull { it.time } + listOfNotNull(places.planned?.leaveMillis)
    }
    val now by rememberCountdownClock(times, resumed)
    val rows = if (LocalConfiguration.current.screenHeightDp >= FIVE_ROWS_MIN_HEIGHT_DP) LIVE_ROWS else LIVE_ROWS_SMALL
    // The live departure unfolded by a tap (r33wear), as on the board; folds when it has gone.
    val liveShown = shownGlance?.let { upcomingDepartures(it.departures, now, rows) }.orEmpty()
    val liveKeys = departureKeys(liveShown)
    val folded = rememberFoldedRows(shownGlance?.stop?.id, liveKeys, ambient = false)
    // A departure that has gone fades and shrinks away (r33wear), the rows below glide up.
    val leaving = rememberLeavingRows(shownGlance?.stop?.id, liveKeys, liveShown, animate = rememberWatchAnimationsOn())
    val onReconnect: () -> Unit = { scope.launch { WatchStore.refresh(context) } }
    // The short explanation behind the crossed-out phone; closes itself once the phone is back.
    var phoneInfo by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(phone) { if (phone == PhoneLink.Connected) phoneInfo = false }
    if (phoneInfo) {
        BackHandler { phoneInfo = false }
        PhoneOffInfo(
            onReconnect = onReconnect,
            onClose = { phoneInfo = false },
            onHide = {
                WatchStore.choosePhoneOffNote(context, false)
                phoneInfo = false
            },
        )
        return
    }
    // The end of the list (r30wear): Wear's edge button opens Next Stop on the phone (or its
    // download page while it is not there, see PhoneSetup).
    ScreenScaffold(scrollInfoProvider = rememberTimeStays(listState), scrollIndicator = { ScrollIndicator(listState) }, edgeButton = { PhoneEdgeButton(phone) }) { contentPadding ->
        // r37wear: no auto-centring above an edge button (Wear M3): the last item ends right above it, no gap.
        ScalingLazyColumn(
            state = listState,
            autoCentering = null,
            contentPadding = contentPadding,
            modifier = Modifier.fillMaxSize().fadeUnderTimeText(contentPadding.calculateTopPadding())
                .pullRefresh(listState, pull, onRefresh = onRefresh).crownFocus(),
        ) {
            // Without the phone (as with an LTE watch) only a small crossed-out phone under the
            // time, in the same item as the header so the list keeps its first centred item. The
            // icon and name of the app give way to the trip card while a trip runs (r30wear).
            item {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    // rv189: hidden for good with "Don't show again" (back in the settings).
                    val offNote by WatchStore.phoneOffNote.collectAsState()
                    PhoneOffMark(shown = offNote && phone == PhoneLink.NotConnected, onClick = { phoneInfo = true })
                    // rv135: the header gives way to the disc of the pull, which stands where its name is.
                    if (!trip.active) BrandHeader(play = entering, veil = { headerVeil(pull.fraction, pull.refreshing) })
                    if (Look.expressive && !trip.active) {
                        // A planned trip to leave for within the hour comes before the buttons.
                        val soon = plannedShown(places.planned, now)?.takeIf { plannedSoon(it, now) }
                        if (soon != null) PlannedEntry(soon, now, modifier = Modifier.padding(bottom = 3.dp).testTag(WatchUiTags.START_PLANNED))
                        MainParts(onRoute = onRoute, onHome = onHome, onDepartures = onNearby, onMap = onMap, onFavorites = onFavorites)
                    }
                }
            }
            // Shown whenever the phone does not answer, even with favourites cached from earlier.
            val dataKnown = places.synced || !places.isEmpty
            val phoneNote = phone == PhoneLink.NotConnected || phone == PhoneLink.NoApp ||
                (phone == PhoneLink.Connected && !dataKnown)
            if (phone != PhoneLink.NotConnected) phoneNoteItems(phone, synced = dataKnown, onReconnect = onReconnect, openButton = false)
            var row = 0
            if (trip.active) {
                // r40wear: a label of its own above the trip card, as the headers of the parts below,
                // at least as high as keeps the card's upper corners clear of the round edge.
                val labelAt = row++
                item {
                    ListHeader(modifier = Modifier.heightIn(min = liveLabelRoom(contentPadding.calculateTopPadding())).watchEnter(labelAt, entering)) {
                        Text(stringResource(R.string.r40wear_live_trip_section), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                val at = row++
                item { Box(Modifier.watchEnter(at, entering).testTag(WatchUiTags.START_TRIP_CARD)) { TripCard(trip, onClick = onTrip) } }
            }
            // rv88plan: the next planned trip of the phone, with its countdown, while no trip runs.
            val planned = plannedShown(places.planned, now)
            if (!trip.active && planned != null && !(Look.expressive && plannedSoon(planned, now))) {
                val at = row++
                item(key = "planned") { PlannedEntry(planned, now, modifier = Modifier.watchEnter(at, entering).testTag(WatchUiTags.START_PLANNED)) }
            }
            // r39wui: with a trip running, the nearby part gets a header of its own with some room
            // above it, so the trip card and the stop nearby with its departures do not read as one list.
            val sectioned = trip.active && live
            if (sectioned) {
                val at = row++
                item {
                    ListHeader(modifier = Modifier.padding(top = NEARBY_SECTION_GAP).watchEnter(at, entering)) {
                        Text(stringResource(R.string.r39wui_nearby_section), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            row = if (live) {
                liveDepartureItems(
                    glance, now, rows, firstRow = row, entering = entering, sectioned = sectioned, onNearby = onNearby, onAllDepartures = onAllDepartures,
                    onRetry = { glanceRetry++ },
                    folded = folded, leaving = leaving, onPosition = onPosition, onCourse = onCourse,
                )
            } else {
                val at = row++
                item { NearbyButton(hint = null, onClick = onNearby, modifier = Modifier.watchEnter(at, entering)) }
                row
            }
            // r41wear: Route and Map form a part of their own, below the departures and "All departures",
            // with the same room above its header as the nearby part has.
            // The expressive look has both under the name of the app; while a trip runs its card has that place.
            val fromHereAt = row++
            if (!Look.expressive || trip.active) item {
                ListHeader(modifier = Modifier.padding(top = NEARBY_SECTION_GAP).watchEnter(fromHereAt, entering)) {
                    Text(stringResource(R.string.r41wear_from_here_section), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (Look.expressive && trip.active) {
                val partsAt = row++
                item(key = "parts") {
                    MainParts(onRoute = onRoute, onHome = onHome, onDepartures = onNearby, onMap = onMap, onFavorites = onFavorites, modifier = Modifier.watchEnter(partsAt, entering))
                }
            }
            val routeAt = row++
            if (!Look.expressive) item {
                val press = rememberWatchPress()
                Button(
                    onClick = onRoute,
                    modifier = Modifier.fillMaxWidth().watchEnter(routeAt, entering).then(press.modifier),
                    interactionSource = press.source,
                    colors = brandButtonColors(),
                    icon = { Icon(painterResource(R.drawable.ic_route), contentDescription = null) },
                    label = { Text(stringResource(R.string.route_search), maxLines = 1) },
                )
            }
            val mapAt = row++
            if (!Look.expressive) item { MapButton(onClick = onMap, modifier = Modifier.watchEnter(mapAt, entering).testTag(WatchUiTags.START_MAP)) }
            val headerAt = row++
            item { ListHeader(modifier = Modifier.watchEnter(headerAt, entering)) { Text(stringResource(R.string.favorites)) } }
            if (favorites.isEmpty()) {
                if (!phoneNote) item { Note(stringResource(R.string.no_favorites)) }
            }
            val firstFavorite = row
            // Keyed by place (distinct above), so a favourite keeps its row when others come or go.
            favorites.forEachIndexed { index, favorite ->
                item(key = "favorite|" + favorite.place.id) {
                    FavoriteButton(
                        favorite = favorite,
                        departure = nextCatchable(favoriteDepartures[favorite.place.id], now),
                        usual = usual[favorite.place.id].orEmpty(),
                        now = now,
                        onClick = { onPlace(favorite.place) },
                        modifier = Modifier.watchEnter(firstFavorite + index, entering),
                    )
                }
            }
            item {
                val press2 = rememberWatchPress()
                Button(
                    onClick = onSettings,
                    modifier = Modifier.fillMaxWidth().then(press2.modifier).testTag(WatchUiTags.START_SETTINGS),
                    interactionSource = press2.source,
                    colors = brandTonalButtonColors(),
                    icon = { Icon(painterResource(R.drawable.ic_settings), contentDescription = null) },
                    label = { Text(stringResource(R.string.settings), maxLines = 1) },
                )
            }
            // r41wear: no "Aktualisieren" button any more; pulling the list at its top (crown or finger) loads it again.
        }
        PullRefreshIndicator(pull)
    }
}

/**
 * rv88plan: the next planned trip of the phone: where to, and the countdown to leaving with the
 * state of the phone's last check ("los in 1 h 20 min · pünktlich"). A tap opens Next Stop on
 * the phone, where the trip is.
 */
@Composable
private fun PlannedEntry(planned: SyncedPlanned, now: Long, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val press = rememberWatchPress()
    val words = PlannedGlanceWords(
        now = stringResource(R.string.rv88w_now),
        inMinutes = stringResource(R.string.rv88w_in_min),
        inHoursMinutes = stringResource(R.string.rv88w_in_hm),
        inHours = stringResource(R.string.rv88w_in_h),
        at = stringResource(R.string.rv88w_at),
        atTomorrow = stringResource(R.string.rv88w_tomorrow),
        onTime = stringResource(R.string.rv88w_on_time),
        late = stringResource(R.string.rv88w_late),
        planB = stringResource(R.string.rv88w_plan_b),
        fails = stringResource(R.string.rv88w_fails),
    )
    if (Look.expressive) {
        ExpressivePlannedCard(planned, now, plannedGlanceText(planned, now, ZoneId.systemDefault(), words), onClick = { PhoneSetup.open(context, installed = true) }, modifier = modifier)
        return
    }
    Button(
        onClick = { PhoneSetup.open(context, installed = true) },
        modifier = modifier.fillMaxWidth().then(press.modifier),
        interactionSource = press.source,
        colors = brandTonalButtonColors(),
        icon = { Icon(painterResource(R.drawable.ic_schedule), contentDescription = null) },
        label = { Text(stringResource(R.string.rv88w_planned_to, planned.to), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        secondaryLabel = { Text(plannedGlanceText(planned, now, ZoneId.systemDefault(), words), maxLines = 2) },
    )
}

/**
 * The edge button at the end of a list (r30wear): opens Next Stop on the phone, or its download
 * page when the phone has none ("Install on phone"); "Look at your phone" once it opened there.
 */
@Composable
internal fun PhoneEdgeButton(phone: PhoneLink) {
    val context = LocalContext.current
    val opened by PhoneSetup.opened.collectAsState()
    // Short on the button (r31wear: "Auf dem Handy öffnen" ended in "Auf …"), in full for TalkBack.
    EdgeAction(
        text = stringResource(
            when {
                opened -> R.string.r31wear_edge_look_phone
                phone == PhoneLink.NoApp -> R.string.r31wear_edge_install_phone
                else -> R.string.r31wear_edge_open_phone
            },
        ),
        spoken = stringResource(
            when {
                opened -> R.string.look_at_phone
                phone == PhoneLink.NoApp -> R.string.install_on_phone
                else -> R.string.open_on_phone
            },
        ),
        onClick = { PhoneSetup.open(context, installed = phone != PhoneLink.NoApp) },
        icon = R.drawable.ic_phone,
    )
}

/**
 * The live departures as items of the list, starting at entrance row [firstRow]; returns the
 * next free row. Loaded: a header with the stop and its distance (and the age of the data when
 * it comes from the cache), the next [rows] departures as the rows of the departure board with
 * big minutes, and a button to all departures of the stop. Loading: the header and grey rows
 * that shimmer. Without a position: the button "Departures nearby" with the reason. A failed
 * load (nothing loaded, or only old kept departures that are all gone) says so with a button
 * to try again ([onRetry]); "No departures in the next hour" only for a load that reached the
 * network (see liveBoard). The header looks pressable and opens the list of stops nearby, as
 * does the small "Other stop" button below it (or below the note when nothing leaves soon).
 */
private fun ScalingLazyListScope.liveDepartureItems(
    state: GlanceState,
    now: Long,
    rows: Int,
    firstRow: Int,
    entering: Boolean,
    sectioned: Boolean,
    onNearby: () -> Unit,
    onAllDepartures: (Place) -> Unit,
    onRetry: () -> Unit,
    folded: FoldedRows,
    leaving: LeavingRows<Departure>,
    onPosition: (Place, Departure) -> Unit,
    onCourse: (Place, Departure) -> Unit,
): Int {
    var row = firstRow
    when (state) {
        GlanceState.Loading -> {
            // Under the section header of a running trip (r39wui) no second header.
            if (!sectioned) {
                val at = row++
                item {
                    ListHeader(modifier = Modifier.watchEnter(at, entering)) {
                        Text(stringResource(R.string.nearby_departures), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            repeat(rows) {
                val skeletonAt = row++
                item { CapsuleSkeleton(Modifier.watchEnter(skeletonAt, entering)) }
            }
        }
        GlanceState.NoPosition -> {
            val at = row++
            item {
                val context = LocalContext.current
                val hint = if (!hasLocationPermission(context)) R.string.start_nearby_no_permission else R.string.no_position_fix
                NearbyButton(hint = hint, onClick = onNearby, modifier = Modifier.watchEnter(at, entering))
            }
        }
        GlanceState.Failed -> {
            // Nothing could be loaded: say so and offer to try again, never "no departures".
            val retryAt = row++
            item { RetryButton(onClick = onRetry, modifier = Modifier.watchEnter(retryAt, entering)) }
            val at = row++
            item { NearbyButton(hint = null, onClick = onNearby, modifier = Modifier.watchEnter(at, entering)) }
        }
        is GlanceState.Shown -> {
            val glance = state.glance
            val headerAt = row++
            item { LiveHeader(glance, onClick = onNearby, modifier = Modifier.watchEnter(headerAt, entering).testTag(WatchUiTags.START_NEARBY_HEADER)) }
            val shown = upcomingDepartures(glance.departures, now, rows)
            when (liveBoard(glance.departures, glance.fresh, now, rows)) {
                LiveBoard.NoneSoon -> item { Note(stringResource(R.string.no_departures)) }
                LiveBoard.NotLoaded -> {
                    val retryAt = row++
                    item { RetryButton(onClick = onRetry, modifier = Modifier.watchEnter(retryAt, entering)) }
                }
                LiveBoard.Departures -> Unit
            }
            // Another stop: the header itself opens the stops nearby (its chevron; r30wear).
            // Each departure keeps its item while it is shown, so when the first one has gone the
            // others glide up to their new places (watchSlide) and a new one fades in at the end.
            // The rows as the page keeps them (r33wear): a gone departure on its way out at its place.
            val boardRows = leaving.rows.takeIf { rowsOf -> rowsOf.filter { !it.leaving }.map { it.key } == departureKeys(shown) }
                ?: departureKeys(shown).zip(shown) { key, departure -> BoardRow(key, departure) }
            boardRows.forEachIndexed { slot, boardRow ->
                val at = row++
                val key = boardRow.key
                val departure = boardRow.item
                item(key = key) {
                    LeavingRow(boardRow, leaving) {
                        Box(Modifier.watchEnter(at, entering).watchSlide(slot, collapsed = leaving.collapsed).watchAppear().watchSoftSize()) {
                            // A tap unfolds it in place (r33wear), as on the departure board.
                            DepartureCapsule(
                                departure, now = now, details = false,
                                expanded = folded.open == key,
                                onToggle = { folded.toggle(key) },
                                actions = {
                                    DepartureFoldActions(
                                        departure,
                                        onPosition = { onPosition(glance.stop, departure) },
                                        onCourse = departure.tripId?.let { { onCourse(glance.stop, departure) } },
                                    )
                                },
                            )
                        }
                    }
                }
            }
            val allAt = row++
            item { AllDeparturesButton(onClick = { onAllDepartures(glance.stop) }, modifier = Modifier.watchEnter(allAt, entering)) }
        }
    }
    return row
}

/** "Alle Abfahrten" below departure rows (start page, and a stop's board since r41wear): the full list of the stop. */
@Composable
fun AllDeparturesButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val press = rememberWatchPress()
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().then(modifier).then(press.modifier),
        interactionSource = press.source,
        colors = brandTonalButtonColors(),
        icon = { Icon(painterResource(R.drawable.ic_schedule), contentDescription = null) },
        label = { Text(stringResource(R.string.all_departures), maxLines = 1) },
    )
}

/**
 * The header of the live departures: the nearest stop (see StopHeader: its name without the
 * town the watch is used in, in up to two lines), below it its distance and the age of the data
 * when it is not fresh ("120 m · 5 min ago"). A tap opens the stops nearby.
 */
@Composable
private fun LiveHeader(glance: NearbyGlance, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val detail = listOfNotNull(
        glance.stop.distanceMeters?.let { stringResource(R.string.distance_m, it) },
        if (glance.fresh) null else ageText(context, glance.timeMillis),
    ).joinToString(" · ")
    val nearbyLabel = stringResource(R.string.nearby_departures)
    val title = stopNameParts(glance.stop.name).title
    StopHeader(
        name = glance.stop.name,
        detail = detail,
        description = listOf(title, detail).filter { it.isNotEmpty() }.joinToString(", ") + ". " + nearbyLabel,
        onClick = onClick,
        modifier = modifier,
        framed = true,
        lines = glance.stop.lines,
    )
}

/** The live departures could not be loaded: a full-size button that says so and loads them again. */
@Composable
private fun RetryButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val press = rememberWatchPress()
    Button(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().then(press.modifier),
        interactionSource = press.source,
        colors = brandTonalButtonColors(),
        icon = { Icon(painterResource(R.drawable.ic_refresh), contentDescription = null) },
        label = { Text(stringResource(R.string.start_departures_failed), maxLines = 3, overflow = TextOverflow.Ellipsis) },
    )
}

/** The button "Departures nearby" of before, full-size, with [hint] (why no live departures show) below when given. */
@Composable
private fun NearbyButton(hint: Int?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val press4 = rememberWatchPress()
    Button(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().then(press4.modifier),
        interactionSource = press4.source,
        colors = brandTonalButtonColors(),
        icon = { Icon(painterResource(R.drawable.ic_schedule), contentDescription = null) },
        label = { WordSafeLabel(stringResource(R.string.nearby_departures)) },
        secondaryLabel = if (hint != null) {
            { Text(stringResource(hint), maxLines = 2, overflow = TextOverflow.Ellipsis) }
        } else {
            null
        },
    )
}

/**
 * The app's icon as the launcher shows it on a round watch: its background
 * (ic_launcher_background) in a circle of [size], its mark (ic_launcher_foreground) over it at
 * the scale of an adaptive icon. Decoration: the name beside it says what it is.
 */
@Composable
fun AppMark(size: Dp, modifier: Modifier = Modifier) {
    Box(modifier = modifier.size(size).clip(CircleShape), contentAlignment = Alignment.Center) {
        Image(
            painterResource(R.drawable.ic_launcher_background),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxSize(),
        )
        Image(
            painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = null,
            modifier = Modifier.requiredSize(size * ADAPTIVE_ICON_SCALE),
        )
    }
}

// The crossed-out phone of the start page: drawn small, tappable on a full touch target.
private val PHONE_OFF_ICON = 16.dp
private val PHONE_OFF_TOUCH = 48.dp

/**
 * Keys for the live departure rows that stay with a departure while it is shown (line,
 * direction and planned time), numbered where two would be alike, so no key is used twice.
 */
internal fun departureKeys(departures: List<Departure>): List<String> =
    uniqueKeys(departures.map { d -> "departure|${d.line}|${d.direction}|${d.plannedTime ?: d.time}" })

// The space between two items of the start page's list, as the list puts it (ScalingLazyColumn).
private val LIST_ITEM_GAP = 4.dp

// What watchSlide keeps of a row between compositions.
private class SlideState {
    var slot = -1
    var height = 0
    var from = 0f
    val progress = mutableFloatStateOf(0f)
}

/**
 * Lets a row of the list that moves to another [slot] (one row up when the departure above it
 * has gone) glide there from its old place instead of jumping; at once with animations off.
 */
internal fun Modifier.watchSlide(slot: Int, collapsed: Boolean = false): Modifier = composed {
    val on = rememberWatchAnimationsOn()
    val gap = with(LocalDensity.current) { LIST_ITEM_GAP.roundToPx() }
    val state = remember { SlideState() }
    if (state.slot >= 0 && slot != state.slot && on && state.height > 0) {
        // From where it is drawn now (mid-glide included) to its new place. A row above that
        // [collapsed] (r33wear: a departure that shrank away, see LeavingRows) leaves only its gap.
        val step = if (collapsed) gap else state.height + gap
        state.from = (state.slot - slot) * step + state.from * state.progress.floatValue
        state.progress.floatValue = 1f
    }
    state.slot = slot
    LaunchedEffect(slot) {
        val start = state.progress.floatValue
        if (start > 0f) {
            animate(start, 0f, animationSpec = tween(SLIDE_MILLIS)) { value, _ -> state.progress.floatValue = value }
        }
    }
    onSizeChanged { state.height = it.height }
        .graphicsLayer { translationY = state.from * state.progress.floatValue }
}

// How long a departure row glides to its new place.
private const val SLIDE_MILLIS = 320

// After this long a load asked for by a pull no longer shows as running (see PullRefreshIndicator).
private const val PULL_GIVE_UP_MILLIS = 15_000L

// How long the crossed-out phone takes to show or go.
/**
 * The least height of the "Live trip" label above the trip card (r40wear): the list starts
 * [top] below the top of the screen, and on a round one the card below the label must start
 * low enough that its rounded upper corners stay inside the circle. 0 on a square screen.
 */
@Composable
private fun liveLabelRoom(top: Dp): Dp {
    val configuration = LocalConfiguration.current
    if (!configuration.isScreenRound) return 0.dp
    val diameter = minOf(configuration.screenWidthDp, configuration.screenHeightDp).toFloat()
    val cardTop = RoundScreen.roundedCardTop(diameter, RoundScreen.listItemWidth(diameter), TRIP_CARD_CORNER.value, TRIP_CARD_EDGE.value)
    return (cardTop.dp - top).coerceAtLeast(0.dp)
}

private const val PHONE_OFF_MILLIS = 250

/**
 * A small crossed-out phone that opens the explanation ([onClick]) while [shown]; it fades and
 * grows in (and out again) over about a quarter second, and the departures below move with it.
 */
@Composable
private fun PhoneOffMark(shown: Boolean, onClick: () -> Unit) {
    val animated = rememberWatchAnimationsOn()
    AnimatedVisibility(
        visible = shown,
        enter = if (animated) {
            fadeIn(tween(PHONE_OFF_MILLIS)) + scaleIn(tween(PHONE_OFF_MILLIS), initialScale = 0.8f) +
                expandVertically(tween(PHONE_OFF_MILLIS), expandFrom = Alignment.Top)
        } else {
            EnterTransition.None
        },
        exit = if (animated) {
            fadeOut(tween(PHONE_OFF_MILLIS)) + scaleOut(tween(PHONE_OFF_MILLIS), targetScale = 0.8f) +
                shrinkVertically(tween(PHONE_OFF_MILLIS), shrinkTowards = Alignment.Top)
        } else {
            ExitTransition.None
        },
        label = "phoneOffMark",
    ) {
        PhoneOffIcon(onClick)
    }
}

@Composable
private fun PhoneOffIcon(onClick: () -> Unit) {
    val description = stringResource(R.string.phone_off_icon)
    // A pill of a full touch target's width, so it is easy to hit (r30wear).
    Box(
        modifier = Modifier
            .size(width = PHONE_OFF_TOUCH, height = 28.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick)
            .semantics {
                contentDescription = description
                role = Role.Button
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(R.drawable.ic_phone_off),
            contentDescription = null,
            modifier = Modifier.size(PHONE_OFF_ICON),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Why the phone is crossed out: without it favourites and the companion are not synced, the
 * departures still come. With the button to connect again ([onReconnect]), one to close, and
 * one that hides the crossed-out phone from now on ([onHide], rv189: for a watch used alone).
 */
@Composable
private fun PhoneOffInfo(onReconnect: () -> Unit, onClose: () -> Unit, onHide: () -> Unit) {
    val listState = rememberScalingLazyListState()
    ScreenScaffold(scrollInfoProvider = rememberTimeStays(listState), scrollIndicator = { ScrollIndicator(listState) }) { contentPadding ->
        ScalingLazyColumn(state = listState, contentPadding = contentPadding, modifier = Modifier.fillMaxSize().fadeUnderTimeText(contentPadding.calculateTopPadding()).crownFocus()) {
            item {
                Icon(
                    painterResource(R.drawable.ic_phone_off),
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item { Note(stringResource(R.string.r30wear_phone_off_info)) }
            item { SmallAction(stringResource(R.string.reconnect), onClick = onReconnect, icon = R.drawable.ic_refresh, primary = true) }
            item { SmallAction(stringResource(R.string.phone_off_close), onClick = onClose, icon = R.drawable.ic_close) }
            item { SmallAction(stringResource(R.string.rv189_phone_off_hide), onClick = onHide) }
            item { Note(stringResource(R.string.rv189_phone_off_hide_hint)) }
        }
    }
}

/**
 * The top of the start page: the icon and the name of Next Stop. When the page first opens the
 * icon springs in with a small turn and the name slides in beside it; with animations off (or
 * once [play] is over) both are simply there.
 */
@Composable
private fun BrandHeader(play: Boolean, veil: () -> Float = { 0f }) {
    val gone by animateFloatAsState(targetValue = veil(), animationSpec = if (rememberWatchAnimationsOn()) tween(160) else snap(), label = "headerVeil")
    val on = play && rememberWatchAnimationsOn()
    val mark = remember { Animatable(if (on) 0f else 1f) }
    val name = remember { Animatable(if (on) 0f else 1f) }
    LaunchedEffect(mark) {
        if (mark.value >= 1f) return@LaunchedEffect
        launch { mark.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow)) }
        delay(HEADER_NAME_DELAY_MILLIS)
        name.animateTo(1f, spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow))
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp, bottom = 4.dp)
            .graphicsLayer { alpha = 1f - gone }
            .semantics(mergeDescendants = true) { heading() },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppMark(
            HEADER_MARK,
            modifier = Modifier.graphicsLayer {
                val shown = mark.value
                alpha = shown.coerceIn(0f, 1f)
                scaleX = 0.6f + 0.4f * shown
                scaleY = 0.6f + 0.4f * shown
                rotationZ = (1f - shown) * -40f
            },
        )
        Spacer(Modifier.width(7.dp))
        Text(
            stringResource(R.string.app_name),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.graphicsLayer {
                val shown = name.value
                alpha = shown.coerceIn(0f, 1f)
                translationX = (1f - shown) * -10.dp.toPx()
            },
        )
    }
}

/**
 * The live departures of the nearest stop (see NearbyGlances) while [running] (the page in
 * front and the setting on): at once, then every NEARBY_GLANCE_REFRESH_MILLIS, again when the
 * location permission is granted, and at once on each new [retry] (the "try again" button,
 * which shows the loading rows meanwhile). It starts with what was shown last while the app runs.
 */
@Composable
private fun rememberNearbyGlance(running: Boolean, retry: Int, reload: Int = 0, onLoaded: () -> Unit = {}): State<GlanceState> {
    val loaded by rememberUpdatedState(onLoaded)
    val context = LocalContext.current
    val grants by locationGrants.collectAsState()
    val state = remember { mutableStateOf<GlanceState>(NearbyGlances.last?.let { GlanceState.Shown(it) } ?: GlanceState.Loading) }
    // The last retry handled: only a new one shows the loading rows, not the page coming back.
    val retried = remember { intArrayOf(0) }
    LaunchedEffect(running, grants, retry, reload) {
        if (!running) return@LaunchedEffect
        if (retry != retried[0]) {
            retried[0] = retry
            state.value = GlanceState.Loading
        }
        while (true) {
            val result = try {
                NearbyGlances.load(context)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                NearbyGlanceResult.Failed(e)
            }
            state.value = when (result) {
                NearbyGlanceResult.NoPosition -> GlanceState.NoPosition
                is NearbyGlanceResult.Failed -> GlanceState.Failed
                is NearbyGlanceResult.Ready -> GlanceState.Shown(result.glance)
            }
            loaded()
            delay(NEARBY_GLANCE_REFRESH_MILLIS)
        }
    }
    return state
}

/**
 * The kept departures (DepartureCache) of the first FAVORITE_DEPARTURES_MAX favourite stops
 * among [favorites], by stop id, read again every FAVORITE_READ_MILLIS while [resumed]. They
 * are the ones the app keeps for the tile and the time offline: each is loaded again (one
 * request, by DepartureCache.prefetchFavorites) only once it is older than five minutes.
 */
@Composable
private fun rememberFavoriteDepartures(favorites: List<SyncedPlace>, resumed: Boolean): State<Map<String, List<Departure>>> {
    val context = LocalContext.current
    val ids = favorites.map { it.place }
        .filter { it.kind == PlaceKind.Stop && !it.id.contains(':') }
        .map { it.id }
        .distinct()
        .take(FAVORITE_DEPARTURES_MAX)
    val state = remember { mutableStateOf<Map<String, List<Departure>>>(emptyMap()) }
    val client = remember { BvgClient() }
    LaunchedEffect(ids, resumed) {
        if (!resumed || ids.isEmpty()) return@LaunchedEffect
        while (true) {
            state.value = ids.mapNotNull { id -> DepartureCache.get(context, id)?.let { id to it.departures } }.toMap()
            delay(FAVORITE_READ_MILLIS)
            // MainActivity loaded them on resume; while the page stays open, older ones load again here.
            DepartureCache.prefetchFavorites(context, client)
        }
    }
    return state
}

/** The button of the map, with the map icon (as the other buttons of the menu, no picture). */
@Composable
private fun MapButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val press5 = rememberWatchPress()
    Button(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().then(press5.modifier),
        interactionSource = press5.source,
        colors = brandTonalButtonColors(),
        icon = { Icon(painterResource(R.drawable.ic_map), contentDescription = null) },
        label = { Text(stringResource(R.string.map), maxLines = 1) },
    )
}

/**
 * A favourite as a full-size button: its name, and below it the next departure from it (a stop
 * the watch keeps departures of: line, direction and minutes), else the lines of the connection
 * started to it last on the watch, else the name of the place when the label is another.
 */
@Composable
private fun FavoriteButton(
    favorite: SyncedPlace,
    departure: Departure?,
    usual: List<StopLine>,
    now: Long,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val time = departure?.time
    val subline = placeSubline(favorite.label, favorite.place)
    if (Look.expressive) {
        ExpressiveFavoriteCard(
            label = favorite.label, time = time.takeIf { departure != null }, now = now, onClick = onClick, modifier = modifier,
            below = when {
                departure != null && time != null -> {
                    {
                        LineBadge(departure.line, departure.product, color = departure.color)
                        StopNameLine(departure.direction, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f, fill = false))
                    }
                }
                usual.isNotEmpty() -> { { BadgeRow(usual) } }
                subline != null -> {
                    { Text(subline, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
                else -> null
            },
        )
        return
    }
    val secondary: (@Composable RowScope.() -> Unit)? = when {
        departure != null && time != null -> {
            {
                // The next run crossfades in when the one before has left (r32wear).
                WatchSwap(
                    target = Triple(departure.line, departure.product, departure.direction) to departure.color,
                    modifier = Modifier.weight(1f, fill = false),
                    contentAlignment = Alignment.CenterStart,
                ) { (run, color) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LineBadge(run.first, run.second, color = color)
                        Spacer(Modifier.width(4.dp))
                        StopNameLine(run.third)
                    }
                }
                Spacer(Modifier.width(4.dp))
                // "now" breathes gently, as in the lists.
                val nowText = stringResource(R.string.now)
                WatchSwap(target = bigMinutesLabel(time, now), roll = true) { label ->
                    PrimeText(label, maxLines = 1, fontWeight = FontWeight.Bold, modifier = rememberWatchNowPulse(on = label == nowText))
                }
            }
        }
        usual.isNotEmpty() -> {
            {
                // Lines that do not fit become "+N" (r30wear).
                BadgeRow(usual)
            }
        }
        subline != null -> {
            { Text(subline, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        else -> null
    }
    val press6 = rememberWatchPress()
    Button(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().then(press6.modifier),
        interactionSource = press6.source,
        colors = brandTonalButtonColors(),
        icon = { Icon(painterResource(R.drawable.ic_place), contentDescription = null) },
        label = { Text(favorite.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        secondaryLabel = secondary,
    )
}
