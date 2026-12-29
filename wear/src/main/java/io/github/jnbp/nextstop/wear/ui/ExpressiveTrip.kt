package io.github.jnbp.nextstop.wear.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import io.github.jnbp.nextstop.wear.R
import io.github.jnbp.nextstop.wear.data.BoardLine
import io.github.jnbp.nextstop.wear.data.DepartShow
import io.github.jnbp.nextstop.wear.data.LivePhase
import io.github.jnbp.nextstop.wear.data.LiveStage
import io.github.jnbp.nextstop.wear.data.NextRide
import io.github.jnbp.nextstop.wear.data.PhaseWord
import io.github.jnbp.nextstop.wear.data.RideCaption
import io.github.jnbp.nextstop.wear.data.StepKind
import io.github.jnbp.nextstop.wear.data.TripSnapshot
import io.github.jnbp.nextstop.wear.data.WatchWaitPhase
import io.github.jnbp.nextstop.wear.data.approachFraction
import io.github.jnbp.nextstop.wear.data.badgeLine
import io.github.jnbp.nextstop.wear.data.boardLineOf
import io.github.jnbp.nextstop.wear.data.boardMarkOf
import io.github.jnbp.nextstop.wear.data.compactStopName
import io.github.jnbp.nextstop.wear.data.departShow
import io.github.jnbp.nextstop.wear.data.GAP_LATE
import io.github.jnbp.nextstop.wear.data.towardsWordings
import io.github.jnbp.nextstop.wear.data.phaseWordOf
import io.github.jnbp.nextstop.wear.data.rideCaptionOf
import io.github.jnbp.nextstop.wear.data.rideProgress
import io.github.jnbp.nextstop.wear.data.ridingStopsLeft
import io.github.jnbp.nextstop.wear.data.spanFraction
import io.github.jnbp.nextstop.wear.data.stopNameWordings
import io.github.jnbp.nextstop.wear.data.waitPhaseOf
import io.github.jnbp.nextstop.wear.data.watchCountdownMinutes
import io.github.jnbp.nextstop.wear.data.watchMinutesLeft
import io.github.jnbp.nextstop.wear.data.watchShowsClock

/*
 * The action page of the live trip in the expressive look (see Look.kt), one composable per
 * phase as in TripCompanion.kt: the same state, the same helpers and the same column that lets
 * the least important lines go where the screen is small (FitColumn). What counts now is one big
 * number in a shape in the colour of the line; the rest stands calm around it. Shortly before the
 * departure the colour of the line fills the screen, at the stop to get off lime does. In ambient
 * mode thin white outlines and text, nothing filled, nothing moving.
 */

// How wide the big shape of a page is against the screen (75 dp and 66 dp on a 228 dp watch).
private const val BIG_SHAPE = 0.33f
private const val MIDDLE_SHAPE = 0.29f

// On a small watch narrower, so the lines around the shape keep their place.
private const val BIG_SHAPE_SMALL = 0.26f
private const val MIDDLE_SHAPE_SMALL = 0.25f
private const val SMALL_SCREEN_DP = 210

@Composable
private fun smallScreen(): Boolean = LocalConfiguration.current.screenWidthDp < SMALL_SCREEN_DP

@Composable
private fun bigShape(): Dp = screenShare(if (smallScreen()) BIG_SHAPE_SMALL else BIG_SHAPE)

@Composable
private fun middleShape(): Dp = screenShare(if (smallScreen()) MIDDLE_SHAPE_SMALL else MIDDLE_SHAPE)

@Composable
private fun lineGap(): Dp = if (smallScreen()) 1.dp else 2.dp

/** Where a ride goes and when by the clock ("ab 15:55 → Wittenau"), the shorter names where the full one does not fit. */
@Composable
private fun DepartsTowards(time: Long, direction: String?, ink: Color) {
    val departs = stringResource(R.string.rv144_dep, clock(time))
    val names = towardsWordings(direction)
    val spoken = listOfNotNull(departs, names.firstOrNull()?.let { stringResource(R.string.towards, it) }).joinToString(", ")
    FittingText(
        names.map { departs + " " + stringResource(R.string.towards_arrow, it) }.ifEmpty { listOf(departs) },
        style = MaterialTheme.typography.bodySmall, color = ink, minScale = STOP_LINE_MIN_SCALE,
        modifier = Modifier.semantics { contentDescription = spoken },
    )
}

// The longest name of a platform that stands in the big shape ("11", "A-B").
private const val PLATFORM_IN_SHAPE_MAX = 4

