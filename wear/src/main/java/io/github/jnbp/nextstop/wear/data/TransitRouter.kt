package io.github.jnbp.nextstop.wear.data

import android.content.Context
import android.util.Log
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.json.JSONObject

/**
 * Neither the phone nor the watch on its own found journeys or departures. [phoneReached]
 * tells whether a phone with Next Stop answered at all ("Handy nicht erreichbar" when not).
 */
class RouteUnavailableException(
    val phoneReached: Boolean,
    cause: Throwable?,
    /** Whether the sources found nothing or none could be reached (#196, see loadFailureOf). */
    val failure: LoadFailure = LoadFailure.NothingFound,
) : IOException("no journeys or departures (phone ${if (phoneReached) "answered" else "not reachable"}, $failure)", cause)

/**
 * Where the watch gets journeys, departures and places from. The phone first when it is
 * reachable ([PhoneQuery]): it asks its whole chain of sources (BVG, Transitous, ...), so the
 * watch finds the same as the phone, also outside Berlin. On its own the watch asks BVG inside
 * Berlin and Brandenburg (the area of the VBB) and Transitous everywhere else, each standing in
 * for the other when it fails.
 *
 * Departures of a stop of the VBB come from BVG directly, as before (they are loaded every 30
 * seconds); the phone only stands in when BVG fails.
 */
object TransitRouter {
    // Stops whose empty BVG board the phone could not fill either, and when it was asked (see phoneCheckDue).
    private val emptyPhoneAsks = java.util.concurrent.ConcurrentHashMap<String, Long>()

    private val bvg = BvgClient()

    /**
     * Journeys from [from] (a stop, or a position as "address:lat,lon") to [to], leaving now;
     * without a cancelled way to a train another of them rides (#233, see withoutCancelledVariants).
     * Throws [RouteUnavailableException] when neither the phone nor the watch found any answer.
     * r35wanschluss: leaving at [departure] (epoch ms) where given, for a search from a change
     * ("dep" to the phone; an older phone app ignores it and searches from now).
     */
    suspend fun journeys(context: Context, from: Place, to: Place, results: Int, comfort: TransferComfort, departure: Long? = null): List<Journey> {
        val body = JSONObject()
            .put("from", placeJson(from))
            .put("to", placeJson(to))
            .put("results", results)
            .put("comfort", comfort.name)
        departure?.let { body.put("dep", it) }
        val answer = PhoneQuery.ask(context, PhoneQuery.KIND_JOURNEYS, body, PHONE_JOURNEYS_MILLIS)
        if (answer != null && answer.optBoolean("ok", false)) {
            // A current phone app sends only journeys within the level; an older one all of them.
            return withoutCancelledVariants(journeysWithin(parseJourneysJson(answer.optJSONArray("journeys")), comfort)).sortedWith(searchOrder).take(results)
        }
        if (answer != null) Log.d(LOG_TAG, "router: the phone found no journeys: ${answer.optString("error")}")
        val inVbb = inVbbArea(from) && inVbbArea(to)
        val first = if (inVbb) Backend.Bvg else Backend.Transitous
        val second = if (inVbb) Backend.Transitous else Backend.Bvg
        // A few more than shown: those with a change tighter than the level are left out (see journeysWithin).
        val asked = results + extraFor(comfort)
        val tried = attempt(LOCAL_MILLIS) { localJourneys(first, from, to, asked, comfort, departure) }
        tried.getOrNull()?.let { return withoutCancelledVariants(journeysWithin(withChangeCaps(it), comfort)).sortedWith(searchOrder).take(results) }
        Log.d(LOG_TAG, "router: $first failed: ${tried.exceptionOrNull()}")
        val backup = attempt(LOCAL_MILLIS) { localJourneys(second, from, to, asked, comfort, departure) }
        backup.getOrNull()?.let { return withoutCancelledVariants(journeysWithin(withChangeCaps(it), comfort)).sortedWith(searchOrder).take(results) }
        Log.d(LOG_TAG, "router: $second failed: ${backup.exceptionOrNull()}")
        // Both of the watch's own failed: down only where the first could not reach its service as well.
        val failure = failureAfter(answer, tried.exceptionOrNull(), backup.exceptionOrNull())
        throw RouteUnavailableException(phoneReached = answer != null, cause = tried.exceptionOrNull(), failure = failure)
    }

    private suspend fun localJourneys(
        backend: Backend,
        from: Place,
        to: Place,
        results: Int,
        comfort: TransferComfort,
        departure: Long?,
    ): List<Journey> {
        // As the phone's own searches: its walking pace, step-free ways and products.
        val options = WatchStore.places.value.phoneSearch
        return when (backend) {
            Backend.Bvg -> bvg.journeys(from, to, results, comfort, options, departure)
            Backend.Transitous -> TransitousClient.journeys(from, to, results, comfort, options, departure)
        }
    }

