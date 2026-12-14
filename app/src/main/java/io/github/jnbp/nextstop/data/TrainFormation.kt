package io.github.jnbp.nextstop.data

import java.net.URLEncoder
import java.time.Duration
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import org.json.JSONArray
import org.json.JSONObject

/*
 * The train formation ("Wagenreihung") of long-distance and regional trains, from an UNOFFICIAL
 * source: the JSON behind the formation pages of bahn.de (www.bahn.de/web/api/reisebegleitung/
 * wagenreihung/vehicle-sequence), asked without a key, as the community libraries KDE
 * KPublicTransport and Travel::Status::DE::DBWagenreihung do. The older endpoint
 * ist-wr.noncd.db.de was switched off in 2024. Off by default (see AppPrefs.trainFormation);
 * anything unexpected hides the strip. This file is pure: parsing and the requests, no network.
 */

/** What a vehicle of a formation is: a car for travellers, a locomotive or a power car. */
enum class CarKind { Passenger, Locomotive, PowerCar }

/**
 * One vehicle of a formation. [start] and [end] are metres from the start of the platform
 * ([start] < [end]); [number] the wagon number on its side, null where it has none.
 */
data class FormationCar(
    val number: String?,
    val start: Double,
    val end: Double,
    val sector: String?,
    val kind: CarKind,
    val firstClass: Boolean,
    val secondClass: Boolean,
    val bistro: Boolean,
    val closed: Boolean,
) {
    val center: Double get() = (start + end) / 2
}

/** A sector ("Abschnitt") of the platform, in metres from its start. */
data class FormationSector(val name: String, val start: Double, val end: Double)

/**
 * The formation of one train at one platform. [cars] are in the order of travel, the front
 * (the driver's end) first. [frontAtEnd] is true when the front stands toward the end of the
 * platform (larger metres), false toward its start. [changed]: the source says the formation
 * differs from the timetable (sequenceStatus DIFFERS_FROM_SCHEDULE); it names no reversal as such.
 */
data class TrainFormation(
    val platform: String?,
    val sectors: List<FormationSector>,
    val cars: List<FormationCar>,
    val frontAtEnd: Boolean,
    val changed: Boolean,
) {
    /** The stretch to draw: the sectors and the train, in metres. */
    val spanStart: Double get() = min(sectors.minOfOrNull { it.start } ?: Double.MAX_VALUE, cars.minOf { it.start })
    val spanEnd: Double get() = max(sectors.maxOfOrNull { it.end } ?: -Double.MAX_VALUE, cars.maxOf { it.end })
}

/** What to ask the source for: train [category] and [number] leaving [station] at [departure] (timetable). */
data class FormationRequest(
    val category: String,
    val number: String,
    val departure: OffsetDateTime,
    val stationName: String,
    val eva: String?,
    val latitude: Double?,
    val longitude: Double?,
) {
    /** One train on one day at one station: the key of the cache. */
    val key: String
        get() = "$category $number ${departure.atZoneSameInstant(FORMATION_ZONE).toLocalDate()} ${eva ?: stationName}"
}

/** The outcome of a gate of the strip: the [request] to send, or null and the [reason] why not. */
data class FormationCheck(val request: FormationRequest?, val reason: String)

private val FORMATION_ZONE: ZoneId = ZoneId.of("Europe/Berlin")

/** Pure parts of the train formation: which rides, the requests, the answer, where to board. */
object TrainFormations {
    /** The kinds of train asked about: ICE, IC, EC and RE as asked for, with their close relatives. */
    val CATEGORIES = setOf("ICE", "ICD", "IC", "EC", "ECE", "IRE", "RE")

    private const val SEQUENCE_URL = "https://www.bahn.de/web/api/reisebegleitung/wagenreihung/vehicle-sequence"
    private const val PLACES_URL = "https://www.bahn.de/web/api/reiseloesung/orte"

    /** A station found by name farther than this from the stop is another one. */
    const val STATION_MATCH_METERS = 1_500.0

    // "ICE 1001", "IC2270", "RE 4321": kind and number of a train.
    private val TRAIN = Regex("^([A-Z]{2,3})\\s*0*([1-9][0-9]{0,5})$")
    // The kind in front of a regional line ("RE1", "RE 7").
    private val KIND = Regex("^([A-Z]{2,3})(?=\\s*[0-9])")
    private val PREFIX = Regex("^(S\\+U|S|U)\\s+")
    // "Nordkreuz Bhf (Musterstadt)": the town in brackets behind "Bhf" (VBB); "Halle (Saale)" stays.
    private val TOWN_SUFFIX = Regex("^(.+?\\s+Bhf\\.?)\\s*\\(([^()]+)\\)$")
    // The word "Bhf" behind a VBB name: the DB never writes it.
    private val STATION_WORD = Regex("\\s+Bhf\\.?$")

