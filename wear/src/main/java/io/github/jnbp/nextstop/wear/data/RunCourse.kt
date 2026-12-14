package io.github.jnbp.nextstop.wear.data

import kotlin.math.abs
import org.json.JSONArray
import org.json.JSONObject

/*
 * The course of one run (r33wear, "Linienverlauf" on the watch): its stops in order with their
 * times, as the phone answers the query "course" (see PhoneQuery.KIND_COURSE) or the watch loads
 * it itself from BVG or Transitous (see CourseLoader). The phone's twin of the format is
 * app/src/main/java/io/github/jnbp/nextstop/wear/WatchCourse.kt: change both together.
 *
 * The answer is kept small (under COURSE_MAX_BYTES): short keys, the planned time only where it
 * differs from the shown one, positions to five decimals (about a metre), the way only when asked.
 */

/**
 * One stop of a run: its [name], its provider's [id] (null where none came), where it lies, its
 * [planned] time and the [time] shown (live where known, else the planned one; departure, else
 * arrival), and whether the run skips it ([cancelled]).
 */
data class CourseStop(
    val name: String,
    val id: String?,
    val latitude: Double?,
    val longitude: Double?,
    val planned: Long?,
    val time: Long?,
    val cancelled: Boolean = false,
) {
    /** Minutes behind the timetable at this stop; null without both times. */
    val delayMinutes: Int?
        get() = if (planned == null || time == null) null else ((time - planned) / 60_000L).toInt()
}

/** The course of the run [tripId]: its [stops] and, only where asked for, its way ([path], at most COURSE_MAX_PATH points). */
data class RunCourse(val tripId: String, val stops: List<CourseStop>, val path: List<Pair<Double, Double>> = emptyList())

/** The most bytes of a course answer of the phone (a message to the watch). */
const val COURSE_MAX_BYTES = 10_000

/** The most points of the way of a course (see thinCoursePath on the phone). */
const val COURSE_MAX_PATH = 200

/** The most stops a course keeps. */
const val COURSE_MAX_STOPS = 200

/** [course] as JSON: "trip", "stops" (each "n", "id", "la", "lo", "t", "p" where it differs, "x" when cancelled) and "path" ([[lat, lon], ...]) where there is one. */
fun courseJson(course: RunCourse): JSONObject = JSONObject().apply {
    put("trip", course.tripId)
    put("stops", JSONArray().apply { course.stops.forEach { put(courseStopJson(it)) } })
    if (course.path.size >= 2) {
        put("path", JSONArray().apply { course.path.forEach { put(JSONArray().put(round5(it.first)).put(round5(it.second))) } })
    }
}

private fun courseStopJson(stop: CourseStop): JSONObject = JSONObject().apply {
    put("n", stop.name)
    stop.id?.let { put("id", it) }
    if (stop.latitude != null && stop.longitude != null) {
        put("la", round5(stop.latitude))
        put("lo", round5(stop.longitude))
    }
    stop.time?.let { put("t", it) }
    if (stop.planned != null && stop.planned != stop.time) put("p", stop.planned)
    if (stop.cancelled) put("x", true)
}

/** The course of [json] (see [courseJson]); null without a trip or without two stops. */
fun parseCourseJson(json: JSONObject?): RunCourse? {
    if (json == null) return null
    val trip = json.optString("trip", "").ifEmpty { return null }
    val list = json.optJSONArray("stops") ?: return null
    val stops = (0 until minOf(list.length(), COURSE_MAX_STOPS)).mapNotNull { index ->
        val item = list.optJSONObject(index) ?: return@mapNotNull null
        val name = item.optString("n", "").ifEmpty { return@mapNotNull null }
        val latitude = item.optDouble("la").takeIf { !it.isNaN() }
        val longitude = item.optDouble("lo").takeIf { !it.isNaN() }
        val time = item.optLong("t", 0L).takeIf { it > 0 }
        CourseStop(
            name = name,
            id = item.optString("id", "").ifEmpty { null },
            latitude = if (longitude == null) null else latitude,
            longitude = if (latitude == null) null else longitude,
            planned = item.optLong("p", 0L).takeIf { it > 0 } ?: time,
            time = time,
            cancelled = item.optBoolean("x", false),
        )
    }
    if (stops.size < 2) return null
    val pathList = json.optJSONArray("path")
    val path = if (pathList == null) {
        emptyList()
    } else {
        (0 until minOf(pathList.length(), COURSE_MAX_PATH)).mapNotNull { index ->
            val point = pathList.optJSONArray(index) ?: return@mapNotNull null
            val latitude = point.optDouble(0)
            val longitude = point.optDouble(1)
            if (latitude.isNaN() || longitude.isNaN()) null else latitude to longitude
        }
    }
    return RunCourse(trip, stops, if (path.size >= 2) path else emptyList())
}

