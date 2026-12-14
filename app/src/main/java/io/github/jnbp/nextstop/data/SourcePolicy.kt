package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeout

/*
 * rv82: how long a request may take and who is waited for, in one place for every flow that
 * waits on the network (departures, a ride, a journey, its pages, the widget, the watch). Before,
 * each screen and client had its own numbers (connections of 10 s, reads of 20 to 25 s, a
 * backend asked alone with no limit but those) and several waited for every source they asked,
 * also one that does not cover the place or hangs. The rules now:
 *
 * - A source that covers the place asked about is waited for; one that does not (a regional
 *   provider far from its area, another feed's twin of a station, the extra tracks of a train)
 *   only adds what it has by a short grace after the covered answer (see gatherAnswers).
 * - Several answers of equal rank (the stops of a "nearby" board) are shown as they come
 *   (see gatherAsTheyCome), not after the slowest.
 * - The same request asked twice at once is sent once (see [InFlight]).
 * - Every request has an end: a backend asked alone gets [SOLE_SOURCE_CAP_MILLIS].
 */
object SourcePolicy {
    /** How long a connection may take to be made (the VBB API asks for 10 s and keeps its own). */
    const val CONNECT_MILLIS = 6_000

    /** How long a read may stall, for every request but a journey search. */
    const val READ_MILLIS = 12_000

    /** The same for a journey search, which servers take longer to answer (MOTIS especially). */
    const val JOURNEY_READ_MILLIS = 25_000

    /**
     * The most a backend asked alone (a ride, a refresh, a further page: they go back to the one
     * that made them) may take in a flow someone waits for; then the screen keeps what it shows
     * and asks again in its next round.
     */
    const val SOLE_SOURCE_CAP_MILLIS = 15_000L

    /**
     * The same for a journey search asked of one backend alone (a further page, Transitous outside
     * the VBB area): its read timeout and a little more, so the cut never comes before the server's.
     */
    const val JOURNEY_CAP_MILLIS = JOURNEY_READ_MILLIS + 5_000L

    /** How long an extra (see the top of this file) may come after the covered answer. */
    const val EXTRA_GRACE_MILLIS = 1_500L

    /**
     * The same for the extras of a departures board (a stop of another provider, another feed's
     * twin of the station): shorter, as a board stands while its extras that come late show
     * their answer of the round before (see RoutingSource.departuresNow).
     */
    const val BOARD_EXTRA_GRACE_MILLIS = 600L

    /** Answers that come this close together are shown together (one change of the list, not several). */
    const val SETTLE_MILLIS = 300L

    /**
     * True when [source] has data for a position: a local provider in its area, a wide one
     * (Transitous) wherever it has feeds (inWideArea). The one rule of coverage, for the choice of the provider and
     * for which answers are waited for.
     */
    fun covers(source: DataSource, latitude: Double, longitude: Double): Boolean =
        source.area?.invoke(latitude, longitude) ?: inWideArea(latitude, longitude)
}

/**
 * The same blocking request asked again while it is on its way waits for that one instead of
 * being sent a second time (rv82: the board, "nearby", the map card, a widget and the watch ask
 * for the same departures within a second; each went to the server). Keyed by the address; the
 * answer or the failure goes to every caller. Nothing is kept once it is done (the clients keep
 * their own short-lived caches).
 */
class InFlight<V> {
    private val running = ConcurrentHashMap<String, CompletableFuture<V>>()

    /** Requests on their way now; for tests. */
    val size: Int get() = running.size

    /** The answer of [load] for [key]; while one runs for [key], its answer. */
    fun get(key: String, load: () -> V): V {
        val mine = CompletableFuture<V>()
        val known = running.putIfAbsent(key, mine)
        if (known != null) {
            return try {
                known.get()
            } catch (e: ExecutionException) {
                throw e.cause ?: e
            }
        }
        try {
            val value = load()
            mine.complete(value)
            return value
        } catch (e: Throwable) {
            mine.completeExceptionally(e)
            throw e
        } finally {
            running.remove(key, mine)
        }
    }
}

/**
 * The time a flow took to its first result and to its end, in the log of debug and staging
 * builds only (rv82, tag "Timing"): the name of the flow, counts and milliseconds, never a place
 * or a stop. Release builds write nothing (see DiagLog.debugToLogcat).
 */
class FlowTiming(private val flow: String, private val clock: () -> Long = System::nanoTime) {
    private val started = clock()

    @Volatile
    private var firstMillis = -1L

