package io.github.jnbp.nextstop.wear.data

import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.Style
import org.maplibre.android.snapshotter.MapSnapshot
import org.maplibre.android.snapshotter.MapSnapshotter

/**
 * rv186: the map picture drawn on the watch itself, when no phone draws it (see
 * [watchDrawsMapItself]): MapLibre's MapSnapshotter in the style of the phone's picture
 * ([ownMapStyleUrl]) at the camera and size of the request, as WatchMapImages on the phone does
 * (without the station details the phone draws on top; the map draws its stops over it anyway).
 * One picture at a time, each on a new snapshotter that is let go afterwards, so nothing of
 * MapLibre stays busy once the map is closed. MapSnapshotter lives on the main thread.
 */
object WatchMapRenderer {
    private val main = Handler(Looper.getMainLooper())

    // Main thread only.
    private var mapLibreReady = false

    /** The picture of [request], or null when it could not be drawn in [OWN_RENDER_TIMEOUT_MILLIS] (no network, no GL, ...). */
    suspend fun render(context: Context, request: MapImageRequest): Pair<MapFrame, Bitmap>? {
        val app = context.applicationContext
        val logicalWidth = ownLogicalSide(request.width, request.pixelRatio)
        val logicalHeight = ownLogicalSide(request.height, request.pixelRatio)
        val started = System.currentTimeMillis()
        Log.i(MapImages.TAG, "watch: drawing the picture itself ${request.width}x${request.height} zoom=${"%.2f".format(request.zoom)} dark=${request.dark}")
        val bitmap = withTimeoutOrNull(OWN_RENDER_TIMEOUT_MILLIS) {
            snapshot(app, request, logicalWidth, logicalHeight)
        }
        if (bitmap == null) {
            Log.w(MapImages.TAG, "watch: own picture not drawn after ${System.currentTimeMillis() - started} ms")
            return null
        }
        Log.i(MapImages.TAG, "watch: own picture drawn ${bitmap.width}x${bitmap.height} in ${System.currentTimeMillis() - started} ms")
        val frame = MapFrame.drawn(request.latitude, request.longitude, request.zoom, logicalWidth.toDouble(), logicalHeight.toDouble(), request.dark)
        return frame to bitmap
    }

    private suspend fun snapshot(context: Context, request: MapImageRequest, logicalWidth: Int, logicalHeight: Int): Bitmap? =
        suspendCancellableCoroutine { continuation ->
            var used: MapSnapshotter? = null
            fun letGo() {
                try {
                    used?.cancel()
                } catch (e: Exception) {
                    // Already done.
                }
                used = null
            }
            main.post {
                if (!continuation.isActive) return@post
                try {
                    if (!mapLibreReady) {
                        MapLibre.getInstance(context)
                        mapLibreReady = true
                    }
                    val camera = CameraPosition.Builder()
                        .target(LatLng(request.latitude, request.longitude))
                        .zoom(request.zoom)
                        .bearing(0.0)
                        .tilt(0.0)
                        .build()
                    val options = MapSnapshotter.Options(logicalWidth, logicalHeight)
                        .withPixelRatio(request.pixelRatio.toFloat())
                        .withStyleBuilder(Style.Builder().fromUri(ownMapStyleUrl(request.dark)))
                        .withCameraPosition(camera)
                        .withLogo(false)
                    // Without MapLibre's own attribution: the map writes "© OpenStreetMap" where the round screen shows it.
                    val snapshotter = object : MapSnapshotter(context, options) {
                        override fun addOverlay(mapSnapshot: MapSnapshot) = Unit
                    }
                    used = snapshotter
                    snapshotter.start(
                        { snapshot ->
                            val copy: Bitmap? = try {
                                snapshot.bitmap.copy(Bitmap.Config.ARGB_8888, false)
                            } catch (e: RuntimeException) {
                                null
                            }
                            // Let go after the callback has returned, not from within it.
                            main.post { letGo() }
                            if (continuation.isActive) continuation.resume(copy)
                        },
                        { error ->
                            Log.w(MapImages.TAG, "watch: own snapshot failed: $error")
                            main.post { letGo() }
                            if (continuation.isActive) continuation.resume(null)
                        },
                    )
                } catch (e: Exception) {
                    // MapLibre not available, no GL context, ...: the sketch stays.
                    Log.w(MapImages.TAG, "watch: own snapshotter failed", e)
                    letGo()
                    if (continuation.isActive) continuation.resume(null)
                }
            }
            continuation.invokeOnCancellation { main.post { letGo() } }
        }
}
