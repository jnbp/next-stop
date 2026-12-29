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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.AmbientMode
import androidx.wear.compose.foundation.LocalAmbientModeManager
import androidx.wear.compose.foundation.rememberAmbientModeManager
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import io.github.jnbp.nextstop.wear.R
import io.github.jnbp.nextstop.wear.data.DelayTone
import io.github.jnbp.nextstop.wear.data.Departure
import io.github.jnbp.nextstop.wear.data.MinutesTone
import io.github.jnbp.nextstop.wear.data.StopLine
import io.github.jnbp.nextstop.wear.data.badgeLine
import io.github.jnbp.nextstop.wear.data.badgesThatFit
import io.github.jnbp.nextstop.wear.data.countedTime
import io.github.jnbp.nextstop.wear.data.delayTone
import io.github.jnbp.nextstop.wear.data.lineArgb
import io.github.jnbp.nextstop.wear.data.minutesTone
import io.github.jnbp.nextstop.wear.data.minutesUntil
import io.github.jnbp.nextstop.wear.data.modeHint
import io.github.jnbp.nextstop.wear.data.onLineArgb
import io.github.jnbp.nextstop.wear.data.platformChange
import io.github.jnbp.nextstop.wear.data.sevLineOf

/*
 * The building blocks of the watch redesign of 0.3 (r30wear, the "Vorschlag" cells of the design
 * canvas): departures as capsules in the colour of their line with the minutes in a black disc,
 * the platform as a small chip (red with a white edge when it changed), the delay in a black
 * chip, line badges that become "+N" where they do not fit, a disruption banner, skeleton
 * capsules while loading, and the always-on state of a page (pulling a list at its top to
 * load it again is in PullRefresh.kt). Colours: line colours and the ink on them as the phone (LineColors,
 * onLineArgb); brand colours from Brand (the accent of the watch).
 */

// The red of a changed platform (the phone's warning red on the chip, white text and edge on it).
private val CHANGED_PLATFORM = Color(0xFFD7352D)

// The ground and ink of the disruption banner: a dark red with light text (contrast above 12:1).
private val BANNER_GROUND = Color(0xFF3A1A1A)
private val BANNER_INK = Color(0xFFFFE1DE)

// The black discs and chips on a line colour (see MinutesDisc, DelayChip).
private val ON_LINE_DARK = Color.Black

/**
 * Whether the page is shown in always-on (ambient) mode; turns always-on on for the activity
 * while the page is shown, as the live trip did (TripCompanion's rememberAmbient). Pages draw
 * then only white outlines and text on black, without animations.
 */
@Composable
internal fun rememberPageAmbient(): Boolean {
    val manager = LocalAmbientModeManager.current ?: rememberAmbientModeManager()
    return manager.currentAmbientMode is AmbientMode.Ambient
}

