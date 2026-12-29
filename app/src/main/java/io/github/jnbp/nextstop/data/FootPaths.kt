package io.github.jnbp.nextstop.data

import android.os.SystemClock
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject

/** How a walk is drawn (see [FootPaths.status]). */
enum class FootWay {
    /** Along a real way on foot: from the provider, or asked for at the foot router. */
    Real,

    /** Straight for now: its real way is asked for. */
    Pending,

    /** Straight, and not on purpose: the foot router had no way for it (or it is too long to ask). */
    Straight,

    /** Too short to need a way of its own: straight is right. */
    Short,
}

/**
 * Real ways on foot for walks that the provider only knows as a straight line (two points):
 * asked for at the public OSRM foot server of FOSSGIS, and only for walks on screen. Fair use:
 * one request at a time and at most one per second, every way cached by its rounded ends for
 * as long as the process lives. A failed request is tried again after a short pause (see
 * [retryDelayMillis]); a way that still failed is not asked for again for a while, and is
 * reported as [FootWay.Straight] meanwhile, so the screens can say so instead of pretending.
 * The times of a walk stay those of the provider; only the line on the map changes.
 *
 * The requests run in a scope of their own, not in that of the screen that wanted them: a
 * page that goes away (the plan becoming the journey detail, say) does not throw away a way
 * that is half loaded, and a way wanted [urgent]ly (the walk on the big map or a small map
 * in view) is asked for before the rest of the queue.
 */
object FootPaths {
    private const val BASE_URL = "https://routing.openstreetmap.de/routed-foot/route/v1/foot/"
    // The bicycle router of the same servers, for the ways by bike of the bike combo (Leg.cycling).
    private const val BIKE_URL = "https://routing.openstreetmap.de/routed-bike/route/v1/bike/"
    // The car router of the same servers, for the streets of a bus that has no way of its own (a
    // rail replacement, see [roadWay]): through all its stops at once, one request per ride.
    private const val ROAD_URL = "https://routing.openstreetmap.de/routed-car/route/v1/driving/"
    // FOSSGIS asks for an identifying User-Agent: the app's own (AppUserAgent), with the project page as contact.
    private const val MIN_PAUSE_MILLIS = 1_000L
    private const val TIMEOUT_MILLIS = 8_000
    private const val MAX_CACHED = 256
    private const val RETRY_MILLIS = 2 * 60_000L

    // A walk shorter than this stays straight; one longer than this is not asked for.
    private const val MIN_METERS = 40.0
    private const val MAX_METERS = 5_000.0
    // A way by bike may be longer: half an hour at a relaxed pace.
    private const val MAX_BIKE_METERS = 12_000.0
    // A ride by road is asked for with at most this many stops and this long a way between them (straight).
    private const val MAX_ROAD_STOPS = 25
    private const val MAX_ROAD_METERS = 80_000.0

