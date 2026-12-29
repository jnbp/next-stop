package io.github.jnbp.nextstop.wear.ui

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.LocalTextStyle
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.ScrollIndicator
import androidx.wear.compose.material3.Text
import io.github.jnbp.nextstop.wear.R
import io.github.jnbp.nextstop.wear.data.LiveAge
import io.github.jnbp.nextstop.wear.data.PlanBFold
import io.github.jnbp.nextstop.wear.data.PlanBOwn
import io.github.jnbp.nextstop.wear.data.PlanBPiece
import io.github.jnbp.nextstop.wear.data.PlanBPieceTone
import io.github.jnbp.nextstop.wear.data.PlanBWay
import io.github.jnbp.nextstop.wear.data.PlanBWays
import io.github.jnbp.nextstop.wear.data.TransferComfort
import io.github.jnbp.nextstop.wear.data.planBBest
import io.github.jnbp.nextstop.wear.data.planBCardLevel
import io.github.jnbp.nextstop.wear.data.planBDeltaText
import io.github.jnbp.nextstop.wear.data.planBSubline
import io.github.jnbp.nextstop.wear.data.planBSublineWordings
import kotlinx.coroutines.delay

/*
 * rv144watchplanb: the phone's Plan B of the next change on the watch's overview (see PlanBWays.kt),
 * drawn as the connection details of the watch draw: blue text on black beside the dotted rail of
 * the change, chips for the platform, the level words in their colours. Folded one row ("Plan B ·
 * ab +6′ · 3 Wege", the age quiet at the right, a chevron); a tap unfolds it in place (height and
 * fade, 250 ms decelerating; at once with reduced motion): the plan as a dashed card, each way as a
 * small card. A tap on a way opens its page ([PlanBWayPage]) with "Diesen nehmen" and "Zurück".
 */

// How long the unfolding takes (the owner: about 250 ms, decelerating).
private const val UNFOLD_MILLIS = 250

// The amber of a way later than the plan (as the rescue card's).
private val LATER_AMBER = Color(0xFFFFB300)

/**
 * Plan B under the change: the head that folds ([fold], [onToggle]) and, unfolded, the plan and
 * the ways; [onWay] opens a way's page.
 */
@Composable
internal fun PlanBWaysRow(ways: PlanBWays, fold: PlanBFold, active: Boolean, onToggle: () -> Unit, onWay: (PlanBWay) -> Unit) {
    val animate = rememberWatchAnimationsOn()
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        PlanBHead(ways, fold.open, active, animate, onToggle)
        val shown = remember { MutableTransitionState(fold.open) }
        shown.targetState = fold.open
        AnimatedVisibility(
            visibleState = shown,
            enter = if (animate) {
                expandVertically(tween(UNFOLD_MILLIS, easing = LinearOutSlowInEasing), expandFrom = Alignment.Top) +
                    fadeIn(tween(UNFOLD_MILLIS, easing = LinearOutSlowInEasing))
            } else {
                EnterTransition.None
            },
            exit = if (animate) {
                shrinkVertically(tween(UNFOLD_MILLIS, easing = LinearOutSlowInEasing), shrinkTowards = Alignment.Top) +
                    fadeOut(tween(UNFOLD_MILLIS / 2))
            } else {
                ExitTransition.None
            },
            label = "planBUnfold",
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 2.dp)) {
                ways.own?.let { OwnCard(it) }
                // The best way by the same measure as the head's "ab +6′"; the order stays the phone's.
                val best = ways.ways.firstOrNull { it.deltaMinutes == planBBest(ways.ways) }
                ways.ways.forEach { way -> WayCard(way, best = way === best, onClick = { onWay(way) }) }
            }
        }
    }
}

