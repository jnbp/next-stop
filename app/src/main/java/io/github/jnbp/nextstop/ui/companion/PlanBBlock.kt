package io.github.jnbp.nextstop.ui.companion

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.AppPrefs
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.PLAN_B_EXIT_WINDOW_MILLIS
import io.github.jnbp.nextstop.data.PlanBForm
import io.github.jnbp.nextstop.data.PlanBOption
import io.github.jnbp.nextstop.data.TransferComfort
import io.github.jnbp.nextstop.data.WaysSearch
import io.github.jnbp.nextstop.data.journeyComfort
import io.github.jnbp.nextstop.data.planBAxisStart
import io.github.jnbp.nextstop.data.planBDetailTake
import io.github.jnbp.nextstop.data.PlanBGoal
import io.github.jnbp.nextstop.data.PlanBHeadWords
import io.github.jnbp.nextstop.data.planBGoal
import io.github.jnbp.nextstop.data.planBHeadPartial
import io.github.jnbp.nextstop.data.planBHeadWords
import io.github.jnbp.nextstop.data.planBSearchWaysNow
import io.github.jnbp.nextstop.data.planBExitPoints
import io.github.jnbp.nextstop.data.planBLaterPoints
import io.github.jnbp.nextstop.data.planBForm
import io.github.jnbp.nextstop.data.planBLevelView
import io.github.jnbp.nextstop.data.planBStartLevel
import io.github.jnbp.nextstop.data.PlanBAgeForm
import io.github.jnbp.nextstop.data.PlanBHeadFit
import io.github.jnbp.nextstop.data.planBHeadLayout
import io.github.jnbp.nextstop.data.planBHeadDetail
import io.github.jnbp.nextstop.data.planBPlanLevel
import io.github.jnbp.nextstop.data.planBPlanRoute
import io.github.jnbp.nextstop.data.planBPlanBroken
import io.github.jnbp.nextstop.data.planBSheetWays
import io.github.jnbp.nextstop.data.planBShown
import io.github.jnbp.nextstop.data.planBOptions
import io.github.jnbp.nextstop.data.planBShownJourney
import io.github.jnbp.nextstop.data.planBTaken
import io.github.jnbp.nextstop.ui.Alternatives
import io.github.jnbp.nextstop.ui.AppVisibility
import io.github.jnbp.nextstop.ui.ChartMark
import io.github.jnbp.nextstop.ui.ChartMarkTone
import io.github.jnbp.nextstop.ui.ChartMarks
import io.github.jnbp.nextstop.ui.Chevron
import io.github.jnbp.nextstop.ui.JourneyPreviewDialog
import io.github.jnbp.nextstop.ui.LevelSelector
import io.github.jnbp.nextstop.ui.LoadingRow
import io.github.jnbp.nextstop.ui.LocalBackdrop
import io.github.jnbp.nextstop.ui.LocalChartMarks
import io.github.jnbp.nextstop.ui.LocalPageInFront
import io.github.jnbp.nextstop.ui.MapFold
import io.github.jnbp.nextstop.ui.PlanBOverview
import io.github.jnbp.nextstop.ui.TripChange
import io.github.jnbp.nextstop.ui.TripState
import io.github.jnbp.nextstop.ui.UiTags
import io.github.jnbp.nextstop.ui.OfferReload
import io.github.jnbp.nextstop.ui.LiveOfferReload
import io.github.jnbp.nextstop.ui.offerKey
import io.github.jnbp.nextstop.data.planBStandAt
import io.github.jnbp.nextstop.data.planBAutoReloadDelayMillis
import io.github.jnbp.nextstop.data.planBAutoReloadRuns
import io.github.jnbp.nextstop.data.PLAN_B_AUTO_RELOAD_MILLIS
import android.os.SystemClock
import io.github.jnbp.nextstop.ui.badgeLine
import io.github.jnbp.nextstop.ui.connectionChoiceOn
import io.github.jnbp.nextstop.ui.clock
import io.github.jnbp.nextstop.ui.levelNameRes
import io.github.jnbp.nextstop.ui.levelStrongColor
import io.github.jnbp.nextstop.ui.lineColor
import io.github.jnbp.nextstop.ui.lineInk
import io.github.jnbp.nextstop.ui.theme.AppColors
import io.github.jnbp.nextstop.ui.uiTagsAsIds
import java.time.OffsetDateTime
import kotlinx.coroutines.delay

/*
 * rv76, "Plan B" under a change of the Live-Fahrt (the owner, canvas of 9.12.): one block in place of
 * the chips "Anschluss" and "Andere Wege". Folded, one row: "Plan B · 3 Wege ab hier · bester:
 * 4′ früher am Ziel". Unfolded, as the connections are set to show: the list view gives bars on a
 * shared time axis from now (variant E), the chart a small version of the real chart (variant F),
 * the current plan dashed on top or first. A tap picks a way (light green); only the picked one
 * shows its delta, its level and one filled "Nehmen". Below, "Alle in der Verbindungsübersicht ›"
 * opens a sheet with the real chart or list, its view toggle and level bar (variant G). The ways
 * come from data/PlanB.kt; the searches run only while the block is on screen.
 */

