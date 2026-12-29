package io.github.jnbp.nextstop.wear.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.LocalContentColor
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ProvideTextStyle
import androidx.wear.compose.material3.Text
import io.github.jnbp.nextstop.wear.R
import io.github.jnbp.nextstop.wear.data.DelayTone
import io.github.jnbp.nextstop.wear.data.Departure
import io.github.jnbp.nextstop.wear.data.Journey
import io.github.jnbp.nextstop.wear.data.MinutesTone
import io.github.jnbp.nextstop.wear.data.StepKind
import io.github.jnbp.nextstop.wear.data.SyncedPlanned
import io.github.jnbp.nextstop.wear.data.TransferComfort
import io.github.jnbp.nextstop.wear.data.TripSnapshot
import io.github.jnbp.nextstop.wear.data.countedTime
import io.github.jnbp.nextstop.wear.data.delayTone
import io.github.jnbp.nextstop.wear.data.minutesTone
import io.github.jnbp.nextstop.wear.data.minutesUntil
import io.github.jnbp.nextstop.wear.data.platformChange
import io.github.jnbp.nextstop.wear.data.ridingStopsLeft
import io.github.jnbp.nextstop.wear.data.sevLineOf
import io.github.jnbp.nextstop.wear.data.watchCountdownMinutes
import io.github.jnbp.nextstop.wear.data.watchCountdownText

/*
 * The cards of the lists in the expressive look (see Look.kt): departures, the running and the
 * planned trip, favourites, places in pairs and the found journeys. Each shows what its classic
 * twin shows (Redesign.kt, StartPage.kt, WearApp.kt, Screens.kt) and is called from there.
 */

/** The minutes of a countdown for a shape: "4′", "jetzt", from an hour on "10:34". */
@Composable
internal fun shapeMinutes(time: Long?, now: Long): String {
    if (time == null) return "–"
    val nowText = stringResource(R.string.now)
    val pattern = stringResource(R.string.in_min)
    return watchCountdownText(time, now, nowText, ::clock) { pattern.format(it.toInt()) }
}

/**
 * One departure: a card in the dark tone of its line with the badge, the platform (red when it
 * changed) and the delay, the direction below, and the minutes in a big shape at the end. A
 * cancelled run is grey and struck through, a rail replacement keeps its outlined badge. A tap
 * unfolds [actions] in place. White outlines in [ambient].
 */
