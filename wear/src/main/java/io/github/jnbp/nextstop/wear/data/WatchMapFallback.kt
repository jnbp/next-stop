package io.github.jnbp.nextstop.wear.data

import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull

/*
 * rv186: the map picture without the phone. The phone draws the map pictures of the watch (see
 * [MapImages]); when no phone answers with one (none connected, no answer in time, or it could not
 * draw it), the watch draws the same picture itself with MapLibre (WatchMapRenderer): the style of
 * the phone's picture, light or dark, at the same camera and size. Only while a map is on screen:
 * the map asks for it, nothing in the background. Without network or with MapLibre failing the
 * sketch of the stops stays, as before.
 */

/** How the last request for a map picture went, for the status line of a map. */
enum class MapImageStatus {
    /** Asked, the answer not there yet. */
    Waiting,

    /** The picture arrived. */
    Ready,

    /** rv186: no picture from the phone; the watch draws it itself (see [watchDrawsMapItself]). */
    Drawing,

    /** No phone with Next Stop is connected: the message could not be sent. */
    NoPhone,

    /** Sent, but no answer in time (an older phone app, the phone asleep, the app stopped). */
    NoAnswer,

    /** The phone answered without a picture (no network there, the style or tiles not loaded), or it could not be read. */
    NotDrawn,
}

/** rv186: whether the watch draws the map picture itself after the phone's answer [status]. */
fun watchDrawsMapItself(status: MapImageStatus): Boolean = when (status) {
    MapImageStatus.NoPhone, MapImageStatus.NoAnswer, MapImageStatus.NotDrawn -> true
    MapImageStatus.Ready, MapImageStatus.Waiting, MapImageStatus.Drawing -> false
}

/**
 * The status to show after the watch tried to draw the picture itself: the phone's [phoneStatus]
 * when its own try failed too ([drawn] false), else [MapImageStatus.Ready].
 */
fun statusAfterOwnDrawing(phoneStatus: MapImageStatus, drawn: Boolean): MapImageStatus =
    if (drawn) MapImageStatus.Ready else phoneStatus

/** The logical side (before the pixel ratio) of a picture [pixels] wide at [ratio], as the phone takes it. */
fun ownLogicalSide(pixels: Int, ratio: Double): Int =
    max(1, (pixels / ratio.coerceAtLeast(MIN_RATIO)).roundToInt())

/** The style the watch draws in: dark in the watch's own style (an asset, as the phone's), light as the phone's map. */
fun ownMapStyleUrl(dark: Boolean): String = if (dark) WATCH_DARK_MAP_STYLE_URL else WATCH_LIGHT_MAP_STYLE_URL

/** The phone's light map (OpenFreeMap Positron), as LIGHT_MAP_STYLE_URL of the phone app. */
const val WATCH_LIGHT_MAP_STYLE_URL = "https://tiles.openfreemap.org/styles/positron"

/** The watch's dark map style, a copy of the phone's asset watch-map-dark.json (checked by WatchMapFallbackTest). */
const val WATCH_DARK_MAP_STYLE_URL = "asset://watch-map-dark.json"

/** The longest the watch waits for its own picture (style and tiles over the watch's network). */
const val OWN_RENDER_TIMEOUT_MILLIS = 30_000L

/**
 * How long a phone that is there may stay silent (no quick picture, no answer) before the watch
 * draws as well: a warm phone sends its quick picture within a second or two, a cold one within
 * about five.
 */
const val PHONE_PATIENCE_MILLIS = 6_000L

/**
 * One picture from the [phone] or, where that does not come, made by the watch ([own]): the answer
 * of the phone (null: not waited for any more) and the own picture (null: none made or needed).
 * The phone tells of a first sign of life through its argument (its quick picture): then it is
 * waited for alone. Silent for [patienceMillis], the watch starts beside it (own(true)); the
 * first picture that is [good] ends the other. A phone that answers without one is followed by
 * own(false). The own picture is made once at most, so nothing goes on and on.
 */
internal suspend fun <P : Any, O : Any> pictureRace(
    patienceMillis: Long,
    phone: suspend (seen: () -> Unit) -> P,
    good: (P) -> Boolean,
    own: suspend (silent: Boolean) -> O?,
): Pair<P?, O?> = coroutineScope {
    val sign = CompletableDeferred<Unit>()
    val asked = async { phone { sign.complete(Unit) } }
    withTimeoutOrNull(patienceMillis) {
        select<Unit> {
            asked.onJoin { }
            sign.onJoin { }
        }
    }
    if (asked.isCompleted || sign.isCompleted) {
        val answer = asked.await()
        return@coroutineScope answer to if (good(answer)) null else own(false)
    }
    val drawing = async { own(true) }
    select<Unit> {
        asked.onJoin { }
        drawing.onJoin { }
    }
    if (asked.isCompleted) {
        val answer = asked.await()
        if (good(answer)) {
            drawing.cancel()
            return@coroutineScope answer to null
        }
        return@coroutineScope answer to drawing.await()
    }
    val drawn = drawing.await()
    if (drawn != null) {
        asked.cancel()
        return@coroutineScope null to drawn
    }
    asked.await() to null
}

private const val MIN_RATIO = 0.5

/**
 * rv186: where one map on screen takes its picture from, for as long as it is open. A watch
 * without a phone never asks one: the map checks once on opening ([phoneConnected]) and then
 * draws at once ([askPhone] false). A phone that fails once (no answer, no picture, gone) is
 * not asked again by this map: the watch draws itself from then on. Without the phone a failed
 * picture is not tried again by itself (no loop; the user's "Try again" asks, [userAsked]),
 * and once the map is closed ([close]) nothing is asked or drawn any more.
 */
class MapPictureSource(phoneConnected: Boolean) {
    private var phoneGone = !phoneConnected
    private var closed = false

    /** Whether the phone is still asked by this map. */
    val usesPhone: Boolean get() = !closed && !phoneGone

    /** The requests sent to the phone so far. */
    var phoneRequests = 0
        private set

    /** Whether the next try asks the phone (and counts it as asked). */
    fun askPhone(): Boolean {
        if (closed || phoneGone) return false
        phoneRequests++
        return true
    }

    /** After the phone answered with [status]: a failure of any kind means it is not asked again. */
    fun phoneAnswered(status: MapImageStatus) {
        if (status != MapImageStatus.Ready) phoneGone = true
    }

    /** Whether the watch draws the picture itself now: no phone asked, or the phone gave none. */
    fun drawOwn(phoneStatus: MapImageStatus?): Boolean =
        !closed && (phoneStatus == null || watchDrawsMapItself(phoneStatus))

    /** Whether a failed try is repeated by itself after a pause: only while the phone is still asked. */
    fun retryByItself(): Boolean = !closed && !phoneGone

    /** The user tapped "Try again": the phone is checked once more ([phoneConnected]). */
    fun userAsked(phoneConnected: Boolean) {
        if (!closed) phoneGone = !phoneConnected
    }

    /** The map is gone: no more requests, no more pictures. */
    fun close() {
        closed = true
    }

    /** The status to show when neither picture came: with the phone asked its own, else "not loaded · Try again". */
    fun failedStatus(phoneStatus: MapImageStatus?): MapImageStatus =
        if (phoneStatus == null || phoneStatus == MapImageStatus.NoPhone) MapImageStatus.NotDrawn else phoneStatus
}