/**
 * rv90: Plan B in the journey detail before the trip (the overview's journey, the detail opened
 * from search results): folded by default, the other ways searched only once unfolded (see
 * planBSearchWaysNow), no early exits, and [onTake] (the change's legs kept, the rest from it)
 * replaces the journey on the page as a connection picked there does.
 */
internal class PlanBDetail(val onTake: (Int, Journey) -> Unit)

/** Plan B under [change] of the followed [journey]; [expanded] as CompanionOffers has it, [onToggle] folds or unfolds it. */
@Composable
internal fun PlanBBlock(
    journey: Journey,
    change: TripChange,
    now: OffsetDateTime,
    alternatives: Alternatives?,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    /** The runs of the vehicles (by trip id), for the stops of the ride on board where it names none. */
    courses: Map<String, io.github.jnbp.nextstop.data.TripCourse> = emptyMap(),
    /** rv90: the journey detail before the trip (null: the Live-Fahrt), see [PlanBDetail]. */
    detail: PlanBDetail? = null,
) {
    val context = LocalContext.current
    // The view the connections are set to: list → bars (E), chart → the small chart (F); rv99:
    // and the level of transfer times chosen there. Read again at each unfold, so a view or level
    // changed meanwhile on the connections page is followed.
    val prefs = remember(expanded) { AppPrefs(context) }
    // rv148: the form of the unfolded ways comes from "Plan B anzeigen als" (the list unless changed).
    val form = remember(expanded) { planBForm(prefs.planBView, prefs.connectionsList) }
    val listView = form == PlanBForm.Cards
    val chosenLevel = remember(expanded) { planBStartLevel(prefs.transferChoice, prefs.searchOptions.comfort) }
    val appInFront by AppVisibility.visible.collectAsState()
    val pageInFront = LocalPageInFront.current
    // Not keyed by the journey: a refresh that gives it another id (or another change) recomposes
    // the block in place without a new layout, so a fresh false would never be set back by
    // onGloballyPositioned and the age and searches would stand still on screen.
    var inView by remember { mutableStateOf(false) }
    // rv103: once unfolded, the searches made only then (other ways in the detail, getting off
    // earlier, staying on) are known: folded again the row counts them too, as the open block did.
    var opened by remember(journey.id, change.keepLegs) { mutableStateOf(false) }
    // rv103 review: keyed by the journey too, so a refresh that gives it another id while unfolded marks it opened again.
    LaunchedEffect(expanded, journey.id, change.keepLegs) { if (expanded) opened = true }
    val onScreen = appInFront && pageInFront && inView
    // The change the connecting departures are loaded for (the next one, or one picked).
    // Not in the detail before the trip: nothing is followed there.
    val active = detail == null && CompanionOffers.activeKeepLegs(journey, now) == change.keepLegs
    OtherWaysPart(journey = journey, change = change, now = now, onTake = null) { view ->
        // The other ways from the change stop: searched once the block of the change ahead is on
        // screen (or one is unfolded; in the detail before the trip only unfolded, see
        // planBSearchWaysNow); searched again by OtherWaysPart only while in view.
        LaunchedEffect(onScreen, active, expanded, view.search) {
            if (planBSearchWaysNow(onScreen, active, expanded, view.search, lazy = detail != null)) OtherWaysSearch.search(context, journey, change)
        }
        // rv90: in the detail a search under way ends when the block leaves (the page closed, scrolled away).
        if (detail != null) {
            DisposableEffect(journey.id, change.keepLegs) {
                onDispose { OtherWaysSearch.cancel(journey, change.keepLegs) }
            }
        }
        // The other ways search again by themselves (each minute, OtherWaysPart) only while Plan B
        // is unfolded: a folded row on screen keeps what the first search found.
        LaunchedEffect(expanded, view.open) {
            if (view.open != expanded) OtherWaysSearch.setOpen(journey, change.keepLegs, expanded)
        }
        // Getting off earlier: the next stops of the ride on board, searched while on screen, capped.
        val minute = Math.floorDiv(now.toEpochSecond(), 60L)
        val liveCourse = change.arriving.tripId?.let { courses[it] }
        // rv96: the run of the vehicle beyond the change, for staying on; loaded only while unfolded.
        val loadedCourse = PlanBCourses.get(change.arriving.tripId)
        val course = liveCourse ?: loadedCourse
        LaunchedEffect(expanded, change.arriving.tripId, liveCourse == null) {
            val trip = change.arriving.tripId
            if (expanded && liveCourse == null && trip != null) PlanBCourses.want(context, trip)
        }
        // rv96: before the trip getting off earlier is offered too, but only searched while unfolded.
        val points = remember(journey, change.keepLegs, minute, course, detail != null && (expanded || opened)) {
            when {
                detail == null -> planBExitPoints(journey, change.keepLegs, now, course = course)
                expanded || opened -> planBExitPoints(journey, change.keepLegs, now, course = course, anyTime = true)
                else -> emptyList()
            }
        }
        // rv96: staying on beyond the change: unfolded, or in the Live-Fahrt on screen with the run known already.
        val laterWanted = expanded || opened || (detail == null && liveCourse != null)
        val laterPoints = remember(journey, change.keepLegs, minute, course, laterWanted) {
            if (laterWanted) planBLaterPoints(journey, change.keepLegs, course, now) else emptyList()
        }
        val to = journey.legs.last().toPlace
        LaunchedEffect(onScreen, laterPoints, expanded) {
            if (!onScreen || laterPoints.isEmpty() || to == null) return@LaunchedEffect
            while (true) {
                PlanBLaterSearch.ask(context, laterPoints, to, fresh = expanded)
                delay(PLAN_B_EXIT_WINDOW_MILLIS / 4)
            }
        }
        LaunchedEffect(onScreen, points, expanded) {
            if (!onScreen || points.isEmpty() || to == null) return@LaunchedEffect
            while (true) {
                // Folded, each stop is asked once; unfolded again when its live minute moved.
                PlanBExitSearch.ask(context, points, to, fresh = expanded)
                delay(PLAN_B_EXIT_WINDOW_MILLIS / 4)
            }
        }
        // The connecting departures only where the setting offers them ("Anschlusswahl"), as the chip did.
        val offer = alternatives?.takeIf { it.keepLegs == change.keepLegs && connectionChoiceOn.value }
        val connections = offer?.takeIf { !it.loading && !it.failed }?.options.orEmpty()
        val ways = view.ways.map { it.first }
        val exits = points.mapNotNull { point -> PlanBExitSearch.found(point)?.let { point to it } }
        val laters = laterPoints.mapNotNull { point -> PlanBLaterSearch.found(point)?.let { point to it } }
        val options = remember(journey, change.keepLegs, connections, ways, exits, laters) {
            planBOptions(journey, change.keepLegs, connections, ways, exits, laters)
        }
        // rv99: at the level chosen for the connections (the small chart's bar widens it for this
        // block); the folded row counts the very ways the unfolded block shows.
        // rv99 review: null until the user picks a level on the bar (then taken as it is, see planBLevelView).
        var pickedLevel by remember(journey.id, change.keepLegs, chosenLevel) { mutableStateOf<TransferComfort?>(null) }
        val levelView = remember(options, chosenLevel, pickedLevel) { planBLevelView(options, chosenLevel, pickedLevel) }
        val level = levelView.level
        val atLevel = levelView.options
        // rv95: the ways that matter (sooner, then later ones only while they add something); the sheet has all.
        val planBroken = remember(journey, change.keepLegs) { planBPlanBroken(journey, change.keepLegs) }
        val inline = remember(atLevel, journey, change.keepLegs) {
            planBShown(atLevel, planBPlanRoute(journey, change.keepLegs), planBPlanLevel(journey, change.keepLegs), planBroken)
        }
        val searching = view.search == WaysSearch.Loading || offer?.loading == true || PlanBExitSearch.searching(points) || PlanBLaterSearch.searching(laterPoints)
        var pickedKey by remember(journey.id, change.keepLegs) { mutableStateOf<String?>(null) }
        // Where the ways are drawn from: now in the Live-Fahrt; before the trip the ride into the
        // change (hours ahead maybe; what comes before it is the same for every way), see planBAxisStart.
        val from = if (detail != null) planBAxisStart(journey, change.keepLegs, now) else now
        var sheetOpen by remember(journey.id, change.keepLegs) { mutableStateOf(false) }
        val take: (PlanBOption) -> Unit = { option ->
            if (detail != null) {
                // rv90: it replaces the journey on the page (and picks it in the overview), as a connection picked there does.
                planBDetailTake(option)?.let { (keepLegs, rest) -> detail.onTake(keepLegs, rest) }
            } else {
                // From the journey as TripState has it, so nothing of the live data is lost.
                val latest = TripState.journey.value
                if (latest != null && latest.legs.size == journey.legs.size) TripState.journey.value = planBTaken(latest, option)
            }
            OtherWaysSearch.forget(journey, change.keepLegs)
            pickedKey = null
            sheetOpen = false
        }
        // rv112: when the shown Plan B data last came in (wall clock), for the age in the head.
        val waysFound = view.foundAt.takeIf { view.search == WaysSearch.Done }
        val waysAt = remember(waysFound) { waysFound?.let { System.currentTimeMillis() - (SystemClock.elapsedRealtime() - it) } }
        val offerAt = offer?.takeIf { !it.loading && !it.failed }?.let { OfferReload.answeredAt(offerKey(journey.id, change.keepLegs), it.madeAt) }
        val standAt = planBStandAt(waysAt, offerAt, PlanBExitSearch.foundAt(points), PlanBLaterSearch.foundAt(laterPoints))
        // rv144watchplanb: the ways this block shows under the change ahead of the Live-Fahrt go to the watch
        // too (with the trip state, only when they changed): what was found here anyway, nothing searched for it.
        if (detail == null && active) {
            val unfoldsByItself = CompanionLayout.pickers != io.github.jnbp.nextstop.data.PickerMode.Folded
            LaunchedEffect(journey.id, change.keepLegs, inline, standAt, unfoldsByItself) {
                io.github.jnbp.nextstop.wear.WatchPlanBFeed.offer(journey, change.keepLegs, inline, standAt ?: System.currentTimeMillis(), unfoldsByItself)
            }
        }
        // rv112: a reload of what Plan B has searched so far, now (guarded, see planBTap); rv132: by a
        // long press on the head (or its TalkBack action "Neu laden"):
        // the connections of the detail by its loop, the other ways where searched, the stops.
        val reload: () -> Unit = {
            val tap = PlanBReload.tap()
            if (tap.accepted) {
                if (detail != null) OfferReload.ask() else if (offer != null) LiveOfferReload.ask()
                if (view.search == WaysSearch.Done || view.search == WaysSearch.Failed) view.onRefresh()
                if (to != null) {
                    PlanBExitSearch.askNow(context, points, to, tap.bypassCap)
                    PlanBLaterSearch.askNow(context, laterPoints, to, tap.bypassCap)
                }
            }
        }
        // Plan B of the followed trip searches again by itself each minute while it is on screen
        // (the app and the trip page in front, the block in view; nothing in the background): the
        // other ways where searched and the stops of the ride, the same path as the long press but
        // without its guard. The connecting departures reload by their own loop (see LiveOfferReload).
        val autoReload: () -> Unit = {
            // The other ways only where they are a minute old themselves (unfolded they search again each minute anyway).
            val waysOld = waysAt == null || System.currentTimeMillis() - waysAt >= PLAN_B_AUTO_RELOAD_MILLIS
            if (view.search == WaysSearch.Failed || (view.search == WaysSearch.Done && waysOld)) view.onRefresh()
            if (to != null) {
                PlanBExitSearch.askNow(context, points, to, bypassCap = false)
                PlanBLaterSearch.askNow(context, laterPoints, to, bypassCap = false)
            }
        }
        val autoRuns = planBAutoReloadRuns(followed = detail == null, appInFront = appInFront, pageInFront = pageInFront, inView = inView)
        val latestStandAt by rememberUpdatedState(standAt)
        val latestAutoReload by rememberUpdatedState(autoReload)
        val lastAuto = remember(journey.id, change.keepLegs) { arrayOf<Long?>(null) }
        LaunchedEffect(autoRuns, journey.id, change.keepLegs) {
            if (!autoRuns) return@LaunchedEffect
            while (true) {
                val wait = planBAutoReloadDelayMillis(System.currentTimeMillis(), latestStandAt, lastAuto[0])
                if (wait > 0L) {
                    delay(wait)
                    continue
                }
                lastAuto[0] = System.currentTimeMillis()
                latestAutoReload()
            }
        }
        // rv112 review: the age shows any search of Plan B as one (rv132: it dims), the ones by a reload too
        // (the other ways searched again, the connections reloaded), not only the first ones.
        val freshSearching = searching || view.searching ||
            (if (detail != null) OfferReload.reloading.value else offer != null && LiveOfferReload.reloading.value)
        Column(
            modifier = modifier
                .fillMaxWidth()
                .onGloballyPositioned { coordinates ->
                    val bounds = coordinates.boundsInWindow()
                    val shown = bounds.width > 0f && bounds.height > 0f
                    if (shown != inView) inView = shown
                }
                .then(view.trackView),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // rv103: folded before the first unfold, part of the ways is not searched yet (see planBHeadPartial): no count then.
            val partial = planBHeadPartial(expanded, opened, lazy = detail != null, view.search, laterKnown = liveCourse != null)
            // rv124 (design A): folded and unfolded alike, the age sits at the right of the head
            // ("vor 10 s" before the arrow). rv132: as plain text; the whole head folds on a tap, a long
            // press on it reloads.
            PlanBHead(inline, searching, view.search, expanded, onToggle, partial, standAt = standAt, onScreen = onScreen, onReload = reload) { form ->
                PlanBAgeText(standAt, freshSearching, onScreen, form)
            }
            MapFold(open = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    when {
                        options.isEmpty() && searching -> LoadingRow(text = stringResource(R.string.rv76_searching), compact = true)
                        options.isEmpty() && view.search == WaysSearch.Failed -> Text(
                            text = stringResource(R.string.rv76_failed),
                            color = AppColors.Blue,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(role = Role.Button, onClick = view.onRetry)
                                .defaultMinSize(minHeight = 44.dp)
                                .padding(horizontal = 4.dp, vertical = 12.dp),
                        )
                        options.isEmpty() -> Text(text = stringResource(R.string.rv76_none), color = AppColors.Muted, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 4.dp))
                        else -> Unit
                    }
                    // rv99 review: a tighter level standing in for the chosen one is named, in both forms.
                    // rv130 review: it names the chosen level, so only while the levels are a choice of the user.
                    if (options.isNotEmpty() && levelView.standIn && io.github.jnbp.nextstop.ui.LocalLevelsShown.current) PlanBStandInNote(chosenLevel, level)
                    // rv148: the list (the default) or the small chart, by "Plan B anzeigen als"; a change of the form fades over.
                    if (options.isNotEmpty()) {
                        val animate = io.github.jnbp.nextstop.ui.rememberAnimationsOn()
                        AnimatedContent(
                            targetState = form,
                            transitionSpec = {
                                if (animate) {
                                    (fadeIn(tween(PLAN_B_FORM_FADE_MILLIS)) togetherWith fadeOut(tween(PLAN_B_FORM_FADE_MILLIS / 2)))
                                        .using(SizeTransform(clip = true))
                                } else {
                                    EnterTransition.None togetherWith ExitTransition.None
                                }
                            },
                            label = "planBForm",
                        ) { shown ->
                            // AnimatedContent lays its content in a box: the level bar, the ways and the pick row go under each other.
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                PlanBWays(journey, inline, now, pickedKey, { pickedKey = it }, take, from, level, listView = shown == PlanBForm.Cards) { pickedLevel = it }
                            }
                        }
                    }
                    if (options.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.rv76_all),
                            color = AppColors.Blue,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            modifier = Modifier
                                .testTag(UiTags.PLAN_B_ALL)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(role = Role.Button) { sheetOpen = true }
                                .defaultMinSize(minHeight = 44.dp)
                                .padding(horizontal = 4.dp, vertical = 12.dp),
                        )
                    }
                }
            }
        }
        if (sheetOpen) {
            // The ways of the block and the rest from the change stop, not every way that was ever found (see planBSheetWays).
            PlanBSheet(journey, change, remember(options, inline, planBroken) { planBSheetWays(options, inline, planBroken) }, now, listView, take, from, level) { sheetOpen = false }
        }
    }
}