    /**
     * The request for [leg]: a train of the long-distance or regional product whose kind is in
     * [CATEGORIES] and whose train number is known (a regional line like "RE1" names no train:
     * its number comes from [Leg.trainNumber]). Null for anything else.
     */
    fun requestOf(leg: Leg): FormationRequest? = checkOf(leg).request

    /**
     * Whether the strip for [leg] is asked for at all, with the reason where not: the setting
     * ([on]), the ride ([checkOf]) and the time ([wanted]). For the log of "Wagenreihung".
     */
    fun gate(leg: Leg, on: Boolean, now: OffsetDateTime): FormationCheck {
        if (!on) return FormationCheck(null, "skipped: setting off")
        val check = checkOf(leg)
        val request = check.request ?: return check
        if (!wanted(leg.departure, now)) {
            val minutes = Duration.between(now, leg.departure).toMinutes()
            return FormationCheck(null, "skipped: ${request.category} ${request.number} outside the window (${minutes} min ahead)")
        }
        return check
    }

    /** [requestOf] with the reason where there is none: the gates in their order. */
    fun checkOf(leg: Leg): FormationCheck {
        if (leg.walking) return FormationCheck(null, "skipped: walk")
        if (leg.cancelled) return FormationCheck(null, "skipped: cancelled")
        if (leg.product != "express" && leg.product != "regional") return FormationCheck(null, "skipped: product '${leg.product}'")
        val names = listOfNotNull(leg.line?.trim(), leg.timetableLine?.trim()).filter { it.isNotEmpty() }
        val own = leg.trainNumber?.trim()?.trimStart('0')?.takeIf { it.isNotEmpty() && it.length <= 6 && it.all(Char::isDigit) }
            ?: leg.trainNumber?.trim()?.let { TRAIN.find(it)?.groupValues?.get(2) }
        var category: String? = null
        var number: String? = own
        for (name in names) {
            val match = TRAIN.find(name)
            if (match != null) {
                category = category ?: match.groupValues[1]
                // A regional line names its line, not its train, unless the number is that of a train.
                if (number == null && (leg.product == "express" || match.groupValues[2].length >= 4)) number = match.groupValues[2]
            } else {
                category = category ?: KIND.find(name)?.groupValues?.get(1)
            }
        }
        // A trip number with its kind ("ICE 697", as DELFI writes it) names the kind too.
        if (category == null) category = leg.trainNumber?.trim()?.let { TRAIN.find(it)?.groupValues?.get(1) }
        if (category == null) return FormationCheck(null, "skipped: no kind in '${names.joinToString("/")}'")
        if (category !in CATEGORIES) return FormationCheck(null, "skipped: kind $category not asked")
        if (number == null) return FormationCheck(null, "skipped: $category without a train number")
        val place = leg.fromPlace
        val eva = place?.let { StationIdentity.facts(it).uic }?.takeIf { it.startsWith("80") }
        val request = FormationRequest(
            category = category,
            number = number,
            departure = leg.plannedDeparture ?: leg.departure,
            stationName = (place?.name ?: leg.from).trim(),
            eva = eva,
            latitude = place?.latitude,
            longitude = place?.longitude,
        )
        return FormationCheck(request, "built: $category $number, station ${if (eva != null) "by id" else "by search"}")
    }

    /**
     * True while asking makes sense: the source knows formations only shortly ahead, and one
     * after the train has gone is of no use. From a day before the departure to half an hour after it.
     */
    fun wanted(departure: OffsetDateTime, now: OffsetDateTime): Boolean {
        val ahead = Duration.between(now, departure)
        return ahead <= Duration.ofHours(24) && ahead >= Duration.ofMinutes(-30)
    }

    /** The address of the formation of [request] at the station [eva]. */
    fun sequenceUrl(request: FormationRequest, eva: String): String {
        val utc = request.departure.withOffsetSameInstant(ZoneOffset.UTC)
        val date = request.departure.atZoneSameInstant(FORMATION_ZONE).toLocalDate()
        return SEQUENCE_URL +
            "?category=" + enc(request.category) +
            "&number=" + enc(request.number) +
            "&date=" + date +
            "&time=" + enc(utc.format(UTC_TIME)) +
            "&evaNumber=" + enc(eva)
    }

