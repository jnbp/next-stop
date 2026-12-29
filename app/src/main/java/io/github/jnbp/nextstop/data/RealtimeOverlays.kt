package io.github.jnbp.nextstop.data

import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.time.OffsetDateTime
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The realtime overlays of the app (see RealtimeOverlay): what each source answered lately,
 * shared by the whole process (the app, its trip service), and the overlay of rides and boards
 * with it.
 *
 * Battery and smoothness: a source is only asked when the app shows rides or a board of its
 * region (a response of Transitous arrives, see [journeys] with fetched = true) and [allowed]
 * says so (the app in front, or a Live-Fahrt running) - never on a timer of its own. Each feed
 * is downloaded at most every [OverlaySource.minIntervalMillis] by one request for the whole
 * app (VBB allows 7 a minute), read as a stream off the main thread, and only the trips shown
 * are kept. Over mobile data a feed comes far less often and only up to a daily limit, and never
 * for a ride that is over or hours ahead (see FeedPace.kt): Transitous reads the same feeds. What arrives is shown in place through [RideKindFixes.version] (see AppRoot).
 */
object RealtimeOverlays {
    /** Names the app towards the feeds (VBB asks for an identifying User-Agent). */
    @Volatile
    var userAgent: String = "NextStop (io.github.jnbp.nextstop; +https://github.com/jnbp/next-stop)"

    /** True while sources may be asked: the app is in front or a Live-Fahrt runs (set by the app). */
    @Volatile
    var allowed: () -> Boolean = { false }

    /** True on Wi-Fi (or a cable) that is not metered: only then are the large feeds downloaded (see OverlaySource.large; set by the app). */
    @Volatile
    var unmetered: () -> Boolean = { false }

    /** The keys of the sources that are off (see AppPrefs.overlaysDisabled); until the app sets them, those that start off. */
    @Volatile
    var disabled: Set<String> = disabledOverlays(emptySet(), emptySet())

    /** The client of an EFA server (public-transport-enabler), null in builds without the library (set by the app). */
    @Volatile
    var efaClient: (OverlaySource) -> TransitSource? = { null }

    /** How long Transitous takes to pass a feed's value on, roughly: its answer is taken as this old. */
    const val PROVIDER_LAG_MILLIS = 60_000L

    private const val TAG = "overlay"
    private const val MAX_FEED_BYTES = 80L * 1024 * 1024
    private const val MAX_SIRI_BYTES = 24L * 1024 * 1024
    private const val MAX_WANTED = 600
    private const val WANT_MILLIS = 45L * 60 * 1000
    private const val MAX_BOARD_LOOKUPS = 6
    private const val BOARD_KEEP_MILLIS = 5L * 60 * 1000
    private const val STATION_METERS = 400
    private const val LOOKUP_MILLIS = 8_000L
    // The notices of rides at the EFA servers: asked again after this, shown while this young, at most so many rides per journey.
    private const val NOTICE_ASK_MILLIS = 10L * 60 * 1000
    private const val NOTICE_KEEP_MILLIS = 30L * 60 * 1000
    private const val MAX_NOTICE_LOOKUPS = 3

    /** How long the notices of one ride may take at its EFA server (both stations and the trip search). */
    @Volatile
    internal var noticeLookupMillis = 2 * LOOKUP_MILLIS

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val counter = MutableStateFlow(0)

    /** Counts up with every answer of a source that brought something. */
    val version: StateFlow<Int> get() = counter

    fun enabled(source: OverlaySource): Boolean = source.key !in disabled

    /** What the whole feeds cost over mobile data today, for the limit of [feedDue] (a test sets its own). */
    @Volatile
    internal var meteredFeedBytes: () -> Long = { NetCount.tally.sum(NetCount.today(), NetKind.LiveFeed.key).meteredBytes }

    /** What one feed answered last: kept trips, alerts or journeys, as of [feedMillis], and how the download went. */
    class FeedState {
        @Volatile var fetchedAt = 0L
        @Volatile var feedMillis = 0L
        @Volatile var trips: Map<String, RtTripUpdate> = emptyMap()
        @Volatile var alerts: List<RtAlert> = emptyList()
        /** [alerts] by the stations they name (see overlayStopKey), so a lookup on the main thread is cheap. */
        @Volatile var alertsByStop: Map<String, List<RtAlert>> = emptyMap()
        @Volatile var journeys: List<SiriJourney> = emptyList()
        @Volatile var bytes = 0L
        @Volatile var millis = 0L
        @Volatile var entities = 0
        @Volatile var error: String? = null
        @Volatile var notModified = 0
        @Volatile var etag: String? = null
        @Volatile var lastModified: String? = null
        @Volatile var answers = 0
        @Volatile internal var running = false
    }