/**
 * The folding row: "Plan B · 5 Wege · bis 7′ früher", the age ("vor 10 s", rv124: always) and the
 * arrow (rv95: short enough for one line; where it still does not fit, the count goes before the gain
 * is cut). rv124 review: the words and the age share the room by planBHeadLayout: the count goes
 * first, then the age gets shorter ("10 s"), then it goes (rv132); only then the gain is cut.
 *
 * rv132 (the owner 11.12.: the refresh button lay where the head is tapped to unfold): the whole row
 * folds and unfolds on a tap; a long press on it reloads Plan B now ([onReload], with the long press's
 * own haptic tick), a quiet power feature; TalkBack offers it as the custom action "Neu laden".
 */
@Composable
private fun PlanBHead(
    options: List<PlanBOption>,
    searching: Boolean,
    search: WaysSearch,
    expanded: Boolean,
    onToggle: () -> Unit,
    partial: Boolean = false,
    /** rv124 review: when the age of [trailing] counts from (null: nothing in yet, no age; see PlanBAgeText). */
    standAt: Long? = null,
    /** rv124 review: whether the age goes on (see PlanBAgeText). */
    onScreen: Boolean = false,
    /** rv132: what a long press on the head (and the TalkBack action "Neu laden") does: reload Plan B now; null: nothing. */
    onReload: (() -> Unit)? = null,
    /** rv124: before the arrow, the age of the ways (see PlanBAgeText), in the form that fits. */
    trailing: @Composable (PlanBAgeForm) -> Unit = {},
) {
    val words = planBHeadWords(options, searching, search, partial)
    val count = (words as? PlanBHeadWords.Ways)?.let { pluralStringResource(R.plurals.rv95_ways, it.summary.count, it.summary.count) }
    val gain = (words as? PlanBHeadWords.Ways)?.let { gainText(it.summary.bestDeltaMinutes) }
    val plain = when (words) {
        is PlanBHeadWords.Ways -> null
        PlanBHeadWords.Searching -> stringResource(R.string.rv76_searching)
        PlanBHeadWords.None -> stringResource(R.string.rv76_none)
        PlanBHeadWords.Blank -> null
        // rv131 review: "…" read as a search that never ends (Warsaw, "Plan B · …" beside "vor 25 s"): the
        // folded row searches nothing more by design (see planBHeadPartial); it says where the rest comes.
        PlanBHeadWords.Partial -> stringResource(R.string.rv131_planb_partial)
    }
    val title = stringResource(R.string.r6c_plan_b)
    val action = stringResource(if (expanded) R.string.rv76_close else R.string.rv76_open)
    val reloadLabel = stringResource(R.string.rv132_planb_reload)
    val ticks = io.github.jnbp.nextstop.ui.rememberTicks()
    val style = LocalTextStyle.current.merge(TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 13.sp))
    val measurer = rememberTextMeasurer()
    Row(
        modifier = Modifier
            .testTag(UiTags.PLAN_B_ROW)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(AppColors.Card)
            // rv132: a tap folds, a long press reloads. rv139: its tick is the app's own (rememberTicks),
            // so it follows "Haptik bei Bedienung"; the system tick of combinedClickable stays off.
            .combinedClickable(
                role = Role.Button,
                onClickLabel = action,
                onLongClickLabel = if (onReload == null) null else reloadLabel,
                onLongClick = onReload?.let { reload -> ticks.longPressed(reload) },
                hapticFeedbackEnabled = false,
                onClick = onToggle,
            )
            .semantics(mergeDescendants = true) {
                heading()
                stateDescription = action
                if (onReload != null) customActions = listOf(CustomAccessibilityAction(reloadLabel) { onReload(); true })
            }
            .defaultMinSize(minHeight = 48.dp)
            .padding(start = 14.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PLAN_B_HEAD_GAP),
    ) {
        Text(text = title, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
        // rv124 review: the words and the age share what is left beside the title and the arrow
        // (planBHeadLayout): the count goes first, then the age gets shorter ("10 s"), then it goes
        // (rv132); only then the gain is cut. Measured with the widest age of its unit
        // ("vor 59 s", from a minute on "vor 88 min"), so the head does not recompose with each tick
        // of the age (only the age does; the head once, when the age turns to minutes).
        val minutes = planBAgeInMinutes(standAt, onScreen)
        BoxWithConstraints(modifier = Modifier.weight(1f)) {
            val ageStyle = LocalTextStyle.current.merge(TextStyle(fontSize = PLAN_B_AGE_SIZE))
            val ageFullText = stringResource(if (minutes) R.string.rv112_fresh_short_minutes else R.string.rv112_fresh_short_seconds, if (minutes) 88 else 59)
                .takeIf { standAt != null }
            val ageShortText = stringResource(if (minutes) R.string.rv124_age_short_minutes else R.string.rv124_age_short_seconds, if (minutes) 88 else 59)
            val words = if (count != null && gain != null) "· $gain" else plain?.let { "· $it" } ?: ""
            val both = if (count != null && gain != null) "· " + planBHeadDetail(count, gain, PlanBHeadFit.Both) else null
            val density = LocalDensity.current
            val layout = remember(both, words, ageFullText, ageShortText, style, ageStyle, constraints.maxWidth, density) {
                fun width(text: String, with: TextStyle) = measurer.measure(text, with, maxLines = 1, softWrap = false).size.width.toFloat()
                // The room of the age with its gap to the words (rv132: its words alone, no mark).
                val gap = with(density) { PLAN_B_HEAD_GAP.toPx() }
                fun age(text: String) = gap + width(text, ageStyle)
                planBHeadLayout(
                    available = constraints.maxWidth.toFloat(),
                    bothWidth = both?.let { width(it, style) },
                    wordsWidth = width(words, style),
                    ageFull = ageFullText?.let { age(it) },
                    ageShort = age(ageShortText),
                )
            }
            val text = if (both != null && layout.fit == PlanBHeadFit.Both) both else words
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(PLAN_B_HEAD_GAP),
            ) {
                Text(
                    text = text,
                    style = style,
                    color = AppColors.Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                trailing(layout.age)
            }
        }
        Chevron(open = expanded)
    }
}

