package io.github.jnbp.nextstop.ui.companion

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.dp
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.ui.SystemAnimation
import io.github.jnbp.nextstop.ui.rememberAnimationsOn
import io.github.jnbp.nextstop.ui.theme.AppColors
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/*
 * "Plan B > Anschluss verpasst", "Ändern > Anderen Anschluss wählen" and "Ändern > Andere Wege ab
 * Umstieg" in the bar of the Live-Fahrt open the choice under the change ahead; it often lay far
 * above or below what was shown, so nothing seemed to happen. Now the list glides the change's
 * chips and their open section into view, between the blue box (or the status line over the
 * sheet) and the bar, and the section glows once. Only these actions scroll so: the app's other
 * scrolls of the list (the current step) and the user's own are untouched, and a touch of the
 * user takes over at once (the glide scrolls at the default priority).
 */

/** One request of the bar: the change keeping [keepLegs] legs of the journey [journeyId]; [token] tells two apart. */
internal data class ChangeRevealRequest(val journeyId: String, val keepLegs: Int, val token: Int)

/** The requests of the bar and the glow after them; snapshot state, read by the list and the timeline. */
internal object ChangeReveal {
    private var count = 0

    /** A request not yet taken by a list. */
    var request by mutableStateOf<ChangeRevealRequest?>(null)
        private set

    /** The section that glows now (after its list scrolled to it). */
    var glow by mutableStateOf<ChangeRevealRequest?>(null)
        private set

    /** The bar opened the choice under the change keeping [keepLegs] legs of [journey]: show it. */
    fun ask(journey: Journey, keepLegs: Int) {
        count++
        request = ChangeRevealRequest(journey.id, keepLegs, count)
    }

    /** A list took [taken]: no other one (nor the same one, built anew) scrolls for it again. */
    fun take(taken: ChangeRevealRequest) {
        if (request == taken) request = null
    }

    /** The list is at the section of [done]: it glows once. */
    fun glowFor(done: ChangeRevealRequest) {
        glow = done
    }

    /** The glow of [done] is over. */
    fun glowOver(done: ChangeRevealRequest) {
        if (glow == done) glow = null
    }
}

/**
 * Where the choices under the changes lie in one scrolled list: the overlay on its top (the
 * blue box, the status line over the sheet) marks itself with [cover], each change's chips and
 * sections with [area]. The overlay's top is the top of the list's viewport, its height what it
 * covers. Only read while scrolling, never in composition.
 */
internal class ChangeRevealAnchor {
    private var coverCoordinates: LayoutCoordinates? = null
    private val areas = HashMap<Int, LayoutCoordinates>()

    /** On the overlay at the top of the list (before anything that moves or scales it). */
    val cover: Modifier = Modifier.onPlaced { coverCoordinates = it }

    /** On the chips and sections under the change keeping [keepLegs] legs. */
    fun area(keepLegs: Int): Modifier = Modifier.onPlaced { areas[keepLegs] = it }

    /** Top and bottom of that area under the viewport's top (px), and the height of the cover; null while not laid out. */
    fun bounds(keepLegs: Int): RevealBounds? {
        val cover = coverCoordinates ?: return null
        val area = areas[keepLegs] ?: return null
        if (!cover.isAttached || !area.isAttached) return null
        val top = cover.localPositionOf(area, Offset.Zero).y
        return RevealBounds(top = top, bottom = top + area.size.height, cover = cover.size.height.toFloat())
    }
}

/** See [ChangeRevealAnchor.bounds]. */
internal data class RevealBounds(val top: Float, val bottom: Float, val cover: Float)

/**
 * Scrolls the list ([scroll], marked by [anchor]) to the choice the bar asked for, while this
 * list is the one shown ([here]) and the request is for [journeyId]; [onAsked] first (the sheet
 * over the map comes up). [bottomCover] is what covers the foot of the list (px), [gap] the room
 * kept to both covers. Then the section glows once.
 */
@Composable
internal fun ChangeRevealScroll(
    scroll: ScrollState,
    anchor: ChangeRevealAnchor,
    journeyId: String,
    here: Boolean,
    bottomCover: Int,
    gap: Int,
    onAsked: () -> Unit = {},
) {
    val animate = rememberAnimationsOn()
    val animateNow by rememberUpdatedState(animate)
    val hereNow by rememberUpdatedState(here)
    val id by rememberUpdatedState(journeyId)
    val asked by rememberUpdatedState(onAsked)
    val foot by rememberUpdatedState(bottomCover)
    LaunchedEffect(scroll, anchor) {
        var job: Job? = null
        snapshotFlow { ChangeReveal.request }.collect { request ->
            if (request == null || !hereNow || request.journeyId != id) return@collect
            ChangeReveal.take(request)
            asked()
            job?.cancel()
            job = launch {
                val omega = if (animateNow) revealOmega(SystemAnimation.now) else 0f
                glideTo(scroll, anchor, request.keepLegs, { foot }, gap.toFloat(), omega)
                ChangeReveal.glowFor(request)
            }
        }
    }
}

