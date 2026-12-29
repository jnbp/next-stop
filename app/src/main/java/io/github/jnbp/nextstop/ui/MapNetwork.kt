package io.github.jnbp.nextstop.ui

import android.content.Context
import android.os.Looper
import io.github.jnbp.nextstop.data.ByteCountStream
import io.github.jnbp.nextstop.data.NetCount
import io.github.jnbp.nextstop.data.NetKind
import okhttp3.Dispatcher
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.asResponseBody
import okio.buffer
import okio.source
import org.maplibre.android.MapLibre
import org.maplibre.android.module.http.HttpRequestUtil
import org.maplibre.android.offline.OfflineManager

/*
 * How MapLibre loads its tiles, fonts and signs: with a larger store on the phone than its own
 * 50 MB, so the map of a long ride, of home and of the last days stays and is not loaded again
 * (the store throws out what was used longest ago), and with its downloads counted (see NetCount).
 */

// The store of the map on the phone, in bytes.
private const val MAP_STORE_BYTES = 200L * 1024 * 1024

// As MapLibre sets up its own client: so many requests to the tile server at once.
private const val MAP_REQUESTS_AT_ONCE = 20

@Volatile
private var mapNetworkReady = false

/** Sets up MapLibre (every use of it starts here), the first time also its store and its counted downloads; main thread. */
internal fun startMapLibre(context: Context) {
    MapLibre.getInstance(context)
    if (mapNetworkReady || Looper.myLooper() != Looper.getMainLooper()) return
    mapNetworkReady = true
    HttpRequestUtil.setOkHttpClient(
        OkHttpClient.Builder()
            .dispatcher(Dispatcher().apply { maxRequestsPerHost = MAP_REQUESTS_AT_ONCE })
            .addNetworkInterceptor(MapCounter)
            .build(),
    )
    OfflineManager.getInstance(context.applicationContext).setMaximumAmbientCacheSize(MAP_STORE_BYTES, null)
}

/** Counts what comes over the line for the map, before it is unpacked. */
private object MapCounter : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val response = chain.proceed(chain.request())
        val body = response.body ?: return response
        val counted: ResponseBody = ByteCountStream(body.byteStream()) { NetCount.add(NetKind.Map, it) }
            .source().buffer().asResponseBody(body.contentType(), body.contentLength())
        return response.newBuilder().body(counted).build()
    }
}
