package io.github.jnbp.nextstop.data

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * The official VBB Fahrinfo API (HAFAS ReST 2.53, the "VBB API" the VBB hands out access ids
 * for), asked with [accessId] at [baseUrl]: the demo system ([TEST_URL]) for development, the
 * production system ([PRODUCTION_URL]) once the VBB has enabled the id for it.
 *
 * Written from the VBB's documentation (opendatavbb.github.io/hafas-api-doku, as of 2 Dec
 * 2026) and its example answers; NOT YET RUN AGAINST THE SERVER. The least certain parts are
 * marked "ASSUMPTION" below. Whatever this source cannot read fails like an unreachable
 * server, so the next source in the list answers instead.
 *
 * Stops are named by their VBB numbers (900100003), as at BVG and public-transport-enabler.
 * Since 2.52 the answers name stop points (extId 300…) with their station beside them
 * (mainMastExtId 900…): the station's number is the id here (see [vbbStationId]). The radar
 * (journeypos) is not read: [vehicles] is not supported, another source answers it.
 *
 * The access id is part of every address. No address is ever logged, and what a failure says
 * is scrubbed of it first (see [vbbScrub]). [transport] fetches an address; tests put answers
 * in its place.
 */
class VbbHafasSource(
    private val accessId: String,
    baseUrl: String = PRODUCTION_URL,
    private val transport: VbbTransport = VbbHttp,
) : TransitSource {
    private val baseUrl = baseUrl.trim().trimEnd('/').ifEmpty { PRODUCTION_URL }

    private fun ensureKey() {
        if (accessId.isBlank()) throw NotConfiguredException(Backend.Vbb)
    }

    override suspend fun nearbyStops(latitude: Double, longitude: Double, results: Int): List<Stop> =
        withContext(Dispatchers.IO) {
            // Stop points come back, several per station: more are asked for, then grouped (see vbbStations).
            val asked = (results * STOP_POINTS_PER_STATION).coerceIn(1, NEARBY_MAX)
            val root = get("location.nearbystops", "originCoordLat=$latitude&originCoordLong=$longitude&maxNo=$asked&r=$NEARBY_RADIUS_MAX&type=S")
            vbbStations(locations(root).filter { it.kind == PlaceKind.Stop }).take(results)
        }

    override suspend fun nearestPlace(latitude: Double, longitude: Double): Stop? =
        withContext(Dispatchers.IO) {
            val root = get("location.nearbystops", "originCoordLat=$latitude&originCoordLong=$longitude&maxNo=1&r=$NEAREST_PLACE_METERS&type=SP")
            locations(root).firstOrNull()
        }

    override suspend fun searchStops(query: String, results: Int): List<Stop> =
        withContext(Dispatchers.IO) {
            // withProducts=0: without the list of every line of every stop (over 200 kB otherwise); the product mask stays.
            vbbStations(locations(get("location.name", "input=${enc(query)}&maxNo=$results&type=ALL&withProducts=0")))
        }

    override suspend fun vehicles(
        north: Double,
        west: Double,
        south: Double,
        east: Double,
        results: Int,
        products: Set<String>?,
    ): List<Vehicle> = throw NotSupportedException("VBB HAFAS vehicles")

    override suspend fun tripPath(tripId: String): List<Pair<Double, Double>> = tripCourse(tripId).path

    override suspend fun tripStopovers(tripId: String): List<Stopover> = tripCourse(tripId).stops

    override suspend fun tripCourse(tripId: String): TripCourse = withContext(Dispatchers.IO) {
        val root = get("journeyDetail", "id=${enc(tripId)}&poly=1")
        val stops = stopovers(root.optJSONObject("Stops"))
        val product = productList(root).firstOrNull()
        TripCourse(
            tripId = tripId,
            line = product?.let { lineName(it) },
            product = product?.let { productKey(it) } ?: "",
            direction = root.optJSONObject("Directions")?.optJSONArray("Direction")?.optJSONObject(0)?.optString("value")
                ?.takeIf { it.isNotEmpty() },
            stops = stops,
            path = polyline(root),
        )
    }

    override suspend fun departures(
        stopId: String,
        results: Int,
        products: Set<String>,
        time: OffsetDateTime?,
    ): List<Departure> = withContext(Dispatchers.IO) {
        val at = (time ?: OffsetDateTime.now()).atZoneSameInstant(BERLIN)
        val root = get(
            "departureBoard",
            "id=${enc(stopId)}&date=${at.toLocalDate()}&time=${at.format(HOUR_MINUTE)}" +
                "&duration=60&maxJourneys=$results&products=${productMask(products)}",
        )
        val list = asArray(root.opt("Departure"))
        val board = (0 until list.length()).mapNotNull { index -> list.optJSONObject(index)?.let { departure(it) } }
        // Departures that cannot be read are no empty board: the next source answers instead.
        if (board.isEmpty() && list.length() > 0) throw IOException("VBB departures cannot be read")
        board
    }

    override suspend fun arrivals(
        stopId: String,
        products: Set<String>,
        time: OffsetDateTime,
        durationMinutes: Int,
    ): List<Arrival> = withContext(Dispatchers.IO) {
        val at = time.atZoneSameInstant(BERLIN)
        val root = get(
            "arrivalBoard",
            "id=${enc(stopId)}&date=${at.toLocalDate()}&time=${at.format(HOUR_MINUTE)}" +
                "&duration=${durationMinutes.coerceIn(1, BOARD_MINUTES_MAX)}&products=${productMask(products)}",
        )
        val list = asArray(root.opt("Arrival"))
        (0 until list.length()).mapNotNull { index ->
            val item = list.optJSONObject(index) ?: return@mapNotNull null
            val product = item.optJSONObject("ProductAtStop") ?: productList(item).firstOrNull()
            Arrival(
                tripId = item.optJSONObject("JourneyDetailRef")?.optString("ref")?.ifEmpty { null },
                line = product?.let { lineName(it) } ?: item.optString("name").ifEmpty { "?" },
                product = product?.let { productKey(it) } ?: "",
                time = time(item, "rtDate", "rtTime") ?: time(item, "date", "time"),
            )
        }
    }

    override suspend fun journeys(
        from: Stop,
        to: Stop,
        options: SearchOptions,
        results: Int,
        departure: OffsetDateTime?,
        arrival: OffsetDateTime?,
    ): JourneyPage = withContext(Dispatchers.IO) {
        val at = (arrival ?: departure ?: OffsetDateTime.now()).atZoneSameInstant(BERLIN)
        val time = "&date=${at.toLocalDate()}&time=${at.format(HOUR_MINUTE)}" +
            (if (arrival != null) "&searchForArrival=1" else "")
        journeyPage(get("trip", tripQuery(from, to, options, results, arrival ?: departure) + time)).fitting(options)
    }

    override suspend fun refreshJourney(refreshToken: String, stopovers: Boolean, polylines: Boolean): Journey? =
        withContext(Dispatchers.IO) {
            // ASSUMPTION: the service is listed by the VBB, its parameters are not documented there;
            // "ctx" (the ctxRecon of a trip) is the name HAFAS ReST uses.
            val root = get("recon", "ctx=${enc(refreshToken)}&passlist=${flag(stopovers)}&poly=${flag(polylines)}&trafficMessages=1")
            asArray(root.opt("Trip")).optJSONObject(0)?.let { journey(it) }
        }

    override suspend fun earlierJourneys(
        from: Stop,
        to: Stop,
        options: SearchOptions,
        earlierRef: String,
        results: Int,
    ): JourneyPage = withContext(Dispatchers.IO) {
        journeyPage(get("trip", tripQuery(from, to, options, results) + "&context=${enc(earlierRef)}")).fitting(options)
    }

    override suspend fun laterJourneys(
        from: Stop,
        to: Stop,
        options: SearchOptions,
        laterRef: String,
        results: Int,
    ): JourneyPage = withContext(Dispatchers.IO) {
        journeyPage(get("trip", tripQuery(from, to, options, results) + "&context=${enc(laterRef)}")).fitting(options)
    }

    private fun tripQuery(from: Stop, to: Stop, options: SearchOptions, results: Int, time: OffsetDateTime? = null): String {
        val via = options.via?.place?.takeIf { it.kind == PlaceKind.Stop }?.let { "&viaId=${enc(it.id)}" } ?: ""
        // The bike combo leaves out coaches and (but where a bus may carry the bicycle) buses.
        val products = if (options.bikeCombo) {
            BikeRules.comboProducts(options.products, BikeRules.busesWorthAsking(from.position, time))
        } else {
            options.products
        }
        // No minChangeTime: the VBB documents that it removes far more changes than its minutes say
        // ("Known issues"), so the change time the user chose is not passed on here yet.
        return placeQuery("origin", from) + "&" + placeQuery("dest", to) + via +
            "&numF=${results.coerceIn(1, TRIPS_MAX)}&passlist=0&poly=1&polyEnc=N&trafficMessages=1" +
            "&products=${productMask(products)}"
        // The bicycle as a feeder (originBike, destBike) is ignored by the server: it is left out.
    }

    /** Stops by their number, everything else by its position. */
    private fun placeQuery(prefix: String, place: Stop): String =
        if (place.kind == PlaceKind.Stop) {
            "${prefix}Id=${enc(place.id)}"
        } else {
            "${prefix}CoordLat=${place.latitude}&${prefix}CoordLong=${place.longitude}&${prefix}CoordName=${enc(place.name)}"
        }

    private fun journeyPage(root: JSONObject): JourneyPage {
        val list = asArray(root.opt("Trip"))
        val journeys = (0 until list.length()).mapNotNull { index -> list.optJSONObject(index)?.let { journey(it) } }
        // Journeys that cannot be read are not "no connection found": the next source answers instead.
        if (journeys.isEmpty() && list.length() > 0) throw IOException("VBB journeys cannot be read")
        return JourneyPage(journeys, root.optString("scrB").ifEmpty { null }, root.optString("scrF").ifEmpty { null })
    }

    private fun journey(trip: JSONObject): Journey? {
        val legs = asArray(trip.optJSONObject("LegList")?.opt("Leg"))
        // A time without a date of its own is on the day of the time before it (see plannedTime);
        // the first one may lean on the journey's own "Origin".
        var before = trip.optJSONObject("Origin")?.let { time(it, "date", "time") }
        val parsed = (0 until legs.length()).map { index ->
            val read = leg(legs.optJSONObject(index) ?: return null, before) ?: return null
            before = read.plannedArrival ?: read.arrival
            read
        }
        if (parsed.isEmpty()) return null
        return Journey(parsed, refreshToken = trip.optString("ctxRecon").ifEmpty { null })
    }

    /**
     * The planned time at [end] of a leg. Where it names no date (the VBB's examples leave it
     * out after the first), it is on the day of the time [before] it, or the next day.
     */
    private fun plannedTime(end: JSONObject, before: OffsetDateTime?): OffsetDateTime? {
        time(end, "date", "time")?.let { return it }
        val clock = end.optString("time").ifEmpty { return null }
        val day = (before ?: return null).atZoneSameInstant(BERLIN).toLocalDate()
        val same = vbbTime(day.toString(), clock) ?: return null
        return if (same.isBefore(before)) vbbTime(day.plusDays(1).toString(), clock) else same
    }

    private fun leg(item: JSONObject, before: OffsetDateTime? = null): Leg? {
        val origin = item.optJSONObject("Origin") ?: return null
        val destination = item.optJSONObject("Destination") ?: return null
        val type = item.optString("type")
        val product = productList(item).firstOrNull()
        // "JNY" is a ride, "WALK" a footpath (also the change between two platforms of a station,
        // a leg of its own since 2.52); a kind this app does not know counts as a ride only with a product.
        val walking = type == "WALK" || type == "TRSF" || type == "KISS" || (type != "JNY" && product == null)
        val plannedDeparture = plannedTime(origin, before)
        val plannedArrival = plannedTime(destination, plannedDeparture ?: before)
        val departure = time(origin, "rtDate", "rtTime") ?: plannedDeparture ?: return null
        val arrival = time(destination, "rtDate", "rtTime") ?: plannedArrival ?: return null
        val fromPlace = place(origin)
        val toPlace = place(destination)
        val shape = polyline(item)
        // The attributes among its notes: bicycles and step-free as small chips (#264, as HAFAS ReST does since #220).
        val hints = if (walking) emptyList() else vbbNoteHints(notesOf(item))
        return Leg(
            line = if (walking) null else product?.let { lineName(it) },
            trainNumber = if (walking) null else product?.optString("num")?.trim()?.ifEmpty { null },
            product = if (walking) "" else product?.let { productKey(it) } ?: "",
            walking = walking,
            from = origin.optString("name"),
            to = destination.optString("name"),
            departure = departure,
            plannedDeparture = plannedDeparture,
            arrival = arrival,
            plannedArrival = plannedArrival,
            departurePlatform = origin.optString("rtTrack").ifEmpty { origin.optString("track") }.ifEmpty { null },
            arrivalPlatform = destination.optString("rtTrack").ifEmpty { destination.optString("track") }.ifEmpty { null },
            plannedDeparturePlatform = origin.optString("track").ifEmpty { null },
            plannedArrivalPlatform = destination.optString("track").ifEmpty { null },
            direction = item.optString("direction").ifEmpty { null },
            // A ride whose stop of boarding or alighting is cancelled cannot be done either (r43).
            cancelled = item.optBoolean("cancelled", false) || origin.optBoolean("cancelled", false) || destination.optBoolean("cancelled", false),
            realtime = origin.has("rtTime") || destination.has("rtTime"),
            path = if (shape.isEmpty() && walking) listOfNotNull(fromPlace?.position, toPlace?.position).distinct() else shape,
            fromPlace = fromPlace,
            toPlace = toPlace,
            stopovers = stopovers(item.optJSONObject("Stops")),
            tripId = item.optJSONObject("JourneyDetailRef")?.optString("ref")?.ifEmpty { null },
            walkMeters = if (walking && item.has("dist")) item.optInt("dist") else null,
            features = if (walking) emptySet() else rideFeatures(hints),
            bikeNote = if (walking) null else bikeRemarkText(hints),
            warnings = if (walking) emptyList() else messages(item),
        )
    }

    /**
     * The disruption and works messages of a leg or departure (HIM, "Messages": {"Message": [...]}).
     * ASSUMPTION: the VBB shows a message only in the answer of himsearch (id, act, head, text,
     * sDate/sTime, eDate/eTime); the same shape is read here on legs and departures.
     */
    private fun messages(item: JSONObject): List<Warning> {
        val list = asArray(item.optJSONObject("Messages")?.opt("Message") ?: item.opt("Message"))
        return (0 until list.length()).mapNotNull { index ->
            val message = list.optJSONObject(index) ?: return@mapNotNull null
            if (message.has("act") && !message.optBoolean("act", true)) return@mapNotNull null
            val head = parseNoticeText(message.optString("head")) { vbbPlainText(it) }
            val body = parseNoticeText(message.optString("text").ifEmpty { message.optString("lead") }) { vbbPlainText(it) }
            if (head.text.isEmpty() && body.text.isEmpty()) {
                null
            } else {
                Warning(
                    summary = head.text,
                    text = body.text,
                    id = message.optString("id").ifEmpty { null },
                    validFrom = time(message, "sDate", "sTime"),
                    validUntil = time(message, "eDate", "eTime"),
                    links = (head.links + body.links).distinct(),
                )
            }
        }.distinct()
    }

    /** The notes of a leg ("Notes": {"Note": [...]}, one or a list), each as its type, key and text. */
    private fun notesOf(item: JSONObject): List<Triple<String?, String?, String?>> {
        val list = asArray(item.optJSONObject("Notes")?.opt("Note"))
        return (0 until list.length()).mapNotNull { index ->
            val note = list.optJSONObject(index) ?: return@mapNotNull null
            Triple(
                note.optString("type").ifEmpty { null },
                note.optString("key").ifEmpty { null },
                note.optString("value").ifEmpty { note.optString("txtN") }.ifEmpty { null },
            )
        }
    }

    private fun departure(item: JSONObject): Departure? {
        val planned = time(item, "date", "time") ?: return null
        val live = time(item, "rtDate", "rtTime")
        val product = item.optJSONObject("ProductAtStop") ?: productList(item).firstOrNull()
        return Departure(
            line = product?.let { lineName(it) } ?: item.optString("name").ifEmpty { "?" },
            product = product?.let { productKey(it) } ?: "",
            direction = item.optString("direction"),
            time = live ?: planned,
            plannedTime = planned,
            delaySeconds = live?.let { ChronoUnit.SECONDS.between(planned, it).toInt() },
            platform = item.optString("rtTrack").ifEmpty { item.optString("track") }.ifEmpty { null },
            plannedPlatform = item.optString("track").ifEmpty { null },
            cancelled = item.optBoolean("cancelled", false),
            tripId = item.optJSONObject("JourneyDetailRef")?.optString("ref")?.ifEmpty { null },
            warnings = messages(item),
        )
    }

    private fun stopovers(stops: JSONObject?): List<Stopover> {
        val list = asArray(stops?.opt("Stop"))
        return (0 until list.length()).mapNotNull { index ->
            val item = list.optJSONObject(index) ?: return@mapNotNull null
            val name = item.optString("name").ifEmpty { return@mapNotNull null }
            val plannedDeparture = time(item, "depDate", "depTime")
            val liveDeparture = time(item, "rtDepDate", "rtDepTime")
            val plannedArrival = time(item, "arrDate", "arrTime")
            val liveArrival = time(item, "rtArrDate", "rtArrTime")
            Stopover(
                name = name,
                arrival = liveArrival ?: plannedArrival,
                departure = liveDeparture ?: plannedDeparture,
                place = place(item),
                delaySeconds = if (liveDeparture != null && plannedDeparture != null) {
                    ChronoUnit.SECONDS.between(plannedDeparture, liveDeparture).toInt()
                } else if (liveArrival != null && plannedArrival != null) {
                    // The last stop has an arrival only; its live time counts too.
                    ChronoUnit.SECONDS.between(plannedArrival, liveArrival).toInt()
                } else {
                    null
                },
                plannedArrival = plannedArrival,
                plannedDeparture = plannedDeparture,
                arrivalPlatform = item.optString("rtArrTrack").ifEmpty { item.optString("arrTrack") }.ifEmpty { null },
                departurePlatform = item.optString("rtDepTrack").ifEmpty { item.optString("depTrack") }.ifEmpty { null },
                plannedArrivalPlatform = item.optString("arrTrack").ifEmpty { null },
                plannedDeparturePlatform = item.optString("depTrack").ifEmpty { null },
            )
        }
    }

    /** The entries of location.name and location.nearbystops. */
    private fun locations(root: JSONObject): List<Stop> {
        val list = asArray(root.opt("stopLocationOrCoordLocation"))
        return (0 until list.length()).mapNotNull { index ->
            val entry = list.optJSONObject(index) ?: return@mapNotNull null
            entry.optJSONObject("StopLocation")?.let { place(it) }
                ?: entry.optJSONObject("CoordLocation")?.let { place(it) }
        }
    }

    /** A stop by its VBB number; a point of interest or an address with its position. */
    private fun place(item: JSONObject): Stop? {
        val name = item.optString("name").ifEmpty { return null }
        val latitude = item.optDouble("lat").takeIf { !it.isNaN() }
        val longitude = item.optDouble("lon").takeIf { !it.isNaN() }
        val distance = if (item.has("dist")) item.optInt("dist") else null
        val extId = vbbStationId(item)
        val kind = when (item.optString("type")) {
            "POI", "P" -> PlaceKind.Poi
            "ADR", "A" -> PlaceKind.Address
            else -> if (extId != null) PlaceKind.Stop else PlaceKind.Address
        }
        return when (kind) {
            PlaceKind.Stop -> Stop(
                id = extId ?: return null,
                name = name,
                latitude = latitude,
                longitude = longitude,
                distanceMeters = distance,
                // rv99: as the sign of its own name says ("U Alt-Tegel" without an S; see signedProducts).
                products = signedProducts(name, productsOfMask(item.optString("products").toIntOrNull() ?: 0)),
            )
            else -> Stop(
                id = item.optString("id").ifEmpty { "address:$latitude,$longitude" },
                name = name,
                latitude = latitude ?: return null,
                longitude = longitude ?: return null,
                distanceMeters = distance,
                kind = kind,
            )
        }
    }

    /** The products of an entry: "Product" as a list or a single object. */
    private fun productList(item: JSONObject): List<JSONObject> {
        val raw = item.opt("Product") ?: return emptyList()
        val list = asArray(raw)
        return (0 until list.length()).mapNotNull { list.optJSONObject(it) }
    }

    /** The product of an entry by its class; an ICE among the regional trains or a FlixBus among the buses by its name (see [classifyProduct]). */
    private fun productKey(product: JSONObject): String {
        val raw = productOfClass(product.optString("cls").toIntOrNull() ?: 0)
        val name = product.optString("name").trim().ifEmpty { null } ?: product.optString("line").ifEmpty { null }
        return classifyProduct(raw, name, product.optString("operator").trim().ifEmpty { null })
    }

    /**
     * The name of the line of [product]. A train whose line is only its number ("174" for the
     * RJ 174) gets its kind from the name or category the entry has (see [withTrainKind]).
     */
    private fun lineName(product: JSONObject): String? {
        val raw = product.optString("line").ifEmpty { null }
            ?: product.optString("displayNumber").ifEmpty { null }
            ?: product.optString("name").trim().ifEmpty { null }
        val key = productKey(product)
        val named = withTrainKind(
            raw, key, product.optString("num").trim().ifEmpty { null },
            product.optString("name"), product.optString("catOutS"), product.optString("catOut"),
            product.optString("catOutL"), product.optString("catCode").takeIf { it.any { char -> char.isLetter() } },
        )
        return rapidLineName(named, key)
    }

    /**
     * The shape of a ride, a footpath or a trip: "PolylineGroup" (a footpath: "GisRoute" with
     * "polylineGroup") with its "polylineDesc", each a flat list "crd" (see [vbbPolyline]).
     */
    private fun polyline(item: JSONObject): List<Pair<Double, Double>> {
        val group = item.optJSONObject("PolylineGroup")
            ?: item.optJSONObject("GisRoute")?.optJSONObject("polylineGroup")
            ?: item.optJSONObject("polylineGroup")
        val parts = if (group != null) asArray(group.opt("polylineDesc")) else asArray(item.opt("Polyline"))
        val points = ArrayList<Pair<Double, Double>>()
        for (index in 0 until parts.length()) {
            for (point in vbbPolyline(parts.optJSONObject(index) ?: continue)) {
                if (points.lastOrNull() != point) points.add(point)
            }
        }
        return points
    }

    private fun time(item: JSONObject, dateKey: String, timeKey: String): OffsetDateTime? {
        val clock = item.optString(timeKey).ifEmpty { return null }
        val date = item.optString(dateKey).ifEmpty { null }
        // A live time without a date of its own (rtTime without rtDate) is on the day of the
        // planned time, or the day beside it around midnight.
        val plannedDate = if (date == null) VBB_PLANNED_KEYS[dateKey]?.let { (d, _) -> item.optString(d).ifEmpty { null } } else null
        val plannedClock = if (date == null) VBB_PLANNED_KEYS[dateKey]?.let { (_, t) -> item.optString(t).ifEmpty { null } } else null
        // "tz" beside a time (rtTz, depTz, …) is its offset in minutes where the server sends one.
        val tzKey = if (timeKey == "time") "tz" else timeKey.removeSuffix("Time") + "Tz"
        return vbbTime(date, clock, plannedDate, plannedClock, if (item.has(tzKey)) item.optInt(tzKey, Int.MIN_VALUE) else null)
    }

    private fun get(service: String, query: String): JSONObject = vbbRoot(ask(service, query), accessId)

    // Requests on their way, by address (held in memory only, as the address holds the access id).
    private val inFlight = InFlight<VbbAnswer>()

    /**
     * The answer of [service] to [query] as it came, whatever its status. The access id is part
     * of the address: the address is never logged (the service alone is), and a failure of the
     * connection that names it is scrubbed first.
     */
    internal fun ask(service: String, query: String): VbbAnswer {
        ensureKey()
        val url = "$baseUrl/$service?accessId=${enc(accessId)}&format=json&lang=${language()}&$query"
        val started = System.nanoTime()
        val answer = try {
            // rv82: the same request on its way already is not sent twice (see InFlight).
            inFlight.get(url) { transport.get(url) }
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: Exception) {
            // Whatever failed (not only an IOException), and whatever caused it: a failure that
            // names the id anywhere in its chain goes on as its scrubbed text alone, without the chain.
            if (!vbbNamesKey(e, accessId)) throw e
            throw IOException(e.javaClass.simpleName + ": " + vbbScrub(e.message.orEmpty(), accessId))
        }
        logHttpAnswer("vbb", service, answer.code, started)
        return answer
    }

    /** The host of the system asked, for the check of the access; never the whole address. */
    val host: String
        get() = baseUrl.substringAfter("://").substringBefore('/')

    /** What [text] may say outside this class: without the access id (see [vbbScrub]). */
    fun scrubbed(text: String): String = vbbScrub(text, accessId)

    private fun language(): String = AppLanguage.code

    companion object {
        /** The production system: for apps in use, enabled by the VBB per access id after its terms were accepted. */
        const val PRODUCTION_URL = "https://vbb.hafas.cloud/api/fahrinfo/latest"

        /** The demo system: for development and tests, with stricter request limits; not for apps other people use. */
        const val TEST_URL = "https://vbb.demo.hafas.cloud/api/fahrinfo/latest"

        // A station has several stop points (platforms): this many are asked for per station wanted.
        private const val STOP_POINTS_PER_STATION = 6
        private const val NEARBY_MAX = 60

        // numF of trip: 1 to 6.
        private const val TRIPS_MAX = 6

        // duration of a board: up to 1439 minutes.
        private const val BOARD_MINUTES_MAX = 1439

        private val BERLIN: ZoneId = ZoneId.of("Europe/Berlin")
        private val HOUR_MINUTE: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
        private const val NEAREST_PLACE_METERS = 300
    }
}