    private val feeds = ConcurrentHashMap<OverlaySource, FeedState>()
    // The trips (feed ids) and lines (see overlayLineKey) shown lately, by source: only those are kept of a feed.
    private val wantedTrips = ConcurrentHashMap<OverlaySource, ConcurrentHashMap<String, Long>>()
    private val wantedLines = ConcurrentHashMap<OverlaySource, ConcurrentHashMap<String, Long>>()
    // EFA boards by source, station and quarter of an hour: when asked and the departures.
    private val boards = ConcurrentHashMap<String, Pair<Long, List<Departure>>>()
    private val boardPending = ConcurrentHashMap.newKeySet<String>()
    private val stations = ConcurrentHashMap<String, String>()
    // The notices of rides at the EFA servers by ride (see rideNoticeKey): when asked and what was found.
    private val rideNotices = ConcurrentHashMap<String, Pair<Long, List<Warning>>>()
    private val noticePending = ConcurrentHashMap.newKeySet<String>()
    // When Transitous last answered for a ride (by its handle), and the value shown of it.
    private val providerSeen = ConcurrentHashMap<String, Long>()
    private val shown = ConcurrentHashMap<String, RtValue>()
    // The station of the board a departure was shown on (by its handle), for its overlay later.
    private val boardStops = ConcurrentHashMap<String, String>()

    fun state(source: OverlaySource): FeedState = feeds.getOrPut(source) { FeedState() }

    /** The value shown last of the ride or departure [tripId] (see [RtValue]); null where none is known. */
    fun shownValue(tripId: String): RtValue? = shown[tripId]

    private fun bump() {
        counter.update { it + 1 }
        RideKindFixes.touch()
    }

    private fun <K> trimmed(map: ConcurrentHashMap<K, Long>, max: Int, now: Long) {
        if (map.size <= max) return
        map.entries.removeIf { now - it.value > WANT_MILLIS }
        if (map.size > max) map.clear()
    }

    /** Asks for the trip [feedTripId] of [source] in its next downloads. */
    fun wantTrip(source: OverlaySource, feedTripId: String, now: Long = System.currentTimeMillis()) {
        val map = wantedTrips.getOrPut(source) { ConcurrentHashMap() }
        map[feedTripId] = now
        trimmed(map, MAX_WANTED, now)
    }

    /** Asks for the journeys of the line [line] of [source] in its next downloads. */
    fun wantLine(source: OverlaySource, line: String?, now: Long = System.currentTimeMillis()) {
        val key = overlayLineKey(line) ?: return
        val map = wantedLines.getOrPut(source) { ConcurrentHashMap() }
        map[key] = now
        trimmed(map, MAX_WANTED, now)
    }

    /** Downloads [source] in the background where it is due, allowed and switched on; never waits. */
    fun request(source: OverlaySource, now: Long = System.currentTimeMillis()) {
        if (source.kind == OverlayKind.Efa || !enabled(source) || !allowed()) return
        if (source.large && !unmetered()) return
        val state = state(source)
        synchronized(state) {
            if (state.running || !feedDue(now - state.fetchedAt, source.minIntervalMillis, !unmetered(), meteredFeedBytes())) return
            state.running = true
        }
        scope.launch {
            try {
                fetch(source, state)
            } finally {
                state.running = false
            }
        }
    }

