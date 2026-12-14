package io.github.jnbp.nextstop.wear.data

import org.json.JSONArray
import org.json.JSONObject

/*
 * r39whint: "Zuletzt" on the watch is the phone's history of picked places (its search screen's
 * "Zuletzt"), and a place picked on the watch lands in it too. The watch keeps its last picks with
 * the time of each (by its own clock) and writes them as a data item of its own
 * ([Protocol.PATH_RECENT_WATCH], `{"picks": [{"place", "at"}]}`); the phone takes the ones newer
 * than those it took before to the top of its history and says, in the places it writes back,
 * up to when it took them ("watchPicksAt", [SyncedPlaces.phonePicksAt]). Until then the watch
 * shows its own new picks on top of the phone's list, so a pick shows at once, also without the
 * phone. Only on a pick and when the app opens: nothing polls.
 */

/** A place picked on the watch at [at] (epoch ms, the watch's clock). */
data class RecentPick(val place: Place, val at: Long)

/** How many picks the watch keeps for the phone (the phone takes them as soon as it is in reach). */
const val RECENT_PICKS_KEPT = 10

/** [picks] with [place] picked at [at] on top, each place once, at most [keep]. */
fun withPick(picks: List<RecentPick>, place: Place, at: Long, keep: Int = RECENT_PICKS_KEPT): List<RecentPick> =
    (listOf(RecentPick(place.copy(distanceMeters = null), at)) + picks.filter { it.place.id != place.id }).take(keep)

/**
 * The recent places to show: the picks of the watch the phone has not taken yet (newer than
 * [takenUntil]), the newest first, then the phone's [phone] list without them. A pick the
 * phone's list has keeps that entry (its short label), only moved up, so it does not change
 * its name once the phone has taken it.
 */
fun shownRecent(phone: List<SyncedPlace>, picks: List<RecentPick>, takenUntil: Long): List<SyncedPlace> {
    val known = phone.associateBy { it.place.id }
    val fresh = picks.filter { it.at > takenUntil }.sortedByDescending { it.at }.map { known[it.place.id] ?: SyncedPlace(it.place, it.place.name, null) }
    if (fresh.isEmpty()) return phone
    val ids = fresh.map { it.place.id }.toSet()
    return (fresh + phone.filter { it.place.id !in ids }).distinctBy { it.place.id }
}

/** [picks] as the watch stores and writes them. */
fun picksJson(picks: List<RecentPick>): String = JSONObject().put(
    "picks",
    JSONArray().apply { picks.forEach { put(JSONObject().put("place", placeJson(it.place)).put("at", it.at)) } },
).toString()

/** The reverse of [picksJson]; empty for nothing or anything unreadable. */
fun parsePicks(text: String?): List<RecentPick> {
    if (text.isNullOrEmpty()) return emptyList()
    return try {
        val list = JSONObject(text).optJSONArray("picks") ?: return emptyList()
        (0 until list.length()).mapNotNull { index ->
            val item = list.optJSONObject(index) ?: return@mapNotNull null
            val place = item.optJSONObject("place")?.let { parsePlaceJson(it) } ?: return@mapNotNull null
            val at = item.optLong("at", 0L).takeIf { it > 0 } ?: return@mapNotNull null
            RecentPick(place, at)
        }
    } catch (e: Exception) {
        emptyList()
    }
}