    /**
     * The next departures at [stop]. A stop of the VBB: BVG, the phone when that fails (else
     * the failure of BVG, as before) or lists nothing to catch (#235, see boardNeedsPhone). Any other stop: the phone, else Transitous; throws
     * [RouteUnavailableException] when neither answers.
     */
    suspend fun departures(context: Context, stop: Place, results: Int, minutes: Int = 60): List<Departure> {
        // rv190: a station shown as one place (see nearbyStations) has the departures of all its stops.
        val members = StationMembers.of(stop.id)
        if (members.isEmpty()) return stopDepartures(context, stop, results, minutes)
        val answers = coroutineScope {
            (listOf(stop) + members).map { part ->
                async {
                    try {
                        Result.success(stopDepartures(context, part, results, minutes))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.d(LOG_TAG, "router: departures of ${part.id} (part of ${stop.id}) failed: $e")
                        Result.failure(e)
                    }
                }
            }.awaitAll()
        }
        // Only when every stop of the station failed is the board a failure (that of the main stop).
        if (answers.all { it.isFailure }) throw answers.first().exceptionOrNull()!!
        return stationBoard(answers.map { it.getOrDefault(emptyList()) })
    }

    /** The departures of the one stop [stop] (see [departures]). */
    private suspend fun stopDepartures(context: Context, stop: Place, results: Int, minutes: Int): List<Departure> {
        if (isVbbStop(stop)) {
            val direct = attempt(LOCAL_MILLIS) { bvg.departures(stop.id, results, minutes) }
            direct.getOrNull()?.let { board ->
                val now = System.currentTimeMillis()
                if (!boardNeedsPhone(board, now)) return board
                // Asked a moment ago and the phone knew nothing either: BVG's empty board stands.
                if (!phoneCheckDue(emptyPhoneAsks[stop.id], now)) return board
                // #235: BVG listed nothing to catch; the phone's whole chain may well know the runs.
                val checked = phoneDeparturesAnswer(context, stop, results)?.takeIf { it.optBoolean("ok", false) }
                    ?.let { departureBoard(parseDeparturesJson(it.optJSONArray("departures"), it.optJSONArray("notices"))) }
                val shown = boardWithPhone(board, checked, System.currentTimeMillis())
                if (boardNeedsPhone(shown, System.currentTimeMillis())) emptyPhoneAsks[stop.id] = now else emptyPhoneAsks.remove(stop.id)
                return shown
            }
            val answer = phoneDeparturesAnswer(context, stop, results)
            if (answer != null && answer.optBoolean("ok", false)) return departureBoard(parseDeparturesJson(answer.optJSONArray("departures"), answer.optJSONArray("notices")))
            val failed = direct.exceptionOrNull() ?: BvgException(BvgFailure.Unreachable, "departures failed")
            // BVG and the phone could not reach any service: say so, not why BVG alone failed (#196).
            val failure = failureAfter(answer, failed)
            if (failure != LoadFailure.NothingFound) throw RouteUnavailableException(phoneReached = answer != null, cause = failed, failure = failure)
            throw failed
        }
        val answer = phoneDeparturesAnswer(context, stop, results)
        if (answer != null && answer.optBoolean("ok", false)) return departureBoard(parseDeparturesJson(answer.optJSONArray("departures"), answer.optJSONArray("notices")))
        val local = attempt(LOCAL_MILLIS) { TransitousClient.departures(stop, results) }
        local.getOrNull()?.let { return it }
        Log.d(LOG_TAG, "router: departures of ${stop.id} failed: ${local.exceptionOrNull()}")
        val failure = failureAfter(answer, local.exceptionOrNull())
        throw RouteUnavailableException(phoneReached = answer != null, cause = local.exceptionOrNull(), failure = failure)
    }

    /**
     * What it means that the phone ([answer], null without one) and the watch's own requests
     * ([local], each its failure) brought nothing (#196, see loadFailureOf): the watch's own
     * failed to reach their service only when every one did.
     */
    private fun failureAfter(answer: JSONObject?, vararg local: Throwable?): LoadFailure {
        val failures = local.map { (it as? BvgException)?.failure }
        val down = failures.isNotEmpty() && failures.all { it == BvgFailure.NoNetwork || it == BvgFailure.Unreachable }
        val phoneDown = answer != null && phoneAnswerDown(
            ok = answer.optBoolean("ok", false),
            down = if (answer.has("down")) answer.optBoolean("down", false) else null,
            error = answer.optString("error", "").ifEmpty { null },
        )
        return loadFailureOf(
            phoneAnswered = answer != null,
            phoneDown = phoneDown,
            localDown = down,
            localOffline = down && failures.any { it == BvgFailure.NoNetwork },
        )
    }

    private suspend fun phoneDeparturesAnswer(context: Context, stop: Place, results: Int): JSONObject? =
        PhoneQuery.ask(
            context,
            PhoneQuery.KIND_DEPARTURES,
            JSONObject().put("stop", placeJson(stop)).put("results", results),
            PHONE_DEPARTURES_MILLIS,
        )

