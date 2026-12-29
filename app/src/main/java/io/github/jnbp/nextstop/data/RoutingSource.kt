package io.github.jnbp.nextstop.data

import java.io.IOException
import java.time.OffsetDateTime
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

/**
 * A provider of transit data the app can ask. A local one covers its [area] and is preferred
 * there, because its live data is usually more current; one without an area covers all of
 * Germany. [key] is stored in the settings and must stay as it is. [prefix] stands in front
 * of the ids, trip handles and tokens of the provider; BVG has none, as the app used it alone
 * before. More regional providers become further entries here.
 */
enum class DataSource(val key: String, val prefix: String, val area: ((Double, Double) -> Boolean)?) {
    Bvg("bvg", "", ::inVbbArea),
    Transitous("transitous", "tr:", null),
}

/**
 * Which backends the app asks, in the order the user chose (see [Backend]): the first one in
 * use that covers a request answers it, the next ones stand in when it fails. [enabled] are
 * the ones switched on; a backend that needs an access key is only in use with one.
 * [vbbAccessId] is the key for the official VBB HAFAS API, [pteAuthorization] the HAFAS client
 * authorization that public-transport-enabler sends (JSON, as {"type":"AID","aid":"…"}); both
 * are kept on the device only. [builtInVbbAccessId] is the VBB key built into the app (see
 * BuiltInKeys), used while the user has entered none; it is never stored with the settings.
 * [vbbBaseUrl] is the system of the VBB API the build asks (see VbbHafasSource); a system for
 * development (the VBB's demo system, see [isVbbTestSystem]) is asked only with [vbbTestOn],
 * the switch "VBB (offiziell, Testsystem)", so a built-in id alone never changes what answers.
 */
data class SourceChoice(
    val order: List<Backend> = Backend.entries,
    val enabled: Set<Backend> = DEFAULT_ENABLED,
    val vbbAccessId: String = "",
    val pteAuthorization: String = "",
    val builtInVbbAccessId: String = "",
    val vbbBaseUrl: String = VbbHafasSource.PRODUCTION_URL,
    val vbbTestOn: Boolean = false,
) {
    /** True when the VBB API of this build is a system for development (see [isVbbTestSystem]). */
    val vbbTestSystem: Boolean
        get() = isVbbTestSystem(vbbBaseUrl)

    /** The VBB key in use: the one entered, else the built-in one. */
    val vbbKey: String
        get() = effectiveKey(vbbAccessId, builtInVbbAccessId)

    /** Every backend once, in the chosen order; ones the order does not know yet at their default place at the end. */
    val ordered: List<Backend>
        get() = (order + Backend.entries).distinct()

    /** True when [backend] has what it needs to be asked. */
    fun configured(backend: Backend): Boolean = when (backend) {
        Backend.Vbb -> vbbKey.isNotBlank() && (!vbbTestSystem || vbbTestOn)
        Backend.Pte -> PteSource.INCLUDED && pteAuthorization.isNotBlank()
        Backend.Bvg, Backend.Transitous -> true
    }

    /** The backends that are switched on and set up, best first. */
    val inUse: List<Backend>
        get() = ordered.filter { it in enabled && configured(it) }

    /**
     * The id families in use, in the order of their best backend; Transitous when nothing
     * else is, so the app is never left without a source.
     */
    val active: List<DataSource>
        get() = inUse.map { it.family }.distinct().ifEmpty { listOf(DataSource.Transitous) }

    // The keys never go into a log.
    override fun toString(): String =
        "SourceChoice(order=$ordered, enabled=$enabled, vbbKey=${vbbKey.isNotBlank()}, pte=${pteAuthorization.isNotBlank()})"

    companion object {
        /** Every backend on; those without a key are skipped until one is entered. */
        val DEFAULT_ENABLED: Set<Backend> = Backend.entries.toSet()
    }

    /** True when a provider in use has data for a position: a local one in its area, a wide one (Transitous) wherever it has feeds (inWideArea). */
    fun covers(latitude: Double, longitude: Double): Boolean =
        active.any { source -> source.area?.invoke(latitude, longitude) ?: inWideArea(latitude, longitude) }
}

/** True inside a rough box around Germany. */
fun inGermany(latitude: Double, longitude: Double): Boolean =
    latitude in 47.2..55.1 && longitude in 5.8..15.1

/**
 * True in the area of the wide providers: Transitous, which has timetable data in about a
 * hundred countries on every continent (how good it is differs by country). Europe counts as a
 * whole as before rv106 ([inEurope]); beyond it the countries of Transitous's feed list
 * ([inTransitousReach], see WorldReach.kt). The offline station data (lifts, entrances,
 * positions, walks) exists only where a region pack is.
 */
fun inWideArea(latitude: Double, longitude: Double): Boolean =
    inEurope(latitude, longitude) || inTransitousReach(latitude, longitude)

/**
 * Picks the provider for each request from the ones in use (see [SourceChoice]): a local one
 * for places in its area, Transitous for the rest of Germany.
 *
 * Everything carries the [DataSource.prefix] of the provider it came from in front of its ids,
 * trip handles, refresh tokens and page references, so every later request about it goes to
 * that provider again, also after a restart or a change of the setting. Ids of two providers
 * never meet in one request: a place of another provider is passed on by its position.
 *
 * [choice] is read anew for every request, so a changed setting counts at once. [userAgent]
 * names the app towards Transitous (see [TransitousSource.userAgent]). [bvgUrl] is the server
 * asked for Berlin data: the public one, or an own server with the same API (hafas-rest-api
 * v6, as bvg-rest or db-rest), read anew for every request too.
 */
