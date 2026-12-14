package io.github.jnbp.nextstop.wear

import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.PlanBOption
import io.github.jnbp.nextstop.data.planBPlanLevel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.time.Duration
import java.time.OffsetDateTime

/*
 * rv144watchplanb: Plan B of the next change for the watch. The Live-Fahrt works out the ways on
 * from the change ahead while its block is on screen (PlanBBlock); what it shows there is kept
 * here ([WatchPlanBFeed]) and goes with the trip state to the watch ("planB", see
 * [watchPlanBJson]), compact and only when it changed. With the app not in front the trip
 * service feeds it instead (rr144 review, ui/companion/PlanBInBackground.kt: the other ways
 * searched once per change, only with a watch with Next Stop connected). A way
 * taken on the watch comes back as [PhoneBridge.MSG_PLAN_B_TAKE] and is applied as the phone's
 * own Plan B applies it ([watchPlanBChoice], planBTaken).
 */

/** The most ways sent to the watch (its overview shows them as small cards). */
const val WATCH_PLAN_B_MAX = 4

/** A new "found at" alone is sent again only this much later (so a reload does not write every few seconds). */
const val WATCH_PLAN_B_AGE_STEP_MILLIS = 30_000L

/**
 * What the Live-Fahrt shows as Plan B under the change keeping [keepLegs] legs of the journey
 * [journeyId] (of [legCount] legs): its [options], found at [at] (epoch ms); [open] where the
 * phone's setting "Anschluss unterwegs wählen" unfolds the next change by itself.
 */
class WatchPlanBShare(
    val journeyId: String,
    val legCount: Int,
    val keepLegs: Int,
    val options: List<PlanBOption>,
    val at: Long,
    val open: Boolean,
) {
    /** What the watch would see change: the ways by key, delta, level and arrival, the change and the setting. */
    val content: String = journeyId + "#" + keepLegs + "#" + open + "#" +
        options.joinToString("|") { "${it.key}:${it.deltaMinutes}:${it.level.name}:${it.arrival.toEpochSecond()}" }
}

/** Whether [next] is worth a new write after [last]: other ways, or the same ones found again well later. */
fun watchPlanBChanged(last: WatchPlanBShare?, next: WatchPlanBShare?): Boolean = when {
    last == null || next == null -> last !== next
    last.content != next.content -> true
    else -> next.at - last.at >= WATCH_PLAN_B_AGE_STEP_MILLIS
}

/** The Plan B the Live-Fahrt showed last, for the trip state of the watch. */
object WatchPlanBFeed {
    private val state = MutableStateFlow<WatchPlanBShare?>(null)
    val share: StateFlow<WatchPlanBShare?> = state

    /** Keeps what the block of the change ahead shows now (see [WatchPlanBShare]); unchanged, nothing happens. */
    fun offer(journey: Journey, keepLegs: Int, options: List<PlanBOption>, at: Long, open: Boolean) {
        val next = WatchPlanBShare(journey.id, journey.legs.size, keepLegs, options, at, open)
        if (watchPlanBChanged(state.value, next)) state.value = next
    }

    /** What was kept for [journey], or null (none, or another journey). */
    fun current(journey: Journey?): WatchPlanBShare? = state.value?.takeIf { journey != null && it.journeyId == journey.id }

    fun clear() {
        state.value = null
    }
}

/**
 * The way named [key] of [share] where it still belongs to [followed] as the trip holds it (the
 * same journey with the same legs, as the phone's Plan B checks before it takes one); null else.
 */
fun watchPlanBChoice(share: WatchPlanBShare?, followed: Journey?, key: String?): PlanBOption? {
    if (share == null || followed == null || key.isNullOrEmpty()) return null
    if (share.journeyId != followed.id || share.legCount != followed.legs.size) return null
    return share.options.firstOrNull { it.key == key }
}

/** The key of the way in a payload of [PhoneBridge.MSG_PLAN_B_TAKE] (`{"key", "trip"}`), or null. */
fun watchPlanBTakeKey(payload: ByteArray): String? = try {
    JSONObject(String(payload, Charsets.UTF_8)).optString("key", "").ifEmpty { null }
} catch (e: Exception) {
    null
}

// The minutes on foot before the first ride of [legs].
private fun walkBeforeFirstRide(legs: List<Leg>): Int {
    val first = legs.indexOfFirst { !it.walking }
    if (first <= 0) return 0
    return legs.subList(0, first).sumOf { Duration.between(it.departure, it.arrival).toMinutes().coerceAtLeast(0) }.toInt()
}

/**
 * "planB" of the trip state for [journey] (see PlanBWays on the watch): the change as the index
 * of the ride after it ("ride"), the plan from there ("own"), at most [WATCH_PLAN_B_MAX] ways and
 * when they were found ("at"); null where [share] has no way or the change is behind ([now]).
 * [color] gives a ride's line colour (ARGB), [stopName] the name of the stop a ride leaves.
 */
fun watchPlanBJson(
    journey: Journey,
    share: WatchPlanBShare,
    now: OffsetDateTime,
    color: (Leg) -> Int,
    stopName: (Leg) -> String,
    line: (String?) -> String? = { it },
): JSONObject? {
    if (share.journeyId != journey.id || share.legCount != journey.legs.size || share.options.isEmpty()) return null
    val legs = journey.legs
    val nextIndex = (share.keepLegs until legs.size).firstOrNull { !legs[it].walking } ?: return null
    val next = legs[nextIndex]
    if (!next.departure.isAfter(now)) return null
    val ride = legs.subList(0, nextIndex).count { !it.walking }
    if (ride < 1) return null
    val ways = JSONArray()
    for (option in share.options) {
        if (ways.length() >= WATCH_PLAN_B_MAX) break
        val first = option.rest.rides.firstOrNull() ?: continue
        ways.put(
            JSONObject().apply {
                put("key", option.key)
                put("line", line(first.line) ?: JSONObject.NULL)
                put("product", first.product)
                put("dep", first.departure.toInstant().toEpochMilli())
                put("arr", option.arrival.toInstant().toEpochMilli())
                put("delta", option.deltaMinutes.toInt())
                put("stop", stopName(first))
                first.departurePlatform?.let { put("platform", it) }
                walkBeforeFirstRide(option.rest.legs).takeIf { it > 0 }?.let { put("walk", it) }
                put("level", option.level.name)
                put("color", color(first).toLong() and 0xFFFFFFFFL)
                option.exitName?.let { put("exit", it) }
            },
        )
    }
    if (ways.length() == 0) return null
    return JSONObject().apply {
        put("ride", ride)
        put("ways", ways)
        put(
            "own",
            JSONObject()
                .put("line", line(next.line) ?: JSONObject.NULL)
                .put("product", next.product)
                .put("dep", next.departure.toInstant().toEpochMilli())
                .put("arr", journey.arrival.toInstant().toEpochMilli())
                .put("level", planBPlanLevel(journey, share.keepLegs).name)
                .put("color", color(next).toLong() and 0xFFFFFFFFL),
        )
        if (share.at > 0) put("at", share.at)
        if (share.open) put("open", true)
    }
}
