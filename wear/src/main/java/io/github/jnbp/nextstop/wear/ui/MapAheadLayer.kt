package io.github.jnbp.nextstop.wear.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.wear.compose.foundation.AmbientMode
import androidx.wear.compose.foundation.LocalAmbientModeManager
import io.github.jnbp.nextstop.wear.data.MapFrame
import io.github.jnbp.nextstop.wear.data.MapImage
import io.github.jnbp.nextstop.wear.data.MapImageRequest
import io.github.jnbp.nextstop.wear.data.STOP_ENTER_MILLIS
import io.github.jnbp.nextstop.wear.data.STOP_STEP_MILLIS
import io.github.jnbp.nextstop.wear.data.STOP_WAIT_MAX_MILLIS
import io.github.jnbp.nextstop.wear.data.WatchStore
import io.github.jnbp.nextstop.wear.data.pictureOrder
import io.github.jnbp.nextstop.wear.data.pictureToDrop
import io.github.jnbp.nextstop.wear.data.sameZoom
import io.github.jnbp.nextstop.wear.data.softEdge
import io.github.jnbp.nextstop.wear.data.stopEntrance
import io.github.jnbp.nextstop.wear.data.trailsUnder
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A picture of the map ([frame], [quick]) with edges that fade out ([soft]), and when it began to come in
 * (frame time; 0: simply there). The picture it was made of is not held: it takes as much memory again.
 */
internal class MapLayer(val frame: MapFrame, val quick: Boolean, val soft: MapImage, val since: Long)

/** The pictures of a map that is moved, on the ground of its style (see MapAhead.kt). */
class MapLayers internal constructor(private val layers: () -> List<MapLayer>, private val clock: () -> Long) {
    /** Draws the ground and all pictures of about the zoom of [view], in the order of [pictureOrder]. */
    fun draw(scope: DrawScope, view: MapImageRequest, viewX: Double, viewY: Double, pixelsPerUnit: Double) = with(scope) {
        val all = layers()
        if (all.isEmpty()) return@with
        drawRect(if (view.dark) DARK_GROUND else LIGHT_GROUND)
        val now = clock()
        pictureOrder(all.map { it.frame }, all.map { it.quick }).forEach { place ->
            val layer = all[place]
            // The newest always, stretched where it is of another zoom: it is all there is so far.
            if (layer !== all.last() && !layer.frame.trailsUnder(view)) return@forEach
            val come = if (layer.since == 0L) 1f else ((now - layer.since).toFloat() / LAYER_FADE_MILLIS).coerceIn(0f, 1f)
            if (come > 0f) drawLayer(layer.soft, viewX, viewY, pixelsPerUnit, come * (2 - come))
        }
    }
}

/** [image] at its place to the fraction of a pixel, so the pictures do not shift against each other as the map moves. */
private fun DrawScope.drawLayer(image: MapImage, viewX: Double, viewY: Double, pixelsPerUnit: Double, alpha: Float) {
    val place = image.frame.placement(viewX, viewY, pixelsPerUnit, size.width.toDouble(), size.height.toDouble())
    if (place.width < 8 || place.width > MAX_LAYER_PIXELS || place.height > MAX_LAYER_PIXELS) return
    withTransform({
        translate(place.left.toFloat(), place.top.toFloat())
        scale((place.width / image.bitmap.width).toFloat(), (place.height / image.bitmap.height).toFloat(), pivot = Offset.Zero)
    }) {
        drawImage(image.bitmap, alpha = alpha)
    }
}

/**
 * The pictures of the map [slot] for as long as it is open: [image] joins the others once its soft
 * edges are made, a [fresh] one fading in. At most [MAX_LAYERS] stay.
 */