    private fun fetch(source: OverlaySource, state: FeedState) {
        val started = System.nanoTime()
        val connection = URL(source.url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 10_000
            connection.readTimeout = 30_000
            connection.setRequestProperty("User-Agent", userAgent)
            // VBB counts unpacked requests against a lower limit; a feed is some MB even packed.
            connection.askPacked()
            state.etag?.let { connection.setRequestProperty("If-None-Match", it) }
            state.lastModified?.let { connection.setRequestProperty("If-Modified-Since", it) }
            val code = connection.responseCode
            state.fetchedAt = System.currentTimeMillis()
            if (code == HttpURLConnection.HTTP_NOT_MODIFIED) {
                state.notModified++
                NetCount.add(NetKind.LiveFeed, 0)
                state.error = null
                return
            }
            if (code !in 200..299) throw HttpStatusException(code)
            // A SIRI document is read as text as a whole: a smaller cap for it.
            val counted = CountingStream(connection.countedInput(NetKind.LiveFeed), if (source.kind == OverlayKind.Siri) MAX_SIRI_BYTES else MAX_FEED_BYTES)
            counted.use { input -> read(source, state, input) }
            state.etag = connection.getHeaderField("ETag")
            state.lastModified = connection.getHeaderField("Last-Modified")
            state.bytes = counted.count
            state.millis = (System.nanoTime() - started) / 1_000_000
            state.error = null
            state.answers++
            DiagLog.i(TAG) { "${source.key}: ${state.bytes / 1024} kB, ${state.entities} entities, kept ${state.trips.size + state.journeys.size + state.alerts.size} in ${state.millis} ms, heap ${heapMb()} of ${Runtime.getRuntime().maxMemory() / MB} MB" }
            bump()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            state.fetchedAt = System.currentTimeMillis()
            state.error = e.javaClass.simpleName + (e.message?.let { ": " + it.take(80) } ?: "")
            DiagLog.w(TAG) { "${source.key} failed: ${state.error}" }
        } catch (e: OutOfMemoryError) {
            // A feed too large for this device (a SIRI document is read as a whole): no crash of
            // the app from a background download; it is asked again only after its interval.
            state.fetchedAt = System.currentTimeMillis()
            state.error = "OutOfMemoryError"
            DiagLog.w(TAG) { "${source.key} failed: out of memory" }
        } finally {
            connection.disconnect()
        }
    }

    // The heap in use now, in MB (for the log: a large feed must not fill it, see GtfsRt.kt).
    private fun heapMb(): Long = Runtime.getRuntime().let { (it.totalMemory() - it.freeMemory()) / MB }

    private const val MB = 1024L * 1024

    private fun read(source: OverlaySource, state: FeedState, input: InputStream) {
        when (source.kind) {
            OverlayKind.TripFeed -> {
                val wanted = wantedTrips[source]?.keys?.toHashSet().orEmpty()
                val feed = readGtfsRt(input, RtWant(keepTrip = { it in wanted }, alerts = false))
                state.trips = feed.trips.associateBy { it.tripId!! }
                state.entities = feed.entities
                state.feedMillis = feed.timestamp?.let { it * 1000 } ?: state.fetchedAt
            }
            OverlayKind.AlertFeed -> {
                val feed = readGtfsRt(input, RtWant(keepTrip = { false }, alerts = true))
                state.alerts = feed.alerts
                state.alertsByStop = alertsByStop(feed.alerts)
                state.entities = feed.entities
                state.feedMillis = feed.timestamp?.let { it * 1000 } ?: state.fetchedAt
            }
            OverlayKind.Siri -> {
                val lines = wantedLines[source]?.keys?.toHashSet().orEmpty()
                val text = input.bufferedReader(Charsets.UTF_8).readText()
                val delivery = parseSiriEt(text) { overlayLineKey(it) in lines }
                state.journeys = delivery.journeys
                state.entities = delivery.journeys.size
                state.feedMillis = delivery.timestamp?.toInstant()?.toEpochMilli() ?: state.fetchedAt
            }
            OverlayKind.Efa -> Unit
        }
    }

    // ---- EFA boards -------------------------------------------------------------------------

    private fun boardKey(source: OverlaySource, place: Pair<Double, Double>, time: OffsetDateTime): String =
        // Places about 100 m apart are one station: the platforms of a board share its request.
        "%s|%.3f,%.3f|%d".format(java.util.Locale.ROOT, source.key, place.first, place.second, time.toEpochSecond() / (15 * 60))

    /** The board of [source] at [place] around [time] as known (when asked, departures); null where none is. */
    fun knownBoard(source: OverlaySource, place: Pair<Double, Double>, time: OffsetDateTime): Pair<Long, List<Departure>>? =
        boards[boardKey(source, place, time)]

