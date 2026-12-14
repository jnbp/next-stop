package io.github.jnbp.nextstop.data

import org.json.JSONObject

/*
 * r39whint: the recent places of the watch ("Zuletzt") are the phone's history of picked places
 * (the "Zuletzt" of its search screen, AppPrefs.loadSearchHistory), in its order. Before, the
 * watch got the destinations of the last route searches first and the history after them, cut
 * to eight: a place just picked on the phone stood behind up to six older destinations or was
 * cut off, so the list seemed not to update. Places picked on the watch come back as its data
 * item (PhoneBridge.PATH_RECENT_WATCH, `{"picks": [{"place", "at"}]}`, "at" by the watch's
 * clock); the phone takes those newer than the last it took to the top of its history and
 * writes, with the places, up to when it took them ("watchPicksAt").
 */

/** How many places of the history go to the watch: as many as the phone keeps (MAX_SEARCH_HISTORY of AppRoot). */
const val WATCH_RECENT_COUNT = 50

/**
 * The lock of every change of the stored history of picked places (AppPrefs.updateSearchHistory,
 * PhoneBridge.takeWatchPicks): each reads the history as stored and writes it back under it, so a
 * pick on the phone and one coming from the watch cannot write over each other.
 */
val SEARCH_HISTORY_LOCK = Any()

/** [history] with [place] on top, once, at most [limit] (a pick on the phone, see AppRoot's rememberSearch). */
fun historyWithPick(history: List<Stop>, place: Stop, limit: Int = WATCH_RECENT_COUNT): List<Stop> =
    (listOf(place) + history.filter { it.id != place.id }).take(limit)

/** The places of [history] for the watch, in its order: those it can search to (a position, or a stop), each once. */
fun watchRecentPlaces(history: List<Stop>, count: Int = WATCH_RECENT_COUNT): List<Stop> =
    history.filter { it.latitude != null || it.kind == PlaceKind.Stop }.distinctBy { it.id }.take(count)

/** A place picked on the watch at [at] (epoch ms, the watch's clock). */
data class WatchPick(val place: Stop, val at: Long)

/** The picks of the watch's data item [json]; empty for nothing or anything unreadable. */
fun parseWatchPicks(json: String?): List<WatchPick> {
    if (json.isNullOrEmpty()) return emptyList()
    return try {
        val list = JSONObject(json).optJSONArray("picks") ?: return emptyList()
        (0 until list.length()).mapNotNull { index ->
            val item = list.optJSONObject(index) ?: return@mapNotNull null
            val place = item.optJSONObject("place") ?: return@mapNotNull null
            val id = place.optString("id", "")
            val name = place.optString("name", "")
            val at = item.optLong("at", 0L)
            if (id.isEmpty() || name.isEmpty() || at <= 0L) return@mapNotNull null
            WatchPick(
                Stop(
                    id = id,
                    name = name,
                    latitude = if (place.has("lat")) place.optDouble("lat").takeIf { !it.isNaN() } else null,
                    longitude = if (place.has("lon")) place.optDouble("lon").takeIf { !it.isNaN() } else null,
                    distanceMeters = null,
                    kind = when (place.optString("kind")) {
                        "poi" -> PlaceKind.Poi
                        "address" -> PlaceKind.Address
                        else -> PlaceKind.Stop
                    },
                ),
                at,
            )
        }
    } catch (e: Exception) {
        emptyList()
    }
}

/**
 * [history] with the [picks] of the watch newer than [takenUntil] on top, the newest first,
 * each place once, at most [limit]; and up to when the picks are taken now. [history] itself
 * (the same list) where there is nothing new.
 */
fun mergeWatchPicks(history: List<Stop>, picks: List<WatchPick>, takenUntil: Long, limit: Int = WATCH_RECENT_COUNT): Pair<List<Stop>, Long> {
    val fresh = picks.filter { it.at > takenUntil }.sortedByDescending { it.at }
    if (fresh.isEmpty()) return history to takenUntil
    val top = fresh.map { it.place }.distinctBy { it.id }
    val ids = top.map { it.id }.toSet()
    // A place the history knows keeps the history's own entry (its products, kind), only moved up.
    val known = history.associateBy { it.id }
    val merged = (top.map { known[it.id] ?: it } + history.filter { it.id !in ids }).take(limit)
    return merged to fresh.first().at
}
