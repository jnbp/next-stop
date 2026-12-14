package io.github.jnbp.nextstop.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.CarKind
import io.github.jnbp.nextstop.data.DiagLog
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.TrainFormation
import io.github.jnbp.nextstop.data.TrainFormationSource
import io.github.jnbp.nextstop.data.TrainFormations
import io.github.jnbp.nextstop.ui.theme.AppColors
import java.time.OffsetDateTime

/** Whether the train formation is shown at all; follows the setting (off by default) and is set from it at start. */
val trainFormationOn = mutableStateOf(false)

/**
 * The formation of [leg] where it boards, as a compact strip: the sectors of the platform,
 * the coaches with their numbers, first class (a yellow edge on top) and bistro (a red edge
 * below), an arrow at the front, and the coaches of the third to board for the change to [next]
 * outlined, where the app knows that third (see shortCarriagePosition). Only for ICE, IC, EC
 * and RE with a known train number, a day ahead at most, while the setting is on; loaded when
 * shown, from the unofficial source (see TrainFormationSource). Shows nothing on any failure.
 */
@Composable
fun TrainFormationStrip(leg: Leg, next: Leg?, modifier: Modifier = Modifier, onBlue: Boolean = false) {
    val on = trainFormationOn.value
    val check = remember(on, leg.line, leg.timetableLine, leg.trainNumber, leg.product, leg.departure, leg.plannedDeparture, leg.fromPlace, leg.cancelled) {
        TrainFormations.gate(leg, on, OffsetDateTime.now())
    }
    // Every gate once per ride and outcome, for `adb logcat -s Wagenreihung`; trains only, where the setting is on.
    LaunchedEffect(check.reason) {
        if (on && (leg.product == "express" || leg.product == "regional")) DiagLog.i(TrainFormationSource.LOG_TAG) { check.reason }
    }
    val request = check.request ?: return
    var formation by remember(request.key) { mutableStateOf(TrainFormationSource.cached(request)) }
    LaunchedEffect(request.key) {
        if (formation == null) formation = TrainFormationSource.load(request)
    }
    val part = if (next != null) shortCarriagePosition(leg, next)?.part else null
    val shown = formation
    val line = lineColor(leg)
    SoftAppear(visible = shown != null, modifier = modifier) {
        if (shown != null) FormationBody(shown, part, line, onBlue)
    }
}