    /** Milliseconds from the start to the first result; -1 before one. */
    val toFirst: Long get() = firstMillis

    private fun since(): Long = (clock() - started) / 1_000_000

    /** The first [count] results are shown; later calls are ignored. */
    fun first(count: Int) {
        if (firstMillis >= 0) return
        firstMillis = since()
        if (DiagLog.debugToLogcat) DiagLog.d(TIMING_TAG) { "$flow: first $count in $firstMillis ms" }
    }

    /** The flow ended with [count] results ([failed]: without an answer); the milliseconds it took. */
    fun done(count: Int, failed: Boolean = false): Long {
        val took = since()
        if (firstMillis < 0 && !failed) firstMillis = took
        if (DiagLog.debugToLogcat) DiagLog.d(TIMING_TAG) { "$flow: ${if (failed) "failed" else "done, $count"} in $took ms" }
        return took
    }
}

private const val TIMING_TAG = "Timing"

/**
 * The answer of [block] within [millis], else [LateAnswerException] (an IOException: the
 * provider counts as not reached, see RoutingSource.reached). The request runs in [scope]: the
 * clients block on their connections, which a timeout cannot cut, so it runs on and its late
 * answer is dropped (the cache of the client may keep it for the next ask).
 */
suspend fun <T> withinCap(millis: Long, what: String = "request", scope: CoroutineScope = CAP_SCOPE, block: suspend () -> T): T {
    val running = scope.async { block() }
    return try {
        withTimeout(millis) { running.await() }
    } catch (e: TimeoutCancellationException) {
        running.cancel()
        throw LateAnswerException(what, millis)
    } catch (e: CancellationException) {
        running.cancel()
        throw e
    }
}

// The requests held to a cap (see withinCap); each is a Job of its own.
private val CAP_SCOPE = CoroutineScope(SupervisorJob() + Dispatchers.IO)

/**
 * [inner] with an end to every request (rv82): a provider asked directly, without a chain that
 * cuts it (Transitous outside the VBB area: departures, rides, refreshes, further pages), gets
 * [capMillis] for each request, a journey search [journeyCapMillis]. Before, only the read
 * timeout of its connection (25 s per stalled read) ended a hanging request.
 */
class CappedSource(
    private val inner: TransitSource,
    private val capMillis: Long = SourcePolicy.SOLE_SOURCE_CAP_MILLIS,
    private val journeyCapMillis: Long = SourcePolicy.JOURNEY_CAP_MILLIS,
) : TransitSource by inner {
    private suspend fun <T> capped(block: suspend () -> T): T = withinCap(capMillis, "source", block = block)

    override suspend fun nearbyStops(latitude: Double, longitude: Double, results: Int): List<Stop> =
        capped { inner.nearbyStops(latitude, longitude, results) }

    override suspend fun departures(stopId: String, results: Int, products: Set<String>, time: OffsetDateTime?): List<Departure> =
        capped { inner.departures(stopId, results, products, time) }

    override suspend fun stopLines(stopId: String): List<StopLine> = capped { inner.stopLines(stopId) }

    override suspend fun lineDepartures(stopId: String, line: String, product: String): List<Departure> =
        capped { inner.lineDepartures(stopId, line, product) }

    override suspend fun tripStopovers(tripId: String): List<Stopover> = capped { inner.tripStopovers(tripId) }

    override suspend fun tripCourse(tripId: String): TripCourse = capped { inner.tripCourse(tripId) }

    override suspend fun refreshJourney(refreshToken: String, stopovers: Boolean, polylines: Boolean): Journey? =
        capped { inner.refreshJourney(refreshToken, stopovers, polylines) }

    override suspend fun journeys(
        from: Stop,
        to: Stop,
        options: SearchOptions,
        results: Int,
        departure: OffsetDateTime?,
        arrival: OffsetDateTime?,
    ): JourneyPage = withinCap(journeyCapMillis, "journeys") { inner.journeys(from, to, options, results, departure, arrival) }

    override suspend fun earlierJourneys(from: Stop, to: Stop, options: SearchOptions, earlierRef: String, results: Int): JourneyPage =
        withinCap(journeyCapMillis, "journeys") { inner.earlierJourneys(from, to, options, earlierRef, results) }

    override suspend fun laterJourneys(from: Stop, to: Stop, options: SearchOptions, laterRef: String, results: Int): JourneyPage =
        withinCap(journeyCapMillis, "journeys") { inner.laterJourneys(from, to, options, laterRef, results) }
}
