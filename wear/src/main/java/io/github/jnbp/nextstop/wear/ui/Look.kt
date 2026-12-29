package io.github.jnbp.nextstop.wear.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import io.github.jnbp.nextstop.wear.data.badgeLine
import io.github.jnbp.nextstop.wear.data.cookieRadius
import io.github.jnbp.nextstop.wear.data.lineArgb
import io.github.jnbp.nextstop.wear.data.lineTones
import io.github.jnbp.nextstop.wear.data.modeHint
import io.github.jnbp.nextstop.wear.data.ringPieces
import io.github.jnbp.nextstop.wear.data.sevLineOf
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/*
 * The two looks of the watch app. The expressive one (the default) paints big soft shapes in the
 * colours of the lines, with wide round numbers; the classic one is the app as it was up to 0.4
 * (setting "Design der Uhr", WatchSettingKeys.CLASSIC_DESIGN). Both show the same data from the
 * same state: a page asks [Look.expressive] only for how to draw it, never for what to show. The
 * parts of the expressive look that several pages share are here; the classic parts stay where
 * they were (Redesign.kt, TripRing.kt).
 */

/** Which look is shown; a snapshot state, so whatever reads it is drawn anew after a switch. */
object Look {
    /** True for the expressive look; set by [WatchTheme] from WatchStore.classicDesign. */
    var expressive by mutableStateOf(true)

    /** The colour of the time at the top while a page is filled with a light colour (see [FilledPage]); null: as always. */
    var timeInk by mutableStateOf<Color?>(null)
}

/** The tones of one colour as Compose colours (see data/LineTones.kt). */
@Immutable
data class Tones(val main: Color, val onMain: Color, val deep: Color, val mid: Color, val soft: Color)

/** The tones of [argb]. */
fun tonesOf(argb: Long): Tones = lineTones(argb).let { Tones(Color(it.main), Color(it.onMain), Color(it.deep), Color(it.mid), Color(it.soft)) }

/** The tones of a line, in the colour of its operator. */
@Composable
fun rememberLineTones(line: String?, product: String, color: Long? = null): Tones {
    val argb = lineArgb(line, product, color)
    return remember(argb) { tonesOf(argb) }
}

/** The tones of a way on foot and of what belongs to no line: the accent of the watch. */
@Composable
fun rememberAccentTones(): Tones {
    val accent = Brand.BlueOnDark
    return remember(accent) { tonesOf(accent.toArgb().toLong() and 0xFFFFFFFFL) }
}

/** The tones of the destination and of the alarm: the lime of the icon's dot. */
val LimeTones: Tones = tonesOf(0xFFC8F16BL)

/** The tones of what is grey: a cancelled run, a line without a colour of its own. */
val GreyTones: Tones = tonesOf(0xFF9AA0ADL)

/** The green of what is on time and fits, on black and on dark grounds. */
val OnTimeGreen = Color(0xFF6FE0A0)

/** A soft wavy circle ([lobes] waves, [depth] deep): the shape of the big numbers. */
@Immutable
class CookieShape(private val lobes: Int = 9, private val depth: Double = 0.055, private val turned: Double = 0.0) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val path = Path()
        val radius = min(size.width, size.height) / 2f
        val middle = Offset(size.width / 2f, size.height / 2f)
        for (step in 0 until POINTS) {
            val angle = 2 * Math.PI * step / POINTS
            val r = radius * cookieRadius(angle, lobes, depth)
            val x = (middle.x + r * Math.cos(angle + turned)).toFloat()
            val y = (middle.y + r * Math.sin(angle + turned)).toFloat()
            if (step == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return Outline.Generic(path)
    }

    private companion object {
        const val POINTS = 180
    }
}

/** The shapes of the big numbers: many soft waves for stops and minutes to a ride, four for a way on foot, six for a platform, twelve for "done". */
val StopsCookie = CookieShape(9, 0.055)
val WalkCookie = CookieShape(4, 0.10, Math.PI / 4)
val PlatformCookie = CookieShape(6, 0.06)
val DoneCookie = CookieShape(12, 0.07)

