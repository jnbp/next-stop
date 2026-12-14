package io.github.jnbp.nextstop.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.TransferComfort
import io.github.jnbp.nextstop.ui.theme.AppColors
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

// The room of the track and its thumb: the thumb is the tallest part of the bar. A round button
// beside the bar is centred on it (onLevelBarCentre).
internal val LEVEL_BAR = 24.dp

/** The sizes of [LevelSelector]: the full bar, and the compact one of Plan B. */
private class LevelChamberSize(val track: Dp, val thumb: Dp, val figure: Dp, val outline: Dp, val name: TextUnit, val nameMin: TextUnit, val gap: Dp)

// rv102: the figure on the thumb is the one of the bar before rv100 (LevelGaitFigure), as large as
// it was there (15 dp, LEVEL_PACE_ICON before); scaled with the thumb in the compact bar of Plan B.
private val CHAMBER_FULL = LevelChamberSize(track = 18.dp, thumb = LEVEL_BAR, figure = 15.dp, outline = 1.5.dp, name = 12.sp, nameMin = 9.sp, gap = 4.dp)
private val CHAMBER_COMPACT = LevelChamberSize(track = 12.dp, thumb = 18.dp, figure = 11.dp, outline = 1.dp, name = 10.5.sp, nameMin = 8.sp, gap = 2.dp)

// Dark ink for the figure on a light level colour (the grey of Normal in the dark theme), as before rv100 (LEVEL_PACE_DARK).
private val LEVEL_PACE_DARK = Color(0xFF1B1B1F)

// rv100: fill and thumb move to a new level in about 350 ms with a slight overshoot.
private val CHAMBER_SPRING = spring<Float>(dampingRatio = 0.7f, stiffness = 420f)

/**
 * Puts a round button of [size] beside [LevelSelector] (in a row aligned to the top) with its
 * centre on the centre line of the track, not of the track and the names below it together.
 */
internal fun Modifier.onLevelBarCentre(size: Dp = 36.dp): Modifier = offset(y = (LEVEL_BAR - size) / 2)

/**
 * The single choice how tight changes may be (rv100, design B4 "gefüllte Kammer"): one rounded
 * track on a neutral ground with a stop per level (Relaxed, Normal, Knapp, Sprint), filled from
 * the left up to the chosen [level] with a calm gradient of the colours of the levels it takes
 * in (the colours their changes have in the chart, levelStrongColor, the colours of the segments
 * of the bar before rv100), thin separators between the stops, and a round thumb at the end of
 * the fill in the colour of the chosen level carrying the figure of the bar before rv100
 * (LevelGaitFigure: strolling with a coffee at Relaxed, walking at Normal, jogging at Knapp,
 * running with wind lines at Sprint; white ink, or dark on a light colour, levelPaceInkDark). With
 * [playInView] the figure plays each time it comes into view; without it (the settings, Plan B)
 * only when the level changes. The choice is additive: a journey is shown when its category is the chosen level or a
 * more relaxed one. Below the track the four names in four columns: those taken in bold in ink,
 * the others muted; with [tighterCount] above 0 the name of [tighterLevel] (by default the next
 * tighter one) is followed by a "+N" badge, the journeys that pick would add, and a tap on it
 * calls [onTighter]. A tap on a name or on the track above it picks that level; a drag moves the
 * thumb and snaps to the stop under the finger, with a haptic tick at each new level. Fill and
 * thumb spring to a new level (none where animations are off). To accessibility services the
 * names are a radio group, each with its tag (UiTags.level) and stateDescription as before. [height]
 * is the least height of the whole control; [compact] is the smaller bar of Plan B.
 */
