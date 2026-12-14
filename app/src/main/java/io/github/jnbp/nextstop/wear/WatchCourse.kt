package io.github.jnbp.nextstop.wear

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sqrt
import org.json.JSONArray
import org.json.JSONObject

/*
 * What the phone sends the watch of one departure (r33wear, "Abfahrt antippen" on the watch): the
 * course of its run for the query "course" and where exactly it leaves (its stop position in
 * OpenStreetMap). The watch's twin of the format is
 * wear/src/main/java/io/github/jnbp/nextstop/wear/data/RunCourse.kt: change both together.
 */

/** One stop of a run for the watch: as the watch's CourseStop (times in epoch milliseconds). */
internal data class WatchCourseStop(
    val name: String,
    val id: String?,
    val latitude: Double?,
    val longitude: Double?,
    val planned: Long?,
    val time: Long?,
    val cancelled: Boolean = false,
)

/** The most bytes of a course for the watch, and the most points of its way. */
internal const val WATCH_COURSE_MAX_BYTES = 10_000
internal const val WATCH_COURSE_MAX_PATH = 200

/**
 * The course of [tripId] for the watch: "trip", "stops" (each "n", "id", "la", "lo", "t", "p"
 * where it differs, "x" when cancelled) and "path" where given (at most [WATCH_COURSE_MAX_PATH]
 * points, see [thinCoursePath]). Within [maxBytes]: without the way where too large, then only
 * the stops around [around] (the stop of the departure), fewer each time, until it fits.
 */
internal fun watchCourseJson(
    tripId: String,
    stops: List<WatchCourseStop>,
    path: List<Pair<Double, Double>> = emptyList(),
    around: Int = 0,
    maxBytes: Int = WATCH_COURSE_MAX_BYTES,
): JSONObject {
    fun build(shown: List<WatchCourseStop>, way: List<Pair<Double, Double>>) = JSONObject().apply {
        put("trip", tripId)
        put("stops", JSONArray().apply { shown.forEach { put(stopJson(it)) } })
        if (way.size >= 2) put("path", JSONArray().apply { way.forEach { put(JSONArray().put(round5(it.first)).put(round5(it.second))) } })
    }
    fun size(json: JSONObject) = json.toString().toByteArray(Charsets.UTF_8).size
    val thinned = thinCoursePath(path, WATCH_COURSE_MAX_PATH)
    var json = build(stops, thinned)
    if (size(json) <= maxBytes) return json
    json = build(stops, emptyList())
    var keep = stops.size
    while (size(json) > maxBytes && keep > 2) {
        keep = (keep * 3 / 4).coerceAtLeast(2)
        json = build(stopsAround(stops, around, keep), emptyList())
    }
    return json
}

/** [count] stops of [stops] around the one at [around] (as many before as after where there are). */
internal fun stopsAround(stops: List<WatchCourseStop>, around: Int, count: Int): List<WatchCourseStop> {
    if (count >= stops.size) return stops
    val centre = around.coerceIn(0, stops.lastIndex)
    val start = (centre - count / 2).coerceIn(0, stops.size - count)
    return stops.subList(start, start + count)
}

private fun stopJson(stop: WatchCourseStop): JSONObject = JSONObject().apply {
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

/**
 * [points] with at most [max] of them, its shape kept: Douglas-Peucker with a tolerance that
 * doubles from about a metre until few enough remain; both ends always stay.
 */
internal fun thinCoursePath(points: List<Pair<Double, Double>>, max: Int): List<Pair<Double, Double>> {
    if (points.size <= max || max < 2) return if (max < 2) points.take(max) else points
    var tolerance = 1.0
    while (true) {
        val kept = douglasPeucker(points, tolerance)
        if (kept.size <= max) return kept
        tolerance *= 2
        // Never endless: at a tolerance this wide only the ends would stay anyway.
        if (tolerance > MAX_TOLERANCE_METRES) return listOf(points.first(), points.last())
    }
}

private fun douglasPeucker(points: List<Pair<Double, Double>>, tolerance: Double): List<Pair<Double, Double>> {
    val keep = BooleanArray(points.size)
    keep[0] = true
    keep[points.lastIndex] = true
    val latitude = points.sumOf { it.first } / points.size
    val eastScale = METRES_PER_DEGREE * cos(Math.toRadians(latitude))
    fun x(p: Pair<Double, Double>) = p.second * eastScale
    fun y(p: Pair<Double, Double>) = p.first * METRES_PER_DEGREE
    val stack = ArrayDeque<Pair<Int, Int>>()
    stack.addLast(0 to points.lastIndex)
    while (stack.isNotEmpty()) {
        val (from, to) = stack.removeLast()
        if (to - from < 2) continue
        val ax = x(points[from]); val ay = y(points[from])
        val bx = x(points[to]); val by = y(points[to])
        val dx = bx - ax; val dy = by - ay
        val length = sqrt(dx * dx + dy * dy)
        var farthest = -1
        var distance = 0.0
        for (index in from + 1 until to) {
            val px = x(points[index]) - ax; val py = y(points[index]) - ay
            val d = if (length == 0.0) sqrt(px * px + py * py) else abs(px * dy - py * dx) / length
            if (d > distance) {
                distance = d
                farthest = index
            }
        }
        if (farthest >= 0 && distance > tolerance) {
            keep[farthest] = true
            stack.addLast(from to farthest)
            stack.addLast(farthest to to)
        }
    }
    return points.filterIndexed { index, _ -> keep[index] }
}

/**
 * A stop position of a bus or tram stop area for [departureSpotAmong]: where it lies, which
 * vehicles stop there, its number on the sign ([number], as platformNumber gives it) and the
 * [lines] that stop there (as [spotLineKey] gives them).
 */
internal data class WatchSpotPosition(
    val latitude: Double,
    val longitude: Double,
    val bus: Boolean,
    val tram: Boolean,
    val number: String?,
    val lines: Set<String>,
)

/** A line's name for matching it to OpenStreetMap: without spaces, upper case ("M 41" and "m41" are "M41"). */
internal fun spotLineKey(line: String): String = line.filter { !it.isWhitespace() }.uppercase()

/**
 * Where a departure of [line] ([product]) with the platform number [number] leaves among the
 * stop [positions], as the phone's map matches "Pos. N" (positionDepartures): only buses and
 * trams (a train's "Gleis 3" is no "Pos. 3"); the position of its kind with that number; where
 * none has it, the only position where OpenStreetMap lists the line. Null where nothing fits
 * or it is not clear.
 */
internal fun departureSpotAmong(product: String, number: String?, line: String, positions: List<WatchSpotPosition>): Pair<Double, Double>? {
    val ofKind = when (product) {
        "bus" -> positions.filter { it.bus }
        "tram" -> positions.filter { it.tram }
        else -> return null
    }
    if (number != null) {
        val numbered = ofKind.filter { it.number == number }
        if (numbered.isNotEmpty()) return numbered.first().let { it.latitude to it.longitude }
    }
    val key = spotLineKey(line)
    val serving = ofKind.filter { key in it.lines }.distinctBy { it.latitude to it.longitude }
    return serving.singleOrNull()?.let { it.latitude to it.longitude }
}

private fun round5(value: Double): Double = Math.round(value * 100_000) / 100_000.0

private const val METRES_PER_DEGREE = 111_320.0
private const val MAX_TOLERANCE_METRES = 100_000.0