// The product classes of the VBB, as bits: S-Bahn 1, U-Bahn 2, tram 4, bus 8, ferry 16,
// long-distance 32, regional 64 (also those of BVG and public-transport-enabler).
private val CLASS_PRODUCTS = listOf(1 to "suburban", 2 to "subway", 4 to "tram", 8 to "bus", 16 to "ferry", 32 to "express", 64 to "regional")

/** The product of a VBB product class; the lowest bit counts when there are several. */
internal fun productOfClass(cls: Int): String = CLASS_PRODUCTS.firstOrNull { (bit, _) -> cls and bit != 0 }?.second ?: ""

/** The products of a VBB bit mask. */
internal fun productsOfMask(mask: Int): Set<String> = CLASS_PRODUCTS.filter { (bit, _) -> mask and bit != 0 }.map { it.second }.toSet()

/**
 * The VBB bit mask of the app's [products]. The VBB has no class for coaches: they run as buses,
 * so buses stay on while coaches are, and the coaches among them are dropped afterwards when
 * off (see [productsFit]).
 */
internal fun productMask(products: Set<String>): Int =
    CLASS_PRODUCTS.filter { (_, key) ->
        if (key == "bus") "bus" in products || "coach" in products else key in products
    }.sumOf { it.first }

/**
 * True when [baseUrl] is a system for development (the VBB's demo system, "vbb.demo.hafas.cloud"),
 * which must not carry the app's everyday requests: it is asked only once switched on by hand.
 */