    /**
     * Places that match [query] (a typed or spoken destination, the address of a contact or an
     * appointment): from the phone, else BVG, else (BVG failed or found nothing) Transitous.
     * Throws the failure of BVG when nothing answers.
     */
    suspend fun searchPlaces(context: Context, query: String, results: Int, near: Position? = null): List<Place> {
        val body = JSONObject().put("query", query).put("results", results)
        if (near != null) body.put("lat", near.latitude).put("lon", near.longitude)
        val answer = PhoneQuery.ask(context, PhoneQuery.KIND_SEARCH, body, PHONE_SEARCH_MILLIS)
        if (answer != null && answer.optBoolean("ok", false)) {
            val found = parsePlacesJson(answer.optJSONArray("places"))
            if (found.isNotEmpty()) return found.take(results)
        }
        val direct = attempt(LOCAL_MILLIS) { bvg.searchPlaces(query, results) }
        direct.getOrNull()?.takeIf { it.isNotEmpty() }?.let { return it }
        val fallback = attempt(LOCAL_MILLIS) {
            TransitousClient.searchPlaces(query, results, near?.let { it.latitude to it.longitude })
        }
        fallback.getOrNull()?.takeIf { it.isNotEmpty() }?.let { return it }
        // Nothing found: an empty list when one of them answered, else the failure.
        if (direct.isSuccess || fallback.isSuccess) return emptyList()
        throw direct.exceptionOrNull() ?: fallback.exceptionOrNull() ?: BvgException(BvgFailure.Unreachable, "search failed")
    }

    /**
     * Runs [block] within [millis]; its failure (a timeout as [BvgFailure.Unreachable]) as the
     * result. A cancellation of the caller goes on.
     */
    private suspend fun <T> attempt(millis: Long, block: suspend () -> T): Result<T> = try {
        Result.success(withHardTimeout(millis, block))
    } catch (e: TimeoutCancellationException) {
        Result.failure(BvgException(BvgFailure.Unreachable, "timeout after $millis ms", e))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    private enum class Backend { Bvg, Transitous }

    // The phone runs its whole chain (several providers, walks from OpenStreetMap): a little longer.
    private const val PHONE_JOURNEYS_MILLIS = 25_000L
    private const val PHONE_DEPARTURES_MILLIS = 15_000L
    private const val PHONE_SEARCH_MILLIS = 12_000L
    private const val LOCAL_MILLIS = 20_000L

    // The journeys asked for beyond those shown where the level may leave some out ("Sprint" leaves out none).
    private fun extraFor(comfort: TransferComfort): Int = if (comfort == TransferComfort.VeryRisky) 0 else 3
}

/** True for a stop of BVG (an id of digits) inside the VBB area, or without a position. */
fun isVbbStop(stop: Place): Boolean {
    if (stop.kind != PlaceKind.Stop || stop.id.isEmpty() || !stop.id.all { it.isDigit() }) return false
    val latitude = stop.latitude ?: return true
    val longitude = stop.longitude ?: return true
    return inVbbArea(latitude, longitude)
}

/**
 * True for a place inside Berlin and Brandenburg: by its position, else (none known) a stop of
 * BVG by its id.
 */
fun inVbbArea(place: Place): Boolean {
    val latitude = place.latitude
    val longitude = place.longitude
    if (latitude == null || longitude == null) return place.id.isNotEmpty() && place.id.all { it.isDigit() }
    return inVbbArea(latitude, longitude)
}

/**
 * The order of the journeys the watch shows for a search, the twin of searchOrder in
 * P data/SearchOrder.kt (change both together): the earliest time to set off first, the start
 * of a leading walk, live where known; then the earlier arrival, fewer rides, less walking.
 * The providers mostly answer in this order, but not always (Transitous, merged answers).
 */
val searchOrder: Comparator<Journey> = compareBy<Journey> { it.departure }
    .thenBy { it.arrival }
    .thenBy { it.rides.size }
    .thenBy { journey -> journey.legs.filter { it.walking }.sumOf { it.arrival - it.departure } }

/** True inside Berlin and Brandenburg, the area of the VBB that BVG's data covers (the outline of the phone app). */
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

// The area of the VBB as a rough outline of latitude and longitude, a little generous at the
// edges; the same as the phone's (RoutingSource.kt there).
private val VBB_OUTLINE: List<Pair<Double, Double>> = listOf(
    53.05 to 11.25, 53.34 to 11.58, 53.38 to 12.30, 53.27 to 12.75, 53.22 to 13.20,
    53.42 to 13.70, 53.40 to 14.25, 53.31 to 14.47, 52.95 to 14.20, 52.60 to 14.67,
    52.30 to 14.64, 51.85 to 14.80, 51.53 to 14.77, 51.41 to 14.20, 51.35 to 13.60,
    51.41 to 13.14, 51.75 to 13.10, 51.95 to 12.78, 52.10 to 12.38, 52.25 to 12.18,
    52.45 to 12.23, 52.65 to 12.18, 52.85 to 12.13, 52.95 to 11.78,
)