// From this long before the departure on, the colour of the line fills the page.
private const val FILL_MILLIS = 2 * 60_000L

// From this long before the stop to get off on, lime fills the page.
private const val GET_OFF_NOW_MILLIS = 75_000L

/** What stands in a big shape: a number and its unit ("3", "Halte"; "40", "s"), or minutes ("4′"), a word or a clock time alone ("jetzt", "10:34"). */
private data class BigTime(val text: String, val unit: String?)

/** The minutes left until [time] at [now] for a big shape, as minutesLabel counts them ("jetzt", "4′", from an hour on "10:34"). */
@Composable
private fun bigTimeUntil(time: Long, now: Long): BigTime {
    val left = time - now
    return when {
        left < 60_000 -> BigTime(stringResource(R.string.now), null)
        watchShowsClock(left) -> BigTime(clock(time), null)
        else -> BigTime(stringResource(R.string.in_min, watchMinutesLeft(left).toInt()), null)
    }
}

/** A platform as shown ("Gl. 11", "Stg. 3") in its short word and its name, for the big shape; the name alone where it has no word. */
internal fun platformParts(shown: String): Pair<String?, String> {
    val cut = shown.indexOf(' ')
    if (cut <= 0 || shown.indexOf(' ', cut + 1) >= 0) return null to shown
    return shown.substring(0, cut) to shown.substring(cut + 1)
}

/** The small second line of a page: white on a dark page, the ink of a filled one, white in ambient. */
@Composable
private fun softInk(ambient: Boolean): Color = if (ambient) Color.White else MaterialTheme.colorScheme.onSurfaceVariant