@Composable
internal fun ExpressiveDepartureCapsule(
    departure: Departure,
    now: Long,
    details: Boolean,
    ambient: Boolean,
    modifier: Modifier,
    expanded: Boolean,
    onToggle: (() -> Unit)?,
    actions: (@Composable ColumnScope.() -> Unit)?,
) {
    val sev = remember(departure.line, departure.product) { sevLineOf(departure.line, departure.product) }
    val plain = departure.cancelled || sev != null
    val tones = if (plain) GreyTones else rememberLineTones(departure.line, departure.product, departure.color)
    val display = rememberDelayDisplay()
    val counted = countedTime(display, departure.time, departure.plannedTime)
    val fromTimetable = counted != null && counted != departure.time
    val minutes = counted?.let { minutesUntil(it, now) }?.let { if (fromTimetable) it.coerceAtLeast(0L) else it }
    val gone = minutesTone(minutes, departure.cancelled).let { it == MinutesTone.Gone || it == MinutesTone.Cancelled }
    val delay = departure.delayMinutes ?: 0
    val tone = if (departure.cancelled) null else delayTone(departure.delayMinutes != null, delay.toLong())
    val platform = platformText(departure.platform, departure.line, departure.product)
    val changedFrom = platformChange(departure.platform, departure.plannedPlatform)?.let { platformText(it, departure.line, departure.product) }
    val instead = changedFrom?.let { stringResource(R.string.r30wear_platform_instead, it) }
    val shape = RoundedCornerShape(26.dp)
    val press = rememberWatchPress()
    val state = stringResource(if (expanded) R.string.r32wear_notice_expanded else R.string.r32wear_notice_collapsed)
    val toggleLabel = stringResource(if (expanded) R.string.r33wear_hide_actions else R.string.r33wear_show_actions)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onToggle != null && !ambient) press.modifier else Modifier)
            .clip(shape)
            .then(if (ambient) Modifier.border(1.dp, AMBIENT_LINE, shape) else Modifier.background(tones.deep)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (onToggle != null && !ambient) {
                        Modifier.clickable(interactionSource = press.source, indication = LocalIndication.current, onClickLabel = toggleLabel, role = Role.Button, onClick = onToggle)
                    } else {
                        Modifier
                    },
                )
                .padding(start = 13.dp, end = 5.dp, top = 5.dp, bottom = 5.dp)
                .semantics(mergeDescendants = true) {
                    if (instead != null) contentDescription = listOfNotNull(departure.line, platform, instead, departure.direction).joinToString(", ")
                    if (onToggle != null && !ambient) stateDescription = state
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    SoftBadge(departure.line, departure.product, color = departure.color, ambient = ambient)
                    if (platform != null) {
                        WatchSwap(target = platform to (changedFrom != null), ambient = ambient, roll = true, modifier = Modifier.weight(1f, fill = false)) { (shownPlatform, changed) ->
                            if (changed) PlatformChip(shownPlatform, changed = true, onLine = false, ambient = ambient) else TightChip(shownPlatform, tones, ambient)
                        }
                    }
                    if (tone != null) {
                        WatchSwap(target = delay, ambient = ambient, roll = true) { shownDelay ->
                            DelayChip(stringResource(R.string.delay_plus, shownDelay), if (tone == DelayTone.Late) Brand.Late else Brand.Early, ambient)
                        }
                    }
                    if (departure.cancelled) {
                        Text(stringResource(R.string.cancelled), color = if (ambient) Color.White else MaterialTheme.colorScheme.error, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
                Text(
                    text = departure.direction,
                    color = if (departure.cancelled && !ambient) tones.soft.copy(alpha = 0.7f) else Color.White,
                    fontSize = 14.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.Bold,
                    textDecoration = if (departure.cancelled) TextDecoration.LineThrough else null,
                    maxLines = if (details) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(5.dp))
            val spoken = bigMinutesLabel(counted, now)
            CookieCount(
                text = shapeMinutes(counted, now),
                tones = tones,
                size = 40.dp,
                ambient = ambient,
                ground = if (gone) tones.mid else tones.main,
                ink = if (gone) tones.soft else tones.onMain,
                struck = departure.cancelled,
                modifier = Modifier
                    .then(rememberWatchNowPulse(on = !departure.cancelled && !ambient && spoken == stringResource(R.string.now)))
                    .semantics(mergeDescendants = true) { contentDescription = spoken },
            )
        }
        if (actions != null) {
            val animate = !ambient && rememberWatchAnimationsOn()
            AnimatedVisibility(
                visible = expanded && !ambient,
                enter = if (animate) expandVertically(spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow), expandFrom = Alignment.Top) + fadeIn(tween(220, delayMillis = 60)) else EnterTransition.None,
                exit = if (animate) shrinkVertically(spring(dampingRatio = 1f, stiffness = Spring.StiffnessMedium), shrinkTowards = Alignment.Top) + fadeOut(tween(120)) else ExitTransition.None,
                label = "departure actions",
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(start = 7.dp, end = 7.dp, top = 1.dp, bottom = 9.dp), content = actions)
            }
        }
    }
}

/** The platform on a departure: "Pos. 21", where a long line name and a delay leave no room for that the "21" alone; never cut. */
@Composable
private fun TightChip(text: String, tones: Tones, ambient: Boolean) {
    val shape = RoundedCornerShape(9.dp)
    Box(
        modifier = Modifier
            .heightIn(min = 20.dp)
            .clip(shape)
            .then(if (ambient) Modifier.border(1.dp, AMBIENT_LINE, shape) else Modifier.background(tones.mid))
            .padding(horizontal = 5.dp, vertical = 2.dp)
            .semantics(mergeDescendants = true) { contentDescription = text },
        contentAlignment = Alignment.Center,
    ) {
        FittingText(
            listOf(text, platformParts(text).second).distinct(),
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = if (ambient) Color.White else tones.soft, minScale = 0.8f,
        )
    }
}

/** The two actions of an unfolded departure side by side in the colour of its line. */
@Composable
internal fun ExpressiveFoldActions(departure: Departure, onPosition: () -> Unit, onCourse: (() -> Unit)?) {
    val plain = departure.cancelled || sevLineOf(departure.line, departure.product) != null
    val tones = if (plain) rememberAccentTones() else rememberLineTones(departure.line, departure.product, departure.color)
    Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        ToneButton(stringResource(R.string.r33wear_departure_position), tones, onPosition, Modifier.weight(1f).fillMaxHeight(), icon = R.drawable.ic_place)
        if (onCourse != null) ToneButton(stringResource(R.string.r33wear_line_course), tones, onCourse, Modifier.weight(1f).fillMaxHeight(), icon = R.drawable.ic_course)
    }
}