// The wide round numbers: the variable font of the watch (as the numerals of Wear's Material 3),
// wider and with round ends where it knows how; an older watch falls back to its own bold font.
private val WideFamily = FontFamily(
    Font(
        familyName = DeviceFontFamilyName("font-family-flex-device-default"),
        weight = FontWeight.ExtraBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(800), FontVariation.width(120f), FontVariation.Setting("ROND", 100f)),
    ),
)

/** The style of a big number of [size]. */
fun bigNumberStyle(size: TextUnit): TextStyle =
    TextStyle(fontFamily = WideFamily, fontWeight = FontWeight.ExtraBold, fontSize = size, lineHeight = size, textAlign = TextAlign.Center)

/** [size] as text size, the same whatever text size the system has: for text that has to stay inside a shape. */
@Composable
internal fun fixedSp(size: Dp): TextUnit = with(LocalDensity.current) { size.toSp() }

/** The share of a shape's width [text] may be high, so it stays inside: the minute sign takes hardly any room, letters ("jetzt") more than figures. */
internal fun cookieShareOf(text: String): Float {
    val bare = text.trimEnd('′')
    val share = cookieTextShare(bare.length) * if (bare.any { it.isLetter() } && bare.length > 2) 0.78f else 1f
    return if (bare.length < text.length) share * 0.88f else share
}

/** The share of a shape's width a number of [length] figures may be high. */
internal fun cookieTextShare(length: Int): Float = when {
    length <= 1 -> 0.62f
    length == 2 -> 0.54f
    length == 3 -> 0.40f
    length == 4 -> 0.32f
    else -> minOf(0.27f, 1.4f / length)
}

/** The width of a big shape on this screen: [share] of it (0.35 is 80 dp on a 228 dp watch). */
@Composable
internal fun screenShare(share: Float): Dp = (LocalConfiguration.current.screenWidthDp * share).dp

/**
 * A big shape of [size] in [ground] with [content] in it; only its outline in [ambient]. With a
 * [turn] that changes it turns on by one wave (not in ambient, nor with animations off).
 */
@Composable
fun Cookie(size: Dp, ground: Color, shape: Shape = StopsCookie, modifier: Modifier = Modifier, ambient: Boolean = false, turn: Int = 0, content: @Composable () -> Unit) {
    val on = rememberWatchAnimationsOn() && !ambient
    // At most one wave per change, whatever the number jumps by (from "10:34" to "59").
    val turned = remember { intArrayOf(turn, 0) }
    if (turned[0] != turn) {
        turned[1] += if (turn > turned[0]) 1 else -1
        turned[0] = turn
    }
    val angle by animateFloatAsState(
        targetValue = turned[1] * COOKIE_TURN,
        animationSpec = if (on) spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessLow) else snap(),
        label = "cookie",
    )
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { rotationZ = angle }
                .then(if (ambient) Modifier.border(1.5.dp, AMBIENT_LINE, shape) else Modifier.background(ground, shape)),
        )
        content()
    }
}

// A wave of the shape with nine; the one with four comes to stand as it was after a quarter turn (see CookieCount).
private const val COOKIE_TURN = 40f

/** The thin outlines of the expressive look in ambient mode. */
internal val AMBIENT_LINE = Color(0xFF9A9A9A)

/**
 * A number in its shape: [text] big, a small [unit] under it ("min") and, above it, a small
 * [over] ("Gl."). The number rolls when it changes. In ambient thin and white, without ground.
 */
