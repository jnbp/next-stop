package io.github.jnbp.nextstop.wear.ui

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CompactButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.LocalTextStyle
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.ScrollIndicator
import androidx.wear.compose.material3.Text
import io.github.jnbp.nextstop.wear.R
import io.github.jnbp.nextstop.wear.data.CHANGE_SEARCH_RESULTS
import io.github.jnbp.nextstop.wear.data.ChangeChoice
import io.github.jnbp.nextstop.wear.data.Journey
import io.github.jnbp.nextstop.wear.data.LOG_TAG
import io.github.jnbp.nextstop.wear.data.Place
import io.github.jnbp.nextstop.wear.data.TransitRouter
import io.github.jnbp.nextstop.wear.data.WatchStore
import io.github.jnbp.nextstop.wear.data.changePointAt
import io.github.jnbp.nextstop.wear.data.changeSearchStart
import io.github.jnbp.nextstop.wear.data.changeStopPlace
import io.github.jnbp.nextstop.wear.data.connectionChoices
import io.github.jnbp.nextstop.wear.data.journeyEndPlace
import io.github.jnbp.nextstop.wear.data.otherWayChoices
import io.github.jnbp.nextstop.wear.data.restAfter
import io.github.jnbp.nextstop.wear.data.shownPlaceName
import io.github.jnbp.nextstop.wear.data.spliceAtChange
import kotlinx.coroutines.CancellationException

/*
 * r35wanschluss (variant A): under every change of the overview of a connection two compact
 * chips, "Anschluss" and "Andere Wege", as under a change on the phone. Each opens a list of its
 * own: the later departures of the next line from the change stop, or whole other ways from
 * there to the destination; each row its time, line and platform and "Nehmen", the way taken
 * now with a check mark. "Nehmen" keeps the connection up to the change and puts the chosen way
 * after it. The list searches once when it opens (and on "retry"), never in the background.
 */

/** Which list a chip under a change opens. */
enum class ChangeList { Connections, Ways }

/**
 * The two chips under a change: [onList] opens the list of the one tapped. r38wlist: one under
 * the other, each the full width, so "Anschluss" and "Andere Wege" are never cut ("Ansch…").
 */
@Composable
internal fun ChangeChips(onList: (ChangeList) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        ChangeChip(
            // rr144 review: a shorter word first where "Anschluss" does not fit, before any shrinking.
            listOf(stringResource(R.string.r35wa_connection), stringResource(R.string.rr144_connection_short)),
            R.drawable.ic_schedule,
            { onList(ChangeList.Connections) },
        )
        ChangeChip(
            listOf(stringResource(R.string.r35wa_ways), stringResource(R.string.r35wa_ways_short)),
            R.drawable.ic_route,
            { onList(ChangeList.Ways) },
        )
    }
}

/** One chip: a slim tonal pill, its [icon] and a label of one line that shrinks to the room it has ([wordings], longest first). */
@Composable
private fun ChangeChip(wordings: List<String>, icon: Int, onClick: () -> Unit) {
    val press = rememberWatchPress()
    CompactButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().then(press.modifier),
        interactionSource = press.source,
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = Brand.BlueOnDark,
            iconColor = Brand.BlueOnDark,
        ),
        icon = { Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(ButtonDefaults.ExtraSmallIconSize)) },
        // rv144watchplanb: a word never ends in "Ansch…": the shorter word first, then a little smaller (rr144 review: at most to 85 %, still legible).
        label = { FittingText(wordings, style = LocalTextStyle.current.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium), minScale = CHIP_MIN_SCALE) },
    )
}

// How far a chip's label may shrink before it ends in an ellipsis (see FittingText).
private const val CHIP_MIN_SCALE = 0.85f

/** What a list at a change shows: loading, failed with its problem, or the ways the search found. */
private sealed interface ChoiceLoad {
    data object Loading : ChoiceLoad
    data class Failed(val problem: Problem) : ChoiceLoad
    data class Done(val options: List<Journey>) : ChoiceLoad
}

/**
 * The list [list] at the change before the ride [ride] (index among the rides) of [journey] to
 * [destination]: [onTake] gets the connection with the chosen way after the change.
 */