fun isVbbTestSystem(baseUrl: String): Boolean {
    val host = baseUrl.trim().substringAfter("://").substringBefore('/').substringBefore(':').lowercase()
    return host.split('.').any { it == "demo" || it == "test" || it == "staging" }
}

/** An answer of the VBB API as it came: status, text, and the headers that matter for support. */
class VbbAnswer(val code: Int, val body: String, val contentType: String? = null, val requestId: String? = null)

/** Fetches an address of the VBB API (which holds the access id: never log it). */
fun interface VbbTransport {
    fun get(url: String): VbbAnswer
}

/** The transport of the app: one GET, JSON asked for; an error answer is read too (it names the errorCode). */
object VbbHttp : VbbTransport {
    // The VBB asks for client timeouts of at least 10 seconds.
    private const val CONNECT_MILLIS = 10_000
    private const val READ_MILLIS = 20_000

    // An error answer is short; more of it is not read.
    private const val ERROR_CHARS = 4_000

    override fun get(url: String): VbbAnswer {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = CONNECT_MILLIS
            connection.readTimeout = READ_MILLIS
            // Errors found before "format" is read come as XML unless JSON is asked for here too.
            connection.setRequestProperty("Accept", "application/json")
            connection.askPacked()
            val code = connection.responseCode
            val body = if (code in 200..299) {
                connection.countedInput(NetKind.Hafas).bufferedReader().use { it.readText() }
            } else {
                connection.unpackedError()?.bufferedReader()?.use { reader ->
                    val buffer = CharArray(ERROR_CHARS)
                    val read = reader.read(buffer)
                    if (read > 0) String(buffer, 0, read) else ""
                }.orEmpty()
            }
            return VbbAnswer(code, body, connection.contentType, connection.getHeaderField("X-Request-ID"))
        } finally {
            connection.disconnect()
        }
    }
}