/** "Plan B · ab +6′ · 3 Wege" (shorter where it does not fit), the age at the right and the chevron. */
@Composable
private fun PlanBHead(ways: PlanBWays, open: Boolean, active: Boolean, animate: Boolean, onToggle: () -> Unit) {
    val best = planBBest(ways.ways) ?: 0
    val delta = planBDeltaText(best)
    val count = pluralStringResource(R.plurals.rv144_ways, ways.ways.size, ways.ways.size)
    val wordings = listOf(
        stringResource(R.string.rv144_head_full, delta, count),
        stringResource(R.string.rv144_head_short, delta),
        stringResource(R.string.rv144_head_plain),
    )
    val turn by animateFloatAsState(if (open) 180f else 0f, if (animate) tween(UNFOLD_MILLIS, easing = LinearOutSlowInEasing) else tween(0), label = "planBChevron")
    val state = stringResource(if (open) R.string.r32wear_notice_expanded else R.string.r32wear_notice_collapsed)
    val age = ageText(ways.at, active)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(WatchUiTags.TRIP_PLAN_B_ROW)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClickLabel = stringResource(if (open) R.string.rv144_hide else R.string.rv144_show), role = Role.Button, onClick = onToggle)
            .defaultMinSize(minHeight = 36.dp)
            .padding(horizontal = 4.dp, vertical = 4.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = listOfNotNull(wordings.first(), age).joinToString(", ")
                stateDescription = state
            },
    ) {
        FittingText(
            wordings,
            style = LocalTextStyle.current.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
            color = Brand.BlueOnDark,
            modifier = Modifier.weight(1f),
        )
        if (age != null) {
            Spacer(Modifier.width(4.dp))
            Text(age, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            Spacer(Modifier.width(3.dp))
        }
        Icon(
            painterResource(R.drawable.ic_expand_more),
            contentDescription = null,
            tint = Brand.BlueOnDark,
            modifier = Modifier.size(16.dp).rotate(turn),
        )
    }
}

/** "vor 20 s" for Plan B found at [at] (epoch ms), ticking every 5 s while [active]; null without a time. */
@Composable
private fun ageText(at: Long, active: Boolean): String? {
    if (at <= 0L) return null
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(active, at) {
        now = System.currentTimeMillis()
        while (active) {
            delay(LiveAge.STEP_SECONDS * 1000)
            now = System.currentTimeMillis()
        }
    }
    return when (val age = LiveAge.of(at, now) ?: return null) {
        LiveAge.JustNow -> stringResource(R.string.rv144_age_now)
        is LiveAge.Seconds -> stringResource(R.string.rv144_age_seconds, age.seconds.toInt())
        is LiveAge.Minutes -> stringResource(R.string.rv144_age_minutes, age.minutes.toInt())
        is LiveAge.Stale -> stringResource(R.string.rv144_age_minutes, age.minutes.toInt())
    }
}

/** The plan as a dashed card: "Dein Plan", its line, "21:00 → an 21:16" and its level where tight. */
@Composable
private fun OwnCard(own: PlanBOwn) {
    val outline = MaterialTheme.colorScheme.onSurfaceVariant
    val times = stringResource(R.string.rv144_times, clock(own.departure), clock(own.arrival))
    val level = planBCardLevel(own.level)
    val levelName = level?.let { stringResource(comfortLabel(it)) }
    val title = stringResource(R.string.rv144_own)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(WatchUiTags.TRIP_PLAN_B_OWN)
            .drawBehind {
                drawRoundRect(
                    color = outline,
                    cornerRadius = CornerRadius(12.dp.toPx()),
                    style = Stroke(width = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))),
                )
            }
            .padding(horizontal = 8.dp, vertical = 5.dp)
            .semantics(mergeDescendants = true) { contentDescription = listOfNotNull(title, own.line, times, levelName).joinToString(", ") },
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(title, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        Row(verticalAlignment = Alignment.CenterVertically) {
            LineBadge(own.line, own.product, color = own.color)
            Spacer(Modifier.width(6.dp))
            FittingText(listOf(times, clock(own.departure) + " → " + clock(own.arrival)), style = LocalTextStyle.current.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold), modifier = Modifier.weight(1f, fill = false))
        }
        if (levelName != null && level != null) {
            Text(levelName, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = journeyLevelInk(level), maxLines = 1)
        }
    }
}

