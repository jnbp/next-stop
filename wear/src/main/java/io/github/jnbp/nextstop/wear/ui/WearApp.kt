package io.github.jnbp.nextstop.wear.ui

import android.content.Context
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.wear.data.minutesUntil
import io.github.jnbp.nextstop.wear.data.onLineArgb
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.toArgb
import io.github.jnbp.nextstop.wear.data.onLineTrackArgb
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.ScrollIndicator
import androidx.wear.compose.material3.Text
import androidx.navigation.NavGraphBuilder
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import kotlinx.coroutines.delay
import io.github.jnbp.nextstop.wear.R
import io.github.jnbp.nextstop.wear.complication.Complications
import io.github.jnbp.nextstop.wear.data.CompanionAutoOpen
import io.github.jnbp.nextstop.wear.data.Journey
import io.github.jnbp.nextstop.wear.data.MapStyleSetting
import io.github.jnbp.nextstop.wear.data.PhoneLink
import io.github.jnbp.nextstop.wear.data.Departure
import io.github.jnbp.nextstop.wear.data.Place
import io.github.jnbp.nextstop.wear.data.PlaceKind
import io.github.jnbp.nextstop.wear.data.StepKind
import io.github.jnbp.nextstop.wear.data.SyncedPlace
import io.github.jnbp.nextstop.wear.data.TripSnapshot
import io.github.jnbp.nextstop.wear.data.WatchStore
import io.github.jnbp.nextstop.wear.data.lineArgb
import io.github.jnbp.nextstop.wear.data.placeSubline
import io.github.jnbp.nextstop.wear.data.shownPlaceName
import io.github.jnbp.nextstop.wear.data.rideProgress
import io.github.jnbp.nextstop.wear.data.ridingStopsLeft
import io.github.jnbp.nextstop.wear.tile.FavoriteTileService
import io.github.jnbp.nextstop.wear.tile.TileJourneys
import io.github.jnbp.nextstop.wear.tile.TileUpdates

/**
 * What one page hands to the next: the stop of a departure board, the start of a route search
 * (null: the user's position), the destination, the found journeys.
 */
object Selection {
    var stop by mutableStateOf<Place?>(null)
    var origin by mutableStateOf<Place?>(null)
    var destination by mutableStateOf<Place?>(null)
    var journeys by mutableStateOf<List<Journey>>(emptyList())

    /** The journey of the results whose overview is open (#175). */
    var journey by mutableStateOf<Journey?>(null)

    /** The departure whose position or line route is open, and the stop it leaves (r33wear). */
    var departure by mutableStateOf<Departure?>(null)
    var departureStop by mutableStateOf<Place?>(null)

    /** The change whose list is open (r35wanschluss): the index of the ride after it, and which list. */
    var changeRide by mutableStateOf(0)
    var changeList by mutableStateOf(ChangeList.Connections)
}