/**
 * An error of the VBB API: its HTTP [status], its [errorCode] (API_AUTH, API_PARAM, SVC_LOC, …)
 * and its [errorText], already without the access id. For the chain of sources it is a failed
 * server (never "nothing found", whatever the status: a 404 here is a wrong address), so the
 * next source answers.
 */
class VbbApiException(val status: Int, val errorCode: String?, val errorText: String?) :
    IOException("VBB HTTP $status" + (errorCode?.let { " $it" } ?: ""))

// The planned date and time beside a live one, by the key of the live date.
private val VBB_PLANNED_KEYS = mapOf("rtDate" to ("date" to "time"), "rtDepDate" to ("depDate" to "depTime"), "rtArrDate" to ("arrDate" to "arrTime"))

private val VBB_ZONE: ZoneId = ZoneId.of("Europe/Berlin")

/**
 * A time of the VBB API: [clock] on [date], local time of Berlin. Without a [date], the day of
 * the planned time ([plannedDate], [plannedClock]) or the one beside it, whichever is nearest
 * to the planned time. In the hour that happens twice at the end of summer time, the offset
 * the answer names ([tzMinutes], HAFAS ReST "tz") decides where it is one of the two; without
 * it the first one (summer time) is taken, as java.time does. Null where it cannot be read.
 */