@Composable
fun CookieCount(
    text: String,
    tones: Tones,
    size: Dp,
    modifier: Modifier = Modifier,
    shape: Shape = StopsCookie,
    unit: String? = null,
    over: String? = null,
    ambient: Boolean = false,
    ground: Color = tones.main,
    ink: Color = tones.onMain,
    struck: Boolean = false,
    turns: Boolean = true,
) {
    val colour = if (ambient) Color.White else ink
    val small = unit != null || over != null
    val share = cookieShareOf(text) * if (small) 0.82f else 1f
    Cookie(size, ground, shape, modifier, ambient, turn = if (turns && shape === StopsCookie) text.trimEnd('′').toIntOrNull()?.let { -it } ?: 0 else 0) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            if (over != null) {
                Text(over, color = colour, fontSize = fixedSp(size * SMALL_SHARE), lineHeight = fixedSp(size * SMALL_SHARE), fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
            }
            WatchSwap(target = text, ambient = ambient, roll = true, contentAlignment = Alignment.Center) { shown ->
                PrimeText(
                    shown,
                    style = bigNumberStyle(fixedSp(size * share)),
                    fontWeight = if (ambient) FontWeight.Light else FontWeight.ExtraBold,
                    color = colour,
                    textDecoration = if (struck) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
                    maxLines = 1,
                    softWrap = false,
                )
            }
            if (unit != null) {
                Text(unit, color = colour, fontSize = fixedSp(size * SMALL_SHARE), lineHeight = fixedSp(size * SMALL_SHARE), fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
            }
        }
    }
}

// How high the small word above or below a number is against the shape.
private const val SMALL_SHARE = 0.17f

/**
 * The badge of a line in the expressive look: the exact colour of the operator, as everywhere,
 * softer corners. On a ground in the colour of the line ([onLine]) dark with light text, so it
 * still stands out. Its outline alone in [ambient]. A rail replacement keeps its own badge.
 */