@Composable
internal fun rememberMapLayers(slot: String, image: MapImage?, fresh: Boolean, view: MapImageRequest?): MapLayers {
    val layers = remember(slot) { mutableStateListOf<MapLayer>() }
    var clock by remember(slot) { mutableLongStateOf(0L) }
    val viewState = rememberUpdatedState(view)
    val setting by WatchStore.mapFade.collectAsState()
    val ambient = LocalAmbientModeManager.current?.currentAmbientMode is AmbientMode.Ambient
    val fades = rememberUpdatedState(setting && !ambient && rememberWatchAnimationsOn())
    // The frames of the fades, on their own: a next picture on its way does not hold them up.
    LaunchedEffect(slot) {
        snapshotFlow { fadesEnd(layers) }.collect { while (clock < fadesEnd(layers)) withFrameMillis { clock = it } }
    }
    LaunchedEffect(slot, image) {
        if (image == null) {
            layers.clear()
            return@LaunchedEffect
        }
        val there = layers.firstOrNull { it.frame == image.frame && it.quick == image.quick }
        if (there == null) {
            val edge = image.frame.softEdge(viewState.value)
            val soft = withContext(Dispatchers.Default) { runCatching { softEdged(image, edge) }.getOrDefault(image) }
            // Its time is that of a frame not drawn yet, so it never stands in full before it fades in.
            val since = if (fresh && fades.value) withFrameMillis { it } else 0L
            layers.removeAll { it.frame.dark != image.frame.dark }
            layers += MapLayer(image.frame, image.quick, soft, since)
            while (layers.size > MAX_LAYERS) layers.removeAt(pictureToDrop(layers.map { it.frame }, viewState.value))
        } else if (!sameZoom(there.frame, layers.last().frame)) {
            // Back at a zoom from before: its picture is the newest again.
            layers.remove(there)
            layers += there
        }
        if (image.quick) return@LaunchedEffect
        // Once the sharp one stands, the quick ones have done their part.
        snapshotFlow { clock >= fadesEnd(layers) }.first { it }
        layers.removeAll { it.quick }
    }
    return remember(slot) { MapLayers({ layers }, { clock }) }
}

/** When the last of [layers] stands in full (frame time); 0 where none fades. */
private fun fadesEnd(layers: List<MapLayer>): Long = (layers.maxOfOrNull { it.since } ?: 0L).let { if (it == 0L) 0L else it + LAYER_FADE_MILLIS }

/** [image] fading out towards its four edges over [edge] of its side, slowly at first. */
private fun softEdged(image: MapImage, edge: Float): MapImage {
    val soft = image.bitmap.asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, true) ?: return image
    soft.setHasAlpha(true)
    val canvas = Canvas(soft)
    val width = soft.width.toFloat()
    val height = soft.height.toFloat()
    val fade = min(width, height) * edge
    val paint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) }
    val inks = intArrayOf(android.graphics.Color.BLACK, 0x73000000, android.graphics.Color.TRANSPARENT)
    fun side(x0: Float, y0: Float, x1: Float, y1: Float, left: Float, top: Float, right: Float, bottom: Float) {
        paint.shader = LinearGradient(x0, y0, x1, y1, inks, floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        canvas.drawRect(left, top, right, bottom, paint)
    }
    side(0f, 0f, fade, 0f, 0f, 0f, fade, height)
    side(width, 0f, width - fade, 0f, width - fade, 0f, width, height)
    side(0f, 0f, 0f, fade, 0f, 0f, width, fade)
    side(0f, height, 0f, height - fade, 0f, height - fade, width, height)
    return MapImage(image.frame, soft.asImageBitmap())
}

/** The stop signs coming in: each springs up once, when it is first in sight, the nearer to the middle the earlier. */
class StopEntrances internal constructor(private val starts: Map<String, Long>, private val clock: () -> Long, private val on: Boolean) {
    /** The size (0..1) to draw the sign of the stop [id] in now; read while drawing. */
    fun size(id: String): Float {
        if (!on) return 1f
        val now = clock()
        return stopEntrance(now - (starts[id] ?: return 0f))
    }
}

/** [visible] gives the ids of the stops in sight, the nearest to the middle first; it reads the state of the view. */
@Composable
internal fun rememberStopEntrances(visible: () -> List<String>): StopEntrances {
    val on = rememberWatchAnimationsOn()
    val starts = remember { HashMap<String, Long>() }
    var clock by remember { mutableLongStateOf(0L) }
    // When the last of them stands: the frames run until then only.
    var end by remember { mutableLongStateOf(0L) }
    val visibleState = rememberUpdatedState(visible)
    LaunchedEffect(on) {
        if (!on) return@LaunchedEffect
        launch {
            snapshotFlow { end }.collect { while (clock < end) withFrameMillis { clock = it } }
        }
        snapshotFlow { visibleState.value() }.conflate().collect { ids ->
            val fresh = ids.filter { it !in starts }
            if (fresh.isEmpty()) return@collect
            val now = withFrameMillis { it }
            fresh.forEachIndexed { turn, id -> starts[id] = now + min(turn * STOP_STEP_MILLIS, STOP_WAIT_MAX_MILLIS) }
            end = maxOf(end, starts.values.max() + STOP_ENTER_MILLIS)
        }
    }
    return remember(on) { StopEntrances(starts, { clock }, on) }
}

// The ground of the map styles: the dark one of the watch is black, the light one Positron's.
private val DARK_GROUND = Color.Black
private val LIGHT_GROUND = Color(0xFFF2F3F0)

private const val MAX_LAYERS = 4
private const val MAX_LAYER_PIXELS = 16_000.0

/** How long a new picture takes to come in. */
private const val LAYER_FADE_MILLIS = 550L