internal fun vbbTime(date: String?, clock: String, plannedDate: String? = null, plannedClock: String? = null, tzMinutes: Int? = null): OffsetDateTime? = try {
    val time = LocalTime.parse(clock)
    val day = if (date != null) {
        LocalDate.parse(date)
    } else {
        val planned = LocalDate.parse(plannedDate ?: return null)
        val at = plannedClock?.let { LocalTime.parse(it) }
        val shift = if (at == null) 0L else {
            val minutes = ChronoUnit.MINUTES.between(at, time)
            if (minutes > 12 * 60) -1L else if (minutes < -12 * 60) 1L else 0L
        }
        planned.plusDays(shift)
    }
    val local = java.time.LocalDateTime.of(day, time)
    val named = tzMinutes?.let { minutes -> VBB_ZONE.rules.getValidOffsets(local).firstOrNull { it.totalSeconds == minutes * 60 } }
    if (named != null) OffsetDateTime.of(local, named) else ZonedDateTime.of(local, VBB_ZONE).toOffsetDateTime()
} catch (e: java.time.DateTimeException) {
    null
}

/** True when [error] or one of its causes or suppressed errors names [accessId] or a key parameter (see [vbbScrub]). */
internal fun vbbNamesKey(error: Throwable, accessId: String): Boolean {
    var current: Throwable? = error
    var depth = 0
    while (current != null && depth < 8) {
        val said = current.toString()
        if (vbbScrub(said, accessId) != said) return true
        if (current.suppressed.any { val text = it.toString(); vbbScrub(text, accessId) != text }) return true
        current = current.cause?.takeIf { it !== current }
        depth++
    }
    return false
}

