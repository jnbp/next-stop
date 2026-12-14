package io.github.jnbp.nextstop.wear.data

import org.json.JSONObject

/*
 * The disruptions on the user's own ways as the phone sends them (r35stoer, key "wayNotices"
 * of the places, see watchWayNotices on the phone): what its disruption watch and "My routes"
 * found on the connections and routes with the bell, around the favourite and saved places
 * and the belled favourite stops. The watch looks up nothing for them. Tested in WayNoticeViewTest.
 */

/** One notice: the lines it is about ([line], "S41, S42"; empty for a station), the kind of the first, its [title] and [body]. */
data class SyncedWayNotice(val line: String, val product: String, val title: String, val body: String)

/** The notices on the user's ways, as the phone last looked at them ([checkedMillis]); none is "all is well". */
data class SyncedWayNotices(val checkedMillis: Long, val notices: List<SyncedWayNotice>)

/** The "wayNotices" of the places; null where the phone sent none (it knows nothing fresh, or an older phone app). */
fun parseWayNotices(json: JSONObject?): SyncedWayNotices? {
    if (json == null) return null
    val checked = json.optLong("checked", 0L)
    if (checked <= 0L) return null
    val items = json.optJSONArray("items")
    val notices = if (items == null) {
        emptyList()
    } else {
        (0 until items.length()).mapNotNull { index ->
            val item = items.optJSONObject(index) ?: return@mapNotNull null
            val title = item.optString("title", "").trim()
            val body = item.optString("body", "").trim()
            if (title.isEmpty() && body.isEmpty()) return@mapNotNull null
            SyncedWayNotice(item.optString("line", "").trim(), item.optString("product", ""), title.ifEmpty { body }, if (title.isEmpty()) "" else body)
        }
    }
    return SyncedWayNotices(checked, notices)
}