@Composable
fun LevelSelector(
    level: TransferComfort,
    onLevel: (TransferComfort) -> Unit,
    modifier: Modifier = Modifier,
    tighterCount: Int = 0,
    tighterLevel: TransferComfort? = null,
    onTighter: () -> Unit = {},
    height: Dp = 40.dp,
    compact: Boolean = false,
    playInView: Boolean = false,
) {
    val entries = TransferComfort.entries
    val count = entries.size
    val dims = if (compact) CHAMBER_COMPACT else CHAMBER_FULL
    val ticks = rememberTicks()
    val animate = rememberAnimationsOn()
    val scope = rememberCoroutineScope()
    val currentLevel by rememberUpdatedState(level)
    val currentOnLevel by rememberUpdatedState(onLevel)
    // Read by the drag, whose handler is set up once: the live values, not those of its first composition.
    val animateNow by rememberUpdatedState(animate)
    val rtl by rememberUpdatedState(LocalLayoutDirection.current == LayoutDirection.Rtl)
    // Every new pick from this bar, by tap or by drag, gives the same small tick.
    val pick: (TransferComfort) -> Unit = { entry ->
        if (entry != currentLevel) {
            ticks.slide(sliderTick(currentLevel.ordinal, entry.ordinal, entries.lastIndex, 0L, null, everyStepStrong = true))
            currentOnLevel(entry)
        }
    }
    val currentPick by rememberUpdatedState(pick)
    val label = stringResource(R.string.transfer_filter_question)
    // Where the thumb is, in stops (0 for Relaxed to 3 for Sprint): it springs to a new level and
    // follows the finger during a drag.
    val position = remember { Animatable(level.ordinal.toFloat()) }
    var dragging by remember { mutableStateOf(false) }
    LaunchedEffect(level, dragging, animate) {
        if (dragging) return@LaunchedEffect
        val target = level.ordinal.toFloat()
        if (animate) position.animateTo(target, CHAMBER_SPRING) else position.snapTo(target)
    }
    val strong = entries.map { levelStrongColor(it) }
    val ground = AppColors.Chip
    val outside = AppColors.Muted.copy(alpha = 0.35f)
    Box(
        modifier = modifier
            .heightIn(min = height)
            .semantics { contentDescription = label }
            .selectableGroup()
            // A drag across the bar moves the thumb; the level under the finger is picked at once.
            .pointerInput(Unit) {
                // The level last picked by this drag: passed on only when the finger reaches another stop.
                var last: TransferComfort? = null
                fun dragTo(x: Float) {
                    val width = size.width.toFloat()
                    // The names run from the right in a right-to-left layout; the finger's x is from the left.
                    val at = levelTrackPosition(x, width, count, rtl)
                    val stop = levelStopAt(x, width, count, rtl)
                    // Without animations the thumb keeps to the stops.
                    scope.launch { position.snapTo(if (animateNow) at else stop.toFloat()) }
                    val entry = entries[stop]
                    if (entry != last) {
                        last = entry
                        currentPick(entry)
                    }
                }
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        last = currentLevel
                        dragging = true
                        dragTo(offset.x)
                    },
                    onDragEnd = { dragging = false },
                    onDragCancel = { dragging = false },
                ) { change, _ ->
                    change.consume()
                    dragTo(change.position.x)
                }
            },
    ) {
        // The names, each a column as wide as its stop's share: a tap on the name or on the
        // track above it picks the level (the track and the thumb take no touch of their own).
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            entries.forEach { entry ->
                val offer = levelOfferCount(entry, level, tighterLevel, tighterCount)
                LevelName(
                    entry = entry,
                    level = level,
                    offerCount = offer,
                    dims = dims,
                    animate = animate,
                    onClick = {
                        if (offer > 0) {
                            ticks.tick()
                            onTighter()
                        } else {
                            pick(entry)
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        // The track: drawn while drawing, so the fill moves without composing again.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(dims.thumb)
                .drawBehind {
                    // Drawn from the left; mirrored in a right-to-left layout, where the names run from the right.
                    scale(scaleX = if (layoutDirection == LayoutDirection.Rtl) -1f else 1f, scaleY = 1f, pivot = center) {
                        val trackHeight = dims.track.toPx()
                        val top = (size.height - trackHeight) / 2f
                        val radius = CornerRadius(trackHeight / 2f)
                        drawRoundRect(ground, topLeft = Offset(0f, top), size = Size(size.width, trackHeight), cornerRadius = radius)
                        val fillX = levelStopX(position.value, size.width, count)
                        val brush = Brush.horizontalGradient(
                            colorStops = levelGradientStops(count).mapIndexed { index, at -> at to strong[index] }.toTypedArray(),
                            startX = 0f,
                            endX = size.width,
                        )
                        drawRoundRect(brush, topLeft = Offset(0f, top), size = Size(fillX.coerceAtLeast(trackHeight), trackHeight), cornerRadius = radius)
                        val line = 1.dp.toPx()
                        val inset = trackHeight * 0.22f
                        levelSeparators(count).forEach { share ->
                            val x = share * size.width
                            drawLine(
                                color = if (x < fillX) Color.White.copy(alpha = 0.6f) else outside,
                                start = Offset(x, top + inset),
                                end = Offset(x, top + trackHeight - inset),
                                strokeWidth = line,
                            )
                        }
                    }
                },
        ) {
            LevelThumb(level = level, position = { position.value }, count = count, dims = dims, animate = animate, playInView = playInView)
        }
    }
}

/**
 * The round thumb at the end of the fill: the colour of [level] (levelStrongColor, as its segment
 * of the bar before rv100) with the figure of that bar on it (LevelGaitFigure, its ink as there);
 * a thin ring in the card's colour sets it off the fill. Placed while laying out, so it follows
 * [position] without composing again.
 */
@Composable
private fun LevelThumb(level: TransferComfort, position: () -> Float, count: Int, dims: LevelChamberSize, animate: Boolean, playInView: Boolean) {
    val strong = levelStrongColor(level)
    val ground by animateColorAsState(strong, if (animate) Motion.settle() else snap(), label = "levelThumbGround")
    val ink by animateColorAsState(
        if (levelPaceInkDark(strong.luminance())) LEVEL_PACE_DARK else Color.White,
        if (animate) Motion.settle() else snap(),
        label = "levelPaceInk",
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(dims.thumb)
            .clearAndSetSemantics { }
            .layout { measurable, constraints ->
                val placeable = measurable.measure(Constraints())
                val width = constraints.maxWidth
                layout(width, placeable.height) {
                    // Read while placing: the spring moves the thumb without composing again.
                    val x = levelStopX(position(), width.toFloat(), count) - placeable.width / 2f
                    // Mirrored in a right-to-left layout, as the track and the names are.
                    placeable.placeRelative(x.roundToInt(), 0)
                }
            },
    ) {
        Box(
            modifier = Modifier
                .size(dims.thumb)
                .clip(CircleShape)
                .background(ground)
                .border(dims.outline, AppColors.Card, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            LevelGaitFigure(level = level, ink = ink, size = dims.figure, playInView = playInView)
        }
    }
}

/**
 * The name of one level below the track, in a column as wide as its stop's share; the column
 * reaches up over the track, so a tap there picks the level too. Bold in ink while its journeys
 * are shown at [level], muted otherwise; with [offerCount] above 0 a "+N" badge follows it. To
 * accessibility services a radio button with its tag and stateDescription as before rv100.
 */
@Composable
private fun LevelName(
    entry: TransferComfort,
    level: TransferComfort,
    offerCount: Int,
    dims: LevelChamberSize,
    animate: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val picked = entry == level
    val included = levelNameIncluded(entry, level)
    val ink by animateColorAsState(
        if (included) AppColors.Ink else AppColors.Muted,
        if (animate) Motion.settle() else snap(),
        label = "levelNameInk",
    )
    // The "+N" fades in and out; the last count stays while it fades, so it never reads "+0".
    val offering = offerCount > 0
    val lastCount = remember { intArrayOf(offerCount) }
    if (offering) lastCount[0] = offerCount
    val offerAlpha by animateFloatAsState(
        targetValue = if (offering) 1f else 0f,
        animationSpec = if (!animate) snap() else if (offering) Motion.fadeIn() else Motion.fadeOut(),
        label = "levelOffer",
    )
    // A pressed name gives way a little and springs back, as the chips do.
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && animate) 0.94f else 1f,
        animationSpec = Motion.pop(),
        label = "levelPress",
    )
    val name = stringResource(levelNameRes(entry))
    val offerText = stringResource(R.string.level_tighter, lastCount[0].coerceAtLeast(1))
    val state = when (levelSpoken(entry, level, offerCount)) {
        LevelSpoken.None -> null
        LevelSpoken.Included -> stringResource(R.string.level_included)
        LevelSpoken.Offer -> pluralStringResource(R.plurals.level_tighter_more, offerCount, offerCount)
    }
    Column(
        modifier = modifier
            .testTag(UiTags.level(entry))
            .clip(RoundedCornerShape(10.dp))
            .selectable(
                selected = picked,
                onClick = onClick,
                role = Role.RadioButton,
                interactionSource = interactions,
                indication = null,
            )
            .semantics {
                contentDescription = name
                if (state != null) stateDescription = state
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(dims.gap),
    ) {
        // The room of the track, drawn over this column by LevelSelector.
        Spacer(Modifier.fillMaxWidth().height(dims.thumb))
        // One line always: on a narrow screen the name shrinks a little before it is cut.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clearAndSetSemantics { },
            horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                text = name,
                style = TextStyle(
                    fontSize = dims.name,
                    lineHeight = dims.name * 1.17f,
                    fontWeight = if (included) FontWeight.Bold else FontWeight.Medium,
                    textAlign = TextAlign.Center,
                ),
                color = { ink },
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(minFontSize = dims.nameMin, maxFontSize = dims.name, stepSize = 0.5.sp),
                modifier = Modifier.weight(1f, fill = false),
            )
            if (offerAlpha > 0.01f) LevelOfferBadge(offerText, alpha = { offerAlpha })
        }
    }
}