@Composable
fun ChangeChoiceScreen(journey: Journey, ride: Int, list: ChangeList, destination: Place?, onTake: (Journey) -> Unit) {
    val context = LocalContext.current
    val point = remember(journey, ride) { changePointAt(journey, ride) }
    var round by remember { mutableIntStateOf(0) }
    var state by remember { mutableStateOf<ChoiceLoad>(ChoiceLoad.Loading) }
    // One search when the list opens (and again on "retry"): nothing runs in the background.
    LaunchedEffect(point, round) {
        state = ChoiceLoad.Loading
        val from = point?.let { changeStopPlace(it.arriving) }
        val to = destination ?: journeyEndPlace(journey)
        if (point == null || from == null || to == null) {
            state = ChoiceLoad.Failed(Problem.Unexpected)
            return@LaunchedEffect
        }
        state = try {
            ChoiceLoad.Done(
                TransitRouter.journeys(context, from, to, CHANGE_SEARCH_RESULTS, WatchStore.comfort.value, departure = changeSearchStart(point.arriving)),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(LOG_TAG, "change choice: search failed: $e")
            ChoiceLoad.Failed(problemOf(e))
        }
    }
    val listState = rememberScalingLazyListState(initialCenterItemIndex = 0)
    // The rows of a list that arrives enter one after the other (r36wear, as on the phone); a row
    // scrolled into view later is simply there.
    val arrived = state is ChoiceLoad.Done
    var entering by remember(arrived) { mutableStateOf(arrived) }
    LaunchedEffect(arrived) {
        if (!arrived) return@LaunchedEffect
        delay(CHOICE_ENTER_WINDOW_MILLIS)
        entering = false
    }
    // Once a way is taken, the other "Nehmen" do nothing while its check turns.
    var taking by remember { mutableStateOf(false) }
    ScreenScaffold(scrollInfoProvider = rememberTimeStays(listState), scrollIndicator = { ScrollIndicator(listState) }) { contentPadding ->
        ScalingLazyColumn(
            state = listState,
            contentPadding = contentPadding,
            modifier = Modifier.fillMaxSize().fadeUnderTimeText(contentPadding.calculateTopPadding()).crownFocus(),
        ) {
            item {
                ListHeader {
                    Text(stringResource(if (list == ChangeList.Connections) R.string.r35wa_connection else R.string.r35wa_ways), maxLines = 1)
                }
            }
            if (point != null) {
                item {
                    val stop = point.arriving.toShown ?: shownPlaceName(Place(point.arriving.to, point.arriving.to, null, null))
                    Note(stringResource(R.string.r35wa_from_change, stop, clock(point.arriving.arrival)))
                }
            }
            when (val shown = state) {
                ChoiceLoad.Loading -> items(CHOICE_SKELETONS) { CapsuleSkeleton() }
                is ChoiceLoad.Failed -> problemItems(shown.problem, onRetry = { round++ })
                is ChoiceLoad.Done -> if (point != null) {
                    val current = restAfter(journey, point)
                    val rows = if (list == ChangeList.Connections) {
                        connectionChoices(shown.options, current, point)
                    } else {
                        otherWayChoices(shown.options, current)
                    }
                    rows.forEachIndexed { index, row ->
                        item(key = "choice-$index-${row.option.departure}") {
                            ChoiceRow(
                                row = row,
                                ways = list == ChangeList.Ways,
                                enabled = !taking,
                                onTaking = { taking = true },
                                onTake = { onTake(spliceAtChange(journey, point.keepLegs, row.option)) },
                                modifier = Modifier.watchEnter(index, entering),
                            )
                        }
                    }
                    if (rows.none { !it.chosen }) {
                        item { Note(stringResource(if (list == ChangeList.Connections) R.string.r35wa_no_connections else R.string.r35wa_no_ways)) }
                    }
                }
            }
        }
    }
}

// Placeholders while a list at a change loads.
private const val CHOICE_SKELETONS = 2

// How long after a list at a change arrives its rows still enter one after the other.
private const val CHOICE_ENTER_WINDOW_MILLIS = 600L

// How long "Nehmen" takes to turn into the check before the overview takes the way (as the phone's).
private const val TAKE_TURN_MILLIS = 320L

/**
 * One row of a list at a change: the departure of the first ride, its line (every ride's for
 * another way) and platform, the arrival (for another way also how it compares), and "Nehmen";
 * the way taken now with a check mark instead.
 */
@Composable
private fun ChoiceRow(
    row: ChangeChoice,
    ways: Boolean,
    onTake: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onTaking: () -> Unit = {},
) {
    val first = row.option.rides.firstOrNull() ?: return
    val shownRides = if (ways) row.option.rides.take(MAX_WAY_BADGES) else listOf(first)
    val details = buildList {
        platformText(first.platform, first.line, first.product)?.let { add(it) }
        add(stringResource(R.string.r35wa_arrive, clock(row.option.arrival)))
        val compare = row.compare
        if (ways && compare != null && !row.chosen) {
            when {
                compare.arrivalMinutes < 0 -> add(stringResource(R.string.r35wa_earlier, -compare.arrivalMinutes))
                compare.arrivalMinutes > 0 -> add(stringResource(R.string.r35wa_later, compare.arrivalMinutes))
            }
            when {
                compare.changes < 0 -> add(pluralStringResource(R.plurals.r35wa_fewer_changes, -compare.changes, -compare.changes))
                compare.changes > 0 -> add(pluralStringResource(R.plurals.r35wa_more_changes, compare.changes, compare.changes))
            }
        }
    }.joinToString(" · ")
    // In the expressive look each row in the dark tone of its first line, the way taken now in the full one.
    val tones = if (Look.expressive) rememberLineTones(first.line, first.product, first.color) else null
    val ink = if (tones != null && row.chosen) tones.onMain else null
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(if (tones != null) 26.dp else 18.dp))
            .background(if (tones != null) (if (row.chosen) tones.main else tones.deep) else if (row.chosen) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainer)
            .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    clock(first.departure),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = ink ?: if (first.departureDelayMinutes > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
                shownRides.forEach { leg -> SoftBadge(leg.line, leg.product, color = leg.color, onLine = ink != null) }
            }
            PrimeText(
                details,
                fontSize = 11.sp,
                color = ink ?: tones?.soft ?: MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (row.chosen) {
            Icon(
                painterResource(R.drawable.ic_check),
                contentDescription = stringResource(R.string.r35wa_chosen),
                tint = ink ?: Brand.Lime,
                modifier = Modifier.padding(end = 6.dp).size(22.dp).checkPop(),
            )
        } else {
            TakeButton(enabled = enabled, onTaking = onTaking, onTake = onTake)
        }
    }
}