class RoutingSource(
    private val choice: () -> SourceChoice,
    userAgent: String,
    private val bvgUrl: () -> String = { BvgRestSource.DEFAULT_URL },
    private val health: SourceHealth = SourceHealth.shared,
    /** False for work in the background (widgets, the disruption check): no HAFAS lookups of names there (#271). */
    private val kindLookups: Boolean = true,
    /** The client of each family in place of the real ones; for the timing harness and tests (rv82). */
    private val clients: ((DataSource) -> TransitSource?)? = null,
    /** rv138: how the provider families fared lately (see ProviderBreaker). */
    private val breaker: ProviderBreaker = ProviderBreaker.shared,
) : TransitSource {
    // The client of the Berlin server, made anew when its address changes.
    @Volatile
    private var bvgClient: Pair<String, BvgRestSource> = BvgRestSource.DEFAULT_URL to BvgRestSource()
    private val bvg: BvgRestSource
        get() {
            val url = bvgUrl()
            val known = bvgClient
            if (known.first == url) return known.second
            return BvgRestSource(url).also { bvgClient = url to it }
        }
    private val transitous = TransitousSource(userAgent)

    // rv82: Transitous is asked without a chain that cuts it: every request of it has an end (see CappedSource).
    private val transitousCapped = CappedSource(transitous)
    private val photon = PhotonSearch()

    // The clients of the backends with an access key, made anew when the key changes.
    @Volatile
    private var vbbClient: Pair<String, VbbHafasSource>? = null

    @Volatile
    private var pteClient: Pair<String, PteSource>? = null

    private fun vbb(accessId: String, baseUrl: String): VbbHafasSource {
        val key = "$baseUrl|$accessId"
        return vbbClient?.takeIf { it.first == key }?.second ?: VbbHafasSource(accessId, baseUrl).also { vbbClient = key to it }
    }

    private fun pte(authorization: String): PteSource =
        pteClient?.takeIf { it.first == authorization }?.second
            ?: PteSource(authorization).also { pteClient = authorization to it }

    private fun backendClient(backend: Backend, choice: SourceChoice): TransitSource = when (backend) {
        Backend.Vbb -> vbb(choice.vbbKey, choice.vbbBaseUrl)
        Backend.Bvg -> bvg
        Backend.Pte -> pte(choice.pteAuthorization.trim())
        Backend.Transitous -> transitous
    }

    // Berlin and Brandenburg: VBB HAFAS, BVG REST and public-transport-enabler in the chosen
    // order, one standing in for the other (see FamilySource).
    private val vbbFamily = FamilySource(DataSource.Bvg, {
        val current = choice()
        current.inUse.filter { it.family == DataSource.Bvg }.map { it to backendClient(it, current) }
    }, SourceChain(health), standIn = { choice().active.size > 1 })

    // The names of long-distance trains of Transitous checked against the regional HAFAS (#271, see RideKinds).
    private val kindCheck = RideKindCheck(clients?.invoke(DataSource.Bvg) ?: vbbFamily) { kindLookups && DataSource.Bvg in choice().active }

    /**
     * [page] with the kinds of its long-distance trains as HAFAS knows them, where it came from
     * Transitous (see RideKindCheck), and the freshest live times of the realtime overlays (see RealtimeOverlays).
     */
    private fun withKinds(source: DataSource, page: JourneyPage): JourneyPage =
        if (source != DataSource.Transitous) page else page.copy(journeys = kindCheck.journeys(RealtimeOverlays.journeys(page.journeys, fetched = true)))

    /**
     * Where the user is, or the middle of the map: the search for places puts those nearby
     * first. Set by the interface; null while it is not known.
     */
    @Volatile
    var searchNear: Pair<Double, Double>? = null

    /**
     * The middle of the region the search for places prefers: where the user is, else the
     * middle of the map or the last known place. Unlike [searchNear] it is never shown as a
     * distance. Set by the interface; null while it is not known.
     */
    @Volatile
    var searchRegion: Pair<Double, Double>? = null

    /**
     * rv106: a place the open search is about, set by the search panel while it is open: the
     * other end of the journey being planned, or the middle of the map searched on. Only one far
     * abroad of the user's region takes its place (see searchRegionWith).
     */
    @Volatile
    var searchAnchor: Pair<Double, Double>? = null

    // The other stops of a station complex found by a search, by the id of the stop shown for
    // it: the tram and bus stops beside a rail station, or the same station of another provider.
    private val complexes = java.util.concurrent.ConcurrentHashMap<String, List<String>>()

    // Stops the search found, by id: where a board opened from the search stands (see foreignTwinMembers).
    private val seenStops = java.util.concurrent.ConcurrentHashMap<String, Stop>()

    // Stops already looked at for a foreign feed's twin, each once.
    private val twinChecked = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /**
     * The stops of other feeds that are the station [stopId] (see foreignTwinsOf), for a board
     * opened from the search before the map grouped them (#96: the SNCF's "Francfort sur le
     * Main" beside Frankfurt Hbf, with the trains to France). Only for a long-distance station
     * of Transitous, looked up once from the stops around it (a request kept for a while).
     */
    private suspend fun foreignTwinMembers(stopId: String): List<String> {
        if (!twinLookupWanted(stopId)) return emptyList()
        val stop = seenStops[stopId] ?: return emptyList()
        if (!twinChecked.add(stopId)) return emptyList()
        val at = stop.position ?: return emptyList()
        val around = attempt { nearbyStops(at.first, at.second, TWIN_NEARBY_STOPS) }.getOrDefault(emptyList())
        val twins = foreignTwinsOf(stop, around).map { it.id }
        if (twins.isNotEmpty()) {
            twinIds.addAll(twins)
            joinComplex(stopId, twins)
        }
        return twins
    }

    /** True when [stopId] is a long-distance station of Transitous not yet looked at for twins (see foreignTwinMembers); no request. */
    private fun twinLookupWanted(stopId: String): Boolean {
        val stop = seenStops[stopId] ?: return false
        return sourceOf(stopId) == DataSource.Transitous && "express" in stop.products && stopId !in twinChecked
    }

    // The twins of other feeds found so far: extras of their station's board, not waited for (rv82).
    private val twinIds = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    // The answer of a provider other than Transitous to the latest query, by provider and query: the
    // search and the search for far stations, asked at once, share one request (see sharedHits).
    private val providerHits = java.util.concurrent.ConcurrentHashMap<String, CompletableDeferred<List<Stop>>>()

    /** The stops [source] finds for [query], asked once for the search and the far stations together. */
    private suspend fun sharedHits(source: DataSource, query: String, results: Int): List<Stop> {
        val prefix = "${source.name}|"
        val key = prefix + query
        val fresh = CompletableDeferred<List<Stop>>()
        val known = providerHits.putIfAbsent(key, fresh)
        if (known != null) return known.await()
        // Only the latest query of each provider is kept.
        providerHits.keys.removeIf { it != key && it.startsWith(prefix) }
        return try {
            // rv138 review: noted by the breaker here, by the one who asked: one who waits for the same
            // request must not count its failure a second time, nor the cancelled one's as a failure.
            noted(source) { client(source).searchStops(query, results) }.also { fresh.complete(it) }
        } catch (e: Throwable) {
            providerHits.remove(key, fresh)
            // One who waits for it is not cancelled with the one who asked: a plain failure for it.
            fresh.completeExceptionally(if (e is CancellationException) IOException("search cancelled") else e)
            throw e
        }
    }

    /**
     * Remembers [members] as further stops of the station shown as [host] (one sign on the map
     * for the parts of a big station, see stationGroups), so its departures come from all of them.
     */
    fun joinComplex(host: String, members: List<String>) {
        val more = members.filter { it != host }
        if (more.isEmpty()) return
        complexes[host] = (complexes[host].orEmpty() + more).distinct()
    }

    /** True when a provider in use has data for a position. */
    fun covers(latitude: Double, longitude: Double): Boolean = choice().covers(latitude, longitude)

    private fun client(source: DataSource): TransitSource = clients?.invoke(source) ?: when (source) {
        DataSource.Bvg -> vbbFamily
        DataSource.Transitous -> transitousCapped
    }

    override suspend fun nearbyStops(latitude: Double, longitude: Double, results: Int): List<Stop> {
        val source = sourceAt(latitude, longitude)
        fun standInFor() = choice().active.firstOrNull { it != source && coversPosition(it, latitude, longitude) }
        return try {
            reached(source) { briefWhileFailing(source, standInFor() != null) { client(source).nearbyStops(latitude, longitude, results) } }.map { signed(source, it) }
        } catch (e: SourceUnreachableException) {
            // Another family in use that covers the place stands in, with its own stops.
            val standIn = standInFor() ?: throw e
            val stops = reached(standIn) { client(standIn).nearbyStops(latitude, longitude, results) }.map { signed(standIn, it) }
            noteStandIn(standIn)
            stops
        }
    }

    /** Remembers for the hint that the family [standIn] answered in place of the first choice. */
    private fun noteStandIn(standIn: DataSource) {
        val current = choice()
        val first = current.inUse.firstOrNull() ?: return
        val answered = current.inUse.firstOrNull { it.family == standIn } ?: return
        health.record(first, answered)
    }

    private fun coversPosition(source: DataSource, latitude: Double, longitude: Double): Boolean =
        SourcePolicy.covers(source, latitude, longitude)

    override suspend fun nearestPlace(latitude: Double, longitude: Double): Stop? {
        val source = sourceAt(latitude, longitude)
        return client(source).nearestPlace(latitude, longitude)?.let { marked(source, it) }
    }

    override suspend fun searchStops(query: String, results: Int): List<Stop> = searchStopsEarly(query, results, null)

    /**
     * The places for [query]: all providers in use at once, and OpenStreetMap (Photon) for the
     * points of interest and addresses they lack; one that fails leaves the results of the others.
     * rv79: only the providers that cover the region of the search are waited for in full (see
     * [gatherAnswers]); a provider far from its area (the BVG in Dresden) and Photon add what they
     * have by then and a short grace after, and [early] gets the results of the awaited ones at
     * once while the others are still on their way.
     */
    override suspend fun searchStopsEarly(query: String, results: Int, early: (suspend (List<Stop>) -> Unit)?): List<Stop> {
        val near = searchNear
        val region = searchRegionWith(near ?: searchRegion, searchAnchor)
        // Transitous and Photon are asked for places near the region first.
        transitous.searchBias = region
        val active = choice().active
        val covering = active.filter { source -> region == null || coversPosition(source, region.first, region.second) }
        val tasks: List<GatherTask<String, List<Stop>>> = active.map { source ->
            // rv138: a provider whose breaker is open is not waited for in full where another covering one is.
            val awaited = source in covering && (!breaker.open(source) || covering.none { it != source && !breaker.open(it) })
            GatherTask(source.key, awaited = awaited) {
                // sharedHits notes the outcome itself, once per request sent (rv138 review).
                val found = if (source == DataSource.Transitous) {
                    noted(source) { client(source).searchStops(query, results) }
                } else {
                    sharedHits(source, query, results)
                }
                found.map { signed(source, it) }
            }
        } + GatherTask(OSM_KEY, awaited = false) { photon.search(query, near, results, bias = region) }
        val chosen = choice()
        // Merging and ranking off the main thread, which the search field asks from (#109).
        suspend fun merged(answers: Map<String, Result<List<Stop>>>): Pair<List<Stop>, Map<String, List<String>>> =
            withContext(Dispatchers.Default) {
                val joined = mutableMapOf<String, List<String>>()
                val found = active.map { it to answers.getValue(it.key) }
                mergeSearch(query, found, answers.getValue(OSM_KEY), results, near, region, { latitude, longitude -> chosen.covers(latitude, longitude) }, joined) to joined
            }
        // rv79 review: an empty answer does not start the grace (OpenStreetMap may be the only one with the address).
        val answers = gatherAnswers(
            tasks, PLACE_SEARCH_GRACE_MILLIS, PLACE_SEARCH_CAP_MILLIS,
            emptyGraceMillis = PLACE_SEARCH_EMPTY_GRACE_MILLIS, useful = { it.isNotEmpty() },
        ) { partial ->
            if (early != null) merged(partial).first.takeIf { it.isNotEmpty() }?.let { early(it) }
        }
        val found = active.map { it to answers.getValue(it.key) }
        val osm = answers.getValue(OSM_KEY)
        if (found.all { it.second.isFailure } && osm.isFailure) {
            throw found.firstNotNullOfOrNull { it.second.exceptionOrNull() } ?: IOException("search failed")
        }
        // Every stop found, for the board of one opened from here (see foreignTwinMembers).
        found.forEach { (_, answer) -> answer.getOrNull()?.forEach { if (it.kind == PlaceKind.Stop) seenStops[it.id] = it } }
        val (list, joined) = merged(answers)
        // The stops of one station complex are remembered, so its departures come from all of them.
        joined.forEach { (host, members) -> complexes[host] = members }
        // Nothing found while a source failed: the failure is the answer (the search says the
        // network is the trouble), not an empty list that reads as "does not exist" (rv75).
        if (list.isEmpty()) {
            (found.firstNotNullOfOrNull { it.second.exceptionOrNull() } ?: osm.exceptionOrNull())?.let { throw it }
        }
        return list
    }

    override val searchCenter: Pair<Double, Double>? get() = searchNear ?: searchRegion

    override suspend fun searchLongDistance(query: String, results: Int): List<Stop> {
        // Without the bias for the region: "Hamburg" in Berlin asks Transitous for the stations of
        // Hamburg; the other providers have no bias, so the answer of the search asked at the same
        // time serves (see sharedHits) instead of a second request. rv79: Transitous, which knows
        // the stations everywhere, is waited for; the others add what they have by then.
        val active = choice().active
        val tasks = active.map { source ->
            GatherTask(source.key, awaited = source.area == null || DataSource.Transitous !in active) {
                val found = if (source == DataSource.Transitous) {
                    transitous.searchStopsNear(query, results, null)
                } else {
                    sharedHits(source, query, results)
                }
                found.map { signed(source, it) }
            }
        }
        val found = gatherAnswers(tasks, PLACE_SEARCH_GRACE_MILLIS, PLACE_SEARCH_CAP_MILLIS).values.flatMap { it.getOrDefault(emptyList()) }
        val region = searchRegionWith(searchNear ?: searchRegion, searchAnchor)
        return withContext(Dispatchers.Default) { longDistanceStations(query, found, local = emptyList(), region = region) }
    }

    /** Vehicles of the provider for the middle of the box; Transitous has them only for small boxes. */
    override suspend fun vehicles(
        north: Double,
        west: Double,
        south: Double,
        east: Double,
        results: Int,
        products: Set<String>?,
    ): List<Vehicle> {
        val source = sourceAt((north + south) / 2, (west + east) / 2)
        val found = client(source).vehicles(north, west, south, east, results, products).map { vehicle ->
            vehicle.copy(
                tripId = source.prefix + vehicle.tripId,
                direction = localStopTerms(vehicle.direction),
                nextStop = vehicle.nextStop?.let { localStopTerms(it) },
            )
        }
        // Long-distance trains under the names HAFAS gave them (#271); no request.
        return if (source == DataSource.Transitous) kindCheck.vehicles(found) else found
    }

    override suspend fun tripPath(tripId: String): List<Pair<Double, Double>> {
        if (simId(tripId)) return simCourse(tripId).path
        val source = sourceOf(tripId)
        return client(source).tripPath(plain(source, tripId))
    }

    override suspend fun tripStopovers(tripId: String): List<Stopover> {
        if (simId(tripId)) return simCourse(tripId).stops
        val source = sourceOf(tripId)
        return client(source).tripStopovers(plain(source, tripId)).map { marked(source, it) }
    }

    override suspend fun tripCourse(tripId: String): TripCourse {
        if (simId(tripId)) return simCourse(tripId)
        val source = sourceOf(tripId)
        val raw = client(source).tripCourse(plain(source, tripId))
        // Off the main thread: the way of a whole run is cleaned point by point (see withoutBacktracks).
        val course = withContext(Dispatchers.Default) { withTrack(source, withKind(marked(source, raw))) }
        // The hops still without a way: its vehicle stands at their stations (see TripTrack).
        // With the live times known for the run where the provider sent none (see withKnownCourseLive).
        return withKnownCourseLive(course.copy(airHops = airHops(course.path, course.stops.map { it.place?.position })))
    }

    /** [course] under the name HAFAS gave its run, where one is known (#271, see RideKinds); no request. */
    private fun withKind(course: TripCourse): TripCourse {
        val fix = RideKindFixes.get(course.tripId) ?: return course
        if (course.line == fix.line || !hafasNameWins(course.line, fix.line)) return course
        return course.copy(line = fix.line, product = fix.product, providerColor = fix.color, providerTextColor = fix.textColor)
    }

    /**
     * [course] with the tracks of its train where its source sends only air lines between
     * stations (see airHops): the regional HAFAS (BVG, VBB) for an ICE, an IC or a regional
     * train from elsewhere. The same run at Transitous, found by its line and planned departure
     * at one of its first stations, lends its way for those hops (see spliceTrack). The course
     * as it is when Transitous is not in use, does not know the run or takes too long.
     */
    private suspend fun withTrack(source: DataSource, course: TripCourse): TripCourse {
        if (!wantsTrack(source, course.product, course.line)) return course
        val stops = course.stops.map { it.place?.position }
        if (airHops(course.path, stops).isEmpty()) return course
        val boards = course.stops.mapNotNull { stop ->
            val position = stop.place?.position ?: return@mapNotNull null
            val planned = stop.plannedDeparture ?: stop.departure ?: return@mapNotNull null
            position to planned
        }
        // A Transitous trip without its own way (a foreign feed's copy of a German train, #280)
        // never waits: the known track or none, and a lookup for the next load. Its vehicle
        // stands at the stations meanwhile (see TripCourse.airHops).
        val track = if (source == DataSource.Transitous) {
            knownTrackOrPrefetch(course.tripId, course.line, course.direction, boards)
        } else {
            foregroundTrack(course.tripId, course.line, course.direction, boards)
        } ?: return course
        return course.copy(path = spliceTrack(course.path, stops, track))
    }

    /** The track known for [tripId]; where none is known yet it is looked up in the background (no wait). */
    private fun knownTrackOrPrefetch(
        tripId: String,
        line: String?,
        direction: String?,
        boards: List<Pair<Pair<Double, Double>, OffsetDateTime>>,
    ): List<Pair<Double, Double>>? {
        TrackCache.get(tripId)?.let { return it.takeIf { track -> track.size >= 2 } }
        if (TrackCache.claim(tripId)) {
            val job = trackScope.launch { boundedTrack(tripId, line, direction, boards) }
            job.invokeOnCompletion { TrackCache.release(tripId) }
        }
        return null
    }

    /**
     * True when a trip of [product] from [source] may get its tracks from Transitous (see
     * withTrack): a train of the regional HAFAS, and a train of Transitous itself whose feed
     * sends only air lines (#280: Rejseplanen's copy of a Railjet Berlin - Hamburg), which takes
     * the way of another copy of the run.
     */
    private fun wantsTrack(source: DataSource, product: String, line: String?): Boolean =
        runsOnRails(product, line) && Backend.Transitous in choice().inUse

    /**
     * [boundedTrack] for someone waiting for it (a course, a journey with its ways). A trip that
     * a prefetch is looking up already ([TrackCache.claim]) is not asked for a second time: its
     * answer is waited for up to [TRACK_CLAIM_WAIT_MILLIS], else the course goes without it.
     */
    private suspend fun foregroundTrack(
        tripId: String,
        line: String?,
        direction: String?,
        boards: List<Pair<Pair<Double, Double>, OffsetDateTime>>,
    ): List<Pair<Double, Double>>? {
        TrackCache.get(tripId)?.let { return it.takeIf { track -> track.size >= 2 } }
        if (!TrackCache.claim(tripId)) {
            val known = withTimeoutOrNull(TRACK_CLAIM_WAIT_MILLIS) {
                while (TrackCache.isClaimed(tripId)) delay(TRACK_CLAIM_POLL_MILLIS)
                TrackCache.get(tripId)
            }
            return known?.takeIf { it.size >= 2 }
        }
        // rv82: the tracks are an extra of the ride (see SourcePolicy): waited for up to
        // TRACK_WAIT_MILLIS, then the ride is shown without them and the lookup ends in the
        // background, for the next load (before, the ride waited up to TRACK_LOOKUP_MILLIS).
        val lookup = trackScope.async {
            try {
                boundedTrack(tripId, line, direction, boards)
            } finally {
                TrackCache.release(tripId)
            }
        }
        return withTimeoutOrNull(TRACK_WAIT_MILLIS) { lookup.await() }?.takeIf { it.size >= 2 }
    }

    /**
     * [trackOf] within [TRACK_LOOKUP_MILLIS]; null on failure or when it takes longer. A
     * failure (timeout, HTTP, I/O) is kept for a short while (see [TrackCache.putFailure]) so a
     * trip whose lookup fails is not asked for again on every load; a cancellation by the caller
     * is not a failure and is passed on.
     */
    private suspend fun boundedTrack(
        tripId: String,
        line: String?,
        direction: String?,
        boards: List<Pair<Pair<Double, Double>, OffsetDateTime>>,
    ): List<Pair<Double, Double>>? {
        var answered = false
        return try {
            val track = withTimeoutOrNull(TRACK_LOOKUP_MILLIS) { trackOf(tripId, line, direction, boards).also { answered = true } }
            // Timed out (withTimeoutOrNull only returns null by itself when trackOf did not end).
            if (!answered) TrackCache.putFailure(tripId)
            track
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            TrackCache.putFailure(tripId)
            null
        }
    }

    /**
     * The way at Transitous of the run [tripId] of [line] towards [direction] that leaves the places of [boards] at
     * their planned times (its first stations are tried, see TRACK_LOOKUP_STOPS); null where it
     * is not found. Kept per trip, a miss too, so a trip is looked up once (see TrackCache).
     */
    private suspend fun trackOf(
        tripId: String,
        line: String?,
        direction: String?,
        boards: List<Pair<Pair<Double, Double>, OffsetDateTime>>,
    ): List<Pair<Double, Double>>? {
        TrackCache.get(tripId)?.let { return it.takeIf { track -> track.size >= 2 } }
        if (line == null || boards.isEmpty()) return null
        // A Transitous trip never lends its own (missing) way to itself.
        val own = if (sourceOf(tripId) == DataSource.Transitous) plain(DataSource.Transitous, tripId) else null
        for ((position, planned) in boards.take(TRACK_LOOKUP_STOPS)) {
            val found = transitous.departures(
                positionStopId(position.first, position.second),
                TRACK_LOOKUP_RESULTS,
                TRACK_PRODUCTS,
                planned.minusMinutes(TRACK_LOOKUP_LEAD_MINUTES),
            )
            // The best fitting runs: by name or long-distance number, else by kind, minute and
            // direction, DELFI's copy first (see trackLenders); the first with a real way lends it.
            // Another feed's copy drawn station to station (#280: the Dutch one of the RJ 382) is
            // passed over, so the ride is not left with straight lines for good.
            for (runId in trackLenders(found, own, line, planned, direction).take(TRACK_LENDER_TRIES)) {
                val track = transitous.tripPath(runId)
                if (!lendsWay(track)) continue
                TrackCache.put(tripId, track)
                // The track of an ICE or IC also goes into the long-distance network of the map far out.
                LongDistanceNetwork.noteTrack(line, track)
                return track
            }
        }
        // Answered, but no such run: not asked again for a while.
        TrackCache.put(tripId, emptyList())
        return null
    }

    /** True when [leg] is a train of [source] whose way has air lines that Transitous may fill (see withTrack). */
    private fun needsTrack(source: DataSource, leg: Leg): Boolean =
        !leg.walking && leg.tripId != null && wantsTrack(source, leg.product, leg.line) && airHops(leg.path, rideStopPositions(leg)).isNotEmpty()

    /** [leg] with the tracks Transitous lent its trip (see [trackOf]); as it is without them. */
    private fun splicedLeg(leg: Leg, track: List<Pair<Double, Double>>?): Leg = withLentTrack(leg, track)

    private fun boardsOf(leg: Leg): List<Pair<Pair<Double, Double>, OffsetDateTime>> {
        val position = leg.fromPlace?.position ?: leg.path.firstOrNull() ?: return emptyList()
        return listOf(position to (leg.plannedDeparture ?: leg.departure))
    }

    /**
     * [journey] with the tracks of its trains where its source sends air lines (see withTrack).
     * With [wait] the trips not known yet are looked up now (all at once, bounded in time);
     * otherwise only known tracks are used and the others are looked up in the background
     * (see [prefetchTracks]), for the next time the journey is loaded. Legs that have their
     * own way cost no request.
     */
    private suspend fun withTracks(source: DataSource, journey: Journey, wait: Boolean): Journey {
        val wanting = journey.legs.filter { needsTrack(source, it) }
        if (wanting.isEmpty()) return journey
        val tracks = if (wait) {
            coroutineScope {
                wanting.distinctBy { it.tripId }.map { leg ->
                    async { leg.tripId!! to foregroundTrack(leg.tripId!!, leg.line, leg.direction, boardsOf(leg)) }
                }.map { it.await() }.toMap()
            }
        } else {
            prefetchTracks(wanting)
            return withKnownTracks(journey, wanting)
        }
        return journey.copy(legs = journey.legs.map { leg -> if (leg in wanting) splicedLeg(leg, tracks[leg.tripId]) else leg })
    }

    /** [journey] with the tracks already known for its legs of [wanting]; no request. */
    private fun withKnownTracks(journey: Journey, wanting: List<Leg>): Journey =
        journey.copy(legs = journey.legs.map { leg -> if (leg in wanting) splicedLeg(leg, TrackCache.get(leg.tripId!!)) else leg })

    /**
     * [page] with the tracks known for its trains. The trips still wanting one are gathered
     * across all its journeys and the first few looked up in one background prefetch (replacing
     * the prefetch of the page before, see [pagePrefetch]); the page itself uses cache hits only.
     */
    private fun withTracks(source: DataSource, page: JourneyPage): JourneyPage {
        KnownTrains.noteJourneys(page.journeys, hafas = source == DataSource.Bvg)
        // Outside the Berlin overview their notices fill the region's (see AlertHarvest); off this thread.
        if (source == DataSource.Transitous) AlertHarvest.noteJourneys(page.journeys)
        val wanting = page.journeys.associateWith { journey -> journey.legs.filter { needsTrack(source, it) } }
        val all = wanting.values.flatten()
        synchronized(pagePrefetchLock) {
            // The lookups of the page before for trips this page no longer shows are dropped;
            // those it still shows go on (a repeated search would otherwise lose them).
            val wanted = all.mapNotNull { it.tripId }.toSet()
            val (kept, stale) = pagePrefetch.entries.partition { it.key in wanted && it.value.isActive }
            stale.forEach { it.value.cancel() }
            pagePrefetch = kept.associate { it.key to it.value } + prefetchTracks(all)
        }
        if (all.isEmpty()) return withKinds(source, page)
        return withKinds(
            source,
            page.copy(
                journeys = page.journeys.map { journey ->
                    val legs = wanting[journey].orEmpty()
                    if (legs.isEmpty()) journey else withKnownTracks(journey, legs)
                },
            ),
        )
    }

    // Lookups of tracks that nobody waits for, off the main thread. The scope lives as long as
    // this source (the process); each lookup is a Job of its own in it.
    private val trackScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // The prefetch of the search page shown last (a new search, an earlier or a later page), by
    // trip id. It lives until the next page replaces it: that page cancels the lookups of trips
    // it does not show, so lookups still pending for results no longer on screen are dropped (a
    // cancelled lookup is not cached as a failure and releases its claim). The prefetch of a
    // single journey (refreshJourney) is not tracked here and runs to its end.
    private var pagePrefetch: Map<String, Job> = emptyMap()
    private val pagePrefetchLock = Any()

    /**
     * Looks up the tracks of the first few trips of [legs] not known yet, in the background;
     * the Job of each lookup by its trip id.
     */
    private fun prefetchTracks(legs: List<Leg>): Map<String, Job> =
        legs.distinctBy { it.tripId }
            .filter { TrackCache.get(it.tripId!!) == null && !TrackCache.isClaimed(it.tripId!!) }
            .take(TRACK_PREFETCH_TRIPS)
            .filter { TrackCache.claim(it.tripId!!) }
            .associate { leg ->
                val tripId = leg.tripId!!
                val job = trackScope.launch { boundedTrack(tripId, leg.line, leg.direction, boardsOf(leg)) }
                // Released on completion, also when cancelled before it started.
                job.invokeOnCompletion { TrackCache.release(tripId) }
                tripId to job
            }

    // rv82: off the main thread (the boards ask from it): the lists of a complex are merged, cleaned and sorted here.
    override suspend fun departures(
        stopId: String,
        results: Int,
        products: Set<String>,
        time: OffsetDateTime?,
    ): List<Departure> = if (simId(stopId)) emptyList() else withContext(Dispatchers.Default) { departuresNow(stopId, results, products, time) }

    /**
     * The departures of [stopId] and of the other stops of its station complex. rv82: only the
     * stops of the station's own provider are waited for (see SourcePolicy); a stop of another
     * provider and another feed's twin of the station (looked up at the same time, no longer
     * before) add what they have by a short grace after them. Before, the board waited for the
     * slowest of all, also for a twin at Transitous with its read timeout of 25 s, and the first
     * board of a long-distance station waited for the search of its twins before it asked.
     */
    private suspend fun departuresNow(
        stopId: String,
        results: Int,
        products: Set<String>,
        time: OffsetDateTime?,
    ): List<Departure> {
        val station = StationIdentity.resolveId(stopId)
        val members = complexes[station].orEmpty()
        val lookTwins = members.isEmpty() && twinLookupWanted(station)
        // In the order they leave, cancelled runs at their planned time (see departureOrderTime),
        // each ride once (an S1 and an extra "1" at the same minute, see withoutDoubleRides).
        if (members.isEmpty() && !lookTwins) return inDepartureOrder(withoutDoubleRides(departuresAt(station, results, products, time))).also(::noteZone)
        // A station complex: the departures of all its stops at once, in one list by time. One
        // stop that fails leaves the others; the same ride from two providers shows once.
        val own = sourceOf(station)
        val question = "|$results|${products.sorted()}|$time"
        val tasks = listOf(GatherTask(station, awaited = true) { departuresAt(station, results, products, time) }) +
            members.map { id ->
                if (sourceOf(id) == own && id !in twinIds) {
                    GatherTask(id, awaited = true) { departuresAt(id, results, products, time) }
                } else {
                    GatherTask(id, awaited = false) { extraDepartures(id + question) { departuresAt(id, results, products, time) } }
                }
            } +
            listOfNotNull(
                if (lookTwins) {
                    GatherTask(TWINS_KEY, awaited = false) {
                        extraDepartures(TWINS_KEY + station + question) {
                            val twins = foreignTwinMembers(station)
                            coroutineScope { twins.map { id -> async { attempt { departuresAt(id, results, products, time) } } }.map { it.await() } }
                                .let { asked -> if (asked.isNotEmpty() && asked.all { it.isFailure }) throw asked.first().exceptionOrNull()!! else mergeDepartures(asked.map { it.getOrDefault(emptyList()) }) }
                        }
                    }
                } else {
                    null
                },
            )
        val answers = gatherAnswers(tasks, SourcePolicy.BOARD_EXTRA_GRACE_MILLIS, SourcePolicy.SOLE_SOURCE_CAP_MILLIS)
        val now = System.currentTimeMillis()
        // rv82 review: the answers of the round before stand in only beside a fresh one. When
        // nothing answered now (no network, the sources down) the board is an error (#196), not a
        // list of old extras that looks current.
        val anyFresh = answers.values.any { it.isSuccess }
        val asked = tasks.map { task ->
            val answer = answers.getValue(task.key)
            // An extra that missed its grace: its answer of the round before, while it is fresh.
            if (answer.isFailure && !task.awaited && anyFresh) {
                val known = extraAnswers[(if (task.key == TWINS_KEY) TWINS_KEY + station else task.key) + question]
                if (known != null && now - known.first < EXTRA_KEEP_MILLIS) return@map Result.success(known.second)
            }
            answer
        }
        if (asked.all { it.isFailure }) throw asked.first().exceptionOrNull() ?: IOException("departures failed")
        return mergeDepartures(asked.map { it.getOrDefault(emptyList()) }).take(results).also(::noteZone)
    }

    // The last answer of each extra of a board (a stop of another provider, another feed's twins,
    // see departuresNow), by stop and question, with its time: one that misses its grace shows
    // this while it is fresh. The requests run on in [extraScope] when the board no longer
    // waits, so a late answer is kept for the next round (the boards ask every 30 s).
    private val extraAnswers = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, List<Departure>>>()
    private val extraScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private suspend fun extraDepartures(key: String, block: suspend () -> List<Departure>): List<Departure> =
        extraScope.async {
            block().also {
                if (extraAnswers.size > EXTRA_ANSWERS_KEPT) extraAnswers.clear()
                extraAnswers[key] = System.currentTimeMillis() to it
            }
        }.await()

    // The clocks of the stop whose departures were just loaded, for the zone of a time picked next (see StopZones).
    private fun noteZone(departures: List<Departure>) {
        StopZones.noteDepartures(departures.firstNotNullOfOrNull { it.plannedTime ?: it.time })
    }

    override suspend fun stopLines(stopId: String): List<StopLine> {
        val source = sourceOf(stopId)
        return reached(source) { client(source).stopLines(plain(source, stopId)) }
    }

    override suspend fun lineDepartures(stopId: String, line: String, product: String): List<Departure> {
        val source = sourceOf(stopId)
        val found = reached(source) { client(source).lineDepartures(plain(source, stopId), line, product) }
            .map { marked(source, it) }
        return if (source == DataSource.Transitous) kindCheck.departures(RealtimeOverlays.departures(found, stopId, fetched = true)) else found
    }

    private suspend fun departuresAt(
        stopId: String,
        results: Int,
        products: Set<String>,
        time: OffsetDateTime?,
    ): List<Departure> {
        val source = sourceOf(stopId)
        return reached(source) { client(source).departures(plain(source, stopId), results, products, time) }
            .map { marked(source, it) }
            // Outside the Berlin overview their notices fill the region's (see AlertHarvest).
            .also { if (source == DataSource.Transitous) AlertHarvest.noteDepartures(it) }
            .also { KnownTrains.noteDepartures(it, hafas = source == DataSource.Bvg) }
            // Long-distance trains under the names HAFAS gives them (#271, see RideKindCheck),
            // and the freshest live times of the realtime overlays (see RealtimeOverlays).
            .let { if (source == DataSource.Transitous) kindCheck.departures(RealtimeOverlays.departures(it, stopId, fetched = true)) else it }
    }

    /**
     * The large stations around a place away from Berlin, for the notices of its region (see
     * regionDisruptions): of Transitous, the stops nearest to it and the main stations its
     * search finds near it, rail first (see bigStopsIn). Two requests, both kept for a while
     * by TransitousSource. Empty when Transitous is not in use.
     */
    suspend fun regionHubs(latitude: Double, longitude: Double): List<Stop> = coroutineScope {
        if (DataSource.Transitous !in choice().active) return@coroutineScope emptyList()
        val center = latitude to longitude
        val near = async { attempt { transitous.nearbyStops(latitude, longitude, REGION_NEARBY_STOPS) } }
        val main = async { attempt { transitous.searchStopsNear(REGION_MAIN_QUERY, REGION_MAIN_RESULTS, center) } }
        val found = near.await().getOrDefault(emptyList()) + main.await().getOrDefault(emptyList())
        bigStopsIn(found, regionBox(center), center, REGION_HUBS).map { marked(DataSource.Transitous, it) }
    }

    override suspend fun arrivals(
        stopId: String,
        products: Set<String>,
        time: OffsetDateTime,
        durationMinutes: Int,
    ): List<Arrival> {
        val source = sourceOf(stopId)
        return client(source).arrivals(plain(source, stopId), products, time, durationMinutes).map { arrival ->
            arrival.copy(tripId = arrival.tripId?.let { source.prefix + it })
        }
    }

    // Off the main thread (see journeysNow): what is made of an answer (stop names, ways cut and
    // cleaned, walks led to OpenStreetMap's entrances, tracks) is real work, and the callers on
    // the main thread (searches, offers, refresh rounds) waited for it with every answer.
    override suspend fun journeys(
        from: Stop,
        to: Stop,
        options: SearchOptions,
        results: Int,
        departure: OffsetDateTime?,
        arrival: OffsetDateTime?,
    ): JourneyPage = if (SimulatedSource.owns(from.id, to.id)) {
        // rv116: a search of the simulated trip (Plan B, the other ways, the rescue): answered by the simulation, never sent.
        JourneyPage(SimulatedSource.answers?.journeys(from, to, departure).orEmpty(), null, null)
    } else {
        withContext(Dispatchers.Default) { journeysNow(from, to, options, results, departure, arrival) }
    }

    /** rv116: a run of the simulated trip, from the simulation; never from a provider. */
    private fun simCourse(tripId: String): TripCourse =
        SimulatedSource.answers?.course(tripId) ?: throw java.io.IOException("no simulation for $tripId")

    private suspend fun journeysNow(
        from: Stop,
        to: Stop,
        options: SearchOptions,
        results: Int,
        departure: OffsetDateTime?,
        arrival: OffsetDateTime?,
    ): JourneyPage {
        // Where the search starts, for the zone of a time picked next (see StopZones).
        from.position?.let { StopZones.searchOrigin = it }
        // The OpenStreetMap packs of the states of both ends (and the stop on the way), where
        // the app has them, so that the walks are led to stop positions and entrances there.
        // rv79: read while the provider is asked, not before (the first search in another state
        // read its tiles first and only then sent the request); the page waits for them, as the
        // rating of its changes needs them.
        return coroutineScope {
            val packs = async { OsmStations.ensureRegions(listOfNotNull(from.position, to.position, options.via?.place?.position), searched = true) }
            val page = journeysAsked(from, to, options, results, departure, arrival)
            packs.await()
            page
        }
    }

    private suspend fun journeysAsked(
        from: Stop,
        to: Stop,
        options: SearchOptions,
        results: Int,
        departure: OffsetDateTime?,
        arrival: OffsetDateTime?,
    ): JourneyPage {
        val source = journeySource(from, to, options)
        val via = options.via
        if (via != null) {
            // A stop of the same provider passed without a stay is asked for in one search;
            // everything else is put together from a search to the place and one from there.
            if (via.minutes > 0 || via.place.kind != PlaceKind.Stop || sourceOf(via.place.id) != source) {
                return viaJourneys(from, to, via, options.copy(via = null), results, departure, arrival)
            }
            val page = reached(source) {
                client(source).journeys(
                    placeFor(source, from), placeFor(source, to), plainVia(source, options), results, departure, arrival,
                )
            }
            val single = withTracks(source, withVia(marked(source, page), via))
            // Nothing soon (#35a: only the next morning, although trains passed the place all
            // evening): the same put together from a search to the place and one from there,
            // which keep to the time asked; the earlier of the two answers is shown.
            if (arrival == null) {
                val asked = departure ?: OffsetDateTime.now()
                if (viaFoundTooLate(asked, single.journeys)) {
                    val composed = try {
                        viaJourneys(from, to, via, options.copy(via = null), results, departure, null)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        null
                    }
                    if (composed != null && earlierVia(asked, single.journeys, composed.journeys)) return composed
                }
            }
            return single
        }
        val start = placeFor(source, from)
        val end = placeFor(source, to)
        fun standInFor() = choice().active.firstOrNull {
            it != source && covers(it, from) && covers(it, to) &&
                from.position != null && to.position != null
        }
        // The late trains of the start are looked for beside the search (see lateTrains).
        val late = lateTrains(source, from, start, end, options, departure, arrival)
        return try {
            val page = withTracks(source, reached(source) { marked(source, briefWhileFailing(source, standInFor() != null) { client(source).journeys(start, end, options, results, departure, arrival) }) })
            if (late == null) page else withLateJourneys(page, late.await().filter { withinLevel(it, options.comfort) })
        } catch (e: SourceUnreachableException) {
            // Another family in use that covers both places stands in for one whose backends all
            // failed (Transitous for Berlin, say); the places pass by their positions.
            val standIn = standInFor() ?: throw e
            val page = reached(standIn) {
                client(standIn).journeys(placeFor(standIn, from), placeFor(standIn, to), options, results, departure, arrival)
            }
            noteStandIn(standIn)
            withKinds(standIn, marked(standIn, page))
        }
    }

    /** The late trains looked for beside a search from [asked] on (see [lateTrains]): what [work] has once the search has its own answer. */
    private inner class LateSearch(val question: String, val asked: OffsetDateTime, val work: Deferred<LateAnswer>) {
        // Not in by the grace: the answer of the round before, while it is young, for what can still be made.
        suspend fun await(): List<Journey> {
            val answer = try {
                withTimeoutOrNull(SourcePolicy.EXTRA_GRACE_MILLIS) { work.await() }
            } catch (e: CancellationException) {
                // The search itself was given up, or only the lookup was.
                currentCoroutineContext().ensureActive()
                null
            } catch (e: Exception) {
                null
            }
            val young = answer ?: lateAnswers[question]?.takeIf { System.currentTimeMillis() - it.atMillis < EXTRA_KEEP_MILLIS }
                ?: return emptyList()
            return lateTrainJourneys(young.journeys, young.runs, asked)
        }
    }

    private class LateAnswer(val atMillis: Long, val runs: List<KnownTrains.LateRun>, val journeys: List<Journey>)

    // The lookups of late trains under way or just done, by question and minute (the levels of one
    // search ask the same), and the last answer to each question.
    private val lateWork = java.util.concurrent.ConcurrentHashMap<String, Deferred<LateAnswer>>()
    private val lateAnswers = java.util.concurrent.ConcurrentHashMap<String, LateAnswer>()

    /**
     * Looks for the trains that should have left [from] before the start of this search and leave
     * only after it (see lateTrainJourneys): Transitous knows many long-distance trains by the
     * timetable alone and finds none of them. Only for a search by departure from about now on,
     * from a station or a position at one, with long-distance trains, for someone looking at it (see [kindLookups]);
     * in [extraScope], so the search never waits long and a late answer serves the next round.
     * Null where there is nothing to look for.
     */
    private fun lateTrains(source: DataSource, from: Stop, start: Stop, end: Stop, options: SearchOptions, departure: OffsetDateTime?, arrival: OffsetDateTime?): LateSearch? {
        if (!kindLookups || source != DataSource.Transitous || arrival != null || options.bikeCombo || "express" !in options.products) return null
        // The own position counts as the station it is at (see KnownTrains.lateAt); a place of interest or a stop without such trains does not.
        if (from.kind == PlaceKind.Poi || (from.kind == PlaceKind.Stop && from.products.isNotEmpty() && "express" !in from.products)) return null
        val place = from.position ?: return null
        val now = OffsetDateTime.now()
        val asked = departure ?: now
        if (asked.isBefore(now.minusMinutes(LATE_ASK_BACK_MINUTES)) || asked.isAfter(now.plusMinutes(LATE_ASK_AHEAD_MINUTES))) return null
        // The level is left to the caller: one search for all of them.
        val plain = options.copy(comfort = TransferComfort.Normal)
        val question = "${start.id}|${end.id}|${end.position}|${plain.hashCode()}"
        if (lateWork.size > EXTRA_ANSWERS_KEPT) lateWork.clear()
        if (lateAnswers.size > EXTRA_ANSWERS_KEPT) lateAnswers.clear()
        val work = lateWork.computeIfAbsent(question + "|" + asked.toEpochSecond() / 60) {
            extraScope.async {
                val runs = attempt { kindCheck.lateRuns(place, asked) }.getOrDefault(emptyList())
                val walk = if (from.kind == PlaceKind.Stop) 0L else LATE_WALK_MINUTES
                val found = lateSearchStarts(runs).map { time ->
                    async { attempt { marked(source, client(source).journeys(start, end, plain, if (walk == 0L) LATE_RESULTS else 2 * LATE_RESULTS, time.minusMinutes(1 + walk), null)).journeys }.getOrDefault(emptyList()) }
                }.flatMap { it.await() }
                val shown = withKinds(source, JourneyPage(found, null, null)).journeys
                LateAnswer(System.currentTimeMillis(), runs, shown).also { lateAnswers[question] = it }
            }
        }
        return LateSearch(question, asked, work)
    }

    /**
     * True when the followed [journey] runs on a stand-in (#185): its handle is of another
     * provider than the one that would be asked first for its two ends (Transitous for a trip
     * in Berlin, after the VBB family failed once).
     */
    fun onStandIn(journey: Journey): Boolean {
        val token = journey.refreshToken ?: return false
        if (journey.split != null) return false
        val from = journey.legs.firstOrNull()?.fromPlace ?: return false
        val to = journey.legs.lastOrNull()?.toPlace ?: return false
        return sourceOf(token) != journeySource(from, to)
    }

    /**
     * The followed [journey], which runs on a stand-in (see [onStandIn]), found again with the
     * provider that would be asked first (#185): one search from its start at its departure,
     * the same rides picked by [preferredTwin] (its walks may differ and are taken), with the
     * names and planned times of the rides kept (its id stays). Null where it does not answer or has no such journey. Only for a followed trip,
     * with the backoff of [ReturnProbe]: the battery rule allows nothing else.
     */
    suspend fun preferredAgain(journey: Journey): Journey? {
        if (!onStandIn(journey)) return null
        val from = journey.legs.first().fromPlace ?: return null
        val to = journey.legs.last().toPlace ?: return null
        val preferred = journeySource(from, to)
        val page = reached(preferred) {
            client(preferred).journeys(placeFor(preferred, from), placeFor(preferred, to), SearchOptions(), RETURN_SEARCH_RESULTS, journey.departure.minusMinutes(1), null)
        }
        val twin = preferredTwin(journey, marked(preferred, page).journeys) ?: return null
        // Back on the first choice: the hint "Daten: Transitous" goes.
        noteStandIn(preferred)
        return withTracks(preferred, twin, wait = false)
    }

    override suspend fun refreshJourney(refreshToken: String, stopovers: Boolean, polylines: Boolean): Journey? =
        if (simId(refreshToken)) null else withContext(Dispatchers.Default) { refreshJourneyNow(refreshToken, stopovers, polylines) }

    private suspend fun refreshJourneyNow(refreshToken: String, stopovers: Boolean, polylines: Boolean): Journey? {
        val source = sourceOf(refreshToken)
        val fresh = client(source).refreshJourney(plain(source, refreshToken), stopovers, polylines)?.let { marked(source, it) }
            ?: return null
        if (source == DataSource.Transitous) AlertHarvest.noteJourneys(listOf(fresh))
        KnownTrains.noteJourneys(listOf(fresh), hafas = source == DataSource.Bvg)
        // Loaded with its ways (the detail, a followed trip): the tracks of its trains are waited for.
        // A Transitous trip does not wait for the track of another copy of its run (#280).
        val tracked = withTracks(source, fresh, wait = polylines && source != DataSource.Transitous)
        // A long-distance train under the name HAFAS gives it (#271): known at once, else looked up for the next load.
        // The freshest live times of the realtime overlays first (see RealtimeOverlays); the notices
        // of its rides at the EFA servers only for one loaded with its ways (the detail, a followed trip).
        return if (source == DataSource.Transitous) kindCheck.journey(RealtimeOverlays.journey(tracked, fetched = true, askNotices = polylines)) else tracked
    }

    // A further page goes to the provider of the page it follows.
    override suspend fun earlierJourneys(
        from: Stop,
        to: Stop,
        options: SearchOptions,
        earlierRef: String,
        results: Int,
    ): JourneyPage {
        if (SimulatedSource.owns(from.id, to.id)) return JourneyPage(emptyList(), null, null)
        val source = sourceOf(earlierRef)
        val page = client(source).earlierJourneys(
            placeFor(source, from), placeFor(source, to), plainVia(source, options), plain(source, earlierRef), results,
        )
        return withContext(Dispatchers.Default) { withTracks(source, withVia(marked(source, page), options.via)) }
    }

    override suspend fun laterJourneys(
        from: Stop,
        to: Stop,
        options: SearchOptions,
        laterRef: String,
        results: Int,
    ): JourneyPage {
        if (SimulatedSource.owns(from.id, to.id)) return JourneyPage(emptyList(), null, null)
        val source = sourceOf(laterRef)
        val page = client(source).laterJourneys(
            placeFor(source, from), placeFor(source, to), plainVia(source, options), plain(source, laterRef), results,
        )
        return withContext(Dispatchers.Default) { withTracks(source, withVia(marked(source, page), options.via)) }
    }

    /** [options] with the place on the way as [source] knows it. */
    private fun plainVia(source: DataSource, options: SearchOptions): SearchOptions {
        val via = options.via ?: return options
        return options.copy(via = via.copy(place = placeFor(source, via.place)))
    }

    /**
     * Journeys from [from] through [via] to [to], put together from two searches (see
     * [composeVia]). A pass without a stay leaves the usual change time at a stop.
     */
    private suspend fun viaJourneys(
        from: Stop,
        to: Stop,
        via: Via,
        options: SearchOptions,
        results: Int,
        departure: OffsetDateTime?,
        arrival: OffsetDateTime?,
    ): JourneyPage {
        val gap = if (via.minutes > 0 || via.place.kind != PlaceKind.Stop) via.minutes.toLong() else options.comfort.minutes.toLong()
        val found = composeVia(from, to, via, gap, departure, arrival) { start, end, leaves, arrives ->
            journeys(start, end, options, results, leaves, arrives).journeys
        }
        return JourneyPage(found, earlierRef = null, laterRef = null)
    }

    /**
     * Runs a request to [source]; a provider that cannot be reached at all (no network, a name
     * that does not resolve, a server error) is reported as [SourceUnreachableException].
     */
    private suspend fun <T> reached(source: DataSource, block: suspend () -> T): T =
        try {
            noted(source, block)
        } catch (e: CancellationException) {
            throw e
        } catch (e: SourceUnreachableException) {
            throw e
        } catch (e: HttpStatusException) {
            if (e.code >= 500) throw SourceUnreachableException(source, e, triedOf(source)) else throw e
        } catch (e: IOException) {
            throw SourceUnreachableException(source, e, triedOf(source))
        }

    /** rv138: [block], a request to [source], with its outcome noted by the breaker (see ProviderBreaker). */
    private suspend fun <T> noted(source: DataSource, block: suspend () -> T): T {
        val answer = try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            breaker.failed(source, e)
            throw e
        }
        breaker.succeeded(source)
        return answer
    }

    /**
     * rv138: [block], a request to [source], held to ProviderBreaker.QUICK_MILLIS while its breaker
     * is open and another family can [standIn] (see ProviderBreaker): a provider that keeps failing
     * no longer keeps the stand-in waiting for its full share. The request is sent all the same;
     * cut, it is a BriefWaitException (an IOException: not reached for this request, but no new failure
     * of the breaker, see ProviderBreaker.counts).
     */
    private suspend fun <T> briefWhileFailing(source: DataSource, standIn: Boolean, block: suspend () -> T): T {
        if (!standIn || !breaker.open(source)) return block()
        return try {
            withTimeout(ProviderBreaker.QUICK_MILLIS) { block() }
        } catch (e: TimeoutCancellationException) {
            throw BriefWaitException(source.key, ProviderBreaker.QUICK_MILLIS)
        }
    }

    // The backend behind a family that is asked directly, without a chain.
    private fun triedOf(source: DataSource): List<Backend> =
        choice().inUse.filter { it.family == source }.take(1)

    /**
     * For places around a position: the first family in the chosen order that covers it (with
     * the default order the local one in its area, Transitous elsewhere).
     */
    private fun sourceAt(latitude: Double, longitude: Double): DataSource {
        val active = choice().active
        return active.firstOrNull { coversPosition(it, latitude, longitude) }
            ?: active.firstOrNull { it.area == null }
            ?: active.first()
    }

    /**
     * For a search between two places: the first family in the chosen order that covers both;
     * else the one the start came from; else the first in use.
     */
    private fun journeySource(from: Stop, to: Stop, options: SearchOptions? = null): DataSource {
        val active = choice().active
        // The bike combo goes to Transitous where it is in use: only MOTIS rides by bicycle to the
        // first stop and from the last one; HAFAS can only carry the bicycle on the rides.
        if (options?.bikeCombo == true && DataSource.Transitous in active && from.position != null && to.position != null) {
            return DataSource.Transitous
        }
        return active.firstOrNull { covers(it, from) && covers(it, to) }
            ?: sourceOf(from.id).takeIf { it in active }
            ?: active.first()
    }

    /** A place for a request to [source]: its own id when it came from there, otherwise its position. */
    /**
     * The stop a search starts or ends at for [place] (#96): where [place] is a foreign feed's
     * stop of a station whose stop of the local feed is known (a member of its complex, see
     * StationIdentity.preferredIndex), that one: it has all the station's services, and MOTIS
     * reaches the twin's trains from it by the short footpath between them. Else [place].
     */
    private fun stationEndpoint(place: Stop): Stop {
        if (place.kind != PlaceKind.Stop) return place
        for ((hostId, members) in complexes) {
            if (place.id !in members) continue
            val host = seenStops[hostId] ?: continue
            if (StationIdentity.otherFeedTwins(place, host) && StationIdentity.preferredIndex(listOf(place, host)) == 1) return host
        }
        return place
    }

    private fun placeFor(source: DataSource, asked: Stop): Stop {
        // A stored stop of a feed that no longer answers goes by its station key (see StationIdentity.resolveId).
        val current = StationIdentity.resolveId(asked.id)
        val place = stationEndpoint(if (current == asked.id) asked else asked.copy(id = current))
        // A place of OpenStreetMap belongs to no provider: it is passed on by its position.
        if (isOsmPlace(place)) {
            if (place.position == null) throw IOException("place without position")
            return place.copy(kind = PlaceKind.Address)
        }
        val origin = sourceOf(place.id)
        val plainPlace = place.copy(id = plain(origin, place.id))
        if (origin == source) return plainPlace
        return when {
            place.kind == PlaceKind.Address -> plainPlace
            place.position != null -> plainPlace.copy(kind = PlaceKind.Address)
            else -> throw IOException("place without position")
        }
    }
}