/** The way to a ride: to the first stop (the walk big, the platform beside it) or a change (the platform big). */
@Composable
internal fun ExpressiveApproachPage(
    trip: TripSnapshot,
    stage: LiveStage,
    active: Boolean,
    ambient: Boolean,
    platformFrom: String?,
    chip: @Composable (String) -> Unit,
    onMap: (Int) -> Unit,
) {
    val now = rememberNow(if (ambient) 60_000 else 10_000, active)
    val view = walkViewOf(trip, stage.ride)
    val change = stage.phase == LivePhase.Change
    val ofStep = trip.kind == StepKind.Board && trip.planIndex.coerceAtLeast(0) == stage.ride
    val ride = view?.ride ?: if (ofStep) NextRide(trip.line, trip.product, trip.direction, trip.place, trip.platform, if (trip.leave) trip.departure else trip.time, 0, color = trip.color) else null
    val walking = rememberAccentTones()
    val tones = if (ride != null) rememberLineTones(ride.line, ride.product, ride.color) else walking
    val rating = view?.rating ?: trip.rating.takeIf { ofStep }
    val before = trip.plan.getOrNull(stage.ride - 1)
    val fraction = remember(now.value, ride?.time, before?.arrival, view?.walkMinutes) {
        when {
            ride == null -> 0f
            change && before != null -> spanFraction(now.value, before.arrival, ride.time)
            else -> approachFraction(now.value, ride.time, view?.walkMinutes ?: 0)
        }
    }
    val animate = rememberWatchAnimationsOn() && !ambient
    val ring by animateFloatAsState(fraction, if (animate) tween(1_000, easing = LinearEasing) else snap(), label = "approachRing")
    val changedFrom = platformFrom?.takeIf { ofStep }
    val round = LocalConfiguration.current.isScreenRound
    // The way to the first stop in the colour of walking, a change in that of the line to catch.
    val ringTones = if (change) tones else walking
    val white = if (ambient) Color.White else MaterialTheme.colorScheme.onSurface
    ScreenScaffold(scrollIndicator = null) { contentPadding ->
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.fillMaxSize()) { drawStopRing(ring, 0, ringTones.main, ringTones.deep, round, ambient, barInset = BOTTOM_CLEARANCE.toPx(), wave = false) }
            FitColumn(top = pageTop(contentPadding), bottom = pageBottom(contentPadding), horizontal = 20.dp, edge = RING_PAGE_EDGE, spacing = lineGap()) {
                FitLine(PRIORITY_CHIP) { chip(phaseWordText(phaseWordOf(stage.phase, ride?.product))) }
                val platform = ride?.let { platformText(it.platform, it.line, it.product) }
                val changed = changedFrom != null && platform != null
                if (ride != null) {
                    val minutes = maxOf(view?.walkMinutes ?: 0, view?.map?.minutes ?: 0)
                    // What counts now in the big shape: the platform at a change (red when it changed), the walk to
                    // the first stop else. Beside it when the ride goes, so the way and its map keep their line below.
                    val walkBig = !change && minutes > 0
                    // A platform with a long name ("Bstg. 2, Gl. 3") as a sign, it would be tiny in the shape.
                    val longName = platform != null && platformParts(platform).second.length > PLATFORM_IN_SHAPE_MAX
                    if (platform == null && !walkBig) {
                        FitLine { Text(ride.stop, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = white, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                    }
                    val walkSpoken = stringResource(if (view?.cycling == true) R.string.cycle_minutes else R.string.walk_on_foot, minutes)
                    FitLine {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                            if (walkBig) {
                                CookieCount(stringResource(R.string.in_min, minutes), walking, middleShape(), shape = WalkCookie, ambient = ambient, modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = walkSpoken })
                            } else if (platform != null && !longName) {
                                val (word, name) = platformParts(platform)
                                CookieCount(
                                    text = name, tones = tones, size = middleShape(), shape = PlatformCookie, over = word, ambient = ambient,
                                    ground = if (changed) CHANGED_PLATFORM_RED else tones.main, ink = if (changed) Color.White else tones.onMain,
                                    modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = platform },
                                )
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(if (smallScreen()) 2.dp else 5.dp), modifier = Modifier.weight(1f, fill = false)) {
                                if (platform != null && (walkBig || longName)) BigPlatform(platform, changed, ambient)
                                // Without a platform (most buses) the stop itself is where to go.
                                if (platform == null && walkBig) {
                                    StopNameLine(ride.stop, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold), color = white)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    SoftBadge(ride.line, ride.product, color = ride.color, ambient = ambient, modifier = Modifier.weight(1f, fill = false))
                                    WatchSwap(target = untilText(ride.time, now.value), ambient = ambient) { until -> PrimeText(until, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold, color = white, maxLines = 1) }
                                }
                                // At the first stop the clock stands before the direction.
                                if (!walkBig) {
                                    Text(stringResource(R.string.rv144_dep, clock(ride.time)), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = white, maxLines = 1)
                                }
                            }
                        }
                    }
                    if (changed) {
                        FitLine(PRIORITY_LINE + 1) { InsteadOf(changedFrom.orEmpty(), ride, ambient) }
                    }
                    val towardsInk = if (ambient) Color.White else tones.soft
                    FitLine(PRIORITY_DIRECTION) { if (walkBig) DepartsTowards(ride.time, ride.direction, towardsInk) else TowardsLine(ride.direction, towardsInk) }
                    if (!change && ride.stop.isNotBlank() && platform != null) {
                        FitLine(PRIORITY_FROM) { StopNameLine(ride.stop, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = white) }
                    }
                }
                // At a change how tight it is, in the colour of its level, and beside it the way with its map.
                // Across the same platform there is no way: said on a line of its own.
                val sameTrack = view != null && view.samePlatform && view.walkMinutes <= 0 && view.map == null
                if (change && sameTrack) {
                    FitLine(PRIORITY_WALK) { Text(stringResource(R.string.same_platform), style = MaterialTheme.typography.bodySmall, color = softInk(ambient), maxLines = 1) }
                }
                if (change && (rating != null || view != null)) {
                    FitLine(PRIORITY_RATING) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (rating != null) {
                                val level = ratingComfort(rating)
                                val levelInk = if (ambient) Color.White else ratingColor(rating)
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.weight(1f, fill = false).watchLevelPop(rating.ordinal, ambient)) {
                                    LevelFigure(level, levelInk, 13.dp, ambient, playOnAppear = false, playInView = true)
                                    val wordings = changeRatingWordings(rating, view?.spare ?: trip.spare, view?.gap ?: trip.gap)
                                    // The minutes alone where nothing else fits: the figure and its colour say the level.
                                    val gap = view?.gap ?: trip.gap
                                    FittingText(if (gap == null || gap == GAP_LATE) wordings else wordings + stringResource(R.string.in_min, gap), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = levelInk, minScale = PHASE_LABEL_MIN_SCALE)
                                }
                            }
                            if (!sameTrack) view?.let { walk -> WalkPill(walk, ambient, onMap = { onMap(stage.ride) }, compact = rating != null) }
                        }
                    }
                }
                if (change && !changed && before != null) {
                    // Where the change comes from: the first to go.
                    platformText(before.arrivalPlatform, before.line, before.product)?.let { from ->
                        FitLine(PRIORITY_FROM) {
                            val line = badgeLine(before.line)
                            Text(
                                if (line != null) stringResource(R.string.r37wlive_from_platform, from, line) else stringResource(R.string.r37wlive_from_platform_plain, from),
                                style = MaterialTheme.typography.labelSmall, color = softInk(ambient), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (ofStep && trip.leave && !change) {
                    FitLine(PRIORITY_LEAVE) {
                        Text(stringResource(R.string.r30wear_leave_at, clock(trip.time)), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = if (ambient) Color.White else walking.soft, maxLines = 1)
                    }
                }
                val mark = boardMarkOf(trip, stage.ride)
                if (mark != null && ride != null) {
                    FitLine(PRIORITY_BOARD_ROW) { BoardRow(mark, ride.product, tones.main, ambient) }
                } else if (ofStep && trip.hint != null) {
                    FitLine(PRIORITY_BOARD_HINT) {
                        Text(trip.hint, style = MaterialTheme.typography.labelSmall, color = softInk(ambient), textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (!change) view?.let { walk -> FitLine(PRIORITY_WALK, Modifier.padding(top = 2.dp)) { WalkPill(walk, ambient, onMap = { onMap(stage.ride) }) } }
            }
        }
    }
}

/** The platform as a big white sign, red when it [changed]. */
@Composable
private fun BigPlatform(text: String, changed: Boolean, ambient: Boolean) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .then(
                when {
                    ambient -> Modifier.border(1.dp, AMBIENT_LINE, shape)
                    changed -> Modifier.background(CHANGED_PLATFORM_RED).border(1.5.dp, Color.White, shape)
                    else -> Modifier.background(Color.White)
                },
            )
            .padding(horizontal = 10.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        FittingText(
            listOf(text),
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
            color = if (ambient || changed) Color.White else Color(0xFF101114),
            minScale = 0.6f,
        )
    }
}

/** "statt Gl. 1" under a changed platform. */
@Composable
private fun InsteadOf(before: String, ride: NextRide, ambient: Boolean, ink: Color = Brand.Late) {
    Text(
        stringResource(R.string.r30wear_platform_instead, platformText(before, ride.line, ride.product) ?: before),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = if (ambient) Color.White else ink,
        maxLines = 1,
    )
}

/**
 * Before the departure: the minutes big, the line with its platform and where to board. In the
 * last two minutes the colour of the line fills the page (not before the walk to the stop), with
 * everything on it in its dark ink.
 */
@Composable
internal fun ExpressiveDepartPage(trip: TripSnapshot, ride: Int, active: Boolean, ambient: Boolean, platformFrom: String?, chip: @Composable (String) -> Unit) {
    val now = rememberNow(if (ambient) 60_000 else 1_000, active)
    val tones = rememberLineTones(trip.line, trip.product, trip.color)
    val left = trip.time - now.value
    val clockShown = remember(trip.time) { mutableStateOf(watchShowsClock(left)) }
    val showClock = watchShowsClock(left, clockShown.value)
    SideEffect { clockShown.value = showClock }
    val (phase, late) = if (trip.waiting) waitPhaseOf(trip, now.value) else WatchWaitPhase.Coming to 0L
    val show = departShow(left, phase, seconds = !ambient, clockShown = showClock, leave = trip.leave)
    val filled = !ambient && !trip.leave && left <= FILL_MILLIS
    FilledPage(filled && active, tones.onMain)
    val ink = when {
        ambient -> Color.White
        filled -> tones.onMain
        else -> MaterialTheme.colorScheme.onSurface
    }
    val soft = if (filled) tones.onMain else softInk(ambient)
    ScreenScaffold(scrollIndicator = null) { contentPadding ->
        Box(modifier = Modifier.fillMaxSize().then(if (filled) Modifier.background(tones.main) else Modifier), contentAlignment = Alignment.Center) {
            // No ring here: around a countdown it read as the progress of a ride that has not begun.
            FitColumn(top = pageTop(contentPadding), bottom = pageBottom(contentPadding), horizontal = 20.dp, edge = RING_PAGE_EDGE, spacing = lineGap()) {
                FitLine(PRIORITY_CHIP) {
                    CompositionLocalProvider(LocalPhaseTones provides if (filled) tones.soft to tones.onMain else null) { chip(phaseWordText(PhaseWord.Board)) }
                }
                val platform = platformText(trip.platform, trip.line, trip.product)
                FitLine(PRIORITY_LINE) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SoftBadge(trip.line, trip.product, color = trip.color, onLine = filled, ambient = ambient)
                        if (platform != null) {
                            when {
                                platformFrom != null -> PlatformChip(platform, changed = true, onLine = filled, ambient = ambient)
                                else -> SoftChip(platform, ground = if (filled) Color.White else tones.mid, ink = if (filled) tones.onMain else tones.soft, ambient = ambient)
                            }
                        }
                        if (trip.delayMinutes > 0 && show != DepartShow.Overdue) DelayChip(stringResource(R.string.delay_plus, trip.delayMinutes), Brand.Late, ambient)
                    }
                }
                // What counts now: the minutes or seconds in the big shape (or bare on the filled page), else the word of the moment.
                FitLine {
                    val count = when (show) {
                        DepartShow.Minutes -> BigTime(stringResource(R.string.in_min, watchMinutesLeft(left).toInt()), null)
                        DepartShow.Seconds -> BigTime("${((left + 999) / 1000).toInt()}", stringResource(R.string.look_seconds))
                        DepartShow.Clock -> BigTime(clock(trip.time), null)
                        else -> null
                    }
                    val countSpoken = if (trip.leave) stringResource(R.string.r30wear_leave) else stringResource(if (show == DepartShow.Clock) R.string.r30wear_departs_at_label else R.string.r30wear_departs_in_label)
                    when {
                        count == null -> DepartCountdown(trip, show, left, late, ink, soft, ambient || filled, labelled = true)
                        filled -> BareCount(count, ink, Modifier.semantics(mergeDescendants = true) { contentDescription = countSpoken + " " + count.text + " " + count.unit.orEmpty() })
                        else -> CookieCount(
                            // "in 6′": what the number says stands with it.
                            count.text, tones, bigShape(), unit = count.unit, over = if (show == DepartShow.Clock) null else stringResource(R.string.look_in), ambient = ambient,
                            modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = countSpoken + " " + count.text + " " + count.unit.orEmpty() },
                        )
                    }
                }
                // What the platform was before: below the direction in rank, above where to board.
                if (platformFrom != null && platform != null) {
                    FitLine(PRIORITY_DEPART_BOARD) {
                        Text(
                            stringResource(R.string.r30wear_platform_instead, platformText(platformFrom, trip.line, trip.product) ?: platformFrom),
                            style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = if (filled || ambient) ink else Brand.Late, maxLines = 1,
                        )
                    }
                }
                if (trip.leave) {
                    FitLine(PRIORITY_LABEL) {
                        Text(stringResource(R.string.r30wear_leave_at, clock(trip.time)), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                } else {
                    FitLine(PRIORITY_TARGET) { DepartsTowards(trip.time, trip.direction, ink) }
                }
                val mark = boardMarkOf(trip, ride)
                when (val board = boardLineOf(mark, trip.hint)) {
                    is BoardLine.Strip -> FitLine(PRIORITY_DEPART_BOARD - 1) { BoardRow(board.mark, trip.product, if (filled) tones.onMain else tones.main, ambient, ink = if (filled) tones.onMain else null) }
                    is BoardLine.Words -> FitLine(PRIORITY_DEPART_BOARD - 1) {
                        Text(board.text, style = MaterialTheme.typography.labelMedium, color = soft, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    null -> Unit
                }
                mark?.sunLeft?.let { sunLeft -> FitLine(PRIORITY_SUN) { SunWords(sunLeft, soft) } }
            }
        }
    }
}

/** A very big number without a shape, its unit small beside it: on a page filled with colour. */
@Composable
private fun BareCount(time: BigTime, ink: Color, modifier: Modifier = Modifier) {
    val high = screenShare(0.27f)
    Row(modifier = modifier, verticalAlignment = Alignment.Bottom) {
        WatchSwap(target = time.text, roll = true) { shown ->
            PrimeText(shown, style = bigNumberStyle(fixedSp(if (shown.length > 3) high * 0.6f else high)), color = ink, maxLines = 1, softWrap = false)
        }
        if (time.unit != null) {
            Spacer(Modifier.width(4.dp))
            Text(time.unit, color = ink, fontSize = fixedSp(high * 0.26f), fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, modifier = Modifier.padding(bottom = high * 0.17f))
        }
    }
}

/**
 * On board: how many stops are left in the big shape, around it the ring with a piece per
 * stretch; the next stop, where and when to get off. At the stop to get off lime fills the page.
 */
@Composable
internal fun ExpressiveRidePage(trip: TripSnapshot, ride: RideView, active: Boolean, ambient: Boolean, chip: @Composable (String) -> Unit) {
    val now = rememberNow(if (ambient) 60_000 else 10_000, active)
    val tones = rememberLineTones(ride.line, ride.product, ride.color)
    val stops = ride.stops
    val times = remember(stops) { stops.map { it.time } }
    val current = currentStop(stops, now.value)
    val left = ridingStopsLeft(ride.stopsLeft, times, now.value)
    // Only in the last moments before the stop, so "now" is true (getOffSoon says so ten minutes before).
    if (left == 1 && ride.time - now.value <= GET_OFF_NOW_MILLIS && !ambient) {
        GetOffPage(trip, ride, active, chip)
        return
    }
    val progress = rideProgress(times, now.value)
    val animationsOn = rememberWatchAnimationsOn()
    val shown by animateFloatAsState(progress ?: 0f, if (ambient || !animationsOn) snap() else tween(1_000, easing = LinearEasing), label = "rideRing")
    val round = LocalConfiguration.current.isScreenRound
    val white = if (ambient) Color.White else MaterialTheme.colorScheme.onSurface
    val soft = softInk(ambient)
    ScreenScaffold(scrollIndicator = null) { contentPadding ->
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (progress != null) {
                Canvas(modifier = Modifier.fillMaxSize()) { drawStopRing(shown, stops.size, tones.main, tones.deep, round, ambient, barInset = BOTTOM_CLEARANCE.toPx()) }
            }
            FitColumn(top = pageTop(contentPadding), bottom = pageBottom(contentPadding), horizontal = 22.dp, edge = RING_PAGE_EDGE, spacing = lineGap()) {
                FitLine(PRIORITY_LINE) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        SoftBadge(ride.line, ride.product, color = ride.color, ambient = ambient)
                        ride.direction?.let {
                            val spoken = stringResource(R.string.towards, it)
                            FittingText(
                                stopNameWordings(it).map { name -> stringResource(R.string.towards_arrow, name) },
                                style = MaterialTheme.typography.labelMedium, color = white, minScale = STOP_LINE_MIN_SCALE,
                                modifier = Modifier.weight(1f, fill = false).semantics { contentDescription = spoken },
                            )
                        }
                    }
                }
                // The stops left; on a long last hop (or where the stops are not known) the time left.
                val longHop = left <= 1
                val atClock = longHop && watchCountdownMinutes(ride.time, now.value) == null
                val (captionOf, _) = rideCaptionOf(if (longHop) 1 else left, longHop, ride.change, atClock)
                val caption = stringResource(
                    when (captionOf) {
                        RideCaption.StopsToChange -> R.string.r6w2_stops_to_change
                        RideCaption.StopsToEnd -> R.string.r6w2_stops_to_end
                        RideCaption.ChangeIn -> R.string.r30wear_change_in
                        RideCaption.GetOffIn -> R.string.r30wear_get_off_in
                        RideCaption.ChangeAt -> R.string.r38rwatch_change_at
                        RideCaption.GetOffAt -> R.string.r38rwatch_get_off_at
                        RideCaption.NextStation -> R.string.r30wear_next_station
                    },
                )
                FitLine {
                    val count = if (longHop) bigTimeUntil(ride.time, now.value) else BigTime("$left", stringResource(R.string.look_stops))
                    CookieCount(
                        count.text, tones, bigShape(), unit = count.unit, ambient = ambient,
                        modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = caption + ": " + count.text + " " + count.unit.orEmpty() },
                    )
                }
                // What a time counts ("Aussteigen in"); the stops say it in the shape, whole only where there is room.
                FitLine(if (longHop) PRIORITY_LABEL else PRIORITY_LIVE - 1) {
                    FittingText(listOf(caption), style = MaterialTheme.typography.labelSmall, color = soft, minScale = PHASE_LABEL_MIN_SCALE, modifier = Modifier.clearAndSetSemantics { })
                }
                FitLine(PRIORITY_CHIP) { chip(phaseWordText(PhaseWord.OnBoard)) }
                stops.getOrNull(current + 1)?.takeIf { current + 1 < stops.lastIndex && it.name.isNotBlank() }?.let {
                    val spokenNext = stringResource(R.string.r37wlive_next_short, it.name)
                    FitLine(PRIORITY_NEXT_STOP) {
                        FittingText(
                            listOf(stringResource(R.string.r37wlive_next_short, compactStopName(it.name))),
                            style = MaterialTheme.typography.bodySmall, color = soft, minScale = NEXT_STOP_MIN_SCALE,
                            modifier = Modifier.semantics { contentDescription = spokenNext },
                        )
                    }
                }
                FitLine(PRIORITY_ARRIVAL) { ArrivalLine(trip, ride, active, ambient, white) }
                if (!ambient && trip.fromPhone && ride.realtime) FitLine(PRIORITY_LIVE) { LiveLine(trip.liveAt, active) }
            }
        }
    }
}

