package io.github.jnbp.nextstop.ui

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.AppPrefs
import io.github.jnbp.nextstop.data.RELAXED_BUFFER_DEFAULT_MINUTES
import io.github.jnbp.nextstop.data.RELAXED_BUFFER_MAX_MINUTES
import io.github.jnbp.nextstop.data.RELAXED_BUFFER_SLIDER_MAX
import io.github.jnbp.nextstop.data.relaxedBufferOf
import io.github.jnbp.nextstop.data.relaxedBufferResetShown
import io.github.jnbp.nextstop.data.relaxedShown
import io.github.jnbp.nextstop.ui.theme.AppColors
import io.github.jnbp.nextstop.ui.theme.AppFont
import kotlin.math.roundToInt

/*
 * The setting "Entspanntere Wege zeigen" under the choice of transfer times (shown only while a
 * level is chosen): how many minutes a more relaxed journey may arrive after the fastest one of
 * the chosen level and still show (see withinRelaxedBuffer). The minutes in a lime chip that
 * turns into a number field on a tap (0 to RELAXED_BUFFER_MAX_MINUTES), a small example time
 * line, a slider from 0 to RELAXED_BUFFER_SLIDER_MAX and one explaining text.
 */

// The example of the time line: the axis runs over these minutes after 17:00, the fastest
// journey arrives at 17:01, the more relaxed ones at 17:07, 17:11 and 17:20.
private const val EXAMPLE_SPAN = 20
private const val EXAMPLE_BEST = 1
private val EXAMPLE_RELAXED = listOf(7, 11, 20)

// The space the slider of Material leaves before its first and after its last step.
private val SLIDER_INSET = 10.dp

/**
 * The stored relaxed buffer as state of the interface, shared by the settings and the sheet
 * "How transfers are rated" (see TransferRatingSheet), so a change in one shows in the other at
 * once. AppRoot reads it from the preferences at the start and after a reset; NOT_READ before.
 */
internal val relaxedBufferShown = mutableIntStateOf(RELAXED_BUFFER_NOT_READ)

private const val RELAXED_BUFFER_NOT_READ = -1

/** Stores [minutes] as the relaxed buffer and shows what was stored (clamped, see relaxedBufferOf). */
internal fun storeRelaxedBuffer(prefs: AppPrefs, minutes: Int) {
    prefs.relaxedBufferMinutes = minutes
    relaxedBufferShown.intValue = prefs.relaxedBufferMinutes
}

/** The relaxed buffer shown now; read from [prefs] where AppRoot has not read it yet. */
internal fun relaxedBufferNow(prefs: AppPrefs): Int {
    if (relaxedBufferShown.intValue == RELAXED_BUFFER_NOT_READ) relaxedBufferShown.intValue = prefs.relaxedBufferMinutes
    return relaxedBufferShown.intValue
}

/**
 * The row of the setting; [minutes] as stored (0 is off), [onMinutes] stores a new value. [framed]
 * false leaves out its own card (inside a card already, as in the sheet of the rating); a [note]
 * stands in one short line under the title.
 */