    /** The address of the search for a station by [name], for its EVA number. */
    fun stationSearchUrl(name: String): String =
        "$PLACES_URL?suchbegriff=" + enc(searchName(name)) + "&typ=ALL&limit=10"

    /** The address of the stations near a position, for its EVA number where the name finds none. */
    fun nearbyUrl(latitude: Double, longitude: Double): String =
        "$PLACES_URL/nearby?lat=$latitude&long=$longitude&radius=${STATION_MATCH_METERS.toInt()}&maxNo=10"

    /**
     * The name to search for, as the DB writes it: without the "S+U", "S" or "U" in front that
     * only Berlin's names carry, and a VBB name "X Bhf (Town)" as "Town X", the form of the
     * station names of bahn.de; the VBB form may find nothing there.
     */
    fun searchName(name: String): String {
        val plain = PREFIX.replace(name.trim(), "").trim()
        val town = TOWN_SUFFIX.find(plain)
        if (town != null) {
            val core = STATION_WORD.replace(town.groupValues[1].trim(), "").trim()
            val place = town.groupValues[2].trim()
            if (core.isNotEmpty() && place.isNotEmpty()) return if (core.startsWith(place)) core else "$place $core"
        }
        return STATION_WORD.replace(plain, "").trim().ifEmpty { plain }
    }

    /**
     * The EVA number of the station of [request] from the answer of the station search: the
     * nearest station (type "ST") within [STATION_MATCH_METERS] where the stop's position is
     * known, else the first station of the same name. Null where none fits.
     */
    fun evaFromPlaces(json: String, request: FormationRequest): String? = runCatching {
        val list = JSONArray(json)
        val stations = (0 until list.length()).mapNotNull { list.optJSONObject(it) }
            // The nearby search names no type for its stations; addresses and places carry theirs.
            .filter { it.optString("type").let { type -> type == "ST" || type.isEmpty() } }
            .mapNotNull { item ->
                val eva = item.optString("extId").trim().takeIf { it.length == 7 && it.all(Char::isDigit) } ?: return@mapNotNull null
                Triple(eva, item, item.optString("name"))
            }
        val lat = request.latitude
        val lon = request.longitude
        if (lat != null && lon != null) {
            stations.mapNotNull { (eva, item, _) ->
                val la = item.optDouble("lat")
                val lo = item.optDouble("lon")
                if (la.isNaN() || lo.isNaN()) null else eva to meters(lat, lon, la, lo)
            }.filter { it.second <= STATION_MATCH_METERS }.minByOrNull { it.second }?.first
        } else {
            val wanted = searchName(request.stationName).lowercase()
            stations.firstOrNull { it.third.trim().lowercase() == wanted }?.first
        }
    }.getOrNull()

    /** The formation in the answer of the source; null for an error, no vehicles or anything unexpected. */
    fun parse(json: String): TrainFormation? = runCatching { parse(JSONObject(json)) }.getOrNull()