/** "● an 13:17 · Ostkreuz": when and where to get off, with the live dot, as the phone's delay setting says. */
@Composable
private fun ArrivalLine(trip: TripSnapshot, ride: RideView, active: Boolean, ambient: Boolean, ink: Color) {
    val spoken = stringResource(if (ride.change) R.string.ride_change_at else R.string.ride_get_off_at, ride.place)
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = spoken }) {
        if (!ambient && trip.fromPhone && ride.realtime) {
            LiveDot(trip.liveAt, active)
            Spacer(Modifier.width(4.dp))
        }
        val display = rememberDelayDisplay()
        val muted = MaterialTheme.colorScheme.onSurfaceVariant
        val about = stringResource(R.string.r9last_estimated_prefix)
        val arrival = listOf(Triple(ride.time, ride.delayMinutes.toLong(), ride.realtime))
        val clockOnly = shownTimesText(stringResource(R.string.arrive_clock, "\u0000"), display, arrival, ink, muted, estimated = ride.estimated, about = about)
        val wordings = stopNameWordings(ride.place).map { name ->
            shownTimesText(stringResource(R.string.r37wlive_arrive_at_place, "\u0000", name), display, arrival, ink, muted, estimated = ride.estimated, about = about)
        } + clockOnly
        WatchSwap(target = wordings, ambient = ambient) { arrive ->
            FittingAnnotatedText(arrive, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold), color = ink, minScale = STOP_LINE_MIN_SCALE)
        }
    }
}