// "access denied for <id> on departureBoard": the id as the server repeats it, which need not be the one sent letter for letter.
private val DENIED_FOR = Regex("(?i)(access denied for )\\S+")

private val XML_ERROR_CODE = Regex("errorCode=\"([^\"]*)\"")
private val XML_ERROR_TEXT = Regex("errorText=\"([^\"]*)\"")

/**
 * The errorCode and errorText of an answer, each null where it has none. Errors come as JSON,
 * or as XML where they were found before the format was read (a missing access id, say).
 */
internal fun vbbError(body: String): Pair<String?, String?> {
    val text = body.trimStart()
    if (text.startsWith("{")) {
        val root = try {
            JSONObject(text)
        } catch (e: Exception) {
            return null to null
        }
        return root.optString("errorCode").ifEmpty { null } to root.optString("errorText").ifEmpty { null }
    }
    if (!text.startsWith("<")) return null to null
    return XML_ERROR_CODE.find(text)?.groupValues?.get(1)?.ifEmpty { null } to XML_ERROR_TEXT.find(text)?.groupValues?.get(1)?.ifEmpty { null }
}

/**
 * The content of [answer]: an error status or an errorCode throws [VbbApiException] (its text
 * scrubbed of [accessId]); "no result" (SVC_NO_RESULT, which comes with HTTP 200) is an empty
 * answer; anything that is not JSON (the web server's page for a wrong path) fails.
 */