/**
 * The departures of the stops of one complex in one list, by time. A ride that an earlier list
 * has already is left out: the same trip, or the same line at the same planned minute towards
 * the same place (as two providers name it).
 */
internal fun mergeDepartures(lists: List<List<Departure>>): List<Departure> {
    val kept = mutableListOf<Departure>()
    lists.forEach { list ->
        val before = kept.size
        list.forEach { departure ->
            val at = (0 until before).firstOrNull { sameRide(kept[it], departure) }
            if (at == null) {
                kept.add(departure)
            } else {
                // rv130 review: the copy left out may carry notices the kept one has not (the VBB's
                // remarks beside Transitous's run): they stay, each once, so the board keeps its sign.
                val notices = newWarnings(kept[at].warnings, departure.warnings)
                if (notices.isNotEmpty()) kept[at] = kept[at].copy(warnings = kept[at].warnings + notices)
            }
        }
    }
    // A replacement run from one stop may meet the cancelled run it stands in for from another;
    // a ride one stop sends twice (an S1 and an extra "1") shows once.
    return withoutDoubleRides(mergeReplacements(inDepartureOrder(kept)))
}

/**
 * True when two departures of different stops of a complex, or of two pages of one board,
 * are one ride. One trip passes a stop twice on the ring (S41, S42 once round and on): the
 * same trip is one ride only at the same planned minute.
 */
