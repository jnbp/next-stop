package io.github.jnbp.nextstop.wear.ui

import android.util.Log
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.AmbientMode
import androidx.wear.compose.foundation.LocalAmbientModeManager
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import io.github.jnbp.nextstop.wear.R
import io.github.jnbp.nextstop.wear.data.MAP_FADE_MILLIS
import io.github.jnbp.nextstop.wear.data.MapImage
import io.github.jnbp.nextstop.wear.data.MapImageRequest
import io.github.jnbp.nextstop.wear.data.MapImageResult
import io.github.jnbp.nextstop.wear.data.MapImageRetry
import io.github.jnbp.nextstop.wear.data.MapImageStatus
import io.github.jnbp.nextstop.wear.data.MapImages
import io.github.jnbp.nextstop.wear.data.MapPictureSource
import io.github.jnbp.nextstop.wear.data.WatchStore
import io.github.jnbp.nextstop.wear.data.ahead
import io.github.jnbp.nextstop.wear.data.hasRoomFor
import io.github.jnbp.nextstop.wear.data.mapFadeWanted
import io.github.jnbp.nextstop.wear.data.unlessEnded

/**
 * The map picture of the phone to draw ([image], null: the sketch alone) and how the last
 * request went ([status]: [MapImageStatus.Waiting] also while a failure is retried quietly, see
 * [MapImageRetry]); [retry] asks the phone again at once (the "Try again" of the status line).
 * [sharp]: the picture is the full one of the view at its scale, not a stand-in stretched over
 * it (a kept picture of another zoom, the quick one) while the sharp one is on its way (#149).
 */
class MapImageState(
    val image: MapImage?,
    val status: MapImageStatus,
    val retry: () -> Unit = {},
    val sharp: Boolean = image != null,
    // rv191: [image] just came from the phone or the watch's own drawing (not kept from before): it may fade in (see rememberMapFade).
    val fresh: Boolean = false,
)

/** Whether the map pictures are dark: the watch's map style setting, and always in [ambient] mode. */
@Composable
fun rememberMapDark(ambient: Boolean = false): Boolean {
    val style by WatchStore.mapStyle.collectAsState()
    return style.dark(ambient)
}

/**
 * The map picture of the phone for [view] (null: none wanted). A kept picture that covers the
 * view (memory or disk) is taken at once; else a kept one near it is shown meanwhile, and the
 * phone is asked once the view has rested for [MAP_IMAGE_DEBOUNCE_MILLIS] (at once while
 * nothing is shown yet). With nothing to show yet the phone sends a small quick picture
 * first, then the full one. A request under way is not given up for a newer view (the view
 * moves with every new position, and a picture takes the phone seconds): once it is answered,
 * the newest view is asked for if still needed. Without an answer it asks again: the first
 * time quietly after a moment (the status stays "loading"), then every
 * [MapImageRetry.PAUSE_MILLIS] with the problem shown, or at once on [MapImageState.retry].
 * The picture is the latest received, which may be one of an
 * earlier view: [drawMapImage] puts it at its own place and scale meanwhile. A picture of the
 * other style (light, dark) is dropped at once.
 *
 * With [ahead] (a map moved by hand) the pictures after the first are larger than the view and
 * asked for before it leaves the last one, without a pause (see MapAhead.kt).
 */