    private val cache = object : LinkedHashMap<String, List<Pair<Double, Double>>>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<Pair<Double, Double>>>?): Boolean =
            size > MAX_CACHED
    }

    // Guarded by [cache]: the ways that gave up (when), those waiting or being asked for.
    private val failedAt = HashMap<String, Long>()
    private val queued = HashSet<String>()
    // The ways on foot whose answer was not believed (see doubtedFootWay): drawn straight, not asked again.
    private val doubted = HashSet<String>()
    private val queue = ArrayDeque<Way>()
    // The walks whose door of a station may not be the shortest (see ExitContest.kt), by their key in
    // ExitMemory, and the walks looked at for it already (by door, place and direction). Guarded by [cache].
    private const val MAX_CONTESTS = 16
    private val contests = object : LinkedHashMap<String, DoorContest>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, DoorContest>?): Boolean = size > MAX_CONTESTS
    }
    private val contestSeen = HashSet<String>()
    // The walks of changes whose measured way through the station is drawn instead (see want). Guarded by [cache].
    private val stationWalks = HashSet<String>()
    private var worker: Job? = null
    private var lastRequest = 0L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val changes = MutableStateFlow(0)

    // The walk re-routed from where the traveller left its way (see [setDetour]), by [detourKey], and its new way.
    @Volatile private var detour: Pair<String, List<Pair<Double, Double>>>? = null

    /**
     * Counts up whenever a new way came in or one was given up, so maps can draw their walks
     * again; also when a measured way through a station was read (StationPaths), which the
     * walks of changes are drawn along (see walkPathFor).
     */
    val version: StateFlow<Int> get() = changes

    init {
        // Waits without work between reads: no cost while nothing is read.
        scope.launch { StationPaths.version.collect { changes.value = changes.value + 1 } }
    }

    /**
     * The way of [leg] to draw: a known real way for a walk with only its two ends, from its
     * start to its end; the leg's own way otherwise.
     */
    fun pathFor(leg: Leg): List<Pair<Double, Double>> {
        detourOf(leg)?.let { return it }
        if (!leg.walking || leg.path.size != 2) return leg.path
        val start = leg.path.first()
        val end = leg.path.last()
        val found = synchronized(cache) { cache[key(start, end, leg.cycling)] } ?: return leg.path
        return listOf(start) + found + listOf(end)
    }

    /**
     * The way on foot from [start] to [end] to draw: a known real way between them, else the
     * straight line. For changes between two stop positions of buses and trams, which have
     * no walk leg of their own (see [changeLinks]).
     */
    fun wayBetween(start: Pair<Double, Double>, end: Pair<Double, Double>): List<Pair<Double, Double>> {
        val found = synchronized(cache) { cache[key(start, end)] } ?: return listOf(start, end)
        return listOf(start) + found + listOf(end)
    }

    /**
     * The length in metres of the real way on foot from [start] to [end] where one is already
     * known, else null. Asks for nothing: for estimates that may only use what is at hand.
     */
    fun knownWayMeters(start: Pair<Double, Double>, end: Pair<Double, Double>): Double? {
        val found = synchronized(cache) { cache[key(start, end)] } ?: return null
        return routeMeters(listOf(start) + found + listOf(end))
    }

    /**
     * The streets a bus without a way of its own drives through [stops] (a rail replacement
     * whose provider sends only the straight lines between its stops), where already known;
     * null otherwise (see [wantRoad]).
     */
    fun roadWay(stops: List<Pair<Double, Double>>): List<Pair<Double, Double>>? {
        if (stops.size < 2) return null
        return synchronized(cache) { cache[roadKey(stops)] }
    }

    /** Asks for the streets through [stops] (see [roadWay]); returns at once, the way comes in as [version] counts up. */
    fun wantRoad(stops: List<Pair<Double, Double>>) {
        if (stops.size < 2 || stops.size > MAX_ROAD_STOPS) return
        wantWays(listOf(Way(stops.first(), stops.last(), stops = stops)), urgent = false)
    }

    /**
     * True where the router's way for the walk [leg] was not believed (far longer than its
     * straight line, see [doubtedFootWay]): it is drawn straight, and its minutes are about right only.
     */
    fun doubted(leg: Leg): Boolean {
        if (!leg.walking || leg.cycling || leg.path.size != 2) return false
        val key = key(leg.path.first(), leg.path.last())
        return synchronized(cache) { doubted.contains(key) }
    }

    /** How the walk [leg] is drawn now (see [FootWay]). */
    fun status(leg: Leg): FootWay = when {
        detourOf(leg) != null -> FootWay.Real
        !leg.walking || leg.path.size > 2 -> FootWay.Real
        leg.path.size < 2 -> FootWay.Short
        else -> statusBetween(leg.path.first(), leg.path.last(), leg.cycling)
    }

    /** How the way on foot (or by [bike]) from [start] to [end] is drawn now (see [FootWay]). */
    fun statusBetween(start: Pair<Double, Double>, end: Pair<Double, Double>, bike: Boolean = false): FootWay {
        val meters = distance(start, end)
        if (meters < MIN_METERS) return FootWay.Short
        if (meters > maxMeters(bike)) return FootWay.Straight
        val key = key(start, end, bike)
        return synchronized(cache) {
            when {
                cache.containsKey(key) -> FootWay.Real
                doubted.contains(key) -> FootWay.Straight
                queued.contains(key) -> FootWay.Pending
                failedAt.containsKey(key) -> FootWay.Straight
                // Not asked for yet: about to be, by the screen that shows it.
                else -> FootWay.Pending
            }
        }
    }

    /**
     * Draws the walk [leg] along [path] from now on, instead of its own way: the new way
     * from where the traveller left it to where the walk leads. One walk at a time; maps
     * draw it at once (see [version]).
     */
    fun setDetour(leg: Leg, path: List<Pair<Double, Double>>) {
        val legKey = detourKey(leg) ?: return
        if (path.size < 2) return
        detour = legKey to path
        changes.value = changes.value + 1
    }

    /** Ends the new way of [setDetour]: the walk is drawn along its own way again. */
    fun clearDetour() {
        if (detour == null) return
        detour = null
        changes.value = changes.value + 1
    }

    /** True while [leg] is drawn along a new way (see [setDetour]). */
    fun hasDetour(leg: Leg): Boolean = detourOf(leg) != null

    private fun detourOf(leg: Leg): List<Pair<Double, Double>>? {
        val current = detour ?: return null
        return if (current.first == detourKey(leg)) current.second else null
    }

    // A walk by its places and the ends of its own way, which stay when live times move.
    private fun detourKey(leg: Leg): String? {
        if (!leg.walking || leg.path.isEmpty()) return null
        return leg.from + ">" + leg.to + "|" + key(leg.path.first(), leg.path.last())
    }

    /**
     * Asks for the real ways of the straight walks of [journeys], and of the changes between
     * two bus or tram stop positions without a walk (see [changeLinks]); known ones are not
     * asked again. Returns at once: the ways come in one after another (see [version]).
     */
    fun want(journeys: List<Journey>, urgent: Boolean = false) {
        // rv116: the walks of a simulated trip are drawn straight: nothing is asked for them.
        if (journeys.any { simulatedJourney(it) }) return want(journeys.filterNot { simulatedJourney(it) }, urgent)
        // A walk of a change whose way through the station the bundled data has is not asked for
        // (see ChangeWalkWays.kt): its measured way is drawn and timed. It is noted, so that a
        // small map or the walk under way does not ask for it either (see wantWalk).
        val walks = journeys.flatMap { journey ->
            journey.legs.filter { leg ->
                if (!leg.walking || leg.path.size != 2) return@filter false
                val measured = !leg.cycling && hasMeasuredChangeWay(journey.legs, leg)
                if (measured) synchronized(cache) { if (stationWalks.size > 512) stationWalks.clear(); stationWalks.add(walkKey(leg)) }
                !measured
            }
        }.map { Way(it.path.first(), it.path.last(), it.cycling) }
        wantWays(walks + journeys.flatMap { changeLinks(it) }.map { Way(it.first, it.second) }, urgent)
        noteContests(journeys)
    }

    // Notes the first and the last walk of each of [journeys] whose door of a station was chosen by
    // straight lines, so the real ways can show whether another door is shorter (see ExitContest.kt).
    private fun noteContests(journeys: List<Journey>) {
        val found = ArrayList<DoorContest>()
        for (journey in journeys) {
            val legs = journey.legs
            if (legs.size < 2) continue
            for (leaving in listOf(true, false)) {
                val walk = if (leaving) legs.last() else legs.first()
                val ride = if (leaving) legs[legs.size - 2] else legs[1]
                if (!walk.walking || walk.path.size != 2 || (if (leaving) walk.walkExit else walk.walkTarget) == null) continue
                val seen = key(walk.path.first(), walk.path.last()) + if (leaving) "|out" else "|in"
                if (!synchronized(cache) { contestSeen.add(seen) }) continue
                try {
                    OsmStations.doorContest(walk, ride, leaving)?.let { found.add(it) }
                } catch (e: RuntimeException) {
                    DiagLog.w(LOG_TAG, e) { "door contest" }
                }
            }
        }
        if (found.isEmpty()) return
        synchronized(cache) {
            if (contestSeen.size > 512) contestSeen.clear()
            for (contest in found) if (ExitMemory.doorFor(contest.key) == null && !contests.containsKey(contest.key)) contests[contest.key] = contest
        }
        settleContests()
    }

    // The ends of the way outside between [door] and the place of [contest], in the direction walked.
    private fun contestWay(contest: DoorContest, door: Pair<Double, Double>): Way =
        if (contest.leaving) Way(door, contest.place) else Way(contest.place, door)

    /**
     * Looks at the walks noted for their door (see [noteContests]) with the ways known by now:
     * once the way from the chosen door is there, the doors that could be shorter are asked for
     * (see [doorRivals]; usually none), and once theirs are there the shortest in all is
     * remembered (see [ExitMemory]) where it is another door. A way too short to ask for counts
     * as its straight line; one the router had none for, or one not believed, counts as none.
     */
    private fun settleContests() {
        val ask = ArrayList<Way>()
        var learned = false
        synchronized(cache) {
            if (contests.isEmpty()) return
            fun gaveUp(way: Way) = doubted.contains(way.key) || failedAt.containsKey(way.key)
            fun meters(way: Way): Double? {
                val straight = distance(way.start, way.end)
                if (straight < MIN_METERS) return straight
                return cache[way.key]?.let { routeMeters(listOf(way.start) + it + listOf(way.end)) }
            }
            val each = contests.values.iterator()
            while (each.hasNext()) {
                val contest = each.next()
                val chosenWay = contestWay(contest, contest.chosen.door)
                val chosenMeters = meters(chosenWay)
                if (chosenMeters == null) {
                    if (gaveUp(chosenWay)) each.remove()
                    continue
                }
                val chosen = contest.chosen.withWay(chosenMeters)
                val rivals = doorRivals(chosen, contest.others).map { it to contestWay(contest, it.door) }
                val open = rivals.filter { (_, way) -> meters(way) == null && !gaveUp(way) }
                if (open.isNotEmpty()) {
                    open.forEach { ask.add(it.second) }
                    continue
                }
                val best = shortestDoor(chosen, rivals.map { (rival, way) -> rival.withWay(meters(way)) })
                if (best != chosen.door) {
                    ExitMemory.learn(contest.key, best)
                    learned = true
                }
                each.remove()
            }
        }
        if (ask.isNotEmpty()) wantWays(ask, urgent = false)
        if (learned) changes.value = changes.value + 1
    }

    /** Asks for the real way of the walk (or ride by bike) [leg] before all others (see [want]); not for a walk with a measured station way. */
    fun wantWalk(leg: Leg) {
        if (!leg.walking || leg.path.size != 2) return
        // rv116: a walk of the simulated trip is drawn straight (see TripSimulation).
        if (simId(leg.fromPlace?.id) || simId(leg.toPlace?.id)) return
        if (synchronized(cache) { stationWalks.contains(walkKey(leg)) }) return
        wantWays(listOf(Way(leg.path.first(), leg.path.last(), leg.cycling)), urgent = true)
    }

    // A walk by its places and the ends of its way, for [stationWalks].
    private fun walkKey(leg: Leg): String = leg.from + ">" + leg.to + "|" + key(leg.path.first(), leg.path.last(), leg.cycling)

    /** Asks for the real way from [start] to [end] before all others (see [want]). */
    fun wantWay(start: Pair<Double, Double>, end: Pair<Double, Double>) {
        // rv116: the walk under way of a simulated trip starts at a made-up position: not asked.
        if (SimulatedSource.answers != null) return
        wantWays(listOf(Way(start, end)), urgent = true)
    }

    /**
     * The changes of [journey] from one bus or tram stop position to another with no walk leg
     * between the two rides, as the end of the way of the arriving ride (where it is left)
     * and the start of the way of the next one (where it is boarded).
     */
    fun changeLinks(journey: Journey): List<Pair<Pair<Double, Double>, Pair<Double, Double>>> =
        journey.legs.zipWithNext().mapNotNull { (arriving, next) ->
            if (arriving.walking || next.walking || arriving.alightingSpot == null || next.boardingSpot == null) return@mapNotNull null
            val start = arriving.path.lastOrNull() ?: return@mapNotNull null
            val end = next.path.firstOrNull() ?: return@mapNotNull null
            if (start == end) null else start to end
        }

    private fun wantWays(ways: List<Way>, urgent: Boolean) {
        val wanted = ways
            .filter { way ->
                val stops = way.stops
                if (stops != null) {
                    stops.zipWithNext().sumOf { (a, b) -> distance(a, b) } in MIN_METERS..MAX_ROAD_METERS
                } else {
                    distance(way.start, way.end) in MIN_METERS..maxMeters(way.bike)
                }
            }
            .distinctBy { way -> way.key }
        if (wanted.isEmpty()) return
        synchronized(cache) {
            val now = SystemClock.elapsedRealtime()
            var added = false
            for (way in (if (urgent) wanted.asReversed() else wanted)) {
                val wayKey = way.key
                if (cache.containsKey(wayKey) || doubted.contains(wayKey)) continue
                val failed = failedAt[wayKey]
                if (failed != null && now - failed < RETRY_MILLIS) continue
                if (queued.contains(wayKey)) {
                    // Wanted now: to the front of the queue.
                    if (urgent && queue.removeAll { it.key == wayKey }) queue.addFirst(way)
                    continue
                }
                queued.add(wayKey)
                if (urgent) queue.addFirst(way) else queue.addLast(way)
                added = true
            }
            // The worker needs the lock to start, so it is [worker] before it can end.
            if (added && worker == null) worker = scope.launch { drain() }
        }
    }

    // Asks for the ways of the queue one after another, until it is empty; then the next want starts another.
    private suspend fun drain() {
        while (true) {
            val way = synchronized(cache) { queue.removeFirstOrNull().also { if (it == null) worker = null } } ?: break
            val key = way.key
            val path = fetch(way)
            // A way on foot far longer than its straight line is not believed (see doubtedFootWay).
            val unlikely = path != null && way.stops == null && !way.bike &&
                doubtedFootWay(distance(way.start, way.end), routeMeters(listOf(way.start) + path + listOf(way.end)))
            synchronized(cache) {
                queued.remove(key)
                if (unlikely) {
                    doubted.add(key)
                    failedAt.remove(key)
                } else if (path != null) {
                    cache[key] = path
                    failedAt.remove(key)
                } else {
                    failedAt[key] = SystemClock.elapsedRealtime()
                }
            }
            changes.value = changes.value + 1
            settleContests()
        }
    }

    // The way from [start] to [end], tried again after a pause while the server gives no answer; null without one.
    private suspend fun fetch(way: Way): List<Pair<Double, Double>>? {
        var attempt = 0
        while (true) {
            val wait = lastRequest + MIN_PAUSE_MILLIS - SystemClock.elapsedRealtime()
            if (wait > 0) delay(wait)
            lastRequest = SystemClock.elapsedRealtime()
            val answer = try {
                request(way)
            } catch (e: IOException) {
                DiagLog.w(LOG_TAG) { "foot way: ${e.javaClass.simpleName}" }
                FootAnswer.Failed
            } catch (e: org.json.JSONException) {
                FootAnswer.NoWay
            } catch (e: RuntimeException) {
                // Never let one odd answer stop the worker (and with it every later way).
                DiagLog.w(LOG_TAG, e) { "foot way" }
                FootAnswer.NoWay
            }
            when (answer) {
                is FootAnswer.Way -> return answer.path
                FootAnswer.NoWay -> return null
                FootAnswer.Failed -> {
                    val pause = retryDelayMillis(attempt) ?: return null
                    attempt++
                    delay(pause)
                }
            }
        }
    }

    private fun request(way: Way): FootAnswer {
        val stops = way.stops
        val url = if (stops != null) {
            ROAD_URL + stops.joinToString(";") { (latitude, longitude) -> String.format(Locale.ROOT, "%.6f,%.6f", longitude, latitude) } +
                "?overview=full&geometries=polyline6"
        } else {
            (if (way.bike) BIKE_URL else BASE_URL) + String.format(
                Locale.ROOT,
                "%.6f,%.6f;%.6f,%.6f?overview=full&geometries=polyline6",
                way.start.second,
                way.start.first,
                way.end.second,
                way.end.first,
            )
        }
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT_MILLIS
            connection.readTimeout = TIMEOUT_MILLIS
            connection.setRequestProperty("User-Agent", AppUserAgent.value)
            connection.askPacked()
            val code = connection.responseCode
            // Busy or broken for a moment: worth another try. Any other refusal stays one.
            if (code == 429 || code >= 500) {
                DiagLog.w(LOG_TAG) { "foot way: HTTP $code" }
                return FootAnswer.Failed
            }
            if (code != HttpURLConnection.HTTP_OK) return FootAnswer.NoWay
            val text = connection.countedInput(NetKind.Walk).bufferedReader().use { it.readText() }
            val path = parseFootRoute(text)
            return if (path == null || path.size < 2) FootAnswer.NoWay else FootAnswer.Way(path)
        } finally {
            connection.disconnect()
        }
    }

    // The ends rounded to 4 decimals (about 10 m): the same walk of another journey finds the same
    // way. A way by bike is another way than the one on foot between the same ends.
    private fun key(start: Pair<Double, Double>, end: Pair<Double, Double>, bike: Boolean = false): String =
        (if (bike) "bike;" else "") +
            String.format(Locale.ROOT, "%.4f,%.4f;%.4f,%.4f", start.first, start.second, end.first, end.second)

    // A ride by road by all its stops, rounded as the ends of a walk.
    private fun roadKey(stops: List<Pair<Double, Double>>): String =
        "road;" + stops.joinToString(";") { (latitude, longitude) -> String.format(Locale.ROOT, "%.4f,%.4f", latitude, longitude) }

    private fun maxMeters(bike: Boolean): Double = if (bike) MAX_BIKE_METERS else MAX_METERS

    /** A way to ask for: on foot, by [bike], or by road through [stops] (a bus without a way of its own). */
    private data class Way(
        val start: Pair<Double, Double>,
        val end: Pair<Double, Double>,
        val bike: Boolean = false,
        val stops: List<Pair<Double, Double>>? = null,
    ) {
        val key: String get() = stops?.let { FootPaths.roadKey(it) } ?: FootPaths.key(start, end, bike)
    }

    private fun distance(from: Pair<Double, Double>, to: Pair<Double, Double>): Double {
        val north = (to.first - from.first) * 111_320.0
        val east = (to.second - from.second) * 111_320.0 * cos(Math.toRadians((from.first + to.first) / 2))
        return sqrt(north * north + east * east)
    }

    private const val LOG_TAG = "FootPaths"
}

/** What the foot router said: a way, no way at all, or nothing (no network, busy, timed out). */
private sealed interface FootAnswer {
    class Way(val path: List<Pair<Double, Double>>) : FootAnswer
    data object NoWay : FootAnswer
    data object Failed : FootAnswer
}

/** The retries of a way on foot the server gave no answer for: after 2, then 5 seconds. */
private val RETRY_PAUSES_MILLIS = longArrayOf(2_000L, 5_000L)

/** The pause before another try after [attempt] failed tries (0 the first); null: give up. */
internal fun retryDelayMillis(attempt: Int): Long? = RETRY_PAUSES_MILLIS.getOrNull(attempt)

/** The way of the first route of an OSRM answer (geometries=polyline6) as latitude and longitude; null without one. */
internal fun parseFootRoute(text: String): List<Pair<Double, Double>>? {
    val root = JSONObject(text)
    if (root.optString("code") != "Ok") return null
    val geometry = root.optJSONArray("routes")?.optJSONObject(0)?.optString("geometry").orEmpty()
    if (geometry.isEmpty()) return null
    return decodePolyline(geometry, 6).takeIf { it.size >= 2 }
}
