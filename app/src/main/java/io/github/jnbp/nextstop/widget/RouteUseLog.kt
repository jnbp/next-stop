package io.github.jnbp.nextstop.widget

import android.content.Context
import io.github.jnbp.nextstop.data.AutoPoint
import io.github.jnbp.nextstop.data.AutoRouteUse
import io.github.jnbp.nextstop.data.AutoSavedRoute
import io.github.jnbp.nextstop.data.HABIT_MAX_AGE_DAYS
import io.github.jnbp.nextstop.data.SavedPattern
import io.github.jnbp.nextstop.data.Stop
import io.github.jnbp.nextstop.ui.CURRENT_LOCATION_ID
import org.json.JSONArray
import org.json.JSONObject

/**
 * One way the user took or looked up from where they were: from [from] to [to] with the
 * [lines] of its rides (empty for a search), at [at] (epoch ms).
 */
data class RouteUse(val from: Stop, val to: Stop, val lines: List<String>, val at: Long)

/**
 * The ways the user started (a trip followed) and searched from where they were, with their
 * times: what the automatic widget learns its habits from (see decideAuto). Kept only on the
 * phone, never logged, at most [MAX_USES] and [HABIT_MAX_AGE_DAYS] days back.
 */
internal object RouteUseLog {
    private const val PREFS = "next-stop-route-uses"
    private const val KEY = "uses"
    private const val MAX_USES = 120
    // The same way again within this time (a search, then its start) is one use.
    private const val SAME_USE_MILLIS = 15 * 60_000L

    /** Keeps a use; one without a start with coordinates or without a destination is left out. */
    fun record(context: Context, from: Stop?, to: Stop?, lines: List<String>, at: Long = System.currentTimeMillis()) {
        if (from?.position == null || to == null || to.id == CURRENT_LOCATION_ID) return
        // rv116: a way of the simulated live trip (developer options) is no habit of the traveller.
        if (io.github.jnbp.nextstop.data.simId(from.id) || io.github.jnbp.nextstop.data.simId(to.id)) return
        val use = RouteUse(from.copy(distanceMeters = null), to.copy(distanceMeters = null), lines, at)
        val kept = keptUses(load(context), use, at)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, toText(kept)).apply()
    }

    fun load(context: Context): List<RouteUse> =
        fromText(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null))

    private fun toText(uses: List<RouteUse>): String = JSONArray().apply {
        uses.forEach { use ->
            put(JSONObject().apply {
                put("from", placeToText(use.from))
                put("to", placeToText(use.to))
                put("lines", JSONArray(use.lines))
                put("at", use.at)
            })
        }
    }.toString()

    private fun fromText(text: String?): List<RouteUse> {
        if (text.isNullOrEmpty()) return emptyList()
        return try {
            val list = JSONArray(text)
            (0 until list.length()).mapNotNull { index ->
                val item = list.getJSONObject(index)
                val from = placeFromText(item.optString("from")) ?: return@mapNotNull null
                val to = placeFromText(item.optString("to")) ?: return@mapNotNull null
                val names = item.optJSONArray("lines")
                val lines = if (names == null) emptyList() else (0 until names.length()).map { names.getString(it) }
                RouteUse(from, to, lines, item.optLong("at"))
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    /**
     * The list with [use] added: the same way within [SAME_USE_MILLIS] replaces the one before
     * (a start keeps its lines over a search without), old ones and the oldest above
     * [MAX_USES] go.
     */
    internal fun keptUses(before: List<RouteUse>, use: RouteUse, now: Long): List<RouteUse> {
        val last = before.lastOrNull()
        val merged = if (last != null && routeUseKey(last.to) == routeUseKey(use.to) && use.at - last.at in 0..SAME_USE_MILLIS) {
            before.dropLast(1) + use.copy(lines = use.lines.ifEmpty { last.lines })
        } else {
            before + use
        }
        val oldest = now - HABIT_MAX_AGE_DAYS * 24 * 60 * 60_000L
        return merged.filter { it.at >= oldest }.takeLast(MAX_USES)
    }
}

/** The name of a way for the habits: its destination, so starts at stops next to each other count together. */
internal fun routeUseKey(to: Stop): String = to.id

internal fun RouteUse.toAuto(): AutoRouteUse? {
    val start = from.position ?: return null
    return AutoRouteUse(routeUseKey(to), AutoPoint(start.first, start.second), at, to.position?.let { AutoPoint(it.first, it.second) })
}

/** A way of "Meine Wege" for the habits; one that starts at the current location starts anywhere. */
internal fun SavedPattern.toAuto(): AutoSavedRoute = AutoSavedRoute(
    routeUseKey(to),
    from.takeIf { it.id != CURRENT_LOCATION_ID }?.position?.let { AutoPoint(it.first, it.second) },
)