@Composable
fun rememberMapImage(slot: String, view: MapImageRequest?, ahead: Boolean = false): MapImageState {
    val context = LocalContext.current
    var image by remember(slot) { mutableStateOf<MapImage?>(null) }
    var fresh by remember(slot) { mutableStateOf(false) }
    var status by remember(slot) { mutableStateOf(MapImageStatus.Waiting) }
    // Failed requests in a row (see MapImageRetry), and the taps on "Try again".
    var failures by remember(slot) { mutableStateOf(0) }
    val retries = remember(slot) { Channel<Unit>(Channel.CONFLATED) }
    val viewState = rememberUpdatedState(view)
    LaunchedEffect(slot) {
        // rv186: whether a phone is there, looked at once as the map opens (see MapPictureSource);
        // closed with the map, so nothing is asked or drawn after it.
        val source = MapPictureSource(WatchStore.phoneReachable(context))
        var lastAsked: MapImageRequest? = null
        Log.i(MapImages.TAG, "watch: slot=$slot opened, phone ${if (source.usesPhone) "there" else "absent: the watch draws itself"}")
        try {
            snapshotFlow { viewState.value }.conflate().collect { first ->
                if (first == null) return@collect
                if (image?.frame?.dark != null && image?.frame?.dark != first.dark) image = null
                fun enough(wanted: MapImageRequest): Boolean = image?.covers(wanted) == true && (!ahead || image?.frame?.hasRoomFor(wanted) == true)
                if (enough(first)) return@collect
                val asked = System.currentTimeMillis()
                val kept = if (image?.covers(first) == true) null else MapImages.cached(context, first)
                if (kept != null) {
                    image = kept
                    fresh = false
                    status = MapImageStatus.Ready
                    Log.i(MapImages.TAG, "watch: slot=$slot picture from the cache in ${System.currentTimeMillis() - asked} ms")
                    if (!ahead || enough(first)) return@collect
                }
                // Nothing kept covers the view: a kept one near it meanwhile, when it shows more than the one on screen.
                val near = if (image?.covers(first) == true) null else MapImages.nearest(context, first)
                if (near != null && near.frame.overlap(first) > (image?.frame?.overlap(first) ?: 0.0)) {
                    image = near
                    fresh = false
                    Log.i(MapImages.TAG, "watch: slot=$slot near picture from the cache meanwhile in ${System.currentTimeMillis() - asked} ms")
                }
                // A map moved ahead does not wait; one that is zoomed does, or every step of the crown would ask.
                fun zoomed(wanted: MapImageRequest): Boolean = image?.let { abs(it.frame.zoom - wanted.zoom) > MapImageRequest.ZOOM_SLACK } == true
                if (image != null && (!ahead || zoomed(first))) delay(MAP_IMAGE_DEBOUNCE_MILLIS)
                while (true) {
                    // The newest view: it may have moved while resting or waiting.
                    val wanted = viewState.value ?: break
                    if (enough(wanted)) break
                    val covered = image?.covers(wanted) == true
                    // rv191: a kept picture covers the newest view (moved away and back while resting or
                    // waiting): shown at once, nothing asked again.
                    val keptNow = if (covered) null else MapImages.cached(context, wanted)
                    if (keptNow != null) {
                        image = keptNow
                        fresh = false
                        status = MapImageStatus.Ready
                        failures = 0
                        Log.i(MapImages.TAG, "watch: slot=$slot newest view from the cache, not asked again")
                        if (!ahead || enough(wanted)) break
                    }
                    // A problem shown stays until a picture comes or the user asks again.
                    if (image == null && !MapImageRetry.showProblem(status, failures)) status = MapImageStatus.Waiting
                    // A quick picture first while little of the view is shown.
                    val withQuick = (image?.frame?.overlap(wanted) ?: 0.0) < QUICK_BELOW_OVERLAP
                    suspend fun ask() = MapImages.fetch(
                        context,
                        slot,
                        // The first picture small, so it is there soon; then the larger ones ahead of the view.
                        if (ahead && image?.covers(wanted) == true) {
                            wanted.ahead(lastAsked?.x, lastAsked?.y)
                        } else if (ahead && image != null && !zoomed(wanted)) {
                            wanted.ahead(null, null)
                        } else {
                            wanted.withMargin()
                        }.also { lastAsked = wanted },
                        onQuick = if (withQuick) {
                            { quick ->
                                image = quick
                                fresh = true
                                status = MapImageStatus.Ready
                            }
                        } else {
                            null
                        },
                        // rv186: no phone picture: the watch draws it itself meanwhile ("Loading map…").
                        onDrawing = { if (image == null) status = MapImageStatus.Drawing },
                        source = source,
                        extra = ahead && covered,
                    )
                    // One ahead is given up once the view leaves what is there: then the missing one counts.
                    val result = if (ahead && covered) {
                        unlessEnded({ ask() }) { snapshotFlow { viewState.value }.first { it == null || image?.covers(it) != true } } ?: MapImageResult(null, MapImageStatus.Waiting)
                    } else {
                        ask()
                    }
                    if (result.image != null) {
                        image = result.image
                        fresh = true
                        status = MapImageStatus.Ready
                        failures = 0
                        // On with the larger one where the view rests on the small one; a picture that
                        // does not do for the view it was asked for (smaller than asked) is not asked for again.
                        val done = covered || image?.covers(wanted) != true
                        if (!ahead || (done && viewState.value == wanted)) break
                        // Still zooming: not a picture for every step of the crown.
                        if (viewState.value?.let { zoomed(it) } == true) delay(MAP_IMAGE_DEBOUNCE_MILLIS)
                        continue
                    }
                    if (covered) {
                        // Only the one ahead is missing: nothing to say, a pause, then with the next move again.
                        Log.i(MapImages.TAG, "watch: slot=$slot no picture ahead (${result.status})")
                        withTimeoutOrNull(AHEAD_RETRY_MILLIS) { snapshotFlow { viewState.value }.first { it == null || image?.covers(it) != true } }
                        break
                    }
                    failures++
                    if (!source.retryByItself()) {
                        // rv186: without the phone nothing is tried again by itself (no loop): the
                        // problem is shown at once and only the user's "Try again" asks again.
                        status = result.status
                        Log.i(MapImages.TAG, "watch: slot=$slot failure $failures (${result.status}) without the phone, waiting for the user")
                        // With an older picture on screen there is no "Try again": moving the map on asks again, after a pause.
                        unlessEnded({ retries.receive() }) {
                            if (!ahead || image == null) awaitCancellation()
                            delay(AHEAD_RETRY_MILLIS)
                            snapshotFlow { viewState.value }.first { it != null && it != wanted }
                        }
                        source.userAsked(WatchStore.phoneReachable(context))
                        Log.i(MapImages.TAG, "watch: slot=$slot asked again by the user, phone ${if (source.usesPhone) "there" else "absent"}")
                        failures = MapImageRetry.QUIET_RETRIES
                        status = MapImageStatus.Waiting
                        continue
                    }
                    // The first failure is retried quietly: the map keeps loading meanwhile.
                    val shown = MapImageRetry.showProblem(result.status, failures)
                    status = if (shown) result.status else MapImageStatus.Waiting
                    Log.i(MapImages.TAG, "watch: slot=$slot failure $failures (${result.status}), ${if (shown) "shown" else "retried quietly"}")
                    // A quick picture or a near one stays shown. A tap on "Try again" asks at once.
                    if (withTimeoutOrNull(MapImageRetry.pauseAfter(failures)) { retries.receive() } != null) {
                        Log.i(MapImages.TAG, "watch: slot=$slot asked again by the user")
                        // Shimmers again while asked; a failure of this try is shown at once.
                        failures = MapImageRetry.QUIET_RETRIES
                        status = MapImageStatus.Waiting
                    }
                }
            }
        } finally {
            source.close()
        }
    }
    val sharp = view != null && image?.covers(view) == true
    return MapImageState(image, status, retry = { retries.trySend(Unit) }, sharp = sharp, fresh = fresh)
}