/** The gain of the folded row: "bis 7′ früher", "gleiche Ankunft", "frühestens +6′". */
@Composable
private fun gainText(delta: Long): String = when (planBGoal(delta)) {
    PlanBGoal.Earlier -> stringResource(R.string.rv95_gain_earlier, (-delta).toInt())
    PlanBGoal.Later -> stringResource(R.string.rv95_gain_later, delta.toInt())
    PlanBGoal.Same -> stringResource(R.string.rv95_gain_same)
}

/** "4′ früher", "8′ später als jetzt" ([long]) or "8′ später", "gleich". */
@Composable
private fun deltaText(delta: Long, long: Boolean): String = when {
    delta < 0 -> stringResource(R.string.rv76_earlier, (-delta).toInt())
    delta > 0 -> stringResource(if (long) R.string.rv76_later_than_now else R.string.rv76_later, delta.toInt())
    else -> stringResource(R.string.rv76_same)
}

/** What a screen reader says of an option: where to get off (early exit), lines, arrival, delta, level. */
@Composable
private fun optionSpoken(option: PlanBOption): String {
    val lines = option.rest.rides.joinToString(" → ") { badgeLine(it.line) ?: it.product }
    val said = if (io.github.jnbp.nextstop.ui.levelWordShown(option.level, io.github.jnbp.nextstop.ui.LocalLevelsShown.current)) {
        stringResource(R.string.rv76_option_spoken, lines, option.arrival.clock(), deltaText(option.deltaMinutes, long = true), stringResource(levelNameRes(option.level)))
    } else {
        stringResource(R.string.rv130_option_spoken, lines, option.arrival.clock(), deltaText(option.deltaMinutes, long = true))
    }
    val stop = option.exitName ?: return said
    // rv96: staying on beyond the change says where to change, then the way.
    return if (option.staysOn) stringResource(R.string.rv96_stay_on, stop, lines) + ". " + said else stringResource(R.string.rv76_exit, stop, said)
}