/** The stop to get off is next: lime fills the page, big what to do and where, below it the ride after. */
@Composable
private fun GetOffPage(trip: TripSnapshot, ride: RideView, active: Boolean, chip: @Composable (String) -> Unit) {
    val ink = LimeTones.onMain
    FilledPage(active, ink)
    ScreenScaffold(scrollIndicator = null) { contentPadding ->
        Box(modifier = Modifier.fillMaxSize().background(LimeTones.main), contentAlignment = Alignment.Center) {
            FitColumn(top = pageTop(contentPadding), bottom = pageBottom(contentPadding), horizontal = 20.dp, edge = RING_PAGE_EDGE, spacing = 4.dp) {
                FitLine(PRIORITY_CHIP) {
                    CompositionLocalProvider(LocalPhaseTones provides (LimeTones.soft to ink)) { chip(phaseWordText(PhaseWord.OnBoard)) }
                }
                FitLine(PRIORITY_STOP_LINE) {
                    Cookie(screenShare(0.2f), ink, DoneCookie) {
                        Icon(painterResource(if (ride.change) R.drawable.ic_state_change else R.drawable.ic_state_get_off), contentDescription = null, tint = LimeTones.main, modifier = Modifier.size(screenShare(0.11f)))
                    }
                }
                FitLine {
                    FittingText(
                        listOf(stringResource(if (ride.change) R.string.look_change_now else R.string.look_get_off_now)),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold), color = ink, minScale = 0.7f,
                    )
                }
                FitLine(PRIORITY_TARGET) { StopNameLine(ride.place, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = ink) }
                FitLine(PRIORITY_NEXT_STOP) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        LineBadge(ride.line, ride.product, color = ride.color)
                        TowardsLine(ride.direction, ink)
                    }
                }
                // The ride after the change, where the phone knows it.
                trip.next?.takeIf { trip.kind == StepKind.GetOff && ride.change }?.let { next ->
                    FitLine(PRIORITY_LINE) {
                        val shape = RoundedCornerShape(50)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.clip(shape).background(ink).padding(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Text(stringResource(R.string.look_then), color = LimeTones.main, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                            LineBadge(next.line, next.product, color = next.color)
                            platformText(next.platform, next.line, next.product)?.let { Text(it, color = LimeTones.main, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.ExtraBold, maxLines = 1) }
                        }
                    }
                }
                FitLine(PRIORITY_ARRIVAL) { Text(stringResource(R.string.arrive_clock, clock(ride.time)), style = MaterialTheme.typography.labelMedium, color = ink, maxLines = 1) }
            }
        }
    }
}