internal fun vbbRoot(answer: VbbAnswer, accessId: String): JSONObject {
    val (errorCode, errorText) = vbbError(answer.body)
    if (answer.code !in 200..299) throw VbbApiException(answer.code, errorCode, errorText?.let { vbbScrub(it, accessId) })
    if (errorCode == "SVC_NO_RESULT") return JSONObject()
    if (errorCode != null) throw VbbApiException(answer.code, errorCode, errorText?.let { vbbScrub(it, accessId) })
    val text = answer.body.trimStart()
    if (!text.startsWith("{")) throw IOException("VBB answer is not JSON")
    return try {
        JSONObject(text)
    } catch (e: Exception) {
        throw IOException("VBB answer cannot be read")
    }
}

/**
 * [text] without [accessId]: the id itself (plain and as it stands in an address) and the value
 * of any key parameter become "[key]". The server repeats the id in its errorText ("access
 * denied for … on departureBoard"), and a failed connection may name the whole address.
 */
fun vbbScrub(text: String, accessId: String): String {
    var out = text
    val id = accessId.trim()
    if (id.isNotEmpty()) {
        out = out.replace(id, KEY_MARK)
        val encoded = enc(id)
        if (encoded != id) out = out.replace(encoded, KEY_MARK)
        // As an address spells it where a blank is "%20", not "+".
        val percent = encoded.replace("+", "%20")
        if (percent != encoded) out = out.replace(percent, KEY_MARK)
    }
    return redactKeys(out.replace(DENIED_FOR, "$1$KEY_MARK"))
}