/** rv96: where an exit option changes: "Früher aussteigen in Y · dann …" or "Weiterfahren bis X, dort in … umsteigen". */
@Composable
private fun exitLabel(option: PlanBOption, stop: String): String {
    val then = option.rest.rides.firstOrNull()?.let { badgeLine(it.line) ?: it.product }.orEmpty()
    return stringResource(if (option.staysOn) R.string.rv96_stay_on else R.string.rv76_exit, stop, then)
}

/**
 * Variant F (the chart view): the real chart of the connections, small: the plan dashed as the
 * first column ("jetzt"), each way a column with its delta under the arrival, the level bar above.
 * rv148: with [listView] a list instead (the default of "Plan B anzeigen
 * als"), the plan dashed first and each way's delta, as tall as they need up to [LIST_MAX_HEIGHT];
 * rv156: compact rows of two lines (PlanBCompactList), the picked one opening its "Nehmen" row.
 */
@Composable
private fun PlanBWays(
    journey: Journey,
    options: List<PlanBOption>,
    now: OffsetDateTime,
    pickedKey: String?,
    onPick: (String?) -> Unit,
    onTake: (PlanBOption) -> Unit,
    /** rv92: where the columns start (now in the Live-Fahrt, see planBAxisStart before the trip). */
    from: OffsetDateTime = now,
    /** rv99: the level of the block (the one chosen for the connections, see planBAtLevel); [options] are of it already. */
    level: TransferComfort = TransferComfort.VeryRisky,
    /** rv148: the rows of the connections list instead of the small chart. */
    listView: Boolean = false,
    onLevel: (TransferComfort) -> Unit = {},
) {
    val shown = options
    // rv100: the compact bar of Plan B.
    LevelSelector(level = level, onLevel = onLevel, height = 32.dp, compact = true)
    if (shown.isEmpty()) Text(text = stringResource(R.string.rv76_none), color = AppColors.Muted, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 4.dp))
    if (listView) {
        // rv156: the picked way's "Nehmen" row opens under its compact row, not under the list.
        PlanBChart(
            journey, shown, now, pickedKey, onPick, listView = true,
            modifier = Modifier.testTag(UiTags.PLAN_B_LIST).fillMaxWidth().heightIn(max = LIST_MAX_HEIGHT),
            from = from,
            rowTag = UiTags.PLAN_B_OPTION,
            pickedContent = { option -> PlanBPicked(option, onTake) },
        )
    } else {
        PlanBChart(journey, shown, now, pickedKey, onPick, listView = false, modifier = Modifier.testTag(UiTags.PLAN_B_CHART).fillMaxWidth().height(COLUMNS_HEIGHT), from = from)
    }
    if (!listView) shown.firstOrNull { it.key == pickedKey }?.let { option -> PlanBPicked(option, onTake) }
}