internal fun sameRide(a: Departure, b: Departure): Boolean {
    val first = (a.plannedTime ?: a.time)?.toEpochSecond()?.div(60)
    val second = (b.plannedTime ?: b.time)?.toEpochSecond()?.div(60)
    if (a.tripId != null && a.tripId == b.tripId) return first == null || second == null || first == second
    // A cancelled run and the extra run in its place are two runs (see mergeReplacements).
    if (a.cancelled != b.cancelled && (a.additional || b.additional)) return false
    // One long-distance train from two feeds (#96): its number, its minute, its way.
    if (sameTrainRun(a, b)) return true
    if (normalLine(a.line) != normalLine(b.line)) return false
    if (first == null || second == null || first != second) return false
    // The same line at the same minute from the same platform: one ride, however two
    // providers name where it goes ("Ring S41 ⟳" and "S Südkreuz").
    val platform = a.platform?.trim().orEmpty()
    if (platform.isNotEmpty() && platform.equals(b.platform?.trim().orEmpty(), ignoreCase = true)) return true
    val one = stationNameKey(a.direction)
    val other = stationNameKey(b.direction)
    return one.isNotEmpty() && other.isNotEmpty() && (one.contains(other) || other.contains(one))
}

/**
 * A family of data that could not be reached: every backend of it in use failed. [tried] are
 * the backends asked, best first; empty when none could be asked (none set up, or none that
 * has this kind of data). The interface names them instead of showing the cause.
 */
