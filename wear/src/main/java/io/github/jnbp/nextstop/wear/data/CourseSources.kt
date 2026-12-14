package io.github.jnbp.nextstop.wear.data

import java.time.OffsetDateTime
import org.json.JSONObject

/*
 * The course of a run as the watch reads it itself (r33wear), where no phone answers: from BVG
 * (hafas-rest-api, /trips/{id}?stopovers=true) and from Transitous (MOTIS, /api/v6/trip). Only
 * while the page of the course is open (see CourseLoader).
 */

/** The course of the BVG run [tripId] from the answer [text] of /trips/{id}; null where it holds fewer than two stops. */
fun bvgCourseOf(tripId: String, text: String): RunCourse? {
    val root = JSONObject(text)
    val trip = root.optJSONObject("trip") ?: root
    val list = trip.optJSONArray("stopovers") ?: return null
    val stops = (0 until list.length()).mapNotNull { index ->
        val item = list.optJSONObject(index) ?: return@mapNotNull null
        val stop = item.optJSONObject("stop") ?: return@mapNotNull null
        val name = stop.textOf("name") ?: return@mapNotNull null
        val location = stop.optJSONObject("location")
        val planned = item.millisOf("plannedDeparture") ?: item.millisOf("plannedArrival")
        val time = item.millisOf("departure") ?: item.millisOf("arrival") ?: planned
        CourseStop(
            name = name,
            id = stop.textOf("id"),
            latitude = location?.numberOf("latitude"),
            longitude = location?.numberOf("longitude"),
            planned = planned ?: time,
            time = time,
            cancelled = item.optBoolean("cancelled", false),
        )
    }
    return if (stops.size < 2) null else RunCourse(tripId, stops.take(COURSE_MAX_STOPS))
}

/**
 * The course of the Transitous run [tripId] (with "tr:" in front, as the watch keeps it) from the
 * answer [text] of /api/v6/trip: the stops of all its legs in order, each once.
 */
fun transitousCourseOf(tripId: String, text: String): RunCourse? {
    val legs = JSONObject(text).optJSONArray("legs") ?: return null
    val stops = ArrayList<CourseStop>()
    for (legIndex in 0 until legs.length()) {
        val leg = legs.optJSONObject(legIndex) ?: continue
        val places = ArrayList<JSONObject>()
        leg.optJSONObject("from")?.let { places.add(it) }
        leg.optJSONArray("intermediateStops")?.let { between -> (0 until between.length()).forEach { index -> between.optJSONObject(index)?.let { places.add(it) } } }
        leg.optJSONObject("to")?.let { places.add(it) }
        for (place in places) {
            val name = place.textOf("name") ?: continue
            val id = place.textOf("stopId")
            if (id != null && stops.lastOrNull()?.id == "tr:$id") continue
            val latitude = place.numberOf("lat")
            val longitude = place.numberOf("lon")
            val planned = place.millisOf("scheduledDeparture") ?: place.millisOf("scheduledArrival")
            val time = place.millisOf("departure") ?: place.millisOf("arrival") ?: planned
            stops.add(
                CourseStop(
                    name = localStopTerms(name, latitude = latitude, longitude = longitude),
                    id = id?.let { "tr:$it" },
                    latitude = latitude,
                    longitude = longitude,
                    planned = planned ?: time,
                    time = time,
                    cancelled = place.optBoolean("cancelled", false),
                ),
            )
        }
    }
    return if (stops.size < 2) null else RunCourse(tripId, stops.take(COURSE_MAX_STOPS))
}

/** The run's handle of a departure of BVG or Transitous ("tripId"); [prefix] in front ("tr:" for Transitous). */
fun tripIdOf(item: JSONObject, prefix: String = ""): String? = item.textOf("tripId")?.let { prefix + it }

private fun JSONObject.textOf(key: String): String? = if (!has(key) || isNull(key)) null else optString(key).ifEmpty { null }

private fun JSONObject.numberOf(key: String): Double? = if (!has(key) || isNull(key)) null else optDouble(key).takeIf { !it.isNaN() }

private fun JSONObject.millisOf(key: String): Long? =
    textOf(key)?.let { runCatching { OffsetDateTime.parse(it).toInstant().toEpochMilli() }.getOrNull() }
