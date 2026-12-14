package io.github.jnbp.nextstop.wear.data

import android.content.Context
import android.util.Log
import org.json.JSONObject

/**
 * Loads what the watch shows of one departure (r33wear): the course of its run ("Linienverlauf")
 * and where exactly it leaves ("Abfahrtsposition"). The phone first ([PhoneQuery], its whole
 * chain of sources and OpenStreetMap); without it the course from BVG (Berlin and Brandenburg)
 * or Transitous (a run with "tr:" in front). Asked only while the page that shows it is open.
 */
object CourseLoader {
    private val bvg = BvgClient()

    /**
     * The course of the run [tripId] that leaves the stop [stopId] (where a long course is cut to
     * fit a message, the phone keeps the stops around it); throws where neither the phone nor the
     * watch's own source has it.
     */
    suspend fun course(context: Context, tripId: String, stopId: String?): RunCourse {
        val body = JSONObject().put("trip", tripId).apply { stopId?.let { put("stop", it) } }
        val answer = PhoneQuery.ask(context, PhoneQuery.KIND_COURSE, body, PHONE_COURSE_MILLIS)
        if (answer != null && answer.optBoolean("ok", false)) {
            parseCourseJson(answer.optJSONObject("course"))?.let { return it }
        }
        if (answer != null) Log.d(LOG_TAG, "course: the phone had none: ${answer.optString("error")}")
        val own = if (tripId.startsWith(TRANSITOUS_PREFIX)) TransitousClient.course(tripId) else bvg.course(tripId)
        return own ?: throw BvgException(BvgFailure.BadAnswer, "no course")
    }

    /**
     * Where [departure] leaves [stop] exactly, as the phone finds it in OpenStreetMap (the stop
     * position "Pos. N" of a bus or tram); null without a phone or where it knows none.
     */
    suspend fun spot(context: Context, stop: Place, departure: Departure): Pair<Double, Double>? {
        val body = JSONObject()
            .put("stop", placeJson(stop))
            .put("line", departure.line)
            .put("product", departure.product)
            .apply { departure.platform?.let { put("platform", it) } }
        val answer = PhoneQuery.ask(context, PhoneQuery.KIND_SPOT, body, PHONE_SPOT_MILLIS) ?: return null
        if (!answer.optBoolean("ok", false)) return null
        val latitude = answer.optDouble("lat")
        val longitude = answer.optDouble("lon")
        return if (latitude.isNaN() || longitude.isNaN()) null else latitude to longitude
    }

    private const val TRANSITOUS_PREFIX = "tr:"

    // How long the watch waits for the phone's answer before it asks its own source.
    private const val PHONE_COURSE_MILLIS = 12_000L
    private const val PHONE_SPOT_MILLIS = 6_000L
}