class SourceUnreachableException(
    val source: DataSource,
    cause: Throwable,
    val tried: List<Backend> = emptyList(),
) : IOException("${source.key} unreachable", cause)

/** The provider an id, handle or token came from, by its mark. */
private fun sourceOf(value: String): DataSource =
    DataSource.entries.firstOrNull { it.prefix.isNotEmpty() && value.startsWith(it.prefix) }
        ?: DataSource.entries.first { it.prefix.isEmpty() }

private fun plain(source: DataSource, value: String): String = value.removePrefix(source.prefix)

/**
 * True when a local [source] covers a place: by its position, or, without one, when the place
 * came from there. A provider for all of Germany covers every place.
 */
private fun covers(source: DataSource, place: Stop): Boolean {
    val area = source.area ?: return true
    val position = place.position ?: return sourceOf(place.id) == source
    return area(position.first, position.second)
}

/**
 * [ride] with its way cut where its stops lie beside it (see [PathJoin.clipStartAtStop]) and,
 * on tracks, without short runs back at the stations between (see withoutBacktracks) and, on
 * rails, without a stub or hook at its ends (see withoutEndHooks): the
 * way of a provider can start before the stop where the ride is boarded and end past the one
 * where it is left, which drew a V with the walk there, on every map that shows the journey.
 */