/**
 * The stop of [stops] where the departure of the board leaves: by its id ([stopId], the part
 * after a provider's prefix too), else by its name, else the one whose planned time is nearest
 * to [planned] (within 30 minutes). Among several, the one nearest to [planned]. -1 where none fits.
 */
fun courseStopIndex(stops: List<CourseStop>, stopId: String?, stopName: String?, planned: Long?): Int {
    fun nearest(candidates: List<Int>): Int = when {
        candidates.isEmpty() -> -1
        planned == null -> candidates.first()
        else -> candidates.minByOrNull { index -> stops[index].planned?.let { abs(it - planned) } ?: Long.MAX_VALUE } ?: -1
    }
    val plainId = stopId?.let { plainStopId(it) }
    if (plainId != null) {
        val byId = stops.indices.filter { index -> stops[index].id?.let { plainStopId(it) } == plainId }
        if (byId.isNotEmpty()) return nearest(byId)
    }
    val key = stopName?.let { courseNameKey(it) }?.takeIf { it.isNotEmpty() }
    if (key != null) {
        val byName = stops.indices.filter { index -> courseNameKey(stops[index].name) == key }
        if (byName.isNotEmpty()) return nearest(byName)
    }
    if (planned == null) return -1
    val byTime = stops.indices.filter { index -> stops[index].planned?.let { abs(it - planned) <= MATCH_WINDOW_MILLIS } == true }
    return nearest(byTime)
}

/** Whether the run has left the stop at [index] by [now]: its shown time over a minute ago. */
fun courseStopPast(stop: CourseStop, now: Long): Boolean {
    val time = stop.time ?: stop.planned ?: return false
    return time < now - PAST_GRACE_MILLIS
}

// An id without a provider's prefix ("tr:") and, for a HAFAS id ("A=1@O=...@L=900100003@"), its number alone.
private fun plainStopId(id: String): String {
    val bare = id.substringAfter("tr:")
    val hafas = Regex("@L=([^@]+)@").find(bare)?.groupValues?.get(1)
    return hafas ?: bare
}

// A name for matching: lower case, letters and digits only, without "(Berlin)" and "Bhf".
private fun courseNameKey(name: String): String =
    name.lowercase().replace(Regex("\\([^)]*\\)"), "").replace("bhf", "").filter { it.isLetterOrDigit() }

private fun round5(value: Double): Double = Math.round(value * 100_000) / 100_000.0

// A departure stop found by time alone lies within this of the departure's planned time.
private const val MATCH_WINDOW_MILLIS = 30 * 60_000L

// A stop counts as past a minute after its time (the run may still stand there).
private const val PAST_GRACE_MILLIS = 60_000L

/** Writes the run's handle and its exact place of departure (r33wear) into a departure's JSON: "trip", "spotLat", "spotLon". */
fun putDepartureRun(json: JSONObject, departure: Departure) {
    departure.tripId?.let { json.put("trip", it) }
    departure.spot?.let {
        json.put("spotLat", round5(it.first))
        json.put("spotLon", round5(it.second))
    }
}

/** The run's handle of a departure's JSON ("trip"); null where none came. */
fun departureTripOf(json: JSONObject): String? = if (!json.has("trip") || json.isNull("trip")) null else json.optString("trip").ifEmpty { null }

/** The exact place of departure of a departure's JSON ("spotLat", "spotLon"); null where none came. */
fun departureSpotOf(json: JSONObject): Pair<Double, Double>? {
    val latitude = json.optDouble("spotLat")
    val longitude = json.optDouble("spotLon")
    if (latitude.isNaN() || longitude.isNaN() || abs(latitude) > 90 || abs(longitude) > 180) return null
    return latitude to longitude
}