/** The picked way: where an exit changes (the chart names no stops), then its "Nehmen" row. */
@Composable
private fun PlanBPicked(option: PlanBOption, onTake: (PlanBOption) -> Unit) {
    Column {
        // rv96: where an exit changes is said above its take row.
        option.exitName?.let { stop ->
            Text(
                text = exitLabel(option, stop),
                color = AppColors.Ink,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp).clearAndSetSemantics { },
            )
        }
        PlanBPickRow(option, onTake)
    }
}

/** The real chart (or list) of the connections with the plan first and dashed and each way's delta (see LocalChartMarks). */
@Composable
private fun PlanBChart(
    journey: Journey,
    options: List<PlanBOption>,
    now: OffsetDateTime,
    pickedKey: String?,
    onPick: (String?) -> Unit,
    listView: Boolean,
    modifier: Modifier,
    /** rv92: the ways are drawn from here on (now in the Live-Fahrt; before the trip see planBAxisStart). */
    from: OffsetDateTime = now,
    /** rv148: a test tag on each row of the list (the inline block's, for the walkthrough). */
    rowTag: String? = null,
    /** rv156: the take row under the picked row of the list. */
    pickedContent: (@Composable (PlanBOption) -> Unit)? = null,
) {
    val minute = Math.floorDiv(from.toEpochSecond(), 60L)
    val plan = remember(journey, minute) { planBShownJourney(journey, from) }
    val shown = remember(options, minute) { options.map { it to planBShownJourney(it.whole, from) } }
    // rv95 (the owner asked what the dashed column means): it is named under its arrival, not "jetzt".
    val planWord = stringResource(R.string.rv95_your_plan)
    val notes = HashMap<String, ChartMark>()
    notes[plan.id] = ChartMark(planWord, ChartMarkTone.Now)
    for ((option, column) in shown) {
        val tone = if (option.deltaMinutes < 0) ChartMarkTone.Sooner else ChartMarkTone.Later
        notes[column.id] = ChartMark(deltaText(option.deltaMinutes, long = false), tone)
    }
    val levels = remember(plan, shown) { mapOf(plan.id to journeyComfort(plan)) + shown.associate { (option, column) -> column.id to option.level } }
    val byId = shown.associate { (option, column) -> column.id to option.key }
    val pickedId = shown.firstOrNull { it.first.key == pickedKey }?.second?.id
    Box(modifier = modifier) {
        CompositionLocalProvider(LocalChartMarks provides ChartMarks(notes, plan.id)) {
            PlanBOverview(
                journeys = listOf(plan) + shown.map { it.second },
                selectedId = pickedId,
                levels = levels,
                now = now,
                listView = listView,
                onSelect = { id -> onPick(byId[id]) },
                modifier = if (listView) Modifier.fillMaxWidth() else Modifier.fillMaxSize(),
                rowTag = rowTag,
                pickedContent = if (pickedContent == null) null else @Composable { id: String ->
                    val option = shown.firstOrNull { it.second.id == id }?.first
                    if (option != null) pickedContent(option)
                },
            )
        }
    }
}