@Composable
fun WearApp() {
    WatchTheme {
        // rv116: the clock says "Simulation" beside it while the phone's simulated trip runs (SimulationTimeText).
        AppScaffold(timeText = { SimulationTimeText() }) {
            val navController = rememberSwipeDismissableNavController()
            val appContext = LocalContext.current
            // A trip that starts (on the phone, or here) opens its page, wherever the app is; one that ends closes it.
            val trip by WatchStore.trip.collectAsState()
            var tripWasActive by remember { mutableStateOf(trip.active) }
            LaunchedEffect(trip.active) {
                val onTrip = navController.currentDestination?.route == Routes.TRIP
                if (trip.active && !tripWasActive && !onTrip) {
                    navController.popBackStack(Routes.START, inclusive = false)
                    navController.navigate(Routes.TRIP)
                }
                // Ended on the phone: its page closes.
                if (!trip.active && tripWasActive && onTrip) navController.popBackStack()
                tripWasActive = trip.active
            }
            // A page asked for by the ongoing activity or a tile, on top of the start page.
            val request by OpenRequest.pending.collectAsState()
            LaunchedEffect(request) {
                val open = request ?: return@LaunchedEffect
                OpenRequest.pending.value = null
                navController.popBackStack(Routes.START, inclusive = false)
                when (open) {
                    OpenRequest.Trip -> navController.navigate(Routes.TRIP)
                    OpenRequest.TileTarget -> navController.navigate(Routes.TILE_TARGET)
                    is OpenRequest.Results -> {
                        Selection.origin = null
                        Selection.destination = open.destination
                        navController.navigate(Routes.RESULTS)
                    }
                    is OpenRequest.Departures -> {
                        Selection.stop = open.stop
                        navController.navigate(Routes.DEPARTURES)
                    }
                    OpenRequest.Nearby -> navController.navigate(Routes.NEARBY)
                    OpenRequest.Search -> {
                        Selection.origin = null
                        navController.navigate(Routes.ROUTE)
                    }
                    // r34tiles: "Starten" of a tile starts the connection it showed, as "Start" of the results does.
                    is OpenRequest.StartJourney -> {
                        val journey = TileJourneys.next(open.destination)
                        if (journey != null) {
                            startJourney(appContext, journey, open.destination)
                            navController.navigate(Routes.TRIP)
                        } else {
                            Selection.origin = null
                            Selection.destination = open.destination
                            navController.navigate(Routes.RESULTS)
                        }
                    }
                    OpenRequest.HomeTileTarget -> navController.navigate(Routes.HOME_TILE_TARGET)
                    OpenRequest.WayNotices -> navController.navigate(Routes.WAY_NOTICES)
                    // r48tile: the start page alone; the back stack was emptied down to it above.
                    OpenRequest.StartPage -> Unit
                }
            }
            // The departure board of [stop]; [favorite]: opened as a favourite (see Routes.FAVORITE_DEPARTURES).
            fun openDepartures(stop: Place, favorite: Boolean) {
                Selection.stop = stop
                navController.navigate(if (favorite) Routes.FAVORITE_DEPARTURES else Routes.DEPARTURES)
            }
            // Where exactly [departure] leaves [stop], on a map (r33wear).
            fun openSpot(stop: Place?, departure: Departure) {
                Selection.departureStop = stop
                Selection.departure = departure
                navController.navigate(Routes.DEPARTURE_SPOT)
            }
            // The route of [departure]'s line from [stop] (r33wear).
            fun openCourse(stop: Place?, departure: Departure) {
                Selection.departureStop = stop
                Selection.departure = departure
                navController.navigate(Routes.COURSE)
            }
            SwipeDismissableNavHost(navController = navController, startDestination = Routes.START) {
                screen(Routes.START) {
                    StartScreen(
                        onTrip = { navController.navigate(Routes.TRIP) },
                        onNearby = { navController.navigate(Routes.NEARBY) },
                        onRoute = {
                            Selection.origin = null
                            navController.navigate(Routes.ROUTE)
                        },
                        onMap = { navController.navigate(Routes.MAP) },
                        onStop = { stop -> openDepartures(stop, favorite = false) },
                        // r41wear: "Alle Abfahrten" of the start page opens the full list of the stop at once.
                        onAllDepartures = { stop ->
                            Selection.stop = stop
                            navController.navigate(Routes.ALL_DEPARTURES)
                        },
                        onSettings = { navController.navigate(Routes.SETTINGS) },
                        onPosition = { stop, departure -> openSpot(stop, departure) },
                        onCourse = { stop, departure -> openCourse(stop, departure) },
                        // The way to a place (home), also where that place is a stop.
                        onWayTo = { place ->
                            Selection.origin = null
                            Selection.destination = place
                            navController.navigate(Routes.RESULTS)
                        },
                        onPlace = { place ->
                            if (place.kind == PlaceKind.Stop && !place.id.contains(':')) {
                                openDepartures(place, favorite = true)
                            } else {
                                Selection.origin = null
                                Selection.destination = place
                                navController.navigate(Routes.RESULTS)
                            }
                        },
                    )
                }
                screen(Routes.NEARBY) {
                    NearbyStopsScreen(onStop = { stop -> openDepartures(stop, favorite = false) })
                }
                for ((route, favorite) in listOf(Routes.DEPARTURES to false, Routes.FAVORITE_DEPARTURES to true, Routes.ALL_DEPARTURES to false)) screen(route) {
                    val stop = Selection.stop
                    DeparturesScreen(
                        stop = stop,
                        favorite = favorite,
                        all = route == Routes.ALL_DEPARTURES,
                        onAllDepartures = { board ->
                            Selection.stop = board
                            navController.navigate(Routes.ALL_DEPARTURES)
                        },
                        onPosition = { departure -> openSpot(stop, departure) },
                        onCourse = { departure -> openCourse(stop, departure) },
                        // From this stop: the destination is chosen next, on the destination page.
                        onRouteFrom = { from ->
                            Selection.origin = from
                            navController.navigate(Routes.ROUTE)
                        },
                        // To this stop: from the user's position, straight to the journeys.
                        onRouteTo = { to ->
                            Selection.origin = null
                            Selection.destination = to
                            navController.navigate(Routes.RESULTS)
                        },
                    )
                }
                screen(Routes.MAP) {
                    MapScreen(onStop = { stop -> openDepartures(stop, favorite = false) })
                }
                screen(Routes.SETTINGS) {
                    SettingsScreen(
                        onTileTarget = { navController.navigate(Routes.TILE_TARGET) },
                        onHomeTileTarget = { navController.navigate(Routes.HOME_TILE_TARGET) },
                        onAccent = { navController.navigate(Routes.ACCENT) },
                    )
                }
                screen(Routes.ACCENT) { AccentScreen() }
                screen(Routes.WAY_NOTICES) { WayNoticesScreen() }
                screen(Routes.DEPARTURE_SPOT) { DepartureSpotScreen(Selection.departureStop, Selection.departure) }
                // A stop of the route: a route from or to it, or its departures, as from a stop's own page.
                screen(Routes.COURSE) {
                    CourseScreen(
                        departure = Selection.departure,
                        stop = Selection.departureStop,
                        onRouteFrom = { from ->
                            Selection.origin = from
                            navController.navigate(Routes.ROUTE)
                        },
                        onRouteTo = { to ->
                            Selection.origin = null
                            Selection.destination = to
                            navController.navigate(Routes.RESULTS)
                        },
                        onDepartures = { place -> openDepartures(place, favorite = false) },
                    )
                }
                screen(Routes.TRIP) {
                    TripScreen(
                        onRoute = {
                            Selection.origin = null
                            navController.navigate(Routes.ROUTE)
                        },
                        onEnded = { navController.popBackStack() },
                        onReplan = { destination ->
                            Selection.origin = null
                            Selection.destination = destination
                            navController.navigate(Routes.RESULTS)
                        },
                    )
                }
                screen(Routes.ROUTE) {
                    RouteScreen(
                        origin = Selection.origin,
                        onDestination = { place ->
                            // r39whint: a pick goes into the shared history of recent places, as on the phone.
                            WatchStore.rememberPick(appContext, place)
                            Selection.destination = place
                            navController.navigate(Routes.RESULTS)
                        },
                        onAllRecent = { navController.navigate(Routes.ALL_RECENT) },
                        onAllContacts = { navController.navigate(Routes.ALL_CONTACTS) },
                        onPickOrigin = { navController.navigate(Routes.ROUTE_ORIGIN) },
                    )
                }
                // Another start (r36wear): the same page; a choice goes back to "Wohin?" with it.
                fun startChosen(place: Place?) {
                    place?.let { WatchStore.rememberPick(appContext, it) }
                    Selection.origin = place
                    navController.popBackStack(Routes.ROUTE, inclusive = false)
                }
                screen(Routes.ROUTE_ORIGIN) {
                    RouteScreen(
                        onDestination = { place -> startChosen(place) },
                        onAllRecent = { navController.navigate(Routes.ALL_RECENT_ORIGIN) },
                        onAllContacts = { navController.navigate(Routes.ALL_CONTACTS_ORIGIN) },
                        onHere = { startChosen(null) },
                    )
                }
                screen(Routes.ALL_RECENT_ORIGIN) { AllRecentScreen(onDestination = { place -> startChosen(place) }) }
                screen(Routes.ALL_CONTACTS_ORIGIN) { AllContactsScreen(onDestination = { place -> startChosen(place) }) }
                // The whole lists of the destination page; the start chosen before (Selection.origin) stays.
                screen(Routes.ALL_RECENT) {
                    AllRecentScreen(onDestination = { place ->
                        WatchStore.rememberPick(appContext, place)
                        Selection.destination = place
                        navController.navigate(Routes.RESULTS)
                    })
                }
                screen(Routes.ALL_CONTACTS) {
                    AllContactsScreen(onDestination = { place ->
                        WatchStore.rememberPick(appContext, place)
                        Selection.destination = place
                        navController.navigate(Routes.RESULTS)
                    })
                }
                screen(Routes.TILE_TARGET) { TileTargetScreen(onChosen = { navController.popBackStack() }) }
                screen(Routes.HOME_TILE_TARGET) { TileTargetScreen(onChosen = { navController.popBackStack() }, home = true) }
                screen(Routes.RESULTS) {
                    ResultsScreen(
                        origin = Selection.origin,
                        destination = Selection.destination,
                        onStarted = {
                            navController.popBackStack(Routes.START, inclusive = false)
                            navController.navigate(Routes.TRIP)
                        },
                        onDetails = { journey ->
                            Selection.journey = journey
                            navController.navigate(Routes.JOURNEY)
                        },
                    )
                }
                screen(Routes.JOURNEY) {
                    val journey = Selection.journey
                    if (journey == null) {
                        LaunchedEffect(Unit) { navController.popBackStack() }
                    } else {
                        val context = LocalContext.current
                        JourneyDetailScreen(
                            journey = journey,
                            destination = Selection.destination,
                            onStart = {
                                startJourney(context, journey, Selection.destination)
                                navController.popBackStack(Routes.START, inclusive = false)
                                navController.navigate(Routes.TRIP)
                            },
                            onChangeList = { ride, list ->
                                Selection.changeRide = ride
                                Selection.changeList = list
                                navController.navigate(Routes.CHANGE_CHOICE)
                            },
                        )
                    }
                }
                // The list at a change: "Nehmen" puts the chosen way into the overview and goes back to it.
                screen(Routes.CHANGE_CHOICE) {
                    val journey = Selection.journey
                    if (journey == null) {
                        LaunchedEffect(Unit) { navController.popBackStack() }
                    } else {
                        ChangeChoiceScreen(
                            journey = journey,
                            ride = Selection.changeRide,
                            list = Selection.changeList,
                            destination = Selection.destination,
                            onTake = { taken ->
                                Selection.journey = taken
                                navController.popBackStack()
                            },
                        )
                    }
                }
            }
        }
    }
}