internal fun clippedRide(ride: Leg): Leg = clippedAtStops(ride)

// What came from a provider, with its mark on every id and handle in it, and its stop names
// in the app's language where a Europe-wide feed names them in English ("Göttingen central bus
// station" as "Göttingen ZOB", see localStopTerms; with the position of a stop, only in Germany): here, where every provider's answer enters
// the app, so every screen, notification, shared text, widget and the watch get the same names.
// The raw names stay inside the providers' own handles (refresh tokens).

private fun marked(source: DataSource, stop: Stop): Stop =
    stop.copy(id = source.prefix + stop.id, name = if (stop.kind == PlaceKind.Stop) localStopTerms(stop.name, latitude = stop.latitude, longitude = stop.longitude) else stop.name)

// A stop of a list of stops (nearby, found by name) with its sign where its platforms are in
// OpenStreetMap, not where the provider's point lies (see stopSignPoint): the map draws the
// sign, the marked stop and the vehicles lined up beside it there.
private fun signed(source: DataSource, stop: Stop): Stop =
    OsmStations.signPlace(marked(source, stop)).also { if (it.kind == PlaceKind.Stop) StationIdentity.noteSeen(it) }

private fun marked(source: DataSource, stopover: Stopover): Stopover =
    stopover.copy(name = localStopTerms(stopover.name, latitude = stopover.place?.latitude, longitude = stopover.place?.longitude), place = stopover.place?.let { marked(source, it) })

