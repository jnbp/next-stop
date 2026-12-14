package io.github.jnbp.nextstop.wear.ui

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import io.github.jnbp.nextstop.wear.R
import io.github.jnbp.nextstop.wear.data.Journey
import io.github.jnbp.nextstop.wear.data.PhonePlan
import io.github.jnbp.nextstop.wear.data.PhonePlanLoader
import io.github.jnbp.nextstop.wear.data.withPhoneWays
import io.github.jnbp.nextstop.wear.data.PlanRide
import io.github.jnbp.nextstop.wear.data.Place
import io.github.jnbp.nextstop.wear.data.journeyPlan
import io.github.jnbp.nextstop.wear.data.shownPlaceName

/*
 * The overview of a connection of the results before it starts (#175): a tap on its card
 * opens it (the card no longer starts the trip). Every ride with its line, its departure,
 * platform and direction, between two rides the minutes on foot and how tight the change is,
 * at the end the arrival; "Start" as the EdgeButton at the foot, as "Fahrt beenden" on the
 * overview of a trip. The crown scrolls the list.
 */

/**
 * The overview of [journey] to [destination]; [onStart] follows it (see startJourney).
 * [onChangeList] (r35wanschluss) opens the list "Anschluss" or "Andere Wege" of the change before
 * the ride of the given index, from the chips under every change. A tap on the chip of a walk
 * whose way is known (r43wwalk) opens its map over the whole screen, as on the live trip.
 */
@Composable
fun JourneyDetailScreen(journey: Journey, destination: Place?, onStart: () -> Unit, onChangeList: ((Int, ChangeList) -> Unit)? = null) {
    // r43wway2: the ways and minutes of the changes as the phone draws them (station ways, ways
    // on foot), asked while the details are open; the watch's own straight lines until it answers.
    val context = LocalContext.current
    var phonePlan by remember(journey) { mutableStateOf<PhonePlan?>(null) }
    LaunchedEffect(journey.refreshToken) {
        val token = journey.refreshToken ?: return@LaunchedEffect
        PhonePlanLoader.follow(context, token) { phonePlan = it }
    }
    val ownPlan = remember(journey) { journeyPlan(journey) }
    val plan = remember(ownPlan, phonePlan) { ownPlan.withPhoneWays(phonePlan) }
    val display = rememberDelayDisplay()
    val listState = rememberScalingLazyListState(initialCenterItemIndex = 0)
    val edgeInfo = remember(listState) { edgeScrollInfo(listState) }
    // The walk whose map is open (the index of the ride it leads to, the number of rides for the way to the end).
    var mapWalk by remember(journey) { mutableStateOf<Int?>(null) }
    val mapDestination = destination?.let { shownPlaceName(it) } ?: plan.rides.lastOrNull()?.to.orEmpty()
    Box(Modifier.fillMaxSize()) {
        ScreenScaffold(
            scrollInfoProvider = edgeInfo,
            edgeButton = { EdgeAction(text = stringResource(R.string.start), onClick = onStart, icon = R.drawable.ic_play, primary = true) },
        ) { contentPadding ->
            // r37wear: no auto-centring above an edge button (Wear M3): the last item ends right above it, no gap.
            ScalingLazyColumn(
                state = listState,
                autoCentering = null,
                contentPadding = contentPadding,
                scalingParams = railScalingParams(),
                modifier = Modifier.fillMaxSize().fadeUnderTimeText(contentPadding.calculateTopPadding()).crownFocus(),
            ) {
                item {
                    ListHeader {
                        Text(destination?.let { shownPlaceName(it) } ?: stringResource(R.string.r6w2_journey), maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                    }
                }
                item {
                    // The times as the phone's delay setting says (#227b).
                    val muted = MaterialTheme.colorScheme.onSurfaceVariant
                    Text(
                        shownTimesText("\u0000 – \u0001 · ", display, journeyTimes(journey), muted, muted) +
                            AnnotatedString(if (journey.transfers == 0) stringResource(R.string.direct) else stringResource(R.string.changes, journey.transfers)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                // The time line (r30wear): stops on a rail with their times, names and platforms, the
                // rides as capsules in their line colours, the walks and changes dotted between them.
                val rides = journey.rides
                val destinationName = destination?.let { shownPlaceName(it) } ?: plan.rides.lastOrNull()?.to.orEmpty()
                val rows = overviewTimeline(plan.rides, plan.walkEnd, journey.arrival, destinationName)
                // The chips under each change only where the rides and the plan match one to one (see changePointAt).
                val chipActions: (@Composable (Int) -> Unit)? = if (onChangeList != null && rides.size == plan.rides.size) {
                    { index -> ChangeChips(onList = { list -> onChangeList(index, list) }) }
                } else {
                    null
                }
                timelineItems(
                    rows = rows,
                    plan = plan.rides,
                    walkEnd = plan.walkEnd,
                    bikeEnd = false,
                    destination = destinationName,
                    arrival = journey.arrival,
                    current = -1,
                    atConnector = false,
                    ambient = false,
                    delays = { index ->
                        val leg = rides.getOrNull(index).takeIf { rides.size == plan.rides.size }
                        leg?.departureDelayMinutes to leg?.arrivalDelayMinutes
                    },
                    stops = { index -> rides.getOrNull(index)?.takeIf { rides.size == plan.rides.size }?.stopTimes?.size?.takeIf { it > 0 } },
                    changeActions = chipActions,
                    walkClick = { index ->
                        val way = if (index >= plan.rides.size) plan.mapEnd else plan.rides[index].mapBefore
                        if (way == null) null else ({ mapWalk = index })
                    },
                )
                item {
                    Text(
                        shownTimesText(stringResource(R.string.arrival_at, "\u0001"), display, journeyTimes(journey), MaterialTheme.colorScheme.onSurface, MaterialTheme.colorScheme.onSurfaceVariant) +
                            AnnotatedString(destination?.let { " · " + shownPlaceName(it) } ?: ""),
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                // r59: the same journey started one run earlier, as the phone's chart names it at Normal.
                journey.relaxedFrom?.let { from ->
                    item {
                        Text(
                            stringResource(R.string.r59w_relaxed_from, clock(from)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                // r44: where a change of it does not work, as the phone's chart shows it.
                journey.tail?.let { tail ->
                    item {
                        Text(
                            stringResource(R.string.r44w_fallback, clock(tail)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
        mapWalk?.let { index ->
            PlanWalkMap(plan.rides, index, plan.walkEnd, plan.mapEnd, mapDestination, onClose = { mapWalk = null })
        }
    }
}