/** The chip "+N" for [count] line badges that did not fit; read out as "N more lines". */
@Composable
fun PlusChip(count: Int, modifier: Modifier = Modifier) {
    val spoken = pluralStringResource(R.plurals.r30wear_more_lines, count, count)
    Box(
        modifier = modifier
            .clearAndSetSemantics { contentDescription = spoken }
            .heightIn(min = 20.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 5.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(R.string.r30wear_plus_n, count),
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/**
 * The badges of [lines] in one row, as many as fit its width; the rest become one chip "+N"
 * (see badgesThatFit), so no badge is ever cut at the edge (r30wear).
 *
 * A plain Layout, not a SubcomposeLayout: the row sits in the second line of Wear's buttons,
 * which ask their content for its intrinsic width, and a SubcomposeLayout throws there. So every
 * badge and a chip for each possible N are composed, and measuring picks what fits.
 */
@Composable
fun BadgeRow(lines: List<StopLine>, modifier: Modifier = Modifier, gap: Dp = 3.dp) {
    Layout(
        content = {
            lines.forEach { LineBadge(it.name, it.product) }
            for (count in 1..lines.size) PlusChip(count)
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val badges = measurables.take(lines.size).map { it.measure(loose) }
        val chipMeasurables = measurables.drop(lines.size)
        val gapPx = gap.roundToPx()
        val chips = HashMap<Int, Placeable>()
        fun chip(count: Int) = chips.getOrPut(count) { chipMeasurables[count - 1].measure(loose) }
        val available = if (constraints.hasBoundedWidth) constraints.maxWidth.toFloat() else Float.MAX_VALUE
        val shown = badgesThatFit(badges.map { it.width.toFloat() }, available, gapPx.toFloat()) { chip(it).width.toFloat() }
        val placed = badges.take(shown) + listOfNotNull(if (shown < badges.size) chip(badges.size - shown) else null)
        val width = placed.sumOf { it.width } + gapPx * (placed.size - 1).coerceAtLeast(0)
        val height = placed.maxOfOrNull { it.height } ?: 0
        layout(width.coerceAtMost(constraints.maxWidth), height) {
            var x = 0
            placed.forEach { item ->
                item.placeRelative(x, (height - item.height) / 2)
                x += item.width + gapPx
            }
        }
    }
}

/**
 * A platform ("Gl. 2") as a small chip: dark on a line colour ([onLine]) or on the page, red
 * with a white edge and a warning sign when it [changed]; outlined in [ambient].
 */
@Composable
fun PlatformChip(text: String, changed: Boolean, onLine: Boolean, ambient: Boolean = false, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(9.dp)
    val ground = when {
        ambient -> Color.Transparent
        changed -> CHANGED_PLATFORM
        onLine -> ON_LINE_DARK.copy(alpha = 0.45f)
        else -> MaterialTheme.colorScheme.surfaceContainer
    }
    Row(
        modifier = modifier
            .height(18.dp)
            .clip(shape)
            .background(ground)
            .then(if (changed || ambient) Modifier.border(1.5.dp, Color.White, shape) else Modifier)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (changed) Icon(painterResource(R.drawable.ic_warning), contentDescription = null, tint = Color.White, modifier = Modifier.size(10.dp))
        Text(text, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
    }
}

/** A delay ("+3", "-1") in [color] on a small black chip, so it reads on any line colour. */
@Composable
fun DelayChip(text: String, color: Color, ambient: Boolean = false, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = if (ambient) Color.White else color,
        fontSize = 11.sp,
        fontWeight = FontWeight.ExtraBold,
        maxLines = 1,
        softWrap = false,
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (ambient) Color.Transparent else ON_LINE_DARK)
            .padding(horizontal = 5.dp, vertical = 1.dp),
    )
}

/** The minutes of a departure ("4'") in a black disc of [size], in [color]; struck through for a cancelled run. */
@Composable
fun MinutesDisc(label: String, color: Color, struck: Boolean, roll: Boolean, ambient: Boolean, size: Dp = 38.dp, pulse: Boolean = false) {
    // [pulse]: "now" in a list breathes gently (rememberWatchNowPulse); never in the trip card.
    val nowText = stringResource(R.string.now)
    Box(
        modifier = Modifier
            .size(size)
            // The whole disc breathes, background and minutes together.
            .then(rememberWatchNowPulse(on = pulse && !struck && !ambient && label == nowText))
            .clip(CircleShape)
            .background(ON_LINE_DARK)
            .then(if (ambient) Modifier.border(1.dp, Color.White, CircleShape) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        WatchSwap(target = label, roll = roll && !ambient, contentAlignment = Alignment.Center) { shown ->
            PrimeText(
                text = shown,
                color = if (ambient) Color.White else color,
                // r38wlist: the clock time from an hour on ("10:34") a little smaller, so it fits the disc.
                fontSize = if (shown.contains(':')) 11.sp else if (shown.length > 3) 12.sp else 16.sp,
                fontWeight = FontWeight.ExtraBold,
                textDecoration = if (struck) TextDecoration.LineThrough else null,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/**
 * One departure as a capsule in the colour of its line (r30wear, "Abfahrten als
 * Linienfarb-Kapseln"): the line name and its platform chip (red when it changed, see
 * platformChange), the delay chip and "cancelled" in the first line; the direction below (two
 * lines on the board with [details], one on the start page); the minutes in a black disc at
 * the end, marked as before (lime within three minutes, counted to the timetable with "planned
 * + delay"). A cancelled run keeps its place on a grey capsule with its badge, its direction and
 * minutes struck through; a rail replacement keeps its outlined SEV badge on grey; in [ambient]
 * only white outlines and text.
 */
@Composable
fun DepartureCapsule(
    departure: Departure,
    now: Long,
    details: Boolean,
    ambient: Boolean = false,
    modifier: Modifier = Modifier,
    expanded: Boolean = false,
    onToggle: (() -> Unit)? = null,
    actions: (@Composable ColumnScope.() -> Unit)? = null,
) {
    if (Look.expressive) {
        ExpressiveDepartureCapsule(departure, now, details, ambient, modifier, expanded, onToggle, actions)
        return
    }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val sev = remember(departure.line, departure.product) { sevLineOf(departure.line, departure.product) }
    val plain = departure.cancelled || sev != null
    val argb = lineArgb(departure.line, departure.product, departure.color)
    val ground = when {
        ambient -> Color.Transparent
        plain -> MaterialTheme.colorScheme.surfaceContainer
        else -> Color(argb)
    }
    val ink = when {
        ambient -> Color.White
        plain -> MaterialTheme.colorScheme.onSurface
        else -> Color(onLineArgb(argb))
    }
    val display = rememberDelayDisplay()
    val counted = countedTime(display, departure.time, departure.plannedTime)
    val fromTimetable = counted != null && counted != departure.time
    val minutes = counted?.let { minutesUntil(it, now) }?.let { if (fromTimetable) it.coerceAtLeast(0L) else it }
    val minutesColor = when (minutesTone(minutes, departure.cancelled)) {
        MinutesTone.Cancelled, MinutesTone.Gone -> muted
        MinutesTone.Soon -> Brand.Lime
        MinutesTone.Plain -> Color.White
    }
    val delay = departure.delayMinutes ?: 0
    val tone = if (departure.cancelled) null else delayTone(departure.delayMinutes != null, delay.toLong())
    val delayColor = when (tone) {
        DelayTone.Late -> Brand.Late
        DelayTone.Early -> Brand.Early
        null -> muted
    }
    val platform = platformText(departure.platform, departure.line, departure.product)
    val changedFrom = platformChange(departure.platform, departure.plannedPlatform)
        ?.let { platformText(it, departure.line, departure.product) }
    val shape = RoundedCornerShape(24.dp)
    val struck = if (departure.cancelled) TextDecoration.LineThrough else null
    val instead = changedFrom?.let { stringResource(R.string.r30wear_platform_instead, it) }
    // A tap unfolds the capsule in place (r33wear): its header stays as it is, the actions open below it.
    val press = rememberWatchPress()
    val state = stringResource(if (expanded) R.string.r32wear_notice_expanded else R.string.r32wear_notice_collapsed)
    val toggleLabel = stringResource(if (expanded) R.string.r33wear_hide_actions else R.string.r33wear_show_actions)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onToggle != null && !ambient) press.modifier else Modifier)
            .clip(shape)
            .background(ground)
            .then(if (ambient) Modifier.border(1.dp, Color.White.copy(alpha = 0.7f), shape) else Modifier),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (onToggle != null && !ambient) {
                        Modifier.clickable(
                            interactionSource = press.source,
                            indication = LocalIndication.current,
                            onClickLabel = toggleLabel,
                            role = Role.Button,
                            onClick = onToggle,
                        )
                    } else {
                        Modifier
                    },
                )
                .padding(start = 11.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
                .semantics(mergeDescendants = true) {
                    if (instead != null) contentDescription = listOfNotNull(departure.line, platform, instead, departure.direction).joinToString(", ")
                    if (onToggle != null && !ambient) stateDescription = state
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (plain && !ambient) {
                        LineBadge(departure.line, departure.product, color = departure.color)
                    } else {
                        val mode = modeHint(departure.line, departure.product)
                        if (mode != null) ModeMark(mode, ink, 11.dp)
                        Text(
                            text = badgeLine(departure.line) ?: "?",
                            color = ink,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    // A changed platform or delay rolls in (r32wear) instead of jumping.
                    if (platform != null) {
                        WatchSwap(target = platform to (changedFrom != null), ambient = ambient, roll = true, modifier = Modifier.weight(1f, fill = false)) { (shownPlatform, changed) ->
                            PlatformChip(shownPlatform, changed = changed, onLine = !plain, ambient = ambient)
                        }
                    }
                    if (tone != null) {
                        WatchSwap(target = delay, ambient = ambient, roll = true) { shownDelay ->
                            DelayChip(stringResource(R.string.delay_plus, shownDelay), delayColor, ambient)
                        }
                    }
                    if (departure.cancelled) {
                        Text(
                            stringResource(R.string.cancelled),
                            color = if (ambient) Color.White else MaterialTheme.colorScheme.error,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                    }
                }
                Text(
                    text = departure.direction,
                    color = if (departure.cancelled && !ambient) muted else ink,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 15.sp,
                    textDecoration = struck,
                    maxLines = if (details) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(5.dp))
            MinutesDisc(
                label = bigMinutesLabel(counted, now),
                color = minutesColor,
                struck = departure.cancelled,
                roll = !departure.cancelled,
                ambient = ambient,
                pulse = true,
            )
        }
        if (actions != null) {
            // Unfolds and folds softly (Material 3 Expressive), the rows below glide along; at once
            // with animations off. Never open in always-on mode.
            val animate = !ambient && rememberWatchAnimationsOn()
            AnimatedVisibility(
                visible = expanded && !ambient,
                enter = if (animate) expandVertically(spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow), expandFrom = Alignment.Top) + fadeIn(tween(220, delayMillis = 60)) else EnterTransition.None,
                exit = if (animate) shrinkVertically(spring(dampingRatio = 1f, stiffness = Spring.StiffnessMedium), shrinkTowards = Alignment.Top) + fadeOut(tween(120)) else ExitTransition.None,
                label = "departure actions",
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 2.dp, bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    content = actions,
                )
            }
        }
    }
}

/** A capsule while the departures load: the shape of a real one in grey, with a shimmer. */
@Composable
fun CapsuleSkeleton(modifier: Modifier = Modifier) {
    val loading = stringResource(R.string.loading)
    val bar = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .semantics { contentDescription = loading }
            .watchShimmer()
            .padding(start = 11.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Box(Modifier.width(34.dp).height(12.dp).clip(RoundedCornerShape(6.dp)).background(bar))
            Box(Modifier.fillMaxWidth(0.8f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(bar))
        }
        Spacer(Modifier.width(5.dp))
        Box(Modifier.size(38.dp).clip(CircleShape).background(bar))
    }
}

/**
 * A disruption at the top of a page (r30wear): a warning sign and [text] (up to three lines) on
 * dark red, announced to a screen reader when it appears.
 */
@Composable
fun DisruptionBanner(text: String, ambient: Boolean = false, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (ambient) Color.Transparent else BANNER_GROUND)
            .then(if (ambient) Modifier.border(1.dp, Color.White, shape) else Modifier)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            painterResource(R.drawable.ic_warning),
            contentDescription = null,
            tint = if (ambient) Color.White else Brand.Late,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = text,
            color = if (ambient) Color.White else BANNER_INK,
            fontSize = 12.sp,
            lineHeight = 15.sp,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