/** The picked way: its first line, "an 10:18 · 4′ früher", its level, and one filled "Nehmen". */
@Composable
private fun PlanBPickRow(option: PlanBOption, onTake: (PlanBOption) -> Unit) {
    val ride = option.rest.rides.firstOrNull()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (ride != null) {
            val ground = lineColor(ride)
            Text(
                text = badgeLine(ride.line) ?: ride.product,
                color = lineInk(ride, ground),
                fontWeight = FontWeight.ExtraBold,
                fontSize = 12.sp,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .clip(RoundedCornerShape(7.dp))
                    .background(ground)
                    .padding(horizontal = 6.dp, vertical = 1.dp),
            )
        }
        Text(
            text = stringResource(R.string.rv76_arrival_delta, option.arrival.clock(), deltaText(option.deltaMinutes, long = true)),
            color = if (option.deltaMinutes < 0) AppColors.Early else AppColors.Ink,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        // rv130: the level word only while the levels are a choice of the user (see LocalLevelsShown);
        // without the choice "Knapp" and "Sprint" still warn, as over the chart's columns (see levelWordShown).
        if (io.github.jnbp.nextstop.ui.levelWordShown(option.level, io.github.jnbp.nextstop.ui.LocalLevelsShown.current)) {
            Text(
                text = stringResource(levelNameRes(option.level)),
                color = levelStrongColor(option.level),
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                maxLines = 1,
            )
        }
        PlanBTakeButton(stringResource(R.string.rv76_take)) { onTake(option) }
    }
}

