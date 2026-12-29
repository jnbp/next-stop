package io.github.jnbp.nextstop.wear.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.wear.compose.material3.Icon
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.wear.compose.material3.LocalTextStyle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import io.github.jnbp.nextstop.wear.R
import io.github.jnbp.nextstop.wear.data.ChangeRating
import io.github.jnbp.nextstop.wear.data.PlanRide
import io.github.jnbp.nextstop.wear.data.badgeLine
import io.github.jnbp.nextstop.wear.data.lineArgb
import io.github.jnbp.nextstop.wear.data.lineTones
import androidx.wear.compose.foundation.lazy.ScalingLazyListScope
import androidx.wear.compose.foundation.lazy.ScalingLazyColumnDefaults
import androidx.wear.compose.foundation.lazy.ScalingParams
import io.github.jnbp.nextstop.wear.data.onLineArgb

/*
 * The time line of a connection (r30wear, direction A of the redesign): used by the connection
 * detail before the start and by the overview of the live trip, so both look alike. A rail runs
 * down the left: solid in the colour of a line while riding, dotted grey on foot; the stops sit
 * on it as symbols (start hollow, change white, destination lime) with their time, their name
 * in a line of its own and the platform below; the rides are capsules in the colour of their
 * line beside the rail. Past parts are pale, the current ride says "You are here". In ambient
 * only white outlines. Each part is one item of the list (the time travel of the overview reads
 * the item in the middle, see overviewTimeline).
 */

/** The kind of stop on the rail: where the trip starts, a change, or the destination. */
enum class TimelineNode { Start, Change, End }

// The width of the rail column and where the rail runs in it.
private val RAIL_WIDTH = 18.dp

/**
 * The scaling of a list with a rail on its left (a time line, the route of a line; r36wear): its
 * items keep their full size at the top and bottom of the screen and only fade there. The usual
 * shrinking towards the edges scales every item around its own centre, so each piece of the rail
 * moved sideways by another amount and the rail broke into a zigzag while scrolling.
 */
internal fun railScalingParams(): ScalingParams = ScalingLazyColumnDefaults.scalingParams(edgeScale = 1f)
private val RAIL_X = 8.dp

/** The colour of the rail of a line: its own, in the expressive look light enough to stand out on black (see LineTones). */
internal fun railColor(argb: Long): Color = if (Look.expressive) Color(lineTones(argb).main) else Color(argb)

// The colour of the dotted rail of a walk.
private val WALK_RAIL = Color(0xFF8A90A0)

/**
 * The time of a stop as the phone's delay setting would show it in short: the planned time
 * struck through and the live one in red where it is later ([delayMinutes] > 0), else the time.
 */
@Composable
internal fun timelineTime(time: Long, delayMinutes: Int?): AnnotatedString {
    val delay = delayMinutes ?: 0
    if (delay <= 0) return AnnotatedString(clock(time))
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    return buildAnnotatedString {
        withStyle(SpanStyle(color = muted, textDecoration = TextDecoration.LineThrough, fontSize = 0.85.em)) { append(clock(time - delay * 60_000L)) }
        append(" ")
        withStyle(SpanStyle(color = Brand.Late)) { append(clock(time)) }
    }
}

/**
 * The rail column of one part: a line from top to bottom ([above] down to the middle, [below]
 * from it; null: none; [walkAbove]/[walkBelow] dotted) and, when [node] is given, its symbol in
 * the middle of the first line ([nodeY] from the top).
 */
private fun Modifier.rail(
    above: Color?,
    below: Color?,
    node: TimelineNode?,
    ambient: Boolean,
    accent: Color,
    walkAbove: Boolean = false,
    walkBelow: Boolean = false,
    nodeY: Float = 0.5f,
): Modifier = drawBehind {
    val x = RAIL_X.toPx()
    val y = if (node != null) 9.dp.toPx() else size.height * nodeY
    val width = if (ambient) 1.dp.toPx() else 3.dp.toPx()
    val dots = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 3.dp.toPx()))
    above?.let { drawLine(if (ambient) Color.White else it, Offset(x, 0f), Offset(x, y), width, pathEffect = if (walkAbove) dots else null) }
    below?.let { drawLine(if (ambient) Color.White else it, Offset(x, y), Offset(x, size.height), width, pathEffect = if (walkBelow) dots else null) }
    when (node) {
        TimelineNode.Start -> {
            drawCircle(Color.Black, 5.dp.toPx(), Offset(x, y))
            drawCircle(if (ambient) Color.White else accent, 5.dp.toPx(), Offset(x, y), style = Stroke(2.dp.toPx()))
        }
        TimelineNode.Change -> {
            drawCircle(Color.Black, 5.dp.toPx(), Offset(x, y))
            drawCircle(Color.White, 5.dp.toPx(), Offset(x, y), style = Stroke(2.dp.toPx()))
        }
        TimelineNode.End -> if (ambient) {
            drawCircle(Color.White, 6.dp.toPx(), Offset(x, y), style = Stroke(1.5.dp.toPx()))
        } else {
            drawCircle(Brand.Lime, 6.dp.toPx(), Offset(x, y))
            drawCircle(Color(0xFF16130A), 6.dp.toPx(), Offset(x, y), style = Stroke(1.5.dp.toPx()))
        }
        null -> Unit
    }
}

