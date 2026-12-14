package io.github.jnbp.nextstop.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.ui.theme.AppColors

/*
 * rv95 (the owner: "geht das noch schöner?"): the setup's question "Verbindungen als Liste oder
 * Diagramm?" as two tiles of the same size and build: a small picture of the real thing on the
 * same grey ground (the chart: columns with line badges, their departure on top and the blue
 * now-line; the list: rows with their times, line badges and the lime duration chip), the name
 * with a check mark once picked, and one short line of what it is. Drawn in Compose, so it is
 * crisp at any density. The picked tile wears the accent ring, the other a quiet outline, so
 * both read as choices. Variant chosen as the calmest; alternatives were the old sketches with
 * only the outline fixed, or a single large preview with a toggle above it.
 */

/** Chart or list; [onPick] gets true for the list. [compact]: on a small phone, lower pictures. */
@Composable
internal fun ConnectionsViewTiles(list: Boolean, compact: Boolean, onPick: (Boolean) -> Unit) {
    val height = if (compact) 76.dp else 104.dp
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        ViewTile(
            label = stringResource(R.string.view_chart),
            caption = stringResource(R.string.rv95_view_chart_caption),
            selected = !list,
            tag = UiTags.SETUP_VIEW_CHART,
            pictureHeight = height,
            onClick = { onPick(false) },
            modifier = Modifier.weight(1f),
        ) { ChartPicture(selected = !list) }
        ViewTile(
            label = stringResource(R.string.view_list),
            caption = stringResource(R.string.rv95_view_list_caption),
            selected = list,
            tag = UiTags.SETUP_VIEW_LIST,
            pictureHeight = height,
            onClick = { onPick(true) },
            modifier = Modifier.weight(1f),
        ) { ListPicture(rows = if (compact) 2 else 3, selected = list) }
    }
}

/** One tile: the picture, the name with its check mark, the line under it. */
@Composable
private fun ViewTile(
    label: String,
    caption: String,
    selected: Boolean,
    tag: String,
    pictureHeight: Dp,
    onClick: () -> Unit,
    modifier: Modifier,
    picture: @Composable () -> Unit,
) {
    val ring by animateColorAsState(if (selected) AppColors.Blue else AppColors.Muted.copy(alpha = 0.35f), label = "viewTileRing")
    val ringWidth by animateDpAsState(if (selected) 2.dp else 1.dp, label = "viewTileRingWidth")
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = modifier
            .testTag(tag)
            .clip(shape)
            .background(AppColors.Card)
            .border(ringWidth, ring, shape)
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(pictureHeight)
                .clip(RoundedCornerShape(14.dp))
                .background(AppColors.Chip)
                .clearAndSetSemantics { },
        ) {
            // A picture of fixed size: its tiny words keep their size with a large system font, else
            // they spill over its rows and columns (rv95 review); the name and line below do grow.
            CompositionLocalProvider(LocalDensity provides pictureDensity(LocalDensity.current)) { picture() }
        }
        Row(
            modifier = Modifier.padding(start = 4.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = label,
                color = if (selected) AppColors.Blue else AppColors.Ink,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                lineHeight = 18.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            CheckMark(selected)
        }
        Text(
            text = caption,
            color = AppColors.Muted,
            fontSize = 12.sp,
            lineHeight = 15.sp,
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .padding(horizontal = 4.dp)
                .offset(y = (-3).dp),
        )
    }
}