/** The one filled take button of Plan B (≥ 44 dp high). */
@Composable
private fun PlanBTakeButton(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .testTag(UiTags.PLAN_B_TAKE)
            .clip(RoundedCornerShape(22.dp))
            .background(if (enabled) AppColors.Blue else AppColors.Chip)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .defaultMinSize(minHeight = 44.dp)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (enabled) AppColors.OnBlue else AppColors.Muted,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/**
 * Variant G: "Alle in der Verbindungsübersicht ›", a sheet with the real chart or list of the
 * connections from the change stop, now: its view toggle, its level bar, the plan first and
 * dashed, every way with its delta, and "Vorschau" / "<Linie> nehmen" for the one picked.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlanBSheet(
    journey: Journey,
    change: TripChange,
    options: List<PlanBOption>,
    now: OffsetDateTime,
    listView: Boolean,
    onTake: (PlanBOption) -> Unit,
    /** rv92: where the chart of the sheet starts (now in the Live-Fahrt; before the trip see planBAxisStart). */
    from: OffsetDateTime,
    /** rv99: the level of the block it opens from (see planBAtLevel). */
    startLevel: TransferComfort,
    onClose: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var list by remember { mutableStateOf(listView) }
    var level by remember { mutableStateOf(startLevel) }
    var pickedKey by remember { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf<PlanBOption?>(null) }
    val shown = options.filter { it.level.ordinal <= level.ordinal }
    val picked = shown.firstOrNull { it.key == pickedKey }
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = sheetState,
        containerColor = AppColors.PlainGround,
        contentColor = AppColors.Ink,
    ) {
        // A sheet is a window of its own: the picture of the map does not line up behind it.
        CompositionLocalProvider(LocalBackdrop provides null) {
            Column(
                modifier = Modifier
                    .testTag(UiTags.PLAN_B_SHEET)
                    .uiTagsAsIds()
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.rv76_sheet_title, change.stop.name),
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ViewChip(stringResource(R.string.view_chart), !list) { list = false }
                    ViewChip(stringResource(R.string.view_list), list) { list = true }
                }
                LevelSelector(level = level, onLevel = { level = it }, compact = true)
                PlanBChart(journey, shown, now, pickedKey, { pickedKey = it }, listView = list, modifier = Modifier.fillMaxWidth().height(SHEET_HEIGHT), from = from)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.rv76_preview),
                        color = if (picked != null) AppColors.Blue else AppColors.Muted,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(22.dp))
                            .clickable(enabled = picked != null, role = Role.Button) { preview = picked }
                            .defaultMinSize(minHeight = 44.dp)
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                    )
                    Spacer(Modifier.weight(1f))
                    val line = picked?.rest?.rides?.firstOrNull()?.let { badgeLine(it.line) ?: it.product }
                    PlanBTakeButton(
                        label = if (line != null) stringResource(R.string.rv76_take_line, line) else stringResource(R.string.rv76_take),
                        enabled = picked != null,
                    ) { picked?.let(onTake) }
                }
            }
        }
    }
    preview?.let { option ->
        JourneyPreviewDialog(
            caption = stringResource(R.string.r6c_plan_b),
            title = stringResource(R.string.arrival_at, option.arrival.clock()),
            journey = option.whole,
            now = now,
            onTake = {
                preview = null
                onTake(option)
            },
            onIgnore = null,
            onClose = { preview = null },
        )
    }
}

/** A chip of the view toggle of the sheet (chart or list), read out as selected or not. */
@Composable
private fun ViewChip(text: String, on: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(22.dp))
            .background(if (on) AppColors.Blue else AppColors.Card)
            .selectable(selected = on, role = Role.Tab, onClick = onClick)
            .defaultMinSize(minHeight = 44.dp)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, color = if (on) AppColors.OnBlue else AppColors.Ink, fontWeight = FontWeight.Bold, fontSize = 13.sp)
    }
}

// rv148: the most height of the list of Plan B unfolded (it scrolls within beyond), and the fade between the forms.
private val LIST_MAX_HEIGHT: Dp = 420.dp
private const val PLAN_B_FORM_FADE_MILLIS = 220

// The height of the small chart of variant F, and of the chart or list in the sheet (variant G).
private val COLUMNS_HEIGHT: Dp = 250.dp
private val SHEET_HEIGHT: Dp = 440.dp

/** rv99 review: "Keine Wege bei Normal – gezeigt: Sprint": the block shows a tighter level than the one chosen (see planBLevelView). */
@Composable
private fun PlanBStandInNote(chosen: TransferComfort, shown: TransferComfort) {
    Text(
        text = stringResource(
            R.string.rv99_plan_b_stand_in,
            stringResource(io.github.jnbp.nextstop.ui.levelNameRes(chosen)),
            stringResource(io.github.jnbp.nextstop.ui.levelNameRes(shown)),
        ),
        color = AppColors.Muted,
        fontSize = 13.sp,
        modifier = Modifier.testTag(UiTags.PLAN_B_STAND_IN).padding(horizontal = 4.dp),
    )
}