/** The walk from the last ride to the destination: the minutes left in lime, the colour of the destination. */
@Composable
internal fun ExpressiveWalkToEndPage(trip: TripSnapshot, stage: LiveStage, active: Boolean, ambient: Boolean, chip: @Composable (String) -> Unit, onMap: (Int) -> Unit) {
    val now = rememberNow(if (ambient) 60_000 else 10_000, active)
    val view = walkViewOf(trip, stage.ride)
    val from = if (trip.kind == StepKind.GetOff) trip.time else trip.plan.lastOrNull()?.arrival ?: 0L
    val fraction = spanFraction(now.value, from, trip.arrival)
    val animate = rememberWatchAnimationsOn() && !ambient
    val ring by animateFloatAsState(fraction, if (animate) tween(1_000, easing = LinearEasing) else snap(), label = "walkRing")
    val round = LocalConfiguration.current.isScreenRound
    ScreenScaffold(scrollIndicator = null) { contentPadding ->
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.fillMaxSize()) { drawStopRing(ring, 0, LimeTones.main, LimeTones.deep, round, ambient, barInset = BOTTOM_CLEARANCE.toPx(), wave = false) }
            FitColumn(top = pageTop(contentPadding), bottom = pageBottom(contentPadding), horizontal = 22.dp, edge = RING_PAGE_EDGE, spacing = lineGap()) {
                FitLine(PRIORITY_CHIP) { chip(stringResource(R.string.to_destination)) }
                FitLine {
                    val count = bigTimeUntil(trip.arrival, now.value)
                    val arrival = stringResource(R.string.arrival_at, clock(trip.arrival))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp), modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = count.text + " " + count.unit.orEmpty() + ", " + arrival }) {
                        CookieCount(count.text, LimeTones, middleShape(), shape = WalkCookie, unit = count.unit, ambient = ambient)
                        // The arrival beside the shape, so the way and its map keep their line.
                        Text(stringResource(R.string.arrive_clock, clock(trip.arrival)), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold, color = if (ambient) Color.White else OnTimeGreen, maxLines = 1)
                    }
                }
                FitLine(PRIORITY_TARGET) {
                    StopNameLine(trip.destination, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold), color = if (ambient) Color.White else MaterialTheme.colorScheme.onSurface)
                }
                view?.let { walk -> FitLine(PRIORITY_WALK, Modifier.padding(top = 1.dp)) { WalkPill(walk, ambient, onMap = { onMap(stage.ride) }) } }
            }
        }
    }
}