@Composable
private fun FormationBody(formation: TrainFormation, part: Int?, line: Color, onBlue: Boolean) {
    val context = LocalContext.current
    val ink = if (onBlue) AppColors.OnBlue else AppColors.Ink
    val muted = if (onBlue) AppColors.OnBlue.copy(alpha = 0.75f) else AppColors.Muted
    val boarding = remember(formation, part) { part?.let { TrainFormations.boardingCars(formation, it) }.orEmpty() }
    val first = TrainFormations.sectorsOf(formation, TrainFormations.firstClassCars(formation))
        ?.let { context.getString(R.string.r35wagen_first, it) }
    val bistro = TrainFormations.sectorsOf(formation, TrainFormations.bistroCars(formation))
        ?.let { context.getString(R.string.r35wagen_bistro, it) }
    val board = if (part == null || boarding.isEmpty()) null else TrainFormations.sectorsOf(formation, boarding)?.let {
        val word = context.getString(
            when (part) {
                2 -> R.string.r35wagen_part_front
                0 -> R.string.r35wagen_part_rear
                else -> R.string.r35wagen_part_middle
            },
        )
        context.getString(R.string.r35wagen_board, word, it)
    }
    val changed = if (formation.changed) context.getString(R.string.r35wagen_changed) else null
    val note = context.getString(R.string.r35wagen_note)
    val direction = formation.cars.first().sector?.let { context.getString(R.string.r35wagen_direction, it) }
    val passengers = formation.cars.count { it.kind == CarKind.Passenger }
    val description = listOfNotNull(
        context.getString(R.string.r35wagen_cars, passengers), direction, first, bistro, board, changed, note,
    ).joinToString(". ")
    Column(
        modifier = Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = description },
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        FormationCanvas(formation, boarding, highlight = if (onBlue) AppColors.OnBlue else line, onBlue = onBlue)
        val facts = listOfNotNull(first, bistro, board).joinToString(" · ")
        if (facts.isNotEmpty()) Text(text = facts, color = ink, fontSize = 12.sp, lineHeight = 15.sp, maxLines = 2)
        if (changed != null) {
            Text(
                text = changed,
                color = if (onBlue) AppColors.OnBlue else AppColors.DelayRed,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
        Text(text = note, color = muted, fontSize = 11.sp, maxLines = 1)
    }
}

// First class has a yellow edge and a bistro a red one, as on the formation boards at the platforms.
private val FIRST_CLASS_YELLOW = Color(0xFFF2B705)

@Composable
private fun FormationCanvas(formation: TrainFormation, boarding: Set<Int>, highlight: Color, onBlue: Boolean) {
    val measurer = rememberTextMeasurer()
    val ink = if (onBlue) AppColors.OnBlue else AppColors.Ink
    val muted = if (onBlue) AppColors.OnBlue.copy(alpha = 0.75f) else AppColors.Muted
    val body = if (onBlue) AppColors.OnBlue.copy(alpha = 0.18f) else AppColors.Chip
    val engine = if (onBlue) AppColors.OnBlue.copy(alpha = 0.45f) else AppColors.Muted.copy(alpha = 0.55f)
    val bistro = AppColors.DelayRed
    // Measured once per formation and colours, not in every frame.
    val sectorLabels = remember(formation, measurer, muted) {
        val style = TextStyle(color = muted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
        formation.sectors.map { measurer.measure(it.name, style) }
    }
    val numberLabels = remember(formation, measurer, ink) {
        val style = TextStyle(color = ink, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        formation.cars.map { car -> car.number?.let { measurer.measure(it, style) } }
    }
    Canvas(modifier = Modifier.fillMaxWidth().height(40.dp)) {
        val start = formation.spanStart
        val span = (formation.spanEnd - start).coerceAtLeast(1.0)
        val room = 8.dp.toPx()
        val usable = (size.width - 2 * room).coerceAtLeast(1f)
        fun x(meters: Double): Float = room + ((meters - start) / span * usable).toFloat()
        val sectorHeight = 13.dp.toPx()
        formation.sectors.forEachIndexed { index, sector ->
            val a = x(sector.start)
            val b = x(sector.end)
            if (index > 0) drawLine(muted.copy(alpha = 0.4f), Offset(a, 0f), Offset(a, sectorHeight), 1.dp.toPx())
            val label = sectorLabels[index]
            if (b - a > label.size.width) drawText(label, topLeft = Offset((a + b - label.size.width) / 2, 0f))
        }
        val top = sectorHeight + 3.dp.toPx()
        val height = size.height - top - 2.dp.toPx()
        val gap = 1.5.dp.toPx()
        val edge = 3.dp.toPx()
        val radius = CornerRadius(3.dp.toPx())
        formation.cars.forEachIndexed { index, car ->
            val a = x(car.start) + gap / 2
            val b = x(car.end) - gap / 2
            if (b <= a) return@forEachIndexed
            val alpha = if (car.closed) 0.4f else 1f
            val fill = if (car.kind == CarKind.Passenger) body else engine
            drawRoundRect(fill.copy(alpha = fill.alpha * alpha), Offset(a, top), Size(b - a, height), radius)
            if (car.firstClass) drawRoundRect(FIRST_CLASS_YELLOW.copy(alpha = alpha), Offset(a, top), Size(b - a, edge), radius)
            if (car.bistro) drawRoundRect(bistro.copy(alpha = alpha), Offset(a, top + height - edge), Size(b - a, edge), radius)
            if (index in boarding) drawRoundRect(highlight, Offset(a, top), Size(b - a, height), radius, style = Stroke(2.dp.toPx()))
            val label = numberLabels[index]
            if (label != null && label.size.width + 2.dp.toPx() < b - a) {
                drawText(label, topLeft = Offset((a + b - label.size.width) / 2, top + (height - label.size.height) / 2))
            }
        }
        // The front: a small arrow beyond the first coach, toward where the train goes.
        val middle = top + height / 2
        val half = 4.dp.toPx()
        val arrow = Path().apply {
            if (formation.frontAtEnd) {
                val tip = x(formation.cars.maxOf { it.end }) + 7.dp.toPx()
                moveTo(tip, middle)
                lineTo(tip - half, middle - half)
                lineTo(tip - half, middle + half)
            } else {
                val tip = x(formation.cars.minOf { it.start }) - 7.dp.toPx()
                moveTo(tip, middle)
                lineTo(tip + half, middle - half)
                lineTo(tip + half, middle + half)
            }
            close()
        }
        drawPath(arrow, ink)
    }
}