/** The actions of a stop on the route of a line: from here and to here beside each other, its departures wide below. */
@Composable
internal fun ExpressiveStopActions(tones: Tones, onFrom: () -> Unit, onTo: () -> Unit, onDepartures: (() -> Unit)?) {
    val from = stringResource(R.string.route_from_here)
    val to = stringResource(R.string.route_to_here)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            ToneButton(stringResource(R.string.look_from_here), tones, onFrom, Modifier.weight(1f).fillMaxHeight().semantics { contentDescription = from }, icon = R.drawable.ic_route)
            ToneButton(stringResource(R.string.look_to_here), tones, onTo, Modifier.weight(1f).fillMaxHeight().semantics { contentDescription = to }, icon = R.drawable.ic_place)
        }
        if (onDepartures != null) {
            val press = rememberWatchPress()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp)
                    .then(press.modifier)
                    .clip(RoundedCornerShape(21.dp))
                    .background(tones.mid)
                    .clickable(interactionSource = press.source, indication = LocalIndication.current, role = Role.Button, onClick = onDepartures)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            ) {
                Icon(painterResource(R.drawable.ic_schedule), contentDescription = null, tint = tones.soft, modifier = Modifier.size(16.dp))
                FittingText(listOf(stringResource(R.string.r33wear_stop_departures)), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold), color = tones.soft, minScale = 0.75f, modifier = Modifier.weight(1f, fill = false))
            }
        }
    }
}

/** A button in the light tone of [tones] with an [icon] over its label, for two beside each other. */
@Composable
internal fun ToneButton(label: String, tones: Tones, onClick: () -> Unit, modifier: Modifier = Modifier, icon: Int? = null) {
    val press = rememberWatchPress()
    Column(
        modifier = modifier
            .heightIn(min = 48.dp)
            .then(press.modifier)
            .clip(RoundedCornerShape(18.dp))
            .background(tones.main)
            .clickable(interactionSource = press.source, indication = LocalIndication.current, role = Role.Button, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (icon != null) Icon(painterResource(icon), contentDescription = null, tint = tones.onMain, modifier = Modifier.size(16.dp))
        FittingText(listOf(label), style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.ExtraBold), color = tones.onMain, minScale = 0.7f)
    }
}