@Composable
internal fun RelaxedBufferRow(
    shape: Shape,
    minutes: Int,
    onMinutes: (Int) -> Unit,
    framed: Boolean = true,
    note: String? = null,
) {
    // While the thumb moves: the minutes under it; null while it rests on [minutes].
    var dragging by remember { mutableStateOf<Int?>(null) }
    val shown = dragging ?: minutes
    val ticks = rememberTicks()
    val lastTick = remember { longArrayOf(Long.MIN_VALUE) }
    val title = stringResource(R.string.r35rx_title)
    Column(
        modifier = if (framed) {
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(AppColors.Card)
                .settingAnchor(stringResource(R.string.r35rx_title))
                .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 10.dp)
        } else {
            Modifier.fillMaxWidth()
        },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(text = title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        if (note != null) Text(text = note, color = AppColors.Muted, fontSize = 13.sp, lineHeight = 18.sp)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (shown > 0) Text(text = stringResource(R.string.r35rx_before), color = AppColors.Muted, fontSize = 13.sp)
            RelaxedBufferChip(minutes = shown, onMinutes = { ticks.tick(); onMinutes(it) })
            Text(
                text = stringResource(if (shown > 0) R.string.r35rx_after else R.string.r35rx_all_text),
                color = AppColors.Muted,
                fontSize = 13.sp,
                lineHeight = 16.sp,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
        RelaxedBufferTimeline(minutes = shown, modifier = Modifier.fillMaxWidth().height(76.dp))
        val last = RELAXED_BUFFER_SLIDER_MAX
        Slider(
            value = shown.coerceAtMost(last).toFloat(),
            onValueChange = { moved ->
                val step = moved.roundToInt().coerceIn(0, last)
                val before = shown.coerceAtMost(last)
                val now = System.nanoTime() / 1_000_000
                val tick = sliderTick(before, step, last, now, lastTick[0].takeIf { it != Long.MIN_VALUE })
                if (tick != SliderTick.None) {
                    lastTick[0] = now
                    ticks.slide(tick)
                }
                dragging = step
            },
            onValueChangeFinished = {
                dragging?.let { step -> if (step != minutes) onMinutes(step) }
                dragging = null
            },
            valueRange = 0f..last.toFloat(),
            steps = last - 1,
            colors = SliderDefaults.colors(
                thumbColor = AppColors.Blue,
                activeTrackColor = AppColors.Blue,
                inactiveTrackColor = AppColors.Chip,
                activeTickColor = Color.Transparent,
                inactiveTickColor = Color.Transparent,
            ),
            modifier = Modifier.semantics { contentDescription = title },
        )
        SliderTickLabels(
            labels = listOf(stringResource(R.string.r35rx_all), "10", "20", "30"),
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = stringResource(R.string.r35rx_explain),
            color = AppColors.Muted,
            fontSize = 12.sp,
            lineHeight = 16.sp,
        )
        // "Standard (10 Min.)": comes and goes with a stored value away from the default (not while
        // the thumb moves, so the row does not change height under the finger), grows in and fades (at once without animations, see SettingReveal), like the reset of the transfer tuning.
        SettingReveal(visible = relaxedBufferResetShown(minutes)) {
            Text(
                text = stringResource(R.string.r36set_relaxed_default, RELAXED_BUFFER_DEFAULT_MINUTES),
                color = AppColors.Blue,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button) {
                        ticks.tick()
                        onMinutes(RELAXED_BUFFER_DEFAULT_MINUTES)
                    }
                    .padding(vertical = 4.dp),
            )
        }
    }
}

/**
 * The minutes in a lime chip with a pencil; a tap turns it into a number field (numeric
 * keyboard) that takes 0 to RELAXED_BUFFER_MAX_MINUTES and stores on "Done" or when it loses
 * the focus. 0 shows as "Alle".
 */