@Composable
fun SoftBadge(line: String?, product: String, modifier: Modifier = Modifier, color: Long? = null, onLine: Boolean = false, ambient: Boolean = false) {
    if (!onLine && !ambient || remember(line, product) { sevLineOf(line, product) } != null) {
        LineBadge(line, product, modifier, color)
        return
    }
    val tones = rememberLineTones(line, product, color)
    val ink = if (ambient) Color.White else tones.soft
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier = modifier
            .widthIn(min = 30.dp, max = 104.dp)
            .clip(shape)
            .then(if (ambient) Modifier.border(1.dp, AMBIENT_LINE, shape) else Modifier.background(tones.onMain))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally),
    ) {
        modeHint(line, product)?.let { ModeMark(it, ink, 10.dp) }
        Text(badgeLine(line) ?: "?", color = ink, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A short word or two on a soft rounded ground: a platform, a delay, a fact of a card. */
@Composable
fun SoftChip(text: String, ground: Color, ink: Color, modifier: Modifier = Modifier, ambient: Boolean = false, content: @Composable (RowScope.() -> Unit)? = null) {
    val shape = RoundedCornerShape(9.dp)
    Row(
        modifier = modifier
            .heightIn(min = 20.dp)
            .clip(shape)
            .then(if (ambient) Modifier.border(1.dp, AMBIENT_LINE, shape) else Modifier.background(ground))
            .padding(horizontal = 7.dp, vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        content?.invoke(this)
        PrimeText(text, color = if (ambient) Color.White else ink, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
    }
}

/**
 * The ring of the expressive look along the round edge, open at the top for the time of the
 * watch: one piece per stretch between two [stops] (0: one piece), [fraction] of the way behind
 * in [color], the rest in [track]; the stretch of now is a soft wave where [wave] (a ride; a countdown or a walk is a plain line). On a square screen a
 * bar at the foot. In [ambient] thin lines, nothing filled and no wave.
 */
fun DrawScope.drawStopRing(fraction: Float, stops: Int, color: Color, track: Color, round: Boolean, ambient: Boolean, barInset: Float = 0f, wave: Boolean = true) {
    val width = if (ambient) 1.5.dp.toPx() else 6.dp.toPx()
    val pieces = ringPieces(stops, fraction, RING_PIECES_MOST)
    val done = if (ambient) Color.White else color
    val ahead = if (ambient) AMBIENT_RING else track
    val radius = min(size.width, size.height) / 2f - 5.5.dp.toPx()
    // The round ends of the pieces reach beyond them by half the width: the gap has to hold both.
    val length = if (round) (Math.toRadians(RING_SWEEP.toDouble()) * radius).toFloat() else size.width - 2 * barInset
    val gap = if (pieces.size > 1) (width + 2.dp.toPx()) / length else 0f
    fun point(share: Float, out: Float = 0f): Offset {
        if (!round) return Offset(barInset + length * share, size.height - barInset + out)
        val angle = Math.toRadians((RING_START + RING_SWEEP * share).toDouble())
        return Offset(size.width / 2f + (radius + out) * cos(angle).toFloat(), size.height / 2f + (radius + out) * sin(angle).toFloat())
    }
    fun stroke(from: Float, to: Float, ink: Color) {
        if (to <= from) return
        if (round) {
            drawArc(
                ink, RING_START + RING_SWEEP * from, RING_SWEEP * (to - from), useCenter = false,
                topLeft = Offset(size.width / 2f - radius, size.height / 2f - radius), size = Size(2 * radius, 2 * radius),
                style = Stroke(width, cap = StrokeCap.Round),
            )
        } else {
            drawLine(ink, point(from), point(to), strokeWidth = width, cap = StrokeCap.Round)
        }
    }
    pieces.forEach { piece ->
        val from = piece.start + gap / 2f
        val to = piece.end - gap / 2f
        if (to <= from) return@forEach
        val head = from + (to - from) * piece.done
        when {
            piece.done >= 1f -> stroke(from, to, done)
            piece.done <= 0f -> stroke(from, to, ahead)
            else -> {
                stroke((head + (width + 2.dp.toPx()) / length).coerceAtMost(to), to, ahead)
                if (ambient || !wave) stroke(from, head, done) else drawWave(from, head, length, width * 0.85f, done) { share, out -> point(share, out) }
            }
        }
    }
}

// The stretch of now as a soft wave, flat at both ends.
private fun DrawScope.drawWave(from: Float, to: Float, length: Float, width: Float, ink: Color, point: (Float, Float) -> Offset) {
    val long = (to - from) * length
    val wave = WAVE_LENGTH.toPx()
    val high = WAVE_HEIGHT.toPx()
    val steps = (long / 1.5.dp.toPx()).toInt().coerceIn(2, 400)
    val path = Path()
    for (step in 0..steps) {
        val along = long * step / steps
        val ease = min(1f, min(along, long - along) / (wave * 0.6f))
        val at = point(from + along / length, high * ease * sin(2 * Math.PI * along / wave).toFloat())
        if (step == 0) path.moveTo(at.x, at.y) else path.lineTo(at.x, at.y)
    }
    drawPath(path, ink, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

// Up to this many stretches get a piece of their own; more would be dots.
private const val RING_PIECES_MOST = 20
private val WAVE_LENGTH = 15.dp
private val WAVE_HEIGHT = 1.8.dp
private val AMBIENT_RING = Color(0xFF555555)

/** The headline of a page of the expressive look: bold, centred, one line that shrinks before it is cut. */
@Composable
fun PageTitle(text: String, modifier: Modifier = Modifier) {
    FittingText(listOf(text), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold), color = MaterialTheme.colorScheme.onSurface, minScale = 0.8f, modifier = modifier)
}

/** Says that the page is filled with a light colour while [filled]: the time at the top is then drawn in [ink]. */
@Composable
internal fun FilledPage(filled: Boolean, ink: Color) {
    DisposableEffect(filled, ink) {
        if (filled) Look.timeInk = ink
        onDispose { if (filled && Look.timeInk == ink) Look.timeInk = null }
    }
}