private fun marked(source: DataSource, departure: Departure): Departure = departure.copy(
    tripId = departure.tripId?.let { source.prefix + it },
    // Only a plausible platform: ids of stop points are no tracks (see shownPlatform).
    platform = plausiblePlatform(departure.platform, departure.product),
    direction = localStopTerms(departure.direction),
    destination = departure.destination?.let { marked(source, it) },
    // The stop a notice was found at can be shown on the map and asked for again.
    warnings = departure.warnings.map { warning -> if (warning.stop == null) warning else warning.copy(stop = marked(source, warning.stop)) },
)

private fun marked(source: DataSource, course: TripCourse): TripCourse = withoutBacktracks(course).copy(
    tripId = source.prefix + course.tripId,
    stops = course.stops.map { marked(source, it) },
)

private fun marked(source: DataSource, leg: Leg): Leg = clippedRide(leg).copy(
    from = if (leg.fromPlace?.kind == PlaceKind.Address) leg.from else localStopTerms(leg.from, latitude = leg.fromPlace?.latitude, longitude = leg.fromPlace?.longitude),
    to = if (leg.toPlace?.kind == PlaceKind.Address) leg.to else localStopTerms(leg.to, latitude = leg.toPlace?.latitude, longitude = leg.toPlace?.longitude),
    direction = leg.direction?.let { localStopTerms(it) },
    fromPlace = leg.fromPlace?.let { marked(source, it) },
    toPlace = leg.toPlace?.let { marked(source, it) },
    stopovers = leg.stopovers.map { marked(source, it) },
    tripId = leg.tripId?.let { source.prefix + it },
    // Only plausible platforms: ids of stop points are no tracks (see shownPlatform).
    departurePlatform = plausiblePlatform(leg.departurePlatform, leg.product),
    arrivalPlatform = plausiblePlatform(leg.arrivalPlatform, leg.product),
    plannedDeparturePlatform = plausiblePlatform(leg.plannedDeparturePlatform, leg.product),
    plannedArrivalPlatform = plausiblePlatform(leg.plannedArrivalPlatform, leg.product),
    // The stop a notice of a station was found at can be shown on the map and asked for again.
    warnings = leg.warnings.map { warning -> if (warning.stop == null) warning else warning.copy(stop = marked(source, warning.stop)) },
)

// In this order: each ride's way clipped at its stops (in marked of the leg, see clippedRide);
// walks led to the stop position or station entrance OpenStreetMap knows and out of the exit
// of a station (OsmStations.refine); then a ride the provider splits in two where nobody
// changes is one ride (see mergeThroughRuns), before anything rates, draws or follows it; last
// the walk before the first ride follows that ride's live departure (see withLeadWalkOnTime).
private fun marked(source: DataSource, journey: Journey): Journey = mergeThroughRuns(
    OsmStations.refine(
        Journey(
            legs = journey.legs.map { marked(source, it) },
            refreshToken = journey.refreshToken?.let { source.prefix + it },
        ),
    ),
).withLeadWalkOnTime()

private fun marked(source: DataSource, page: JourneyPage): JourneyPage = JourneyPage(
    journeys = page.journeys.map { marked(source, it) },
    earlierRef = page.earlierRef?.let { source.prefix + it },
    laterRef = page.laterRef?.let { source.prefix + it },
)

/**
 * The answer of a search for [query] from the answers of the providers ([found], each a result:
 * one that failed adds nothing and takes nothing away) and of OpenStreetMap ([osm], its places
 * only where [covered]): merged (see [mergeStops]), ranked for [near] and [region] (see
 * [rankPlaces]), each town and station once, at most [results]. The stops of one station
 * complex go into [joined].
 */
internal fun mergeSearch(
    query: String,
    found: List<Pair<DataSource, Result<List<Stop>>>>,
    osm: Result<List<Stop>>,
    results: Int,
    near: Pair<Double, Double>?,
    region: Pair<Double, Double>?,
    covered: (Double, Double) -> Boolean,
    joined: MutableMap<String, List<String>> = mutableMapOf(),
): List<Stop> {
    // Only the providers that answered: a provider for all of Germany that failed does not
    // count as in use, so it does not push out what the others found (rv75).
    val providers = mergeStops(found.mapNotNull { (source, answer) -> answer.getOrNull()?.let { source to it } }, results, joined)
    // A place of OpenStreetMap that a provider has too is shown once, as the provider has it.
    val extra = osm.getOrDefault(emptyList())
        .filter { place -> covered(place.latitude ?: 0.0, place.longitude ?: 0.0) }
        .filter { place -> providers.none { known -> known.kind != PlaceKind.Stop && sameSpot(known, place) } }
    // One town found by two sources ("Stuttgart", "Stuttgart") shows once.
    // The station found as a place too (a bus stop sign of it in OpenStreetMap) and one
    // spot found twice show once (r62, see withoutStationPlaces).
    // rv135: nor the places of the region found by the word "station" alone (see withoutStationWordOnlyMatches).
    return withoutTwinTowns(withoutStationPlaces(withoutStationWordOnlyMatches(query, withoutFarNamesakes(query, rankPlaces(query, providers + extra, near, region), region), region))).take(results)
}

/**
 * The places of all providers in one list: those of the local ones first, then those of the
 * ones for all of Germany that are not the same place under another name. While one for all of
 * Germany is in use, a local provider leads only inside its area: its places outside come after
 * those of the others, where they are not the same place (rv75: before, they were dropped, and
 * a station only the local provider found was lost). The others keep at least half of the rows
 * when they have more to show, so places elsewhere are not pushed out by similar names nearby.
 */