    /** Asks [source] for its board at [place] around [time] where it is due; returns whether a request started. */
    fun requestBoard(source: OverlaySource, place: Pair<Double, Double>, time: OffsetDateTime, now: Long = System.currentTimeMillis()): Boolean {
        if (source.kind != OverlayKind.Efa || !enabled(source) || !allowed()) return false
        val key = boardKey(source, place, time)
        val known = boards[key]
        if (known != null && now - known.first < source.minIntervalMillis) return false
        val client = efaClient(source) ?: return false
        if (!boardPending.add(key)) return false
        scope.launch {
            try {
                val runs = efaBoard(client, source, place, time)
                if (runs != null) {
                    if (boards.size > 200) boards.entries.removeIf { System.currentTimeMillis() - it.value.first > BOARD_KEEP_MILLIS }
                    boards[key] = System.currentTimeMillis() to runs
                    state(source).apply {
                        fetchedAt = System.currentTimeMillis()
                        answers++
                        entities = runs.size
                        error = null
                    }
                    bump()
                }
            } finally {
                boardPending.remove(key)
            }
        }
        return true
    }

    private suspend fun efaBoard(client: TransitSource, source: OverlaySource, place: Pair<Double, Double>, time: OffsetDateTime): List<Departure>? {
        val started = System.nanoTime()
        return try {
            withTimeoutOrNull(LOOKUP_MILLIS) {
                val station = efaStation(client, source, place) ?: return@withTimeoutOrNull emptyList()
                client.departures(station, 60, PRODUCT_KEYS.toSet(), time.minusMinutes(KIND_MATCH_MINUTES + 2))
            }.also { state(source).millis = (System.nanoTime() - started) / 1_000_000 }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            state(source).apply {
                fetchedAt = System.currentTimeMillis()
                error = e.javaClass.simpleName
            }
            DiagLog.w(TAG) { "${source.key} board failed: ${e.javaClass.simpleName}" }
            null
        }
    }

    // The station of [source] at [place] (within STATION_METERS), as found once; null where none is.
    private suspend fun efaStation(client: TransitSource, source: OverlaySource, place: Pair<Double, Double>): String? {
        val stationKey = "%s|%.4f,%.4f".format(java.util.Locale.ROOT, source.key, place.first, place.second)
        stations[stationKey]?.let { return it }
        return client.nearbyStops(place.first, place.second, 3)
            .firstOrNull { stop -> stop.position?.let { spotMeters(place, it) <= STATION_METERS } ?: ((stop.distanceMeters ?: 0) <= STATION_METERS) }?.id?.also {
                if (stations.size > 300) stations.clear()
                stations[stationKey] = it
            }
    }

    // ---- Notices of rides at the EFA servers --------------------------------------------------

    // The EFA server asked for the notices of [leg]: the most local one where it is boarded, switched on.
    private fun noticeSource(leg: Leg): OverlaySource? {
        val place = leg.fromPlace?.position ?: return null
        return OverlaySource.entries.firstOrNull { it.kind == OverlayKind.Efa && it.area(place.first, place.second) && enabled(it) }
    }

    // A ride as its notices are kept: server, line, where it is boarded and left, planned departure.
    private fun rideNoticeKey(source: OverlaySource, leg: Leg): String? {
        val from = leg.fromPlace?.position ?: return null
        val to = leg.toPlace?.position ?: return null
        val line = overlayLineKey(leg.line) ?: return null
        val planned = (leg.plannedDeparture ?: leg.departure).toEpochSecond() / 60
        return "%s|%s|%.3f,%.3f|%.3f,%.3f|%d".format(java.util.Locale.ROOT, source.key, line, from.first, from.second, to.first, to.second, planned)
    }

    /** The notices the EFA server of [leg] had for it lately; empty where none are known. */
    private fun knownRideNotices(leg: Leg, now: Long): List<Warning> {
        val source = noticeSource(leg) ?: return emptyList()
        val (asked, notices) = rideNotices[rideNoticeKey(source, leg) ?: return emptyList()] ?: return emptyList()
        return if (now - asked > NOTICE_KEEP_MILLIS) emptyList() else notices
    }

    // True when the notices of [leg] are due at its EFA server: allowed, switched on, not asked lately nor running.
    private fun noticeDue(leg: Leg, now: Long): Pair<OverlaySource, String>? {
        if (leg.walking || !allowed()) return null
        val source = noticeSource(leg) ?: return null
        val key = rideNoticeKey(source, leg) ?: return null
        val known = rideNotices[key]
        if (known != null && now - known.first < NOTICE_ASK_MILLIS) return null
        return source to key
    }

