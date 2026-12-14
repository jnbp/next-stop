package io.github.jnbp.nextstop.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/*
 * rv100 (review of the wrapping chip row above the chart): the age chip ("Live · gerade eben",
 * "Live · vor 5 s", "Live · vor 15 s", "Live · aktualisiert…") changed its width as the seconds
 * went by, so the wrapping row could switch between one and two lines and move the chart. The
 * chip there now keeps the width of its widest face from the start (the words of the source it
 * shows, with two-digit numbers), so the row keeps its lines. Alternatives considered: the short
 * face ("20 s") in the row (loses the words "Live"/"Fahrplan"), a fixed slot for the chip on a
 * line of its own (one more line above the chart for everyone).
 * rv102: the row is one scrolling line again (SearchChipRow); the steady width stays, as it keeps
 * the chips after the age chip ("Jetzt", "Jede Minute zählt", "Optionen") from shifting sideways
 * each time its words change.
 */

/**
 * rv125 (the gap after "Live · vor 5 s"): the number in a face is measured with as many digits as
 * it has now ([digits], at least 1), each a "0" as RollingText's slot is (digits of equal width,
 * "tnum"), so the width only changes when the number gains or loses a digit (9 s to 10 s, once),
 * never with each new value. It used to keep two digits from the start, so 0-9 left a gap.
 */
fun freshSteadySamples(templates: List<String>, digits: Int = 1): List<String> =
    templates.map { it.replace("%1\$d", "0".repeat(digits.coerceAtLeast(1))) }.distinct()

/** How many digits [number] is drawn with (1 for none). */
fun freshDigits(number: Long?): Int = number?.let { kotlin.math.abs(it).toString().length } ?: 1

/**
 * rv120 (the gap beside the age chip): the width the chip keeps for the face it shows: that
 * face's own words, with its number at its current digit count ([freshSteadySamples], rv125). It
 * used to keep the widest of every face it might show ("Live · aktualisiert…", "Stand vor 88′"),
 * so "Live · gerade eben" or "Live · vor 5 s" stood in an empty stretch of glass. A change of the
 * words or of the digit count moves the chips after it once, softly (see FreshnessChipAt).
 */
fun freshFaceSamples(template: String, digits: Int = 1): List<String> = freshSteadySamples(listOf(template), digits)

/** The widest of [samples] by [width]; 0 for none. */
fun widestSample(samples: List<String>, width: (String) -> Int): Int = samples.maxOfOrNull(width) ?: 0

/** The width of the words of the face [template] with a number of [digits] digits (13 sp, semi-bold, as FreshWords draws them; digits of equal width, as RollingText draws the number). */
@Composable
internal fun freshFaceWidth(template: Int, digits: Int = 1): Dp {
    val resources = LocalContext.current.resources
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val style = LocalTextStyle.current.merge(TextStyle(fontSize = 13.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"))
    return remember(template, digits, resources, density, style) {
        val widest = widestSample(freshFaceSamples(resources.getString(template), digits)) {
            measurer.measure(it, style, maxLines = 1, softWrap = false).size.width
        }
        // A little room for the number's roll between its slots.
        with(density) { widest.toDp() } + 2.dp
    }
}

/**
 * rv125: the width of the words follows their measured width over 220 ms instead of at once, so
 * the one step of the chip from one digit to two (9 s to 10 s) is soft. The first width is taken
 * as it is. Only sideways: the rolling number may still reach above and below (it is drawn
 * unclipped, see rollTransform). Used only with animations on (see FreshnessChipAt).
 */
internal fun Modifier.freshWidthGlide(): Modifier = composed {
    val shown = remember { Animatable(-1f) }
    // The width last asked for: one launch per change, not one per layout pass.
    val asked = remember { floatArrayOf(-1f) }
    val scope = rememberCoroutineScope()
    this
        .layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            val target = placeable.width.toFloat()
            val first = asked[0] < 0f
            if (asked[0] != target) {
                asked[0] = target
                scope.launch { if (first) shown.snapTo(target) else shown.animateTo(target, tween(220)) }
            }
            val now = shown.value
            val width = if (first || now < 0f) placeable.width else now.roundToInt().coerceIn(constraints.minWidth, constraints.maxWidth)
            layout(width, placeable.height) { placeable.place(0, 0) }
        }
        .drawWithContent {
            clipRect(left = -size.height, top = -size.height, right = size.width, bottom = size.height * 2) { this@drawWithContent.drawContent() }
        }
}