/** A card of the start page: [ground], round corners, gives way under the finger; [content] in a row. */
@Composable
internal fun SoftCard(ground: Color, onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    val press = rememberWatchPress()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .then(press.modifier)
            .clip(RoundedCornerShape(26.dp))
            .background(ground)
            .clickable(interactionSource = press.source, indication = LocalIndication.current, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {}
            .padding(start = 14.dp, end = 7.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/**
 * Where the start page leads, as round wavy buttons beside each other under the name of the app:
 * route, home ([onHome]; the departures nearby where no home is saved), map, favourites. Only the
 * route is in full colour, so the lines below stand out. Icons only; each reads out its name.
 */
@Composable
internal fun MainParts(onRoute: () -> Unit, onHome: (() -> Unit)?, onDepartures: () -> Unit, onMap: () -> Unit, onFavorites: () -> Unit, modifier: Modifier = Modifier) {
    val accent = rememberAccentTones()
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
    ) {
        PartButton(R.drawable.ic_route, stringResource(R.string.route_search), Brand.Blue, Brand.OnBlue, onRoute)
        if (onHome != null) {
            PartButton(R.drawable.ic_home, stringResource(R.string.r34_go_home), accent.mid, accent.soft, onHome, WatchUiTags.START_HOME)
        } else {
            PartButton(R.drawable.ic_schedule, stringResource(R.string.nearby_departures), accent.mid, accent.soft, onDepartures)
        }
        PartButton(R.drawable.ic_map, stringResource(R.string.map), accent.mid, accent.soft, onMap, WatchUiTags.START_MAP)
        PartButton(R.drawable.ic_star, stringResource(R.string.favorites), accent.mid, accent.soft, onFavorites, WatchUiTags.START_FAVORITES)
    }
}

/** One of [MainParts]: as wide as its share of the row, at most 48 dp. */
@Composable
private fun RowScope.PartButton(icon: Int, label: String, ground: Color, ink: Color, onClick: () -> Unit, tag: String? = null) {
    val press = rememberWatchPress()
    Box(
        modifier = Modifier
            .weight(1f, fill = false)
            .widthIn(max = 48.dp)
            .aspectRatio(1f)
            .then(press.modifier)
            .clip(StopsCookie)
            .background(ground)
            .clickable(interactionSource = press.source, indication = LocalIndication.current, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label }
            .then(if (tag != null) Modifier.testTag(tag) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = ink, modifier = Modifier.size(22.dp))
    }
}

/** The item of the start page to bring to the middle for the favourites: the first of [favorites], else their note; the settings stand last of [items]. */
internal fun favoritesItem(items: Int, favorites: Int): Int = (if (favorites > 0) items - 1 - favorites else items - 2).coerceAtLeast(0)

/** The next planned trip: the countdown to leaving in a big shape, where to and [facts] ("los um 13:05 · pünktlich"). */
@Composable
internal fun ExpressivePlannedCard(planned: SyncedPlanned, now: Long, facts: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val tones = rememberAccentTones()
    SoftCard(tones.main, onClick, modifier) {
        if (watchCountdownMinutes(planned.leaveMillis, now) != null) {
            val text = shapeMinutes(planned.leaveMillis, now)
            CookieCount(
                text, tones, 50.dp, shape = WalkCookie,
                ground = tones.onMain, ink = tones.soft, modifier = Modifier.clearAndSetSemantics { },
            )
            Spacer(Modifier.width(9.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.rv88w_planned_to, planned.to), color = tones.onMain, fontSize = 15.sp, lineHeight = 17.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            PrimeText(facts, color = tones.onMain, fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
        }
    }
}

/** A favourite: its name, below it the next departure ([below]), at the end its minutes, in lime when it goes soon. */
@Composable
internal fun ExpressiveFavoriteCard(label: String, time: Long?, now: Long, onClick: () -> Unit, modifier: Modifier = Modifier, below: (@Composable RowScope.() -> Unit)?) {
    val tones = rememberAccentTones()
    SoftCard(tones.deep, onClick, modifier) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(label, color = Color.White, fontSize = 15.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (below != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp), content = below)
        }
        if (time != null) {
            Spacer(Modifier.width(5.dp))
            val nowText = stringResource(R.string.now)
            val soon = minutesTone(minutesUntil(time, now), false) == MinutesTone.Soon
            WatchSwap(target = bigMinutesLabel(time, now), roll = true) { shown ->
                PrimeText(
                    shown, color = if (soon) Brand.Lime else Color.White, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1,
                    modifier = Modifier.padding(end = 6.dp).then(rememberWatchNowPulse(on = shown == nowText)),
                )
            }
        }
    }
}

/** The running trip: the card in the colour of its line, the next step, how far it is, and the stops or minutes left in a big shape. */
@Composable
internal fun ExpressiveTripCard(trip: TripSnapshot, now: Long, onClick: () -> Unit) {
    val riding = trip.line != null && (trip.kind == StepKind.Board || trip.kind == StepKind.GetOff)
    val tones = if (riding) rememberLineTones(trip.line, trip.product, trip.color) else rememberAccentTones()
    val times = remember(trip.stops) { trip.stops.map { it.time } }
    val stopsLeft = if (trip.kind == StepKind.GetOff) ridingStopsLeft(trip.stopsLeft, times, now) else 0
    SoftCard(tones.main, onClick) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stepText(trip), color = tones.onMain, fontSize = 15.sp, lineHeight = 17.sp, fontWeight = FontWeight.ExtraBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (stopsLeft > 1) {
                Text(
                    stringResource(if (trip.change) R.string.r6w2_stops_to_change else R.string.r6w2_stops_to_end).let { "$stopsLeft $it" },
                    color = tones.onMain, fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(tones.onMain.copy(alpha = 0.28f))) {
                Box(Modifier.fillMaxWidth(trip.progress.coerceIn(0f, 1f)).height(6.dp).clip(RoundedCornerShape(3.dp)).background(tones.onMain))
            }
        }
        Spacer(Modifier.width(7.dp))
        val text = shapeMinutes(trip.time, now)
        val spoken = minutesLabel(trip.time)
        CookieCount(
            text, tones, 50.dp,
            ground = tones.onMain, ink = tones.main, modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = spoken },
        )
    }
}

