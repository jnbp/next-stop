package io.github.jnbp.nextstop.wear.data

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import org.json.JSONObject

/*
 * rv88plan: the next planned trip as the phone sends it (key "planned" of the places, see
 * plannedJson on the phone), for its entry on the start page: where to, the countdown to the
 * time to leave by the watch's own clock, and the state of the phone's last check. The watch
 * looks up nothing for it. Tested in PlannedGlanceTest.
 */

/** The next planned trip: to [to], leave at [leaveMillis]; [state] the name of the phone's state (null before its first check). */
data class SyncedPlanned(val to: String, val leaveMillis: Long, val state: String?, val delay: Long, val lines: List<String>)

/** The "planned" of the places; null where the phone sent none or it is broken. */
fun parsePlanned(json: JSONObject?): SyncedPlanned? {
    if (json == null) return null
    val to = json.optString("to", "").trim()
    val leave = json.optLong("leave", 0L)
    if (to.isEmpty() || leave <= 0L) return null
    val lines = json.optJSONArray("lines")?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() } }.orEmpty()
    return SyncedPlanned(to, leave, json.optString("state", "").takeIf { it.isNotEmpty() }, json.optLong("delay", 0L), lines)
}

/** Shown from now until the time to leave (an offered or started trip is the phone's then). */
fun plannedShown(planned: SyncedPlanned?, nowMillis: Long): SyncedPlanned? = planned?.takeIf { it.leaveMillis > nowMillis }

/** A planned trip to leave for this soon stands on top of the expressive start page. */
private const val PLANNED_SOON_MILLIS = 60 * 60_000L

/** Whether it is time to leave for [planned] within the next hour. */
fun plannedSoon(planned: SyncedPlanned?, nowMillis: Long): Boolean =
    plannedShown(planned, nowMillis)?.let { it.leaveMillis - nowMillis <= PLANNED_SOON_MILLIS } == true

/** The words of the watch entry, as format strings. */
data class PlannedGlanceWords(
    /** "jetzt los" */
    val now: String,
    /** "los in %1$d min" */
    val inMinutes: String,
    /** "los in %1$d h %2$d min" */
    val inHoursMinutes: String,
    /** "los in %1$d h" */
    val inHours: String,
    /** "los um %1$s" */
    val at: String,
    /** "los morgen um %1$s" (rv88plan review: a trip within a day can be tomorrow's) */
    val atTomorrow: String,
    /** "pünktlich" */
    val onTime: String,
    /** "+%1$d" */
    val late: String,
    /** "Plan B" */
    val planB: String,
    /** "fällt aus" */
    val fails: String,
)

private val HHMM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

/**
 * The second line of the entry: the countdown (the minutes within three hours, else the clock
 * time in [zone]) and the state, "los in 1 h 20 min · +3".
 */
fun plannedGlanceText(planned: SyncedPlanned, nowMillis: Long, zone: ZoneId, words: PlannedGlanceWords): String {
    val minutes = (planned.leaveMillis - nowMillis) / 60_000L
    val countdown = when {
        minutes < 1 -> words.now
        minutes < 60 -> words.inMinutes.format(minutes)
        minutes < 180 && minutes % 60 == 0L -> words.inHours.format(minutes / 60)
        minutes < 180 -> words.inHoursMinutes.format(minutes / 60, minutes % 60)
        else -> {
            val leave = Instant.ofEpochMilli(planned.leaveMillis).atZone(zone)
            val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
            (if (leave.toLocalDate().isAfter(today)) words.atTomorrow else words.at).format(leave.toLocalTime().format(HHMM))
        }
    }
    val state = when (planned.state) {
        "OnTime" -> words.onTime
        "Late" -> words.late.format(planned.delay)
        "PlanB" -> words.planB
        "Fails", "Broken" -> words.fails
        else -> null
    }
    return if (state == null) countdown else "$countdown · $state"
}
