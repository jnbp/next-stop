package io.github.jnbp.nextstop.wear.ui

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.LocalTextStyle
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import io.github.jnbp.nextstop.wear.R
import io.github.jnbp.nextstop.wear.data.ChangeRating
import io.github.jnbp.nextstop.wear.data.Departure
import io.github.jnbp.nextstop.wear.data.NextRide
import io.github.jnbp.nextstop.wear.data.PlanBWay
import io.github.jnbp.nextstop.wear.data.PlanRide
import io.github.jnbp.nextstop.wear.data.RescueOffer
import io.github.jnbp.nextstop.wear.data.planBDeltaText

/*
 * The detail pages of the expressive look (see Look.kt): the panel at the foot of the maps, the
 * time line, the ways of Plan B, the rescue offer and the wake-up alarm. Called from the classic
 * composables of the same things, with the same state.
 */

/** How high the panel at the foot of a map is: the way on the map is fitted above it. */
internal val MAP_PANEL = 82.dp

/** The panel at the foot of a full-screen map: the dark tone of the line with a soft curve on top; [content] keeps clear of the credit below. */
@Composable
internal fun BoxScope.MapPanel(tones: Tones, ambient: Boolean, content: @Composable ColumnScope.() -> Unit) {
    val ground = if (ambient) Color.Black else tones.deep
    Column(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .height(MAP_PANEL)
            .drawBehind {
                val curve = 12.dp.toPx()
                drawPath(
                    Path().apply {
                        moveTo(0f, curve)
                        quadraticTo(size.width / 2, -curve, size.width, curve)
                        lineTo(size.width, size.height)
                        lineTo(0f, size.height)
                        close()
                    },
                    ground,
                )
            }
            .padding(start = 34.dp, end = 34.dp, top = 7.dp, bottom = MAP_CREDIT_CLEAR),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
        content = content,
    )
}

/** What the panel of a change's map says: the ride to catch with its platform and time (or the destination), and the walk with [walk]. */
@Composable
internal fun ColumnScope.WalkMapFacts(ride: NextRide?, toName: String, walk: String, cycling: Boolean, rating: ChangeRating?, tones: Tones, ambient: Boolean) {
    val ink = if (ambient) Color.White else tones.soft
    if (ride != null) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            SoftBadge(ride.line, ride.product, color = ride.color, ambient = ambient)
            platformText(ride.platform, ride.line, ride.product)?.let { SoftChip(it, tones.main, tones.onMain, ambient = ambient) }
            if (ride.time > 0) Text(clock(ride.time), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
        }
    } else {
        StopNameLine(toName, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold), color = Color.White)
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (rating != null) LevelFigure(ratingComfort(rating), if (ambient) Color.White else ratingColor(rating), 13.dp, ambient, playOnAppear = false, playInView = false)
        else Icon(painterResource(if (cycling) R.drawable.ic_state_bike else R.drawable.ic_walk), contentDescription = null, tint = ink, modifier = Modifier.size(13.dp))
        FittingText(listOf(walk), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = ink, minScale = 0.75f)
    }
}

/** What the panel of a departure's place says: the line and where it goes, and [foot] (the walk there, or that only the stop is known). */
@Composable
internal fun ColumnScope.SpotFacts(departure: Departure, foot: String?, tones: Tones) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        LineBadge(departure.line, departure.product, color = departure.color)
        StopNameLine(departure.direction, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold), color = Color.White, modifier = Modifier.weight(1f, fill = false), format = { "→ $it" })
    }
    if (foot != null) FittingText(listOf(foot), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = tones.soft, minScale = 0.7f)
}