private fun mergeStops(
    found: List<Pair<DataSource, List<Stop>>>,
    results: Int,
    complexes: MutableMap<String, List<String>> = mutableMapOf(),
): List<Stop> {
    val national = found.any { it.first.area == null }
    val local = mutableListOf<Stop>()
    // A stop that is one station with one already kept (see samePlace) joins its complex: its
    // kinds of transport are added to the kept one, and its id is kept for the departures.
    fun join(kept: MutableList<Stop>, stop: Stop): Boolean {
        // rv62: a stop and a place of its name are one only where the place carries the stop's sign
        // ("S Adlershof", see stationPlace); the concert hall "Philharmonie" beside the bus stop
        // "Philharmonie" stays, whichever of them came first.
        val at = kept.indexOfFirst { other ->
            samePlace(other, stop) && when {
                (other.kind == PlaceKind.Stop) == (stop.kind == PlaceKind.Stop) -> true
                other.kind == PlaceKind.Stop -> stationPlace(stop, other)
                else -> stationPlace(other, stop)
            }
        }
        if (at < 0) return false
        val host = kept[at]
        // r62: a stop never gives way to a place that came first with its name (the provider's
        // point of interest "S Adlershof" before the stop): it stands for the station instead.
        if (host.kind != PlaceKind.Stop && stop.kind == PlaceKind.Stop) {
            kept[at] = stop
            return true
        }
        if (host.kind == PlaceKind.Stop && stop.kind == PlaceKind.Stop && host.id != stop.id && localStationFirst(host, stop)) {
            // A foreign feed's stop came first ("Francfort sur le Main", #96): the local one stands for the station.
            kept[at] = stop.copy(products = host.products + stop.products)
            complexes[stop.id] = (complexes.remove(host.id).orEmpty() + host.id).distinct()
            return true
        }
        if (host.kind == PlaceKind.Stop && stop.kind == PlaceKind.Stop && host.id != stop.id) {
            kept[at] = host.copy(products = host.products + stop.products)
            // The same station of another provider only adds what the first one lacks
            // (long-distance trains, say); stops of one provider always belong together.
            if (sourceOf(host.id) == sourceOf(stop.id) || (stop.products - host.products).isNotEmpty()) {
                complexes[host.id] = (complexes[host.id].orEmpty() + stop.id).distinct()
            }
        }
        return true
    }
    val outside = mutableListOf<Stop>()
    found.filter { it.first.area != null }.forEach { (source, stops) ->
        stops.forEach { stop ->
            if (national && !covers(source, stop)) outside.add(stop) else if (!join(local, stop)) local.add(stop)
        }
    }
    val rest = mutableListOf<Stop>()
    found.filter { it.first.area == null }
        .flatMap { it.second }
        .forEach { candidate -> if (!join(local, candidate) && !join(rest, candidate)) rest.add(candidate) }
    // A local provider's places outside its area: only those the others did not find, and only
    // in rows left over. They do not count for the share of the rows (the local places inside
    // the area keep the rows they had before rv75), they only fill what would stay empty.
    val far = mutableListOf<Stop>()
    outside.forEach { stop -> if (!join(local, stop) && !join(rest, stop) && !join(far, stop)) far.add(stop) }
    val localRows = if (rest.isEmpty()) results else maxOf(results - rest.size, (results + 1) / 2)
    return (local.take(localRows) + rest + far).take(results)
}

// The stops around a long-distance station looked at for a twin of another feed.
private const val TWIN_NEARBY_STOPS = 8

// Two stops this close are one station, whatever each provider calls it.
private const val SAME_STATION_METERS = 300

/** Stops close together are one; other places only with the same name as well. */
private fun samePlace(a: Stop, b: Stop): Boolean {
    val first = a.position
    val second = b.position
    if (first == null || second == null) return plainName(a) == plainName(b)
    val near = distanceMeters(first, second) <= SAME_STATION_METERS
    if (a.kind != PlaceKind.Stop && b.kind != PlaceKind.Stop && sameSpot(a, b)) return true
    return near && (a.kind == PlaceKind.Stop && b.kind == PlaceKind.Stop || plainName(a) == plainName(b))
}

/** rv62: true where [place] is named as [stop] with the stop's sign ("S Adlershof" for "S Adlershof (Berlin)"). */
private fun stationPlace(place: Stop, stop: Stop): Boolean {
    val plain = stop.name.plainStopName()
    return plain != plain.briefStopName() && plainName(place) == plainName(stop)
}

private fun plainName(place: Stop): String = place.name.plainStopName().lowercase().filter { it.isLetterOrDigit() }

/** Distance along the ground between two positions, in metres. */
private fun distanceMeters(from: Pair<Double, Double>, to: Pair<Double, Double>): Double {
    val lat1 = Math.toRadians(from.first)
    val lat2 = Math.toRadians(to.first)
    val dLat = lat2 - lat1
    val dLon = Math.toRadians(to.second - from.second)
    val h = sin(dLat / 2) * sin(dLat / 2) + cos(lat1) * cos(lat2) * sin(dLon / 2) * sin(dLon / 2)
    return 2 * 6_371_000.0 * asin(sqrt(h.coerceIn(0.0, 1.0)))
}

/** Runs [block] and keeps a failure as a value; cancellation still goes through. */
private suspend fun <T> attempt(block: suspend () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

// The area of the VBB (Berlin and Brandenburg) as a rough outline of latitude and longitude,
// a little generous at the edges. Good enough to tell Brandenburg from the states around it.
private val VBB_OUTLINE: List<Pair<Double, Double>> = listOf(
    53.05 to 11.25, 53.34 to 11.58, 53.38 to 12.30, 53.27 to 12.75, 53.22 to 13.20,
    53.42 to 13.70, 53.40 to 14.25, 53.31 to 14.47, 52.95 to 14.20, 52.60 to 14.67,
    52.30 to 14.64, 51.85 to 14.80, 51.53 to 14.77, 51.41 to 14.20, 51.35 to 13.60,
    51.41 to 13.14, 51.75 to 13.10, 51.95 to 12.78, 52.10 to 12.38, 52.25 to 12.18,
    52.45 to 12.23, 52.65 to 12.18, 52.85 to 12.13, 52.95 to 11.78,
)

/** True inside Berlin and Brandenburg, the area of the VBB that BVG's data covers. */
fun inVbbArea(latitude: Double, longitude: Double): Boolean {
    // Ray casting: a point is inside when a line from it crosses the outline an odd number of times.
    var inside = false
    var previous = VBB_OUTLINE.last()
    for (point in VBB_OUTLINE) {
        val (lat1, lon1) = point
        val (lat2, lon2) = previous
        if ((lat1 > latitude) != (lat2 > latitude) &&
            longitude < (lon2 - lon1) * (latitude - lat1) / (lat2 - lat1) + lon1
        ) {
            inside = !inside
        }
        previous = point
    }
    return inside
}

/** The journeys of [page] marked with the place on the way they were searched with. */
private fun withVia(page: JourneyPage, via: Via?): JourneyPage {
    if (via == null) return page
    return page.copy(journeys = page.journeys.map { it.copy(via = JourneyVia(via.place, via.minutes, null)) })
}

/**
 * The address of the server for Berlin data as the user wrote it ("own server" in the
 * settings), or the public one where that is empty or no web address.
 */
fun ownServerUrl(text: String): String {
    val url = text.trim().trimEnd('/')
    val web = url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true)
    return if (web && url.length > "https://".length) url else BvgRestSource.DEFAULT_URL
}

// Looking up the tracks of a train at Transitous (see RoutingSource.trackOf): at most this many
// runs that fit are asked for their way at one station before the next station is tried.
private const val TRACK_LENDER_TRIES = 3

// Looking up the tracks of a train at Transitous (see RoutingSource.withTrack): at most this many
// of its first stations, this many departures from a few minutes before it leaves, of these
// products, and no longer than this in all, so the course is not kept waiting.
private const val TRACK_LOOKUP_STOPS = 2
// At most this many trips of one page of search results are looked up in the background.
private const val TRACK_PREFETCH_TRIPS = 4
private const val TRACK_LOOKUP_RESULTS = 20
private const val TRACK_LOOKUP_LEAD_MINUTES = 5L
private const val TRACK_LOOKUP_MILLIS = 6000L
// A course waits this long for a lookup of its trip that a prefetch has already started, checking this often.
private const val TRACK_CLAIM_WAIT_MILLIS = 2500L

// How long a ride waits for its tracks before it is shown without them (see foregroundTrack).
private const val TRACK_WAIT_MILLIS = 2500L
private const val TRACK_CLAIM_POLL_MILLIS = 100L
private val TRACK_PRODUCTS = setOf("express", "regional", "suburban")

// The stops near a place asked for its large stations, and the search for the main stations
// near it ("Hbf" finds "Bonn Hbf", "Köln Hbf"), with how many of its answers are taken.
private const val REGION_NEARBY_STOPS = 40
private const val REGION_MAIN_QUERY = "Hbf"
private const val REGION_MAIN_RESULTS = 6

// rv79: the search for places waits this long at most for the providers that cover the region,
// and this long more for the others (a provider far from its area, OpenStreetMap) once one of
// those answered; the key of OpenStreetMap among the answers.
private const val PLACE_SEARCH_CAP_MILLIS = 10_000L
private const val PLACE_SEARCH_GRACE_MILLIS = 1_500L
// rv79 review: where the providers of the region found nothing, the others get this long more.
private const val PLACE_SEARCH_EMPTY_GRACE_MILLIS = 4_000L
private const val OSM_KEY = "osm"

// The key of the lookup of a station's twins of other feeds among the requests of its board (see departuresNow).
private const val TWINS_KEY = "twins"

// How long the answer of an extra of a board stands in for one that misses its grace (see departuresNow), and how many are kept.
private const val EXTRA_KEEP_MILLIS = 90_000L
private const val EXTRA_ANSWERS_KEPT = 200

// Late trains are looked for where a search starts from this long before now until this long after
// (see RoutingSource.lateTrains): a delay known now says little about later.
private const val LATE_ASK_BACK_MINUTES = 10L
private const val LATE_ASK_AHEAD_MINUTES = 60L

// Journeys asked for at the planned time of a late train: the first few, the train itself among them.
private const val LATE_RESULTS = 4

// From a position at the station the way to its trains (400 m at most) takes up to this long.
private const val LATE_WALK_MINUTES = 8L

// A search for the followed journey on the preferred provider (#185) asks for this many journeys.
private const val RETURN_SEARCH_RESULTS = 4