    // Asks the EFA server [source] for the ride [leg] (one request for each end's station once, one trip search) and keeps its notices.
    private suspend fun fetchRideNotices(source: OverlaySource, key: String, leg: Leg) {
        val client = efaClient(source) ?: return
        if (!noticePending.add(key)) return
        try {
            val notices = withTimeoutOrNull(noticeLookupMillis) {
                val from = efaStation(client, source, leg.fromPlace?.position ?: return@withTimeoutOrNull null) ?: return@withTimeoutOrNull emptyList()
                val to = efaStation(client, source, leg.toPlace?.position ?: return@withTimeoutOrNull null) ?: return@withTimeoutOrNull emptyList()
                val planned = leg.plannedDeparture ?: leg.departure
                val page = client.journeys(
                    Stop(from, leg.from, null, null, null), Stop(to, leg.to, null, null, null),
                    SearchOptions(), 3, planned.minusMinutes(2), null,
                )
                efaRideNotices(page.journeys, leg.line, planned)
            }
                // A server too slow to answer counts as none and is asked again only after
                // NOTICE_ASK_MILLIS, like one that fails (before, every refresh of the ride asked it again).
                ?: emptyList()
            if (rideNotices.size > 300) rideNotices.entries.removeIf { System.currentTimeMillis() - it.value.first > NOTICE_KEEP_MILLIS }
            rideNotices[key] = System.currentTimeMillis() to notices
            if (notices.isNotEmpty()) {
                DiagLog.i(TAG) { "${source.key}: ${notices.size} ride notices" }
                bump()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Asked again only after NOTICE_ASK_MILLIS: a server that fails is not hammered.
            rideNotices[key] = System.currentTimeMillis() to emptyList()
            DiagLog.w(TAG) { "${source.key} ride notices failed: ${e.javaClass.simpleName}" }
        } finally {
            noticePending.remove(key)
        }
    }

    // Asks for the notices of the rides of [journey] in the background, at most MAX_NOTICE_LOOKUPS; never waits.
    private fun requestRideNotices(journey: Journey, now: Long) {
        journey.legs.asSequence().mapNotNull { leg -> noticeDue(leg, now)?.let { leg to it } }.take(MAX_NOTICE_LOOKUPS)
            .forEach { (leg, due) -> scope.launch { fetchRideNotices(due.first, due.second, leg) } }
    }

    /** Asks for the notices of the rides of [journey] where due, in the background: a journey opened in its detail. */
    fun askRideNotices(journey: Journey, now: Long = System.currentTimeMillis()) = requestRideNotices(journey, now)

    /**
     * [journey] with the notices the EFA servers have for its rides, asked where due and waited
     * for (a few seconds at most): for a saved way in "Meine Wege" (see routeStatus). Only while
     * the app may ask (see [allowed]); else with what is known.
     */
    suspend fun withRideNotices(journey: Journey, now: Long = System.currentTimeMillis()): Journey {
        journey.legs.asSequence().mapNotNull { leg -> noticeDue(leg, now)?.let { leg to it } }.take(MAX_NOTICE_LOOKUPS).toList()
            .forEach { (leg, due) -> fetchRideNotices(due.first, due.second, leg) }
        return journey(journey, fetched = false, now = now)
    }

    // ---- What each source knows of a ride ---------------------------------------------------

    /**
     * What [source] knows live of the ride [tripId] of [line] towards [direction], with [stops]
     * (boarded at the first); asks for it where [ask] (and the source is due). Null where it knows nothing.
     */
    fun liveOf(
        source: OverlaySource,
        tripId: String,
        line: String?,
        direction: String?,
        stops: List<OverlayStop>,
        ask: Boolean,
        lookups: IntArray = intArrayOf(MAX_BOARD_LOOKUPS),
        now: Long = System.currentTimeMillis(),
    ): OverlayLive? {
        val board = stops.firstOrNull() ?: return null
        when (source.kind) {
            OverlayKind.TripFeed -> {
                val feedTrip = transitousTrip(tripId)?.id ?: return null
                if (ask) {
                    wantTrip(source, feedTrip, now)
                    request(source, now)
                }
                val state = feeds[source] ?: return null
                val update = state.trips[feedTrip] ?: return null
                val live = tripUpdateRunLive(update, stops, state.fetchedAt) ?: return null
                return OverlayLive(source, live, update.timestamp?.let { it * 1000 } ?: state.feedMillis, authoritative = true)
            }
            OverlayKind.Siri -> {
                if (ask) {
                    wantLine(source, line, now)
                    request(source, now)
                }
                val state = feeds[source] ?: return null
                val journey = matchingSiriJourney(line, board, state.journeys) ?: return null
                val millis = journey.recordedAt?.toInstant()?.toEpochMilli() ?: state.feedMillis
                return OverlayLive(source, siriRunLive(journey, state.fetchedAt), millis, authoritative = false)
            }
            OverlayKind.Efa -> {
                val place = board.place ?: return null
                val time = board.plannedDeparture ?: board.plannedArrival ?: return null
                if (ask && lookups[0] > 0 && requestBoard(source, place, time, now)) lookups[0]--
                val (asked, runs) = knownBoard(source, place, time) ?: return null
                if (now - asked > OVERLAY_MAX_AGE_MILLIS) return null
                val run = matchingBoardDeparture(line, direction, time, runs) ?: return null
                val stop = liveStopOf(run, place) ?: return null
                return OverlayLive(source, RunLive(listOf(stop), wholeRun = false, atMillis = asked), asked, authoritative = false)
            }
            OverlayKind.AlertFeed -> return null
        }
    }

    // ---- Overlaying rides and boards ----------------------------------------------------------

    /**
     * [journeys] with the freshest plausible live times of every ride (see Leg.withFreshest) and
     * the disruption texts of their stops. [fetched]: they just came from Transitous (their live
     * times are as of now, and the sources are asked); else they are shown again and only what
     * is known applies. The same list (and journeys) where nothing changes.
     */
    fun journeys(journeys: List<Journey>, fetched: Boolean, now: Long = System.currentTimeMillis()): List<Journey> {
        if (journeys.isEmpty()) return journeys
        val lookups = intArrayOf(MAX_BOARD_LOOKUPS)
        var changed = false
        // A list of connections asks for no notices of rides: only what is known of them applies.
        val result = journeys.map { journey -> journey(journey, fetched, now, lookups).also { if (it !== journey) changed = true } }
        return if (changed) result else journeys
    }

    /**
     * [journey] as [journeys] has it. Where [fetched] and [askNotices] (a journey looked at: its
     * detail or a Live-Fahrt, see RoutingSource.refreshJourney), the EFA servers are also asked
     * for the notices of its rides (see requestRideNotices); those known apply either way.
     */
    fun journey(
        journey: Journey,
        fetched: Boolean,
        now: Long = System.currentTimeMillis(),
        lookups: IntArray = intArrayOf(MAX_BOARD_LOOKUPS),
        askNotices: Boolean = false,
    ): Journey {
        if (fetched && askNotices) requestRideNotices(journey, now)
        var changed = false
        val legs = journey.legs.map { leg -> leg(leg, fetched, now, lookups).also { if (it !== leg) changed = true } }
        // A ride's new live departure moves the walk before it (see withLeadWalkOnTime).
        return if (changed) withWalksMoved(journey, journey.copy(legs = legs)).withLeadWalkOnTime() else journey
    }

    private fun leg(leg: Leg, fetched: Boolean, now: Long, lookups: IntArray): Leg {
        val tripId = leg.tripId ?: return leg
        if (leg.walking) return leg
        val sources = overlaySourcesFor(tripId, leg.fromPlace?.position, ::enabled)
        if (fetched && tripId.startsWith(DataSource.Transitous.prefix)) seen(tripId, now)
        val gtfsDe = if ((fetched && overlayAskWorth(leg, now)) || feeds[OverlaySource.GtfsDeAlerts]?.alerts?.isNotEmpty() == true) legAlerts(leg, fetched && overlayAskWorth(leg, now), now) else emptyList()
        // The notices of the ride at its EFA server, where known (see requestRideNotices).
        val alerts = if (sources.isEmpty()) gtfsDe else gtfsDe + knownRideNotices(leg, now)
        if (sources.isEmpty() && alerts.isEmpty()) return leg
        val ask = fetched && allowed()
        val stops = overlayStopsOf(leg)
        val candidates = sources.mapNotNull {
            // A whole feed only for a ride that is on or soon: a ride over long ago (the S-Bahn to the
            // long-distance train) kept it coming every minute for the rest of a day's journey.
            val worth = it.kind == OverlayKind.Efa || overlayAskWorth(leg, now)
            liveOf(it, tripId, leg.line, leg.direction, stops, ask && worth, lookups, now)
        }
        val baseMillis = if (leg.hafasLive) {
            RideKindFixes.live(tripId, now)?.atMillis ?: 0L
        } else {
            providerSeen[tripId]?.minus(PROVIDER_LAG_MILLIS) ?: 0L
        }
        val (shownLeg, value) = leg.withFreshest(candidates, baseMillis, shown[tripId], now)
        rememberShown(tripId, value)
        val extra = newWarnings(shownLeg.warnings, alerts)
        return if (extra.isEmpty()) shownLeg else shownLeg.copy(warnings = shownLeg.warnings + extra)
    }

    // Transitous answered for [tripId] at [now]; the oldest go when there are many.
    private fun seen(tripId: String, now: Long) {
        if (providerSeen.size > 3000) providerSeen.entries.removeIf { now - it.value > WANT_MILLIS }
        if (providerSeen.size > 3000) providerSeen.clear()
        providerSeen[tripId] = now
    }

    private fun rememberShown(tripId: String, value: RtValue) {
        if (shown.size > 2000) shown.clear()
        shown[tripId] = value
    }

    private fun legAlerts(leg: Leg, ask: Boolean, now: Long): List<Warning> {
        val source = OverlaySource.GtfsDeAlerts
        val place = leg.fromPlace?.position ?: return emptyList()
        if (!enabled(source) || !source.area(place.first, place.second) || leg.tripId?.startsWith(DataSource.Transitous.prefix) != true) return emptyList()
        if (ask) request(source, now)
        val keys = setOfNotNull(overlayStopKey(leg.fromPlace?.id), overlayStopKey(leg.toPlace?.id))
        return overlayWarnings(alertsAt(keys), keys, now / 1000)
    }

    /**
     * [departures] (a board of Transitous at [boardStopId], null where shown again) with the
     * freshest plausible live time of each (see Departure.withFreshest) and the disruption
     * texts of the station. The same list where nothing changes.
     */
    fun departures(departures: List<Departure>, boardStopId: String?, fetched: Boolean, now: Long = System.currentTimeMillis()): List<Departure> {
        if (departures.isEmpty()) return departures
        val lookups = intArrayOf(MAX_BOARD_LOOKUPS)
        val ask = fetched && allowed()
        var changed = false
        val result = departures.map { departure ->
            val tripId = departure.tripId ?: return@map departure
            if (!tripId.startsWith(DataSource.Transitous.prefix) || DataSource.Transitous.prefix.isEmpty()) return@map departure
            val place = departure.at ?: departure.stop?.position
            val sources = overlaySourcesFor(tripId, place, ::enabled)
            if (fetched) {
                seen(tripId, now)
                (departure.stop?.id ?: boardStopId)?.let { boardStops[tripId] = it }
                if (boardStops.size > 2000) boardStops.clear()
            }
            if (sources.isEmpty()) return@map departure
            val stop = OverlayStop(
                overlayStopKey(departure.stop?.id ?: boardStops[tripId]), departure.stop?.name.orEmpty(), place,
                null, departure.plannedTime ?: departure.time,
            )
            val candidates = sources.mapNotNull {
                val worth = it.kind == OverlayKind.Efa || boardAskWorth(departure.time ?: departure.plannedTime, now)
                liveOf(it, tripId, departure.line, departure.direction, listOf(stop), ask && worth, lookups, now)
            }
            val baseMillis = providerSeen[tripId]?.minus(PROVIDER_LAG_MILLIS) ?: 0L
            val (shownDeparture, value) = departure.withFreshest(candidates, baseMillis, shown[tripId], now)
            rememberShown(tripId, value)
            if (shownDeparture !== departure) changed = true
            shownDeparture
        }
        return boardAlerts(if (changed) result else departures, boardStopId, ask, now)
    }

    // The station's disruption texts of gtfs.de on the departures of its board, where the board has them not yet.
    private fun boardAlerts(departures: List<Departure>, boardStopId: String?, ask: Boolean, now: Long): List<Departure> {
        val source = OverlaySource.GtfsDeAlerts
        val first = departures.firstOrNull() ?: return departures
        val place = first.at ?: first.stop?.position ?: return departures
        val stopId = boardStopId ?: first.stop?.id ?: first.tripId?.let { boardStops[it] } ?: return departures
        if (!enabled(source) || !source.area(place.first, place.second) || !stopId.startsWith(DataSource.Transitous.prefix)) return departures
        if (ask) request(source, now)
        val keys = setOfNotNull(overlayStopKey(stopId))
        val found = overlayWarnings(alertsAt(keys), keys, now / 1000)
        val extra = newWarnings(departures.flatMap { it.warnings }, found)
        if (extra.isEmpty()) return departures
        // A notice of the station concerns every run there: the board lists it once with all their lines.
        return departures.map { it.copy(warnings = it.warnings + extra) }
    }

    // The alerts of gtfs.de naming one of the stations [keys], each once.
    private fun alertsAt(keys: Set<String>): List<RtAlert> {
        val index = feeds[OverlaySource.GtfsDeAlerts]?.alertsByStop ?: return emptyList()
        return keys.flatMap { index[it].orEmpty() }.distinctBy { it.id }
    }

    /** Lines for the source check (see SourceCheck): per source in use, when it last answered and how. */
    fun statusLines(now: Long = System.currentTimeMillis()): List<String> = OverlaySource.entries.mapNotNull { source ->
        val state = feeds[source] ?: return@mapNotNull null
        if (state.fetchedAt == 0L) return@mapNotNull null
        val age = (now - state.fetchedAt) / 1000
        val feedAge = if (state.feedMillis > 0) " · Stand vor ${(now - state.feedMillis) / 1000} s" else ""
        val error = state.error?.let { " · Fehler $it" } ?: ""
        "${source.title}${if (enabled(source)) "" else " (aus)"}: vor $age s · ${state.answers} Antworten · ${state.bytes / 1024} kB · ${state.millis} ms · ${state.entities} Einträge$feedAge$error"
    }

    /** Forgets everything (tests, memory short). */
    fun clear() {
        feeds.clear()
        wantedTrips.clear()
        wantedLines.clear()
        boards.clear()
        stations.clear()
        rideNotices.clear()
        noticePending.clear()
        providerSeen.clear()
        shown.clear()
        boardStops.clear()
    }

    /** Puts [update] into what [source] knows (tests and the source check). */
    internal fun putTrip(source: OverlaySource, update: RtTripUpdate, feedMillis: Long) {
        val state = state(source)
        state.trips = state.trips + (update.tripId!! to update)
        state.feedMillis = feedMillis
        state.fetchedAt = feedMillis
    }

    /** Puts [notices] as what the EFA server of [leg] has for it (tests). */
    internal fun putRideNotices(leg: Leg, notices: List<Warning>, at: Long) {
        val source = noticeSource(leg) ?: return
        rideNotices[rideNoticeKey(source, leg) ?: return] = at to notices
    }

    /** Puts [alerts] into what gtfs.de knows (tests). */
    internal fun putAlerts(alerts: List<RtAlert>, at: Long) {
        val state = state(OverlaySource.GtfsDeAlerts)
        state.alerts = alerts
        state.alertsByStop = alertsByStop(alerts)
        state.feedMillis = at
        state.fetchedAt = at
    }
}

/**
 * The User-Agent for the feeds: the app's own (name, version, project page) with the app id in
 * reverse DNS, which the VBB asks of every client of its GTFS-RT feed besides a contact.
 */
fun overlayUserAgent(appAgent: String): String =
    if ("(+" in appAgent) appAgent.replace("(+", "(io.github.jnbp.nextstop; +") else "$appAgent (io.github.jnbp.nextstop)"

/** [alerts] by the stations they name (see overlayStopKey). */
internal fun alertsByStop(alerts: List<RtAlert>): Map<String, List<RtAlert>> {
    val index = HashMap<String, MutableList<RtAlert>>()
    for (alert in alerts) {
        alert.informed.mapNotNullTo(HashSet()) { overlayStopKey(it.stopId) }.forEach { index.getOrPut(it) { ArrayList(2) }.add(alert) }
    }
    return index
}

/** A stream that counts what is read and fails beyond [limit] bytes. */
private class CountingStream(input: InputStream, private val limit: Long) : FilterInputStream(input) {
    var count = 0L
        private set

    private fun counted(n: Int): Int {
        if (n > 0) {
            count += n
            if (count > limit) throw IOException("feed larger than $limit bytes")
        }
        return n
    }

    override fun read(): Int {
        val b = super.read()
        if (b >= 0) counted(1)
        return b
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int = counted(super.read(b, off, len))
}