@Composable
private fun RelaxedBufferChip(minutes: Int, onMinutes: (Int) -> Unit) {
    var editing by remember { mutableStateOf(false) }
    val chipShape = RoundedCornerShape(50)
    val label = if (minutes > 0) stringResource(R.string.r35rx_minutes, minutes) else stringResource(R.string.r35rx_all)
    if (!editing) {
        val edit = stringResource(R.string.r35rx_edit)
        Row(
            modifier = Modifier
                .clip(chipShape)
                .background(AppColors.Lime)
                .clickable { editing = true }
                .semantics { contentDescription = "$label, $edit" }
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(text = label, color = AppColors.OnLime, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
            Icon(imageVector = EditPencil, contentDescription = null, tint = AppColors.OnLime, modifier = Modifier.size(14.dp))
        }
        return
    }
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val start = minutes.toString()
    var field by remember { mutableStateOf(TextFieldValue(start, TextRange(0, start.length))) }
    // Becomes true once the field has the focus: only losing it after that stores.
    var focused by remember { mutableStateOf(false) }
    fun commit() {
        if (!editing) return
        editing = false
        field.text.toIntOrNull()?.let { typed -> relaxedBufferOf(typed).takeIf { it != minutes }?.let(onMinutes) }
    }
    BasicTextField(
        value = field,
        onValueChange = { typed -> field = typed.copy(text = typed.text.filter(Char::isDigit).take(RELAXED_BUFFER_MAX_MINUTES.toString().length)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { commit(); focusManager.clearFocus() }),
        textStyle = TextStyle(color = AppColors.OnLime, fontSize = 13.sp, fontWeight = FontWeight.Bold, fontFamily = AppFont, textAlign = TextAlign.Center),
        cursorBrush = SolidColor(AppColors.OnLime),
        modifier = Modifier
            .clip(chipShape)
            .background(AppColors.Lime)
            .width(56.dp)
            .padding(horizontal = 10.dp, vertical = 5.dp)
            .focusRequester(focus)
            .onFocusChanged { state ->
                if (state.isFocused) focused = true else if (focused) commit()
            },
    )
    LaunchedEffect(Unit) { focus.requestFocus() }
}

/**
 * The example time line from 17:00 to 17:20: the fastest journey of the level at 17:01 as a
 * dark dot, a lime band from it as long as the buffer, and three more relaxed journeys that are
 * green while shown and a dashed grey ring ("ausgeblendet") while hidden. At 0 the band spans
 * all of it. Band and dots move gently to a new value (at once without animations).
 */
@Composable
private fun RelaxedBufferTimeline(minutes: Int, modifier: Modifier = Modifier) {
    val animate = rememberAnimationsOn()
    fun <T> motion(): AnimationSpec<T> = if (animate) spring<T>(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow) else snap()
    val off = minutes <= 0
    val bandStart by animateFloatAsState(if (off) 0f else EXAMPLE_BEST.toFloat(), motion(), label = "bufferStart")
    val bandEnd by animateFloatAsState(
        if (off) EXAMPLE_SPAN.toFloat() else (EXAMPLE_BEST + minutes).coerceAtMost(EXAMPLE_SPAN).toFloat(),
        motion(),
        label = "bufferEnd",
    )
    val shows = EXAMPLE_RELAXED.map { at ->
        animateFloatAsState(if (relaxedShown(at - EXAMPLE_BEST, minutes)) 1f else 0f, motion(), label = "bufferDot$at")
    }
    val measurer = rememberTextMeasurer()
    val small = TextStyle(fontSize = 11.sp, fontFamily = AppFont, color = AppColors.Muted)
    val strong = small.copy(color = AppColors.Ink, fontWeight = FontWeight.SemiBold)
    val bandLabel = small.copy(color = AppColors.Ink, fontWeight = FontWeight.Bold)
    val axisLabels = listOf("17:00", "17:10", "17:20").map { remember(it, small) { measurer.measure(it, small) } }
    val normalText = stringResource(R.string.r35rx_normal, "17:01")
    val normal = remember(normalText, strong) { measurer.measure(normalText, strong) }
    val hiddenText = stringResource(R.string.r35rx_hidden)
    val hidden = remember(hiddenText, small) { measurer.measure(hiddenText, small) }
    val plusText = if (off) stringResource(R.string.r35rx_off) else stringResource(R.string.r35rx_plus, minutes)
    val plus = remember(plusText, bandLabel) { measurer.measure(plusText, bandLabel) }
    val ink = AppColors.Ink
    val muted = AppColors.Muted
    val lime = AppColors.Lime
    val green = AppColors.Early
    val grid = AppColors.Grid
    Canvas(modifier = modifier) {
        val pad = 8.dp.toPx()
        val width = size.width - 2 * pad
        fun x(minute: Float) = pad + width * minute / EXAMPLE_SPAN
        val axisY = 30.dp.toPx()
        val dot = 5.dp.toPx()
        // The band of the buffer, translucent lime around the axis.
        val bandHeight = 14.dp.toPx()
        drawRoundRect(
            color = lime.copy(alpha = 0.45f),
            topLeft = Offset(x(bandStart), axisY - bandHeight / 2),
            size = Size((x(bandEnd) - x(bandStart)).coerceAtLeast(0f), bandHeight),
            cornerRadius = CornerRadius(bandHeight / 2),
        )
        drawLine(grid, Offset(pad, axisY), Offset(pad + width, axisY), strokeWidth = 1.5.dp.toPx())
        // The fastest journey of the level, and its label over it.
        drawCircle(ink, radius = dot, center = Offset(x(EXAMPLE_BEST.toFloat()), axisY))
        drawLabel(normal, x(EXAMPLE_BEST.toFloat()) - dot, 2.dp.toPx())
        // The more relaxed journeys: green when shown, a dashed grey ring when hidden. The later
        // ones go first, so the hidden ones are the last few: one "ausgeblendet" over all of them.
        var hiddenFrom = Float.NaN
        var hiddenTo = Float.NaN
        var hiddenAlpha = 0f
        EXAMPLE_RELAXED.forEachIndexed { index, at ->
            val shownPart = shows[index].value
            val centre = Offset(x(at.toFloat()), axisY)
            if (shownPart < 1f) {
                drawDashedCircle(muted.copy(alpha = 1f - shownPart), centre, dot)
                if (hiddenFrom.isNaN()) hiddenFrom = centre.x
                hiddenTo = centre.x
                hiddenAlpha = maxOf(hiddenAlpha, 1f - shownPart)
            }
            if (shownPart > 0f) drawCircle(green.copy(alpha = shownPart), radius = dot * (0.6f + 0.4f * shownPart), center = centre)
        }
        if (!hiddenFrom.isNaN()) {
            // Centred over the hidden ones, but never over the label of the fastest one.
            val normalEnd = x(EXAMPLE_BEST.toFloat()) - dot + normal.size.width + 6.dp.toPx()
            val left = maxOf((hiddenFrom + hiddenTo) / 2f - hidden.size.width / 2f, normalEnd)
            drawLabel(hidden, left, 2.dp.toPx(), alpha = hiddenAlpha)
        }
        // Under the end of the band: how much later still shows; at 0 under the middle.
        val plusX = if (off) pad + width / 2f - plus.size.width / 2f else x(bandEnd) - plus.size.width / 2f
        drawLabel(plus, plusX, axisY + bandHeight / 2 + 4.dp.toPx())
        // The times of the axis at the bottom.
        val labelY = size.height - axisLabels[0].size.height
        axisLabels.forEachIndexed { index, layout ->
            drawLabel(layout, x(index * 10f) - layout.size.width / 2f, labelY)
        }
    }
}

// Draws [layout] at [left] (kept inside the canvas) and [top].
private fun DrawScope.drawLabel(layout: TextLayoutResult, left: Float, top: Float, alpha: Float = 1f) {
    val inside = left.coerceIn(0f, (size.width - layout.size.width).coerceAtLeast(0f))
    drawText(layout, topLeft = Offset(inside, top), alpha = alpha)
}

/** [labels] spread evenly under a slider, from its first step to its last, each kept inside. */
@Composable
private fun SliderTickLabels(labels: List<String>, modifier: Modifier = Modifier) {
    Layout(
        modifier = modifier,
        content = {
            labels.forEach { Text(text = it, color = AppColors.Muted, fontSize = 11.sp, maxLines = 1) }
        },
    ) { measurables, constraints ->
        val places = measurables.map { it.measure(constraints.copy(minWidth = 0)) }
        val width = constraints.maxWidth
        val inset = SLIDER_INSET.roundToPx()
        val height = places.maxOfOrNull { it.height } ?: 0
        layout(width, height) {
            places.forEachIndexed { index, place ->
                val fraction = if (places.size > 1) index / (places.size - 1f) else 0f
                val centre = inset + (width - 2 * inset) * fraction
                place.place((centre - place.width / 2f).roundToInt().coerceIn(0, (width - place.width).coerceAtLeast(0)), 0)
            }
        }
    }
}

// The pencil of Material's "edit" icon, drawn from its path (the app has no icon library).
private val EditPencil: ImageVector by lazy {
    ImageVector.Builder(name = "EditPencil", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .addPath(
            pathData = addPathNodes(
                "M3,17.25V21h3.75L17.81,9.94l-3.75,-3.75L3,17.25zM20.71,7.04c0.39,-0.39 0.39,-1.02 0,-1.41" +
                    "l-2.34,-2.34c-0.39,-0.39 -1.02,-0.39 -1.41,0l-1.83,1.83 3.75,3.75 1.83,-1.83z",
            ),
            fill = SolidColor(Color.Black),
        )
        .build()
}