/**
 * A stop on the rail: [time] (see timelineTime), [name] in a line of its own (two at most) and
 * the [platform] below, red with "instead of" when it changed ([changedFrom]).
 */
@Composable
internal fun TimelineStop(
    node: TimelineNode,
    time: AnnotatedString,
    name: String,
    platform: String?,
    above: Color?,
    below: Color?,
    past: Boolean,
    ambient: Boolean,
    changedFrom: String? = null,
    walkAbove: Boolean = false,
    walkBelow: Boolean = false,
) {
    val accent = Brand.BlueOnDark
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .watchAlpha(if (past) PAST_ALPHA else 1f, ambient)
            .semantics(mergeDescendants = true) {},
    ) {
        Box(Modifier.width(RAIL_WIDTH).fillMaxHeight().rail(above, below, node, ambient, accent, walkAbove, walkBelow))
        // Time and name beside each other in the expressive look; a struck and a live time need the line for themselves.
        val besides = Look.expressive && ' ' !in time.text
        if (besides) Box(Modifier.weight(1f).padding(bottom = 3.dp)) { ExpressiveStopLines(time, name, node == TimelineNode.End, platform, changedFrom, ambient) }
        if (!besides) Column(Modifier.weight(1f).padding(bottom = 2.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            // A new live time fades in (r32wear) instead of jumping.
            WatchSwap(target = time, ambient = ambient) { shown ->
                Text(shown, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, color = if (ambient) Color.White else MaterialTheme.colorScheme.onSurface)
            }
            Text(
                name,
                fontSize = 14.sp,
                lineHeight = 16.sp,
                fontWeight = if (node == TimelineNode.End) FontWeight.ExtraBold else FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (platform != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PlatformChip(platform, changed = changedFrom != null, onLine = false, ambient = ambient)
                    if (changedFrom != null) {
                        Text(
                            " " + stringResource(R.string.r30wear_platform_instead, changedFrom),
                            fontSize = 11.sp,
                            color = if (ambient) Color.White else Brand.Late,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

/**
 * A ride on the rail: a capsule in its line colour (ink as the phone) with the line, "→
 * direction", its minutes and the platform; "You are here" while it is [current]; "cancelled" in
 * red and struck through when it is cancelled. Pale when [past]; outlined in [ambient].
 */
@Composable
internal fun TimelineRide(ride: PlanRide, current: Boolean, past: Boolean, ambient: Boolean, stops: Int? = null, here: Boolean = current) {
    val argb = lineArgb(ride.line, ride.product, ride.color)
    val line = railColor(argb)
    val ink = if (ambient) Color.White else Color(onLineArgb(argb))
    val shape = RoundedCornerShape(14.dp)
    val minutes = ((ride.arrival - ride.departure) / 60_000L).coerceAtLeast(0L).toInt()
    val towards = ride.direction?.let { stringResource(R.string.towards_arrow, it) }
    val spoken = listOfNotNull(ride.line, ride.direction?.let { stringResource(R.string.towards, it) }).joinToString(" ")
    val facts = listOfNotNull(
        stops?.let { pluralStringResource(R.plurals.r30wear_stops, it, it) },
        stringResource(R.string.in_min, minutes),
    ).joinToString(" · ")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .watchAlpha(if (past) PAST_ALPHA else 1f, ambient),
    ) {
        Box(Modifier.width(RAIL_WIDTH).fillMaxHeight().rail(line, line, null, ambient, line))
        if (Look.expressive) {
            ExpressiveRideCapsule(
                ride, tonesOf(argb), title = listOfNotNull(badgeLine(ride.line), towards).joinToString(" "), facts = facts, here = here, current = current,
                spoken = listOf(spoken, facts).joinToString(", "), ambient = ambient, modifier = Modifier.weight(1f).padding(vertical = 2.dp),
            )
            return@Row
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 2.dp)
                .clip(shape)
                .background(if (ambient) Color.Transparent else line)
                .then(if (ambient) Modifier.border(if (current) 2.dp else 1.dp, Color.White, shape) else Modifier)
                .then(if (current && !ambient) Modifier.border(2.dp, Color.White, shape) else Modifier)
                .padding(horizontal = 10.dp, vertical = 5.dp)
                .semantics(mergeDescendants = true) { contentDescription = listOf(spoken, facts).joinToString(", ") },
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                listOfNotNull(badgeLine(ride.line), towards).joinToString(" "),
                color = ink,
                fontSize = 13.sp,
                lineHeight = 15.sp,
                fontWeight = FontWeight.ExtraBold,
                textDecoration = if (ride.cancelled) TextDecoration.LineThrough else null,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                PrimeText(facts, color = ink, fontSize = 11.sp, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
                if (here) {
                    Text(
                        "  " + stringResource(R.string.r30wear_you_are_here),
                        color = ink,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                }
            }
            if (ride.cancelled) {
                Text(
                    stringResource(R.string.cancelled),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(if (ambient) Color.Transparent else MaterialTheme.colorScheme.error).padding(horizontal = 5.dp),
                )
            }
        }
    }
}

/**
 * A walk or change on the dotted rail: its minutes on foot (or by bike) and the rating of the
 * change in its colour (white in ambient), after the small figure in its gait (see LevelFigure);
 * bold while it is [current]. With [onClick]
 * (r37wlive, the overview of the live trip) the minutes are a tonal pill with walker and map
 * symbol that opens the map of the walk. At a change the walk is [changeChip] (r43wwalk), the
 * same pill under the rating: with the map symbol and [onClick] where its way is known, else
 * only the minutes.
 */
@Composable
internal fun TimelineWalk(
    minutes: Int,
    cycling: Boolean,
    rating: ChangeRating?,
    spare: Int?,
    gap: Int?,
    current: Boolean,
    past: Boolean,
    ambient: Boolean,
    onClick: (() -> Unit)? = null,
    changeChip: ChangeWalkChip? = null,
) {
    val accent = Brand.BlueOnDark
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .watchAlpha(if (past) PAST_ALPHA else 1f, ambient)
            .semantics(mergeDescendants = true) {},
    ) {
        Box(Modifier.width(RAIL_WIDTH).fillMaxHeight().rail(WALK_RAIL, WALK_RAIL, null, ambient, accent, walkAbove = true, walkBelow = true))
        Column(Modifier.weight(1f).padding(vertical = 3.dp)) {
            if (minutes > 0 && onClick != null) {
                WalkChipPill(ChangeWalkChip(minutes, cycling, map = true), current, ambient, onClick)
            } else if (minutes > 0) {
                PrimeText(
                    stringResource(if (cycling) R.string.cycle_minutes else R.string.walk_on_foot, minutes),
                    fontSize = 12.sp,
                    fontWeight = if (current) FontWeight.Bold else FontWeight.Normal,
                    color = if (current && !ambient) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            rating?.let {
                val tone = if (ambient) Color.White else ratingColor(it)
                // Pops when the page opens and when the level changes, not in ambient. Before the
                // words the small figure in the gait of the rating (r39wfig, as the phone's chip of
                // a change), in their colour; it plays once each time it comes into view.
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.watchLevelPop(it.ordinal, ambient),
                ) {
                    LevelFigure(ratingComfort(it), tone, RATING_FIGURE, ambient, playOnAppear = false, playInView = true)
                    Spacer(Modifier.width(4.dp))
                    FittingText(
                        ratingWordings(it, spare, gap),
                        style = LocalTextStyle.current.copy(fontSize = 12.sp),
                        color = tone,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
            }
            if (changeChip != null) {
                WalkChipPill(changeChip, current, ambient, onClick, Modifier.padding(top = 2.dp))
            }
        }
    }
}

/**
 * The way on foot as a tonal pill: walker (or bike), the minutes (else the metres of the way)
 * and, where [chip] knows the way and [onClick] is given, the map symbol and a tap to its map.
 * Bold and in the accent while [current]; only an outline and no tap in ambient.
 */
@Composable
private fun WalkChipPill(chip: ChangeWalkChip, current: Boolean, ambient: Boolean, onClick: (() -> Unit)?, modifier: Modifier = Modifier) {
    val tap = onClick?.takeIf { chip.map && !ambient }
    val ink = when {
        ambient -> Color.White
        current -> Brand.BlueOnDark
        else -> MaterialTheme.colorScheme.onSurface
    }
    val shape = RoundedCornerShape(50)
    val text = when {
        chip.minutes > 0 -> stringResource(if (chip.cycling) R.string.cycle_minutes else R.string.walk_on_foot, chip.minutes)
        chip.meters != null -> stringResource(R.string.distance_m, chip.meters)
        else -> null
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(shape)
            .then(if (ambient) Modifier.border(1.dp, Color.White, shape) else Modifier.background(MaterialTheme.colorScheme.surfaceContainer))
            .then(if (tap != null) Modifier.clickable(onClickLabel = stringResource(R.string.r37wlive_walk_map_spoken), role = Role.Button, onClick = tap) else Modifier)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Icon(painterResource(if (chip.cycling) R.drawable.ic_state_bike else R.drawable.ic_walk), contentDescription = null, tint = ink, modifier = Modifier.size(12.dp))
        if (text != null) {
            Spacer(Modifier.width(4.dp))
            PrimeText(text, fontSize = 12.sp, fontWeight = if (current) FontWeight.Bold else FontWeight.Normal, color = ink, maxLines = 1)
        }
        if (tap != null) {
            Spacer(Modifier.width(5.dp))
            Icon(painterResource(R.drawable.ic_map), contentDescription = null, tint = ink, modifier = Modifier.size(12.dp))
        }
    }
}

// The figure before the rating of a change: as tall as its words.
private val RATING_FIGURE = 13.dp

// How pale the parts of the trip already behind are.
private const val PAST_ALPHA = 0.5f

/**
 * A row beside the dotted rail of a change (r35wanschluss: the chips "Anschluss" and "Andere
 * Wege" right under the change), so the rail runs on through it.
 */
@Composable
internal fun TimelineRailRow(past: Boolean, ambient: Boolean, content: @Composable () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .watchAlpha(if (past) PAST_ALPHA else 1f, ambient),
    ) {
        Box(Modifier.width(RAIL_WIDTH).fillMaxHeight().rail(WALK_RAIL, WALK_RAIL, null, ambient, Brand.BlueOnDark, walkAbove = true, walkBelow = true))
        Box(Modifier.weight(1f).padding(vertical = 2.dp)) { content() }
    }
}

/**
 * A row beside the solid rail of a ride in [color] (r37wlive: where to board it and its sunny
 * side, right under its capsule), so the rail runs on through it.
 */
@Composable
internal fun TimelineRideRow(color: Color, past: Boolean, ambient: Boolean, content: @Composable () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .watchAlpha(if (past) PAST_ALPHA else 1f, ambient),
    ) {
        Box(Modifier.width(RAIL_WIDTH).fillMaxHeight().rail(color, color, null, ambient, color))
        Box(Modifier.weight(1f).padding(start = 4.dp, top = 1.dp, bottom = 2.dp)) { content() }
    }
}

/**
 * The time line of [plan] as items of a list, one per row of [rows] (see overviewTimeline), so
 * the item in the middle is the row the time travel names: a connector is the arrival before
 * it and the walk; a ride its departure (with the arrival before it where no connector came)
 * and its capsule; the way to the end the last arrival and the walk; the arrival the
 * destination. Rides before [current] are past; [current] is the ride (or connector before it
 * while [atConnector]) of now, -1 for none (a connection not started). [delays] gives the
 * departure and arrival delay of a ride where known, [stops] its number of stops.
 * [changeActions] (r35wanschluss) puts something right under each change, given the index of
 * the ride after it: the chips "Anschluss" and "Andere Wege" of the overview of a connection;
 * [changeActionAt] says under which changes (rv144watchplanb: the phone's Plan B under the next one only). [rideExtra] (r37wlive)
 * puts something under the capsule of each ride (where to board it); [walkClick] makes the
 * walk before a ride (the number of rides: the walk to the end) a button, where it gives one.
 * [changeWalk] (r43wwalk) gives the walk chip of the change before a ride, as the plan says
 * unless told otherwise; a tap on it opens the map of [walkClick].
 */
internal fun ScalingLazyListScope.timelineItems(
    rows: List<TimelineRow>,
    plan: List<PlanRide>,
    walkEnd: Int,
    bikeEnd: Boolean,
    destination: String,
    arrival: Long,
    current: Int,
    atConnector: Boolean,
    ambient: Boolean,
    delays: (Int) -> Pair<Int?, Int?> = { null to null },
    stops: (Int) -> Int? = { null },
    changeActions: (@Composable (Int) -> Unit)? = null,
    changeActionAt: (Int) -> Boolean = { true },
    rideExtra: ((Int) -> (@Composable () -> Unit)?)? = null,
    walkClick: ((Int) -> (() -> Unit)?)? = null,
    changeWalk: (Int) -> ChangeWalkChip? = { planChangeWalkChip(plan[it]) },
) {
    fun lineOf(index: Int): Color? = plan.getOrNull(index)?.let { railColor(lineArgb(it.line, it.product, it.color)) }
    rows.forEachIndexed { position, row ->
        val index = row.ride
        when (row.kind) {
            TimelineKind.Connector -> item {
                val ride = plan[index]
                Column {
                    if (index > 0) {
                        val before = plan[index - 1]
                        TimelineStop(
                            TimelineNode.Change, timelineTime(before.arrival, delays(index - 1).second), before.to,
                            platformText(before.arrivalPlatform, before.line, before.product),
                            above = lineOf(index - 1), below = WALK_RAIL, past = index - 1 < current, ambient = ambient, walkBelow = true,
                        )
                    }
                    // At a change the walk is a chip under the rating (r43wwalk); before the first ride the minutes alone.
                    val chip = if (index > 0) changeWalk(index) else null
                    TimelineWalk(
                        if (index > 0) 0 else ride.walkBefore, ride.bikeBefore, if (index > 0) ride.rating else null, ride.spare, ride.gap,
                        current = index == current && atConnector, past = index < current, ambient = ambient,
                        onClick = walkClick?.invoke(index), changeChip = chip,
                    )
                    if (index > 0 && changeActions != null && !ambient && changeActionAt(index)) {
                        TimelineRailRow(past = index < current, ambient = ambient) { changeActions(index) }
                    }
                }
            }
            TimelineKind.Ride -> item {
                val ride = plan[index]
                val connectorBefore = rows.getOrNull(position - 1)?.let { it.kind == TimelineKind.Connector && it.ride == index } == true
                Column {
                    if (index > 0 && !connectorBefore) {
                        val before = plan[index - 1]
                        TimelineStop(
                            TimelineNode.Change, timelineTime(before.arrival, delays(index - 1).second), before.to,
                            platformText(before.arrivalPlatform, before.line, before.product),
                            above = lineOf(index - 1), below = null, past = index - 1 < current, ambient = ambient,
                        )
                    }
                    TimelineStop(
                        if (index == 0) TimelineNode.Start else TimelineNode.Change,
                        timelineTime(ride.departure, delays(index).first), ride.from,
                        platformText(ride.departurePlatform, ride.line, ride.product),
                        above = if (connectorBefore) WALK_RAIL else null, below = lineOf(index), past = index < current,
                        ambient = ambient, walkAbove = connectorBefore,
                    )
                    TimelineRide(
                        ride, current = index == current, past = index < current, ambient = ambient, stops = stops(index),
                        here = index == current && !atConnector,
                    )
                    rideExtra?.invoke(index)?.let { extra ->
                        TimelineRideRow(lineOf(index) ?: Color.White, past = index < current, ambient = ambient, content = extra)
                    }
                }
            }
            TimelineKind.EndWalk -> item {
                val last = plan.lastIndex
                Column {
                    if (last >= 0) {
                        val before = plan[last]
                        TimelineStop(
                            TimelineNode.Change, timelineTime(before.arrival, delays(last).second), before.to,
                            platformText(before.arrivalPlatform, before.line, before.product),
                            above = lineOf(last), below = WALK_RAIL, past = last < current, ambient = ambient, walkBelow = true,
                        )
                    }
                    TimelineWalk(walkEnd, bikeEnd, null, null, null, current = current >= plan.size, past = false, ambient = ambient, onClick = walkClick?.invoke(plan.size))
                }
            }
            TimelineKind.Arrival -> item {
                val last = plan.lastOrNull()
                val walked = walkEnd > 0
                TimelineStop(
                    TimelineNode.End,
                    if (walked || last == null) AnnotatedString(clock(arrival)) else timelineTime(last.arrival, delays(plan.lastIndex).second),
                    if (walked || last == null) destination else last.to,
                    if (walked || last == null) null else platformText(last.arrivalPlatform, last.line, last.product),
                    above = if (walked) WALK_RAIL else lineOf(plan.lastIndex), below = null, past = false, ambient = ambient, walkAbove = walked,
                )
            }
        }
    }
}