/** One way as a small card: its line, "21:03 → an 21:22" and "+6′ · 2′ zu Fuß"; a tap opens its page. */
@Composable
private fun WayCard(way: PlanBWay, best: Boolean, onClick: () -> Unit) {
    val times = stringResource(R.string.rv144_times, clock(way.departure), clock(way.arrival))
    val pieces = planBPieces(way)
    val wordings = planBSublineWordings(pieces).map { annotated(it) }
    val spoken = waySpoken(way, times, pieces)
    if (Look.expressive) {
        ExpressiveWayCard(way, best, times, wordings, spoken, onClick)
        return
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(WatchUiTags.TRIP_PLAN_B_WAY)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClickLabel = stringResource(R.string.rv144_details), role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp)
            .semantics(mergeDescendants = true) { contentDescription = spoken },
    ) {
        LineBadge(way.line, way.product, color = way.color)
        Spacer(Modifier.width(6.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            FittingText(
                listOf(times, clock(way.departure) + " → " + clock(way.arrival)),
                style = LocalTextStyle.current.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            FittingAnnotatedText(wordings, style = LocalTextStyle.current.copy(fontSize = 11.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The pieces of a way's subline in the words of the watch. */
@Composable
private fun planBPieces(way: PlanBWay): List<PlanBPiece> {
    val walkWords = stringResource(R.string.walk_on_foot, way.walkMinutes)
    val levelWords = planBCardLevel(way.level)?.let { stringResource(comfortLabel(it)) } ?: ""
    return planBSubline(way, walk = { walkWords }, levelName = { levelWords })
}

/** The pieces joined by " · ", each in its colour. */
@Composable
private fun annotated(pieces: List<PlanBPiece>): AnnotatedString {
    val sooner = Brand.Early
    return buildAnnotatedString {
        pieces.forEachIndexed { index, piece ->
            if (index > 0) append(" · ")
            val color = when (piece.tone) {
                PlanBPieceTone.Later -> LATER_AMBER
                PlanBPieceTone.Sooner -> sooner
                PlanBPieceTone.Level -> piece.level?.let { journeyLevelInk(it) } ?: Color.Unspecified
                PlanBPieceTone.Plain -> Color.Unspecified
            }
            if (color == Color.Unspecified) append(piece.text) else withStyle(SpanStyle(color = color, fontWeight = FontWeight.SemiBold)) { append(piece.text) }
        }
    }
}

/** What TalkBack reads for a way: line, times, the delta in words, the walk and the level. */
@Composable
private fun waySpoken(way: PlanBWay, times: String, pieces: List<PlanBPiece>): String {
    val delta = when {
        way.deltaMinutes > 0 -> stringResource(R.string.rv144_later_spoken, way.deltaMinutes)
        way.deltaMinutes < 0 -> stringResource(R.string.rv144_sooner_spoken, -way.deltaMinutes)
        else -> stringResource(R.string.rv144_same_spoken)
    }
    return (listOfNotNull(way.line, times, delta) + pieces.drop(1).map { it.text }).joinToString(", ")
}

// Where a way's page starts when it comes in and ends when it goes (as watchScreenEnter: a little smaller, faint).
private const val PAGE_SCALE = 0.94f
private const val PAGE_MILLIS = 250

/**
 * The page of [way] over the pages of the trip, coming in and going out softly (fade and a little
 * scale, 250 ms decelerating, as the pages of the app; at once with reduced motion). Keeps showing
 * the last way while it goes. [onBack] also on the system's back.
 */
@Composable
internal fun PlanBWayOverlay(way: PlanBWay?, onTake: (PlanBWay) -> Unit, onBack: () -> Unit) {
    val animate = rememberWatchAnimationsOn()
    val close = androidx.compose.runtime.rememberUpdatedState(onBack)
    var last by remember { androidx.compose.runtime.mutableStateOf(way) }
    if (way != null) last = way
    val shown = remember { MutableTransitionState(way != null) }
    shown.targetState = way != null
    if (way != null) androidx.activity.compose.BackHandler(onBack = onBack)
    AnimatedVisibility(
        visibleState = shown,
        enter = if (animate) {
            fadeIn(tween(PAGE_MILLIS, easing = LinearOutSlowInEasing)) + scaleIn(tween(PAGE_MILLIS, easing = LinearOutSlowInEasing), initialScale = PAGE_SCALE)
        } else {
            EnterTransition.None
        },
        exit = if (animate) {
            fadeOut(tween(PAGE_MILLIS / 2)) + scaleOut(tween(PAGE_MILLIS / 2), targetScale = PAGE_SCALE)
        } else {
            ExitTransition.None
        },
        // Swiping to the right closes it: the pages of the trip under it would take the swipe, and
        // the smallest watch has no room for "Zurück".
        modifier = if (way == null) Modifier else Modifier.swipeToClose { close.value() },
        label = "planBWayPage",
    ) {
        last?.let { shownWay -> PlanBWayPage(shownWay, onTake = { onTake(shownWay) }, onBack = onBack) }
    }
}

/**
 * The page of one way, over the pages of the trip: its line and "ab 21:03", the stop with the
 * platform chip, the walk, "an 21:22 · +6′" and its level; "Diesen nehmen" ([onTake]: the phone
 * switches the trip) and "Zurück" ([onBack]). Comes in as the pages of the app do; the crown scrolls it.
 */
@Composable
internal fun PlanBWayPage(way: PlanBWay, onTake: () -> Unit, onBack: () -> Unit) {
    if (Look.expressive) {
        ExpressiveWayPage(way, onTake, onBack)
        return
    }
    val listState = rememberScalingLazyListState(initialCenterItemIndex = 0)
    val platform = platformText(way.platform, way.line, way.product)
    Box(modifier = Modifier.fillMaxSize().background(Color.Black).testTag(WatchUiTags.TRIP_PLAN_B_DETAIL)) {
        ScreenScaffold(scrollInfoProvider = rememberTimeStays(listState), scrollIndicator = { ScrollIndicator(listState) }) { contentPadding ->
            ScalingLazyColumn(
                state = listState,
                contentPadding = contentPadding,
                scalingParams = railScalingParams(),
                modifier = Modifier.fillMaxSize().fadeUnderTimeText(contentPadding.calculateTopPadding()).crownFocus(),
            ) {
                item { ListHeader { Text(stringResource(R.string.rv144_head_plain), maxLines = 1) } }
                item {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
                        LineBadge(way.line, way.product, color = way.color)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.rv144_dep, clock(way.departure)), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Brand.BlueOnDark, maxLines = 1)
                    }
                }
                item {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
                        Text(
                            way.exit?.let { stringResource(R.string.rv144_exit, it) } ?: way.stop,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (platform != null || way.walkMinutes > 0) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                                if (platform != null) PlatformChip(platform, changed = false, onLine = false)
                                if (platform != null && way.walkMinutes > 0) Spacer(Modifier.width(6.dp))
                                if (way.walkMinutes > 0) {
                                    PrimeText(stringResource(R.string.walk_on_foot, way.walkMinutes), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                }
                            }
                        }
                    }
                }
                item {
                    val delta = planBDeltaText(way.deltaMinutes)
                    val arrive = stringResource(R.string.rv144_arr_delta, clock(way.arrival), delta)
                    val tone = when {
                        way.deltaMinutes > 0 -> LATER_AMBER
                        way.deltaMinutes < 0 -> Brand.Early
                        else -> MaterialTheme.colorScheme.onSurface
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
                        val split = arrive.lastIndexOf(delta)
                        val text = buildAnnotatedString {
                            if (split >= 0) {
                                append(arrive.substring(0, split))
                                withStyle(SpanStyle(color = tone, fontWeight = FontWeight.Bold)) { append(delta) }
                                append(arrive.substring(split + delta.length))
                            } else {
                                append(arrive)
                            }
                        }
                        FittingAnnotatedText(listOf(text), style = LocalTextStyle.current.copy(fontSize = 13.sp), color = MaterialTheme.colorScheme.onSurface, minScale = 0.85f)
                        way.level?.let { level ->
                            Text(stringResource(comfortLabel(level)), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = journeyLevelInk(level), maxLines = 1)
                        }
                    }
                }
                item { WatchAction(stringResource(R.string.rv144_take), onClick = onTake, icon = R.drawable.ic_replan, primary = true, modifier = Modifier.testTag(WatchUiTags.TRIP_PLAN_B_TAKE)) }
                item { WatchAction(stringResource(R.string.rv144_back), onClick = onBack, icon = R.drawable.ic_close, modifier = Modifier.testTag(WatchUiTags.TRIP_PLAN_B_BACK)) }
            }
        }
    }
}

/** Calls [onClose] once a drag to the right is let go after a quarter of the width; every sideways drag ends here. Keeps the first [onClose]: the page composes anew each second, a drag goes on. */
private fun Modifier.swipeToClose(onClose: () -> Unit): Modifier = pointerInput(Unit) {
    var dragged = 0f
    detectHorizontalDragGestures(
        onDragStart = { dragged = 0f },
        onDragEnd = { if (dragged > size.width * CLOSE_SHARE) onClose() },
    ) { change, amount ->
        change.consume()
        dragged += amount
    }
}

private const val CLOSE_SHARE = 0.25f