// The badges of another way: its first rides, so the row stays one line.
private const val MAX_WAY_BADGES = 2

/**
 * "Nehmen" of a way (r36wear, as on the phone): tapped, the pill folds into a round blue check
 * that pops in, and the overview takes the way once the turn is done ([onTake]); at once with
 * animations off.
 */
@Composable
private fun TakeButton(enabled: Boolean, onTaking: () -> Unit, onTake: () -> Unit) {
    val animate = rememberWatchAnimationsOn()
    var taking by remember { mutableStateOf(false) }
    val latest by rememberUpdatedState(onTake)
    LaunchedEffect(taking) {
        if (!taking) return@LaunchedEffect
        delay(TAKE_TURN_MILLIS)
        latest()
    }
    AnimatedContent(
        targetState = taking,
        transitionSpec = {
            (fadeIn(tween(160)) + scaleIn(spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium), initialScale = 0.6f))
                .togetherWith(fadeOut(tween(120)) + scaleOut(tween(120), targetScale = 0.8f))
                .using(SizeTransform(clip = false))
        },
        contentAlignment = Alignment.CenterEnd,
        label = "take",
    ) { turned ->
        if (turned) {
            Box(
                modifier = Modifier.padding(end = 2.dp).size(32.dp).clip(CircleShape).background(Brand.Blue),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.ic_check), contentDescription = stringResource(R.string.r35wa_chosen), tint = Brand.OnBlue, modifier = Modifier.size(18.dp))
            }
        } else {
            val press = rememberWatchPress()
            CompactButton(
                onClick = {
                    if (enabled) {
                        onTaking()
                        if (animate) taking = true else onTake()
                    }
                },
                modifier = press.modifier,
                interactionSource = press.source,
                colors = ButtonDefaults.buttonColors(containerColor = Brand.Blue, contentColor = Brand.OnBlue),
                label = { Text(stringResource(R.string.r35wa_take), maxLines = 1, fontSize = 12.sp) },
            )
        }
    }
}

/** The check of the way taken pops in softly when the list shows it (r36wear); simply there with animations off. */
private fun Modifier.checkPop(): Modifier = composed {
    val on = rememberWatchAnimationsOn()
    val progress = remember { Animatable(if (on) 0f else 1f) }
    LaunchedEffect(progress) {
        if (progress.value < 1f) progress.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMediumLow))
    }
    graphicsLayer {
        val shown = progress.value
        alpha = shown.coerceIn(0f, 1f)
        scaleX = 0.4f + 0.6f * shown
        scaleY = 0.4f + 0.6f * shown
    }
}