/**
 * Glides the list to the area of [keepLegs] frame by frame, following it while it unfolds and
 * while the list's viewport changes (the sheet comes up); [omega] 0: at once, once it unfolded.
 */
private suspend fun glideTo(scroll: ScrollState, anchor: ChangeRevealAnchor, keepLegs: Int, foot: () -> Int, gap: Float, omega: Float) {
    val start = SystemClock.uptimeMillis()
    // Default priority: a drag of the user (UserInput) cancels it and takes over.
    scroll.scroll {
        var lastFrame = 0L
        var velocity = 0f
        var lastShape: Triple<Float, Int, Float>? = null
        var stable = 0
        while (true) {
            val frame = withFrameMillis { it }
            val frameMillis = if (lastFrame == 0L) FRAME_MILLIS else (frame - lastFrame).toFloat()
            lastFrame = frame
            val elapsed = SystemClock.uptimeMillis() - start
            val bounds = anchor.bounds(keepLegs)
            if (bounds == null) {
                if (elapsed >= REVEAL_MAX_MILLIS) break
                continue
            }
            val viewport = scroll.viewportSize.toFloat()
            // The size of the area and of the room it shows in: unchanged frames count as settled.
            val shape = Triple(bounds.bottom - bounds.top, scroll.viewportSize, bounds.cover)
            stable = if (shape == lastShape) stable + 1 else 0
            lastShape = shape
            val remaining = revealScrollDelta(bounds.top, bounds.bottom, viewport, bounds.cover, foot().toFloat(), gap)
            val move = when {
                omega > 0f -> revealGlide(remaining, velocity, frameMillis, omega).also { velocity = it.velocity }.move
                stable >= REVEAL_STABLE_FRAMES -> remaining
                else -> 0f
            }
            val used = if (move != 0f) scrollBy(move) else 0f
            val atEdge = move != 0f && abs(used) < abs(move) - 0.5f
            if (atEdge) velocity = 0f
            if (revealDone(remaining - used, stable, atEdge, elapsed)) break
        }
    }
}

// The first frame of the glide counts this long.
private const val FRAME_MILLIS = 16f

/**
 * The glow of the area of [keepLegs] in [journey] after the bar asked for it: a soft blue that
 * swells and fades once behind the chips and their section; with animations off it shows
 * still for a moment. Drawn only, nothing composes anew per frame.
 */
@Composable
internal fun Modifier.changeRevealGlow(journey: Journey, keepLegs: Int): Modifier {
    val glow = ChangeReveal.glow?.takeIf { it.journeyId == journey.id && it.keepLegs == keepLegs }
    val level = remember { Animatable(0f) }
    val animate = rememberAnimationsOn()
    LaunchedEffect(glow?.token) {
        if (glow == null) return@LaunchedEffect
        try {
            if (animate) {
                level.animateTo(1f, tween(GLOW_IN_MILLIS, easing = LinearOutSlowInEasing))
                level.animateTo(0f, tween(GLOW_OUT_MILLIS, easing = FastOutSlowInEasing))
            } else {
                level.snapTo(1f)
                delay(GLOW_STILL_MILLIS)
                level.snapTo(0f)
            }
        } finally {
            ChangeReveal.glowOver(glow)
        }
    }
    val tint = AppColors.Blue
    return drawBehind {
        val alpha = level.value
        if (alpha > 0f) {
            val out = GLOW_OUTSET.toPx()
            drawRoundRect(
                color = tint.copy(alpha = GLOW_ALPHA * alpha),
                topLeft = Offset(-out, -out),
                size = Size(size.width + 2 * out, size.height + 2 * out),
                cornerRadius = CornerRadius(GLOW_CORNER.toPx()),
            )
        }
    }
}

private const val GLOW_IN_MILLIS = 220
private const val GLOW_OUT_MILLIS = 900
private const val GLOW_STILL_MILLIS = 900L
private const val GLOW_ALPHA = 0.16f
private val GLOW_OUTSET = 6.dp
private val GLOW_CORNER = 20.dp