/** The time and the name of a stop of the time line beside each other, the platform below: one line less per stop than the classic one. */
@Composable
internal fun ExpressiveStopLines(time: AnnotatedString, name: String, end: Boolean, platform: String?, changedFrom: String?, ambient: Boolean) {
    val white = if (ambient) Color.White else MaterialTheme.colorScheme.onSurface
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        WatchSwap(target = time, ambient = ambient) { shown ->
            Text(shown, fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false, color = white)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(name, fontSize = 14.sp, lineHeight = 17.sp, fontWeight = if (end) FontWeight.ExtraBold else FontWeight.SemiBold, color = white, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (platform != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PlatformChip(platform, changed = changedFrom != null, onLine = false, ambient = ambient)
                    if (changedFrom != null) {
                        Text(" " + stringResource(R.string.r30wear_platform_instead, changedFrom), fontSize = 11.sp, color = if (ambient) Color.White else Brand.Late, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** The capsule of a ride on the time line in the light tone of its line: line and direction, [facts], and "Du bist hier" as a dark pill while [here]. */
@Composable
internal fun ExpressiveRideCapsule(ride: PlanRide, tones: Tones, title: String, facts: String, here: Boolean, current: Boolean, spoken: String, ambient: Boolean, modifier: Modifier) {
    val shape = RoundedCornerShape(20.dp)
    val ink = if (ambient) Color.White else tones.onMain
    Column(
        modifier = modifier
            .clip(shape)
            .then(if (ambient) Modifier.border(if (current) 2.dp else 1.dp, Color.White, shape) else Modifier.background(tones.main))
            .padding(horizontal = 12.dp, vertical = 7.dp)
            .semantics(mergeDescendants = true) { contentDescription = spoken },
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            title, color = ink, fontSize = 14.sp, lineHeight = 16.sp, fontWeight = FontWeight.ExtraBold,
            textDecoration = if (ride.cancelled) androidx.compose.ui.text.style.TextDecoration.LineThrough else null, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        PrimeText(facts, color = ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        if (here) SoftChip(stringResource(R.string.r30wear_you_are_here), tones.onMain, tones.soft, ambient = ambient)
        if (ride.cancelled) SoftChip(stringResource(R.string.cancelled), MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.onError, ambient = ambient)
    }
}

/** One way of Plan B: the best one ([best]) in the full tone of its line, the others in the dark one. */
@Composable
internal fun ExpressiveWayCard(way: PlanBWay, best: Boolean, times: String, facts: List<AnnotatedString>, spoken: String, onClick: () -> Unit) {
    val tones = rememberLineTones(way.line, way.product, way.color)
    val press = rememberWatchPress()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(WatchUiTags.TRIP_PLAN_B_WAY)
            .heightIn(min = 48.dp)
            .then(press.modifier)
            .clip(RoundedCornerShape(22.dp))
            .background(if (best) tones.main else tones.deep)
            .clickable(interactionSource = press.source, indication = LocalIndication.current, onClickLabel = stringResource(R.string.rv144_details), role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .semantics(mergeDescendants = true) { contentDescription = spoken },
    ) {
        SoftBadge(way.line, way.product, color = way.color, onLine = best)
        Spacer(Modifier.width(6.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            FittingText(
                listOf(times, clock(way.departure) + " → " + clock(way.arrival)),
                style = LocalTextStyle.current.copy(fontSize = 13.sp, fontWeight = FontWeight.ExtraBold), color = if (best) tones.onMain else Color.White, minScale = 0.85f,
            )
            // On the full tone in its one ink: the colours of level and delay would not read there.
            FittingAnnotatedText(
                if (best) facts.map { AnnotatedString(it.text) } else facts,
                style = LocalTextStyle.current.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold), color = if (best) tones.onMain else tones.soft, minScale = 0.85f,
            )
        }
    }
}

/**
 * The page of one way of Plan B on one screen: everything about it in one card, "Zurück" below it
 * where there is room (swiping back does the same), "Diesen nehmen" at the edge. Never scrolls,
 * as the rescue card: what the page is for is always in sight.
 */
@Composable
internal fun ExpressiveWayPage(way: PlanBWay, onTake: () -> Unit, onBack: () -> Unit) {
    val tones = rememberLineTones(way.line, way.product, way.color)
    val platform = platformText(way.platform, way.line, way.product)
    val small = LocalConfiguration.current.screenWidthDp < 210
    Box(modifier = Modifier.fillMaxSize().background(Color.Black).testTag(WatchUiTags.TRIP_PLAN_B_DETAIL)) {
        FitColumn(top = 30.dp, bottom = if (small) 50.dp else 58.dp, horizontal = 16.dp, edge = 6.dp, spacing = 4.dp) {
            FitLine {
                Column(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(tones.deep).padding(horizontal = 14.dp, vertical = if (small) 5.dp else 7.dp).semantics(mergeDescendants = true) {},
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(if (small) 2.dp else 3.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SoftBadge(way.line, way.product, color = way.color)
                        FittingText(listOf(stringResource(R.string.rv144_dep, clock(way.departure))), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold), color = Color.White, minScale = 0.8f, modifier = Modifier.weight(1f, fill = false))
                    }
                    Text(
                        way.exit?.let { stringResource(R.string.rv144_exit, it) } ?: way.stop,
                        color = Color.White, fontSize = 14.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = if (small) 1 else 2, overflow = TextOverflow.Ellipsis,
                    )
                    if (platform != null || way.walkMinutes > 0) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (platform != null) SoftChip(platform, tones.main, tones.onMain)
                            if (way.walkMinutes > 0) FittingText(listOf(stringResource(R.string.walk_on_foot, way.walkMinutes)), style = MaterialTheme.typography.labelMedium, color = tones.soft, minScale = 0.8f, modifier = Modifier.weight(1f, fill = false))
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(R.string.arrive_clock, clock(way.arrival)), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                        PrimeText(
                            planBDeltaText(way.deltaMinutes),
                            color = if (way.deltaMinutes > 0) AMBER else if (way.deltaMinutes < 0) Brand.Early else Color.White, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1,
                        )
                    }
                }
            }
            // Below the card, so it gives way first where the letters are large.
            FitLine(80) {
                way.level?.let { level ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        LevelFigure(level, journeyLevelInk(level), 13.dp, ambient = false, playOnAppear = false, playInView = true)
                        Text(stringResource(comfortLabel(level)), fontSize = 13.sp, lineHeight = 15.sp, fontWeight = FontWeight.Bold, color = journeyLevelInk(level), maxLines = 1)
                    }
                }
            }
            FitLine(60) { SmallAction(stringResource(R.string.rv144_back), onClick = onBack, icon = R.drawable.ic_close, compact = true, modifier = Modifier.testTag(WatchUiTags.TRIP_PLAN_B_BACK)) }
        }
        Box(Modifier.align(Alignment.BottomCenter)) {
            EdgeAction(
                stringResource(R.string.rv144_take), onClick = onTake, icon = R.drawable.ic_replan, primary = true, size = if (small) EdgeButtonSize.ExtraSmall else EdgeButtonSize.Small,
                modifier = Modifier.testTag(WatchUiTags.TRIP_PLAN_B_TAKE),
            )
        }
    }
}

/** The phone's offer when a change breaks, on one screen: the ride to take as a big card in its colour, "Nicht jetzt" below, "Wechseln" as the edge button. */
@Composable
internal fun ExpressiveRescueCard(offer: RescueOffer, onSwitch: () -> Unit, onLater: () -> Unit) {
    val tones = rememberLineTones(offer.line, offer.product, offer.color)
    val platform = platformText(offer.platform, offer.line, offer.product)
    val small = LocalConfiguration.current.screenWidthDp < 210
    // Never scrolls (#180), as the classic card: the offer and "Wechseln" are always in sight.
    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        FitColumn(top = 34.dp, bottom = if (small) 52.dp else 62.dp, horizontal = 16.dp, edge = 6.dp, spacing = 4.dp) {
            FitLine(85) {
                FittingText(listOf(stringResource(R.string.r6_rescue_title)), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = AMBER, minScale = 0.75f)
            }
            FitLine {
                Column(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(tones.main).padding(horizontal = 14.dp, vertical = 7.dp).semantics(mergeDescendants = true) {},
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    // On two lines where the name of the line is long, so the time is never what gets cut.
                    Text(
                        stringResource(R.string.r6_rescue_take, offer.line ?: "", clock(offer.departure)),
                        color = tones.onMain, fontSize = 16.sp, lineHeight = 18.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                    if (platform != null || offer.stop.isNotEmpty()) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            if (platform != null) SoftChip(platform, tones.onMain, tones.soft)
                            if (offer.stop.isNotEmpty()) StopNameLine(offer.stop, style = LocalTextStyle.current.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold), color = tones.onMain, modifier = Modifier.weight(1f, fill = false))
                        }
                    }
                }
            }
            FitLine(80) {
                val press = rememberWatchPress()
                Box(
                    modifier = Modifier
                        .height(36.dp)
                        .then(press.modifier)
                        .clip(RoundedCornerShape(18.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .clickable(interactionSource = press.source, indication = LocalIndication.current, role = Role.Button, onClick = onLater)
                        .padding(horizontal = 18.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    FittingText(listOf(stringResource(R.string.r6_rescue_later)), style = MaterialTheme.typography.labelLarge, color = Color.White, minScale = 0.75f)
                }
            }
        }
        Box(Modifier.align(Alignment.BottomCenter)) {
            EdgeAction(stringResource(R.string.r6_rescue_switch), onClick = onSwitch, icon = R.drawable.ic_replan, primary = true, size = if (small) EdgeButtonSize.ExtraSmall else EdgeButtonSize.Small)
        }
    }
}

/** The wake-up alarm: a dark green page, the bell in lime, [title] and [text], a big "Schlummern" ([onSnooze], null once it is too late) and "Ich bin wach" as the edge button. */
@Composable
internal fun ExpressiveWakePage(text: AnnotatedString?, onSnooze: (() -> Unit)?, onAwake: () -> Unit) {
    val listState = rememberScalingLazyListState(initialCenterItemIndex = 0)
    Box(Modifier.fillMaxSize().background(LimeTones.deep)) {
        ScreenScaffold(
            scrollInfoProvider = rememberTimeStays(listState),
            edgeButton = {
                EdgeButton(onClick = onAwake, buttonSize = EdgeButtonSize.Large, colors = ButtonDefaults.buttonColors(containerColor = LimeTones.main, contentColor = LimeTones.onMain)) {
                    EdgeLabel(stringResource(R.string.wake_confirm), fontWeight = FontWeight.ExtraBold)
                }
            },
        ) { contentPadding ->
            ScalingLazyColumn(
                autoCentering = null, state = listState, contentPadding = contentPadding, scalingParams = railScalingParams(),
                modifier = Modifier.fillMaxSize().fadeUnderTimeText(contentPadding.calculateTopPadding()).crownFocus(),
            ) {
                item {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.fillMaxWidth()) {
                        // On a small watch without the bell, so both buttons are in sight at once.
                        if (LocalConfiguration.current.screenWidthDp >= 210) Cookie(36.dp, LimeTones.main, DoneCookie) { Icon(painterResource(R.drawable.ic_bell), contentDescription = null, tint = LimeTones.onMain, modifier = Modifier.size(22.dp)) }
                        FittingText(listOf(stringResource(R.string.wake_title)), style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold), color = LimeTones.main, minScale = 0.8f)
                    }
                }
                if (text != null) {
                    item { Text(text, style = MaterialTheme.typography.bodyMedium, color = Color.White, textAlign = TextAlign.Center, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth()) }
                }
                if (onSnooze != null) {
                    item {
                        val press = rememberWatchPress()
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .then(press.modifier)
                                .clip(RoundedCornerShape(24.dp))
                                .background(LimeTones.mid)
                                .clickable(interactionSource = press.source, indication = LocalIndication.current, role = Role.Button, onClick = onSnooze),
                            contentAlignment = Alignment.Center,
                        ) {
                            FittingText(listOf(stringResource(R.string.wake_snooze)), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = LimeTones.soft, minScale = 0.7f, modifier = Modifier.padding(horizontal = 12.dp))
                        }
                    }
                }
            }
        }
    }
}