/**
 * A page of the app: the destination [route] of the navigation, which comes in softly when it
 * opens (see watchScreenEnter) on top of the system's swipe between pages.
 */
private fun NavGraphBuilder.screen(route: String, content: @Composable () -> Unit) {
    composable(route) {
        // rv117: each page named for the watch walkthrough (WatchUiTags), its tags handed to the accessibility tree.
        Box(modifier = Modifier.fillMaxSize().watchScreenEnter().watchUiTagsAsIds().testTag(WatchUiTags.page(route))) { content() }
    }
}

/** The settings of the watch: the destination of the tile, the reminder before getting off, the style of the map, and a small "About". */
@Composable
fun SettingsScreen(onTileTarget: () -> Unit, onAccent: () -> Unit = {}, onHomeTileTarget: () -> Unit = {}) {
    val context = LocalContext.current
    val places by WatchStore.places.collectAsState()
    val phoneLink by WatchStore.phone.collectAsState()
    val listState = rememberScalingLazyListState(initialCenterItemIndex = 0)
    // r30wear: Next Stop on the phone as the edge button at the end of the list.
    ScreenScaffold(scrollInfoProvider = rememberTimeStays(listState), scrollIndicator = { ScrollIndicator(listState) }, edgeButton = { PhoneEdgeButton(phoneLink) }) { contentPadding ->
        // r37wear: no auto-centring above an edge button (Wear M3): the last item ends right above it, no gap.
        ScalingLazyColumn(autoCentering = null, state = listState, contentPadding = contentPadding, modifier = Modifier.fillMaxSize().fadeUnderTimeText(contentPadding.calculateTopPadding()).crownFocus()) {
            item { ListHeader { Text(stringResource(R.string.settings)) } }
            // The look of the app first: the new one, or the classic one as it was up to 0.4 (see Look.kt).
            item { LookChoice(onChoose = { classic -> WatchStore.chooseClassicDesign(context, classic) }) }
            item {
                // Follows the choice, which changes on the page opened from here.
                val chosenTarget by WatchStore.tileTargetChoice.collectAsState()
                val target = WatchStore.tileTarget(chosenTarget, places)
                val press = rememberWatchPress()
                Button(
                    onClick = onTileTarget,
                    modifier = Modifier.fillMaxWidth().then(press.modifier),
                    interactionSource = press.source,
                    colors = brandTonalButtonColors(),
                    label = { WordSafeLabel(stringResource(R.string.tile_target)) },
                    secondaryLabel = {
                        Text(target?.let { shownPlaceName(it) } ?: stringResource(R.string.tile_target_none), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                )
            }
            // r34tiles: the destination of the tile "Nach Hause" (home unless chosen).
            item {
                val chosenHome by WatchStore.homeTileTargetChoice.collectAsState()
                val homeTarget = WatchStore.homeTileTarget(chosenHome, places)
                val press = rememberWatchPress()
                Button(
                    onClick = onHomeTileTarget,
                    modifier = Modifier.fillMaxWidth().then(press.modifier),
                    interactionSource = press.source,
                    colors = brandTonalButtonColors(),
                    label = { WordSafeLabel(stringResource(R.string.r34_home_tile_target)) },
                    secondaryLabel = {
                        Text(homeTarget?.let { shownPlaceName(it) } ?: stringResource(R.string.tile_target_none), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                )
            }
            // How to get there from the watch face: the tile is one swipe away.
            item {
                Text(
                    stringResource(R.string.tile_target_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                )
            }
            item {
                val reminders by WatchStore.alightReminders.collectAsState()
                // A real switch at the end, the button stays tonal (r30wear): on or off at a glance.
                SettingSwitch(checked = reminders, label = stringResource(R.string.alight_reminders), onChange = { WatchStore.chooseAlightReminders(context, it) })
            }
            item {
                // The live departures of the start page, or the button "Departures nearby" alone.
                val live by WatchStore.liveDepartures.collectAsState()
                // A real switch at the end, the button stays tonal (r30wear): on or off at a glance.
                SettingSwitch(checked = live, label = stringResource(R.string.live_departures_setting), onChange = { WatchStore.chooseLiveDepartures(context, it) })
            }
            item {
                // All motion of the app, for older or slower watches (the system's setting counts as well).
                val animations by WatchStore.animations.collectAsState()
                // A real switch at the end, the button stays tonal (r30wear): on or off at a glance.
                SettingSwitch(checked = animations, label = stringResource(R.string.animations_setting), onChange = { WatchStore.chooseAnimations(context, it) })
            }
            item {
                // The complications and the trip's chip show the app's icon, or with this the complications their own (#253, #282).
                val stateIcons by WatchStore.stateIcons.collectAsState()
                // A real switch at the end, the button stays tonal (r30wear): on or off at a glance.
                SettingSwitch(checked = stateIcons, label = stringResource(R.string.r8wear_state_icons_setting), onChange = { WatchStore.chooseStateIcons(context, it) })
            }
            item {
                // The crown on the trip overview shows where in time the middle row is (#254; off: it just scrolls).
                val timeTravel by WatchStore.crownTimeTravel.collectAsState()
                // A real switch at the end, the button stays tonal (r30wear): on or off at a glance.
                SettingSwitch(checked = timeTravel, label = stringResource(R.string.r8wear_time_travel_setting), onChange = { WatchStore.chooseCrownTimeTravel(context, it) })
            }
            item {
                // A trip started on the phone opens the companion here by itself (off by default).
                val openCompanion by WatchStore.openCompanion.collectAsState()
                // A real switch at the end, the button stays tonal (r30wear): on or off at a glance.
                SettingSwitch(checked = openCompanion, label = stringResource(R.string.open_companion_setting), onChange = { WatchStore.chooseOpenCompanion(context, it) })
            }
            item {
                // What reached the watch from the phone's trip, and whether the companion can open
                // over the watch face: tells "the phone sends nothing" from "the watch may not show it".
                val openCompanion by WatchStore.openCompanion.collectAsState()
                val seen by WatchStore.lastPhoneTrip.collectAsState()
                val phone by WatchStore.phone.collectAsState()
                val last by CompanionAutoOpen.last.collectAsState()
                val lines = buildList {
                    // No phone: nothing of its trip can come.
                    if (phone == PhoneLink.NotConnected) add(stringResource(R.string.companion_status_no_phone))
                    if (phone == PhoneLink.NoApp) add(stringResource(R.string.companion_status_no_phone_app))
                    add(
                        if (seen.at <= 0L) {
                            stringResource(R.string.companion_status_never)
                        } else {
                            stringResource(if (seen.running) R.string.companion_status_running else R.string.companion_status_none, clock(seen.at))
                        },
                    )
                    // What keeps the companion from opening now (read afresh with every composition of the page).
                    if (openCompanion) CompanionAutoOpen.blocker(context)?.let { add(stringResource(outcomeText(it))) }
                    // What came of the last try, with its time.
                    last?.let { add(stringResource(R.string.companion_status_last, clock(it.at), stringResource(outcomeText(it.outcome)))) }
                }
                // As a small card of its own (r30wear).
                Text(
                    lines.joinToString("\n"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
            item {
                // Automatic, light, dark: each tap the next one.
                val style by WatchStore.mapStyle.collectAsState()
                val press5 = rememberWatchPress()
                Button(
                    onClick = { WatchStore.chooseMapStyle(context, MapStyleSetting.entries[(style.ordinal + 1) % MapStyleSetting.entries.size]) },
                    modifier = Modifier.fillMaxWidth().then(press5.modifier),
                    interactionSource = press5.source,
                    colors = brandTonalButtonColors(),
                    label = { WordSafeLabel(stringResource(R.string.map_style)) },
                    secondaryLabel = {
                        val name = when (style) {
                            MapStyleSetting.Auto -> R.string.map_style_auto
                            MapStyleSetting.Light -> R.string.map_style_light
                            MapStyleSetting.Dark -> R.string.map_style_dark
                        }
                        Text(stringResource(name), maxLines = 1)
                    },
                )
            }
            item {
                // rv142: the full-screen maps a little brighter while in front (for a dim room); off by default.
                val brighten by WatchStore.mapBrighten.collectAsState()
                // A real switch at the end, the button stays tonal (r30wear): on or off at a glance.
                SettingSwitch(
                    checked = brighten,
                    label = stringResource(R.string.rv142_map_brighten_setting),
                    onChange = { WatchStore.chooseMapBrighten(context, it) },
                    modifier = Modifier.testTag(WatchUiTags.SETTINGS_MAP_BRIGHTEN),
                )
            }
            item {
                // rv189: the crossed-out phone on the start page while no phone is there; on by default.
                val offNote by WatchStore.phoneOffNote.collectAsState()
                SettingSwitch(
                    checked = offNote,
                    label = stringResource(R.string.rv189_phone_off_setting),
                    onChange = { WatchStore.choosePhoneOffNote(context, it) },
                )
            }
            item {
                // rv191: a new map picture fades in softly; off for slower watches.
                val fade by WatchStore.mapFade.collectAsState()
                SettingSwitch(
                    checked = fade,
                    label = stringResource(R.string.rv191_map_fade_setting),
                    onChange = { WatchStore.chooseMapFade(context, it) },
                    modifier = Modifier.testTag(WatchUiTags.SETTINGS_MAP_FADE),
                )
            }
            // The accent of the watch (r30wear): as the phone's scheme, the Next Stop blue, or an own colour.
            item {
                val choice by WatchStore.accentChoice.collectAsState()
                val press9 = rememberWatchPress()
                Button(
                    onClick = onAccent,
                    modifier = Modifier.fillMaxWidth().then(press9.modifier),
                    interactionSource = press9.source,
                    colors = brandTonalButtonColors(),
                    icon = { AccentDot(Brand.Blue) },
                    label = { WordSafeLabel(stringResource(R.string.r30wear_accent)) },
                    secondaryLabel = { Text(stringResource(accentName(choice)), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
            // About, kept small: the version and the license. The watch has no browser, so the
            // licenses and data sources are in the phone app's settings ("About Next Stop").
            item { ListHeader { Text(stringResource(R.string.about_title), maxLines = 2) } }
            item {
                val version = remember(context) { appVersionName(context) }
                Note(stringResource(R.string.about_version, version) + "\n" + stringResource(R.string.about_open_source))
            }
            item { Note(stringResource(R.string.about_on_phone)) }
        }
    }
}

/** The version of the watch app as its store shows it ("0.1.1"), "?" where Android does not say. */
private fun appVersionName(context: Context): String =
    runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"

/**
 * Chooses the destination of the tile "To a favourite" among the favourites and saved
 * places of the phone; the tile is drawn again at once. [home] (r34tiles): the destination of
 * the tile "Nach Hause" instead.
 */
@Composable
fun TileTargetScreen(onChosen: () -> Unit, home: Boolean = false) {
    val context = LocalContext.current
    val places by WatchStore.places.collectAsState()
    val listState = rememberScalingLazyListState(initialCenterItemIndex = 0)
    val chosenTarget by WatchStore.tileTargetChoice.collectAsState()
    val chosenHome by WatchStore.homeTileTargetChoice.collectAsState()
    val chosen = if (home) WatchStore.homeTileTarget(chosenHome, places) else WatchStore.tileTarget(chosenTarget, places)
    ScreenScaffold(scrollInfoProvider = rememberTimeStays(listState), scrollIndicator = { ScrollIndicator(listState) }) { contentPadding ->
        ScalingLazyColumn(state = listState, contentPadding = contentPadding, modifier = Modifier.fillMaxSize().fadeUnderTimeText(contentPadding.calculateTopPadding()).crownFocus()) {
            item { ListHeader { Text(stringResource(if (home) R.string.r34_home_tile_target else R.string.tile_target), maxLines = 2) } }
            val options = (places.favorites + places.saved).distinctBy { it.place.id }
            if (options.isEmpty()) item { Note(stringResource(R.string.no_favorites)) }
            items(options) { option ->
                val press6 = rememberWatchPress()
                Button(
                    onClick = {
                        if (home) {
                            WatchStore.saveHomeTileTarget(context, option.place)
                            TileUpdates.onHomeTargetChanged(context)
                        } else {
                            WatchStore.saveTileTarget(context, option.place)
                            FavoriteTileService.requestUpdate(context)
                            Complications.onHomeChanged(context)
                        }
                        onChosen()
                    },
                    modifier = Modifier.fillMaxWidth().then(press6.modifier),
                    interactionSource = press6.source,
                    // The chosen one in the accent with a check (r30wear).
                    colors = if (option.place.id == chosen?.id) brandButtonColors() else brandTonalButtonColors(),
                    icon = if (option.place.id == chosen?.id) {
                        { Icon(painterResource(R.drawable.ic_check), contentDescription = null) }
                    } else {
                        null
                    },
                    label = { Text(option.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    secondaryLabel = placeSubline(option.label, option.place)?.let { name ->
                        { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    },
                )
            }
        }
    }
}

@Composable
fun PlaceButton(place: SyncedPlace, onClick: () -> Unit) {
    val secondary: (@Composable RowScope.() -> Unit)? = placeSubline(place.label, place.place)?.let { name ->
        { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
    val press7 = rememberWatchPress()
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().then(press7.modifier),
        interactionSource = press7.source,
        label = { Text(place.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        secondaryLabel = secondary,
    )
}

/**
 * The next step of a trip in a card (r30wear): a capsule in the colour of the line (the accent's
 * tint for a walk), "Your trip" small above what to do, the progress as a thin white bar, and
 * the minutes in a black disc at its end (lime within three minutes); on board also the small
 * ring of the way to the stop to get off (see TripRing.kt). Ink on the line colour as the phone.
 */
@Composable
fun TripCard(trip: TripSnapshot, onClick: () -> Unit) {
    // Minutes count down without new data.
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(15_000)
            tick++
        }
    }
    val now = if (tick >= 0) System.currentTimeMillis() else 0L
    if (Look.expressive) {
        ExpressiveTripCard(trip, now, onClick)
        return
    }
    val times = remember(trip.stops) { trip.stops.map { it.time } }
    val ride = if (trip.kind == StepKind.GetOff) rideProgress(times, now) else null
    val riding = trip.line != null && (trip.kind == StepKind.Board || trip.kind == StepKind.GetOff)
    val argb = lineArgb(trip.line, trip.product, trip.color)
    val ground = if (riding) Color(argb) else Brand.Tint
    val ink = if (riding) Color(onLineArgb(argb)) else MaterialTheme.colorScheme.onSurface
    val minutes = trip.time.let { minutesUntil(it, now) }
    val cardPress = rememberWatchPress()
    val shape = RoundedCornerShape(TRIP_CARD_CORNER)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(cardPress.modifier)
            .clip(shape)
            .background(ground)
            .clickable(interactionSource = cardPress.source, indication = LocalIndication.current, onClick = onClick)
            .semantics(mergeDescendants = true) { role = Role.Button }
            .padding(start = 13.dp, end = 5.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            // r40wear: no "Your trip" caption any more, the section label "Live trip" above the
            // card says it; its line goes to the step, which gets a third line (fewer ellipses).
            Text(
                text = stepText(trip),
                color = ink,
                fontSize = 14.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = TRIP_CARD_STEP_LINES,
                overflow = TextOverflow.Ellipsis,
            )
            // The progress of the whole trip in the ink of the ground on a faint track of it (r31wear):
            // dark on light line colours (the U4's yellow), white on dark ones, as the text above.
            Box(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color(onLineTrackArgb(ink.toArgb().toLong() and 0xFFFFFFFFL)))) {
                Box(Modifier.fillMaxWidth(trip.progress.coerceIn(0f, 1f)).height(3.dp).clip(RoundedCornerShape(2.dp)).background(ink))
            }
        }
        if (ride != null) {
            Spacer(Modifier.width(4.dp))
            Box(Modifier.size(40.dp).clip(CircleShape).background(Color.Black), contentAlignment = Alignment.Center) {
                RideRing(ride, trip.stops.size, ridingStopsLeft(trip.stopsLeft, times, now), Color(argb))
            }
        }
        Spacer(Modifier.width(4.dp))
        MinutesDisc(
            label = if (tick >= 0) minutesLabel(trip.time) else "",
            color = if (minutes <= SOON_MINUTES) Brand.Lime else Color.White,
            struck = false,
            roll = true,
            ambient = false,
            size = 40.dp,
        )
    }
}

// The corners of the trip card (also what StartPage keeps inside the round screen), and the lines of its step.
internal val TRIP_CARD_CORNER = 26.dp
private const val TRIP_CARD_STEP_LINES = 3

// Within this many minutes the countdown of the trip card is lime, as the departures (see minutesTone).
private const val SOON_MINUTES = 3L

@Composable
fun stepText(trip: TripSnapshot): String = when (trip.kind) {
    StepKind.Board -> when {
        trip.leave -> stringResource(R.string.step_leave, clock(trip.time))
        // The phone's ride state: the ride has probably gone, or the traveller waits at its stop.
        trip.missed && trip.line != null -> stringResource(R.string.step_missed, trip.line)
        trip.waiting -> stringResource(R.string.step_wait, trip.line ?: "", trip.place)
        else -> stringResource(R.string.step_board, trip.line ?: "", trip.place)
    }
    StepKind.GetOff -> stringResource(R.string.step_get_off, trip.place)
    StepKind.WalkToEnd -> stringResource(if (trip.walk?.cycling == true) R.string.step_cycle else R.string.step_walk, trip.place)
    StepKind.Arrived -> stringResource(R.string.arrived)
}

/** The short reason of an [CompanionAutoOpen.Outcome] for the status line of the settings. */
private fun outcomeText(outcome: CompanionAutoOpen.Outcome): Int = when (outcome) {
    CompanionAutoOpen.Outcome.Opened -> R.string.companion_outcome_opened
    CompanionAutoOpen.Outcome.AppInFront -> R.string.companion_outcome_in_front
    CompanionAutoOpen.Outcome.SettingOff -> R.string.companion_outcome_setting_off
    CompanionAutoOpen.Outcome.NotificationsOff -> R.string.companion_outcome_notifications_off
    CompanionAutoOpen.Outcome.ChannelMuted -> R.string.companion_outcome_channel_muted
    CompanionAutoOpen.Outcome.NoFullScreen -> R.string.companion_outcome_no_full_screen
}