    private fun parse(root: JSONObject): TrainFormation? {
        if (root.has("error")) return null
        val groups = root.optJSONArray("groups") ?: return null
        val platformJson = root.optJSONObject("platform")
        val origin = platformJson?.optDouble("start")?.takeUnless { it.isNaN() } ?: 0.0
        val sectors = platformJson?.optJSONArray("sectors")?.let { array ->
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val name = item.optString("name").trim().takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val a = item.optDouble("start")
                val b = item.optDouble("end")
                if (a.isNaN() || b.isNaN() || a == b) null else FormationSector(name, min(a, b) - origin, max(a, b) - origin)
            }.sortedBy { it.start }
        }.orEmpty()
        val raw = ArrayList<FormationCar>()
        for (g in 0 until groups.length()) {
            val vehicles = groups.optJSONObject(g)?.optJSONArray("vehicles") ?: continue
            for (v in 0 until vehicles.length()) raw.add(car(vehicles.optJSONObject(v) ?: continue, origin))
        }
        if (raw.isEmpty()) return null
        // Without positions the vehicles stand one after the other, the front at the start.
        val placed = raw.any { it.end > it.start }
        val cars = if (placed) raw else raw.mapIndexed { index, car -> car.copy(start = index * CAR_METERS, end = (index + 1) * CAR_METERS, sector = null) }
        val frontAtEnd = placed && cars.size >= 2 && cars.first().center > cars.last().center
        return TrainFormation(
            platform = root.optString("departurePlatform").trim().ifEmpty { platformJson?.optString("name")?.trim()?.ifEmpty { null } },
            sectors = if (placed) sectors else emptyList(),
            cars = cars,
            frontAtEnd = frontAtEnd,
            changed = root.optString("sequenceStatus") == "DIFFERS_FROM_SCHEDULE",
        )
    }

    private fun car(item: JSONObject, origin: Double): FormationCar {
        val type = item.optJSONObject("type")
        val category = type?.optString("category").orEmpty().uppercase()
        val position = item.optJSONObject("platformPosition")
        val a = position?.optDouble("start") ?: Double.NaN
        val b = position?.optDouble("end") ?: Double.NaN
        val known = !a.isNaN() && !b.isNaN()
        val kind = when (category) {
            "LOCOMOTIVE" -> CarKind.Locomotive
            "POWERCAR" -> CarKind.PowerCar
            else -> CarKind.Passenger
        }
        val amenities = item.optJSONArray("amenities")
        val bistroAmenity = amenities != null && (0 until amenities.length()).any { amenities.optJSONObject(it)?.optString("type") == "BISTRO" }
        val number = item.optInt("wagonIdentificationNumber", 0).takeIf { it > 0 }?.toString()
        return FormationCar(
            number = if (kind == CarKind.Passenger) number else null,
            start = if (known) min(a, b) - origin else 0.0,
            end = if (known) max(a, b) - origin else 0.0,
            sector = position?.optString("sector")?.trim()?.ifEmpty { null },
            kind = kind,
            firstClass = kind == CarKind.Passenger && (type?.optBoolean("hasFirstClass") == true || "FIRST" in category),
            secondClass = kind == CarKind.Passenger && (type?.optBoolean("hasEconomyClass") == true || "ECONOMY" in category),
            bistro = kind == CarKind.Passenger && ("DININGCAR" in category || bistroAmenity),
            closed = item.optString("status") == "CLOSED",
        )
    }

    /**
     * The cars for travellers in the third of the train to board, [part] as in
     * ChangePosition.part (0 rear, 1 middle, 2 front), by their indices in [TrainFormation.cars].
     */
    fun boardingCars(formation: TrainFormation, part: Int): Set<Int> {
        val cars = formation.cars
        // The thirds of the coaches for travellers: a locomotive is no place to board.
        val coaches = cars.filter { it.kind == CarKind.Passenger }
        if (coaches.isEmpty()) return emptySet()
        val front = if (formation.frontAtEnd) coaches.maxOf { it.end } else coaches.minOf { it.start }
        val rear = if (formation.frontAtEnd) coaches.minOf { it.start } else coaches.maxOf { it.end }
        val length = abs(front - rear).takeIf { it > 0 } ?: return emptySet()
        return cars.indices.filter { index ->
            val car = cars[index]
            if (car.kind != CarKind.Passenger) return@filter false
            val share = abs(car.center - front) / length
            val third = when {
                share < 1.0 / 3 -> 2
                share > 2.0 / 3 -> 0
                else -> 1
            }
            third == part
        }.toSet()
    }

    /** The sectors of the cars [indices] as one text, in the order of their letters: "C" or "A–B"; null where none is known. */
    fun sectorsOf(formation: TrainFormation, indices: Collection<Int>): String? {
        val sorted = indices.mapNotNull { formation.cars.getOrNull(it)?.sector }.distinct().sorted()
        if (sorted.isEmpty()) return null
        return if (sorted.size == 1) sorted.first() else sorted.first() + "–" + sorted.last()
    }

    /** The cars of the first class, by index. */
    fun firstClassCars(formation: TrainFormation): List<Int> = formation.cars.indices.filter { formation.cars[it].firstClass }

    /** The cars with a bistro or restaurant, by index. */
    fun bistroCars(formation: TrainFormation): List<Int> = formation.cars.indices.filter { formation.cars[it].bistro }

    private const val CAR_METERS = 26.0
    private val UTC_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'")

    private fun enc(text: String): String = URLEncoder.encode(text, "UTF-8")

    private fun meters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val north = (lat2 - lat1) * 111_320.0
        val east = (lon2 - lon1) * 111_320.0 * cos((lat1 + lat2) / 2 * Math.PI / 180)
        return sqrt(north * north + east * east)
    }
}