/** A round mark: filled with a tick once picked, an empty ring otherwise (as a radio button). */
@Composable
private fun CheckMark(on: Boolean) {
    val fill by animateFloatAsState(if (on) 1f else 0f, label = "viewTileCheck")
    val blue = AppColors.Blue
    val tick = AppColors.OnBlue
    val idle = AppColors.Muted.copy(alpha = 0.45f)
    Canvas(modifier = Modifier.size(20.dp)) {
        val r = size.minDimension / 2f
        val stroke = 1.5.dp.toPx()
        drawCircle(idle, radius = r - stroke / 2f, style = Stroke(stroke))
        if (fill > 0f) {
            drawCircle(blue, radius = r * fill)
            val path = Path().apply {
                moveTo(size.width * 0.28f, size.height * 0.52f)
                lineTo(size.width * 0.44f, size.height * 0.67f)
                lineTo(size.width * 0.73f, size.height * 0.36f)
            }
            drawPath(path, tick.copy(alpha = fill), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** A made-up line of the pictures: its name and kind (the colour comes from LineColors, as in the app). */
private class PictureLine(val name: String, val product: String)

// rv169 (the owner: calmer colours that go together): U9 with S3, S7 alone, tram M10 with S3.
private val U9 = PictureLine("U9", "subway")
private val S3 = PictureLine("S3", "suburban")
private val S7 = PictureLine("S7", "suburban")
private val M10 = PictureLine("M10", "tram")

/** A ride in a column of the chart picture, from [start] to [end] of its height. */
private class PictureRide(val line: PictureLine, val start: Float, val end: Float)

/** A column of the chart picture: departure on top, its rides (walk dots between), arrival below. */
private class PictureColumn(val departure: String, val arrival: String, val rides: List<PictureRide>)

private val CHART_COLUMNS = listOf(
    PictureColumn("10:04", "10:31", listOf(PictureRide(U9, 0.00f, 0.32f), PictureRide(S3, 0.46f, 1.0f))),
    PictureColumn("10:09", "10:33", listOf(PictureRide(S7, 0.10f, 0.86f))),
    PictureColumn("10:15", "10:40", listOf(PictureRide(M10, 0.20f, 0.50f), PictureRide(S3, 0.62f, 1.0f))),
)

// The row of departure times on top of the chart picture, the room for the arrival under it.
private val TIME_ROW: Dp = 12.dp
private val ARRIVAL_ROW: Dp = 11.dp

/** rv169: how far apart the columns of the chart (the cards of the list) come in, in milliseconds. */
internal const val PICTURE_STAGGER_MILLIS = 120L

/** rv169: how long a block grows (a card rises), in milliseconds at animation scale 1. */
internal const val PICTURE_GROW_MILLIS = 450

/**
 * rv169: whether a picture plays its coming in now: the first time it shows, and again each
 * time its tile becomes the picked one (not when it is left).
 */
internal fun picturePlays(first: Boolean, selected: Boolean): Boolean = first || selected

/** The share of [count] parts that come in one after the other: the stagger of part [index]. */
internal fun pictureDelay(index: Int): Long = PICTURE_STAGGER_MILLIS * index

/**
 * The progress of [count] parts coming in (0 to 1 each), played on the first showing and each
 * time [selected] turns true; without animations they stand at once.
 */
@Composable
private fun comingIn(count: Int, selected: Boolean): List<Animatable<Float, AnimationVector1D>> {
    val parts = remember { List(count) { Animatable(0f) } }
    var first by remember { mutableStateOf(true) }
    LaunchedEffect(selected) {
        val play = picturePlays(first, selected)
        first = false
        if (!play) return@LaunchedEffect
        if (!SystemAnimation.on) {
            parts.forEach { it.snapTo(1f) }
            return@LaunchedEffect
        }
        parts.forEach { it.snapTo(0f) }
        coroutineScope {
            parts.forEachIndexed { index, part ->
                launch {
                    delay(SystemAnimation.millis(pictureDelay(index)))
                    part.animateTo(1f, tween(PICTURE_GROW_MILLIS, easing = FastOutSlowInEasing))
                }
            }
        }
    }
    return parts
}

/**
 * The chart, kept plain (rv169, the owner's pick B2 with the animation of B3): per column its
 * departure on top, its rides as rounded blocks with the line's name, walk dots between two
 * rides, its arrival under the last. The blocks grow from the top, one column after another.
 */
@Composable
private fun ChartPicture(selected: Boolean) {
    val grow = comingIn(CHART_COLUMNS.size, selected)
    val dot = AppColors.Muted
    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 8.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        CHART_COLUMNS.forEachIndexed { index, column ->
            val g = grow[index].value
            Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                PictureText(column.departure, 8.5.sp, AppColors.Ink, FontWeight.Bold, Modifier.fillMaxWidth().height(TIME_ROW), TextAlign.Center)
                Spacer(Modifier.height(1.dp))
                BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    val rides = maxHeight - ARRIVAL_ROW
                    column.rides.zipWithNext { before, after ->
                        Canvas(
                            modifier = Modifier
                                .offset(y = rides * before.end)
                                .fillMaxWidth()
                                .height(rides * (after.start - before.end))
                                .graphicsLayer { alpha = g },
                        ) {
                            val r = 0.9.dp.toPx()
                            val step = 3.2.dp.toPx()
                            var y = step / 2f
                            while (y < size.height - r) {
                                drawCircle(dot, radius = r, center = Offset(size.width / 2f, y))
                                y += step
                            }
                        }
                    }
                    column.rides.forEach { ride ->
                        val ground = lineColor(ride.line.name, ride.line.product)
                        Box(
                            modifier = Modifier
                                .offset(y = rides * ride.start)
                                .fillMaxWidth()
                                .height(rides * (ride.end - ride.start))
                                .graphicsLayer {
                                    scaleY = 0.4f + 0.6f * g
                                    alpha = g
                                    transformOrigin = TransformOrigin(0.5f, 0f)
                                }
                                .clip(RoundedCornerShape(5.dp))
                                .background(ground),
                            contentAlignment = Alignment.Center,
                        ) {
                            PictureText(ride.line.name, 8.sp, lineInk(ride.line.name, ride.line.product, ground), FontWeight.ExtraBold)
                        }
                    }
                    val last = column.rides.last().end
                    PictureText(
                        column.arrival,
                        8.sp,
                        AppColors.Ink,
                        FontWeight.Bold,
                        Modifier
                            .offset(y = rides * last + 1.dp)
                            .fillMaxWidth()
                            .height(ARRIVAL_ROW - 1.dp)
                            .graphicsLayer { alpha = g },
                        TextAlign.Center,
                    )
                }
            }
        }
    }
}

/** A row of the list picture: departure, arrival and its lines. */
private class PictureRow(val departure: String, val arrival: String, val lines: List<PictureLine>)

private val LIST_ROWS = listOf(
    PictureRow("10:04", "10:31", listOf(U9, S3)),
    PictureRow("10:09", "10:33", listOf(S7)),
    PictureRow("10:15", "10:40", listOf(M10, S3)),
)

/**
 * The list, kept plain as the real cards without their last line: "10:04 bis 10:31" (the
 * times green, "bis" in ink) and the line badges. The cards rise in one after another.
 */
@Composable
private fun ListPicture(rows: Int, selected: Boolean) {
    val rise = comingIn(LIST_ROWS.size, selected)
    val until = stringResource(R.string.rv169_preview_until)
    val early = AppColors.Early
    val ink = AppColors.Ink
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        LIST_ROWS.take(rows).forEachIndexed { index, row ->
            val g = rise[index].value
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = g
                        translationY = (1f - g) * 6.dp.toPx()
                    }
                    .clip(RoundedCornerShape(7.dp))
                    .background(AppColors.Card)
                    .padding(horizontal = 6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
            ) {
                Text(
                    text = buildAnnotatedString {
                        withStyle(SpanStyle(color = early)) { append(row.departure) }
                        withStyle(SpanStyle(color = ink, fontWeight = FontWeight.SemiBold)) { append(" $until ") }
                        withStyle(SpanStyle(color = early)) { append(row.arrival) }
                    },
                    fontSize = 8.5.sp,
                    lineHeight = 8.5.sp * 1.25f,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    row.lines.forEach { line ->
                        val ground = lineColor(line.name, line.product)
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(3.dp))
                                .background(ground)
                                .padding(horizontal = 3.dp),
                        ) {
                            PictureText(line.name, 7.5.sp, lineInk(line.name, line.product, ground), FontWeight.ExtraBold)
                        }
                    }
                }
            }
        }
    }
}

/** The density the pictures are drawn with: the screen's, with the system's font scale left out. */
internal fun pictureDensity(screen: Density): Density = Density(screen.density, fontScale = 1f)

/** Small text of the pictures: one line, never wrapped. */
@Composable
private fun PictureText(
    text: String,
    size: TextUnit,
    color: Color,
    weight: FontWeight,
    modifier: Modifier = Modifier,
    align: TextAlign? = null,
) {
    Text(
        text = text,
        color = color,
        fontSize = size,
        lineHeight = size * 1.25f,
        fontWeight = weight,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Clip,
        textAlign = align,
        modifier = modifier,
    )
}