/** At the destination: a check in lime, where and when, and "Fertig" at the foot as before. */
@Composable
internal fun ExpressiveArrivedPage(trip: TripSnapshot, active: Boolean, ambient: Boolean, chip: @Composable (String) -> Unit, onEnd: () -> Unit) {
    val listState = rememberScalingLazyListState(initialCenterItemIndex = 0)
    ScreenScaffold(
        scrollInfoProvider = rememberTimeStays(listState),
        scrollIndicator = null,
        edgeButton = {
            if (!ambient) {
                EdgeAction(text = stringResource(R.string.r37wlive_done), onClick = onEnd, icon = R.drawable.ic_check, primary = true, spoken = stringResource(R.string.end_trip), size = EdgeButtonSize.Small)
            }
        },
    ) { contentPadding ->
        ScalingLazyColumn(
            state = listState,
            autoCentering = null,
            contentPadding = contentPadding,
            modifier = Modifier.fillMaxSize().fadeUnderTimeText(contentPadding.calculateTopPadding()).crownFocus(active, refocus = ambient),
        ) {
            // "Angekommen", or "‹ Zurück" for a moment after a step by hand: first, where it is seen at once.
            item { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { chip(stringResource(R.string.arrived)) } }
            item {
                Cookie(screenShare(if (smallScreen()) 0.22f else 0.29f), LimeTones.main, DoneCookie, ambient = ambient) {
                    Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = if (ambient) Color.White else LimeTones.onMain, modifier = Modifier.size(screenShare(if (smallScreen()) 0.13f else 0.17f)))
                }
            }
            item {
                Text(
                    trip.destination,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (ambient) FontWeight.Normal else FontWeight.ExtraBold,
                    color = if (ambient) Color.White else MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                Text(
                    clock(trip.arrival), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = if (ambient) Color.White else OnTimeGreen,
                    textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