/** A place on half the width of a list, for two beside each other: its name in up to two lines, [sub] small below. */
@Composable
internal fun HalfCard(label: String, sub: String?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val tones = rememberAccentTones()
    val press = rememberWatchPress()
    Column(
        modifier = modifier
            .heightIn(min = 52.dp)
            .then(press.modifier)
            .clip(RoundedCornerShape(24.dp))
            .background(tones.deep)
            .clickable(interactionSource = press.source, indication = LocalIndication.current, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        // A long word ("Alexanderplatz") gets smaller, never cut in two.
        ProvideTextStyle(MaterialTheme.typography.labelMedium.copy(color = Color.White, fontSize = 14.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)) {
            CompositionLocalProvider(LocalContentColor provides Color.White) { WordSafeLabel(label) }
        }
        if (sub != null) Text(sub, color = tones.soft, fontSize = 11.sp, lineHeight = 13.sp, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Two cards beside each other, the second place free where there is no second. */
@Composable
internal fun <T> SideBySide(row: List<T>, card: @Composable (T, Modifier) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        row.forEach { card(it, Modifier.weight(1f).fillMaxHeight()) }
        if (row.size == 1) Spacer(Modifier.weight(1f))
    }
}

/**
 * One journey: when it leaves in a big shape, its times, its level as a word with the figure and
 * its changes, the band of its lines ([band]) and the two actions, "Start" by name.
 */
@Composable
internal fun ExpressiveJourneyCard(journey: Journey, level: TransferComfort, ambient: Boolean, onStart: () -> Unit, onDetails: () -> Unit, band: @Composable () -> Unit) {
    val press = rememberWatchPress()
    val walking = rememberAccentTones()
    val shape = RoundedCornerShape(28.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(press.modifier)
            .clip(shape)
            .then(if (ambient) Modifier.border(1.dp, AMBIENT_LINE, shape) else Modifier.background(MaterialTheme.colorScheme.surfaceContainer))
            .clickable(interactionSource = press.source, indication = LocalIndication.current, onClick = onDetails)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val now = System.currentTimeMillis()
        val ink = if (ambient) Color.White else journeyLevelInk(level)
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (watchCountdownMinutes(journey.departure, now) != null) {
                val text = shapeMinutes(journey.departure, now)
                val spoken = minutesLabel(journey.departure)
                CookieCount(
                    text, walking, 46.dp, shape = WalkCookie, ambient = ambient,
                    modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = spoken },
                )
                Spacer(Modifier.width(8.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val white = MaterialTheme.colorScheme.onSurface
                FittingAnnotatedText(
                    listOf(shownTimesText("\u0000–\u0001", rememberDelayDisplay(), journeyTimes(journey), white, MaterialTheme.colorScheme.onSurfaceVariant)),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold), color = white, minScale = 0.7f,
                )
                val changes = if (journey.transfers == 0) stringResource(R.string.direct) else stringResource(R.string.changes, journey.transfers)
                val word = stringResource(comfortLabel(level))
                val levelSpoken = stringResource(R.string.r42wear_level_spoken, word)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clearAndSetSemantics { contentDescription = "$levelSpoken, $changes" }) {
                    LevelFigure(level, ink, 14.dp, ambient, playOnAppear = false, playInView = true)
                    Spacer(Modifier.width(4.dp))
                    // A journey without a change has no level to name; the figure stays, as on the classic card.
                    FittingText(
                        if (journey.transfers == 0) listOf(changes) else listOf("$word · $changes", "$word · ${journey.transfers}×"),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = ink, minScale = 0.75f, modifier = Modifier.weight(1f, fill = false),
                    )
                }
            }
        }
        // In always-on the lines by name instead of the coloured band.
        if (ambient) Text(journey.rides.mapNotNull { it.line }.joinToString(" › "), color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) else band()
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            CardPill(stringResource(R.string.r6w2_details), null, MaterialTheme.colorScheme.surfaceContainerHigh, Color.White, onDetails, Modifier.weight(1f), ambient)
            CardPill(stringResource(R.string.start), R.drawable.ic_play, Brand.Blue, Brand.OnBlue, onStart, Modifier.weight(1f), ambient)
        }
    }
}

@Composable
private fun CardPill(label: String, icon: Int?, ground: Color, ink: Color, onClick: () -> Unit, modifier: Modifier, ambient: Boolean) {
    val press = rememberWatchPress()
    val shown = if (ambient) Color.White else ink
    Row(
        modifier = modifier
            .height(40.dp)
            .then(press.modifier)
            .clip(RoundedCornerShape(20.dp))
            .then(if (ambient) Modifier.border(1.dp, AMBIENT_LINE, RoundedCornerShape(20.dp)) else Modifier.background(ground))
            .clickable(interactionSource = press.source, indication = LocalIndication.current, role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
    ) {
        if (icon != null) Icon(painterResource(icon), contentDescription = null, tint = shown, modifier = Modifier.size(17.dp))
        FittingText(listOf(label), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = shown, minScale = 0.7f, modifier = Modifier.weight(1f, fill = false))
    }
}