/**
 * One short line on how the map picture of the phone is coming along, shown while there is
 * none: "Map from phone…" with a soft shimmer while it loads (also while a failure is retried
 * quietly), "Loading map…" while the watch draws it itself (rv186), "No phone connected", or "Map not loaded · Try again", which asks again on a tap
 * ([onRetry]); nothing once it is there.
 */
@Composable
fun MapImageStatusLine(status: MapImageStatus, modifier: Modifier = Modifier, onRetry: (() -> Unit)? = null) {
    val text = when (status) {
        MapImageStatus.Ready -> return
        MapImageStatus.Waiting -> R.string.map_from_phone
        MapImageStatus.Drawing -> R.string.map_drawing
        MapImageStatus.NoPhone -> R.string.map_no_phone
        MapImageStatus.NoAnswer, MapImageStatus.NotDrawn -> R.string.map_retry
    }
    val canRetry = onRetry != null && (status == MapImageStatus.NoAnswer || status == MapImageStatus.NotDrawn)
    val pill = modifier
        .clip(RoundedCornerShape(50))
        .background(Color.Black.copy(alpha = 0.55f))
    Text(
        stringResource(text),
        style = MaterialTheme.typography.labelSmall,
        color = if (canRetry) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        maxLines = 1,
        modifier = when {
            canRetry -> pill.clickable { onRetry?.invoke() }
            // Loading: the band of light sweeps over it (still with animations off).
            status == MapImageStatus.Waiting || status == MapImageStatus.Drawing -> pill.watchShimmer()
            else -> pill
        }.padding(horizontal = 8.dp, vertical = if (canRetry) 4.dp else 2.dp),
    )
}

/**
 * rv191: the picture shown before [image] while [image] fades in over it ([previous], drawn
 * under at full strength, so nothing behind shows through) and how far the fade is ([progress]
 * 0..1, read while drawing, so only the drawing repeats during the fade and nothing after it).
 */
class MapFade(private val previousState: State<MapImage?>, private val progressState: State<Float>) {
    val previous: MapImage? get() = previousState.value

    /** The strength to draw the new picture with: [progress] while fading, else 1. */
    val alpha: Float get() = if (previousState.value != null) progressState.value else 1f
}

/**
 * rv191: fades a new map picture in over the one before ("Karte weich einblenden", on by
 * default; see [mapFadeWanted]): only a [fresh] one (just drawn, not from the cache), never in
 * ambient mode or with the watch's animations off; with the setting off the new picture simply
 * replaces the old one, as before.
 */