/**
 * The number of the station of a place, a departure or a stop of the VBB API: the station of a
 * stop point ("mainMastExtId", or the "extId" of its "mainMast") where it has one, else its own
 * "extId" (departures: "stopExtId"). The stop points (300…) are platforms; BVG, public-transport-
 * enabler and the app's own data all know the stations (900…).
 */
internal fun vbbStationId(item: JSONObject): String? =
    item.optString("mainMastExtId").ifEmpty { null }
        ?: item.optJSONObject("mainMast")?.optString("extId")?.ifEmpty { null }
        ?: vbbStationOfDhid(item.opt("mainMastAltId"))
        ?: vbbStationOfDhid(item.opt("altId"))
        ?: item.optString("extId").ifEmpty { null }
        ?: item.optString("stopExtId").ifEmpty { null }

private val DHID_STATION = Regex("^A\u00d7de:[0-9]+:(900[0-9]{6})(?::.*)?$")

/**
 * The number of the station in the DHID among [altIds] ("A×de:11000:900100003:2:52" is a
 * platform of 900100003), for a stop point that comes without its mainMastExtId; null where
 * there is none. Without it the app would hold a platform number (300…), which the other
 * sources of Berlin and the station data (lifts, entrances, walks) do not know.
 */
internal fun vbbStationOfDhid(altIds: Any?): String? {
    val list = when (altIds) {
        is JSONArray -> (0 until altIds.length()).map { altIds.optString(it) }
        is String -> listOf(altIds)
        else -> return null
    }
    return list.firstNotNullOfOrNull { DHID_STATION.find(it.trim())?.groupValues?.get(1) }
}

/**
 * [places] with the stop points of one station as one entry: the first (the nearest, the best
 * match) with the products of all of them; places that are no stops stay as they are.
 */
internal fun vbbStations(places: List<Stop>): List<Stop> {
    val out = LinkedHashMap<String, Stop>()
    for (place in places) {
        val key = if (place.kind == PlaceKind.Stop) "s:" + place.id else "p:" + place.id + "|" + place.name
        val known = out[key]
        out[key] = if (known == null) place else known.copy(products = known.products + place.products)
    }
    return out.values.toList()
}

/**
 * The points of one "polylineDesc": "crd" as a flat list of longitude, latitude (and a height
 * where "dim" is 3), in degrees. ASSUMPTION: with "delta": true (polyEnc=DLT, not asked for)
 * every point after the first is the difference to the one before.
 */
internal fun vbbPolyline(desc: JSONObject): List<Pair<Double, Double>> {
    val crd = desc.optJSONArray("crd") ?: return emptyList()
    val step = desc.optInt("dim", 2).coerceAtLeast(2)
    val delta = desc.optBoolean("delta", false)
    val points = ArrayList<Pair<Double, Double>>(crd.length() / step)
    var longitude = 0.0
    var latitude = 0.0
    var index = 0
    while (index + 1 < crd.length()) {
        val x = crd.optDouble(index)
        val y = crd.optDouble(index + 1)
        index += step
        if (x.isNaN() || y.isNaN()) continue
        if (delta && points.isNotEmpty()) {
            longitude += x
            latitude += y
        } else {
            longitude = x
            latitude = y
        }
        if (latitude in -90.0..90.0 && longitude in -180.0..180.0) points.add(latitude to longitude)
    }
    return points
}

private val LINE_BREAK = Regex("(?i)<br\\s*/?>|</p\\s*>")
private val ANY_TAG = Regex("<[^>]+>")

/** The text of a message without its HTML: line breaks kept, tags dropped, the common entities read. */
internal fun vbbPlainText(html: String): String =
    html.replace(LINE_BREAK, "\n").replace(ANY_TAG, "")
        .replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&amp;", "&")
        .lines().joinToString("\n") { it.trim() }.trim()

private const val KEY_MARK = "[key]"

/** One object or a list of them as a list, as HAFAS ReST sends either. */
private fun asArray(value: Any?): JSONArray = when (value) {
    is JSONArray -> value
    is JSONObject -> JSONArray().put(value)
    else -> JSONArray()
}

private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

private fun flag(value: Boolean): Int = if (value) 1 else 0