@Composable
fun rememberMapFade(image: MapImage?, fresh: Boolean): MapFade {
    val setting by WatchStore.mapFade.collectAsState()
    val ambient = LocalAmbientModeManager.current?.currentAmbientMode is AmbientMode.Ambient
    val on = setting && rememberWatchAnimationsOn()
    val wanted = rememberUpdatedState(Triple(on, ambient, fresh))
    val shown = remember { mutableStateOf(image) }
    val previous = remember { mutableStateOf<MapImage?>(null) }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(image) {
        val old = shown.value
        shown.value = image
        val (fadeOn, inAmbient, isFresh) = wanted.value
        if (!mapFadeWanted(fadeOn, inAmbient, old, image, isFresh)) {
            previous.value = null
            progress.snapTo(1f)
            return@LaunchedEffect
        }
        // A fade cut short by a newer picture starts again from the one shown in its middle.
        previous.value = old
        progress.snapTo(0f)
        progress.animateTo(1f, tween(MAP_FADE_MILLIS, easing = LinearOutSlowInEasing))
        previous.value = null
    }
    return remember { MapFade(previous, progress.asState()) }
}

/**
 * Draws [image] under a view whose middle is the world point ([viewX], [viewY]) with
 * [pixelsPerUnit] screen pixels per unit of the world (see WebMercator), stretched over the
 * area the phone drew ([MapImage.frame], see [MapFrame.placement]) wherever that lies in the view.
 */
fun DrawScope.drawMapImage(image: MapImage, viewX: Double, viewY: Double, pixelsPerUnit: Double, alpha: Float = 1f) {
    val place = image.frame.placement(viewX, viewY, pixelsPerUnit, size.width.toDouble(), size.height.toDouble())
    // Far too small or too large to tell anything (a zoom far from the picture's): not drawn.
    if (place.width < 8 || place.width > MAX_DRAWN_PIXELS || place.height > MAX_DRAWN_PIXELS) return
    val left = place.left.roundToInt()
    val top = place.top.roundToInt()
    drawImage(
        image.bitmap,
        srcOffset = IntOffset.Zero,
        srcSize = IntSize(image.bitmap.width, image.bitmap.height),
        dstOffset = IntOffset(left, top),
        // From the rounded edges, so neighbouring pixels of the screen are not left out.
        dstSize = IntSize((place.left + place.width).roundToInt() - left, (place.top + place.height).roundToInt() - top),
        alpha = alpha,
        filterQuality = FilterQuality.Low,
    )
}

/** The small "© OpenStreetMap" of the map data, measured to be drawn with [drawMapAttribution]. */
fun TextMeasurer.measureAttribution(text: String, dark: Boolean): TextLayoutResult =
    measure(text, TextStyle(color = if (dark) Color(0xFFBDBDBD) else Color(0xFF424242), fontSize = 8.sp))

/**
 * Draws the attribution [text] on a ground of its own (opaque enough that a label of the
 * picture under it does not run through it, #149): small at the bottom edge (rv142; never over
 * the middle of the map) or, with [corner], in the upper left corner of a small map in a card
 * (the foot often has the station sign of the target).
 */
fun DrawScope.drawMapAttribution(text: TextLayoutResult, dark: Boolean, corner: Boolean = false) {
    val pad = 2.dp.toPx()
    val textSize = Size(text.size.width.toFloat(), text.size.height.toFloat())
    val topLeft = if (corner) {
        Offset(8.dp.toPx(), 5.dp.toPx())
    } else {
        Offset(size.width / 2 - textSize.width / 2, size.height - textSize.height - 7.dp.toPx())
    }
    drawRoundRect(
        color = if (dark) Color.Black.copy(alpha = ATTRIBUTION_GROUND_ALPHA) else Color.White.copy(alpha = ATTRIBUTION_GROUND_ALPHA),
        topLeft = Offset(topLeft.x - pad, topLeft.y),
        size = Size(textSize.width + 2 * pad, textSize.height),
        cornerRadius = CornerRadius(textSize.height / 2),
    )
    drawText(text, topLeft = topLeft)
}

// The ground of "© OpenStreetMap": almost opaque, so it reads over any label of the picture.
private const val ATTRIBUTION_GROUND_ALPHA = 0.85f

// The view rests this long before a new picture is asked for: a zoom or a drag ends first.
const val MAP_IMAGE_DEBOUNCE_MILLIS = 400L

// The pause after a picture ahead did not come, unless the view leaves what is there.
private const val AHEAD_RETRY_MILLIS = 5_000L

// The phone draws a quick picture first while less than this share of the view is shown.
private const val QUICK_BELOW_OVERLAP = 0.9
private const val MAX_DRAWN_PIXELS = 16_000.0
