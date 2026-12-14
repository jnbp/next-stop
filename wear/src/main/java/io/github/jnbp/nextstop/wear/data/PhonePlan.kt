package io.github.jnbp.nextstop.wear.data

import org.json.JSONObject

/**
 * The plan of a journey of the results as the phone works it out (r43wway2, query "plan"): its
 * rides with the way and the minutes of every change as the phone's small maps draw them
 * ([PlanRide.mapBefore], [PlanRide.changeWalk]), the way to the destination ([mapEnd]); and
 * [pending] while a way is still being read or fetched there (then the watch asks again, see PhonePlanLoader).
 */
data class PhonePlan(val rides: List<PlanRide>, val mapEnd: ChangeMap?, val pending: Boolean)

/** The [PhonePlan] of an answer of the phone; null where it is not "ok" or has no rides. */
fun parsePhonePlan(answer: JSONObject?): PhonePlan? {
    if (answer == null || !answer.optBoolean("ok", false)) return null
    val rides = PlanRide.parseList(answer.optJSONArray("plan"))
    if (rides.isEmpty()) return null
    return PhonePlan(rides, answer.optJSONObject("planMapEnd")?.let { ChangeMap.parse(it) }, answer.optBoolean("pending", false))
}

/**
 * This plan with the ways and minutes of the changes from the phone's [phone] (the watch's own
 * map, the straight line between the stops, only until the phone answered): ride by ride where
 * both have the same rides (by number and product), else unchanged. The names, times and
 * ratings stay the watch's, as the results show them.
 */
fun JourneyPlan.withPhoneWays(phone: PhonePlan?): JourneyPlan {
    if (phone == null || phone.rides.size != rides.size) return this
    if (rides.indices.any { rides[it].product != phone.rides[it].product }) return this
    return copy(
        rides = rides.mapIndexed { index, ride ->
            val sent = phone.rides[index]
            ride.copy(mapBefore = sent.mapBefore ?: ride.mapBefore, changeWalk = sent.changeWalk ?: ride.changeWalk)
        },
        mapEnd = phone.mapEnd ?: mapEnd,
    )
}

/**
 * True when the details should ask the phone for its plan again (r43wway2): its last [plan]
 * says a way is still coming there, and the details have been open less than
 * [PHONE_PLAN_WINDOW_MILLIS] ([openMillis]). No answer or a failed one: not asked again.
 */
fun askPhonePlanAgain(plan: PhonePlan?, openMillis: Long): Boolean =
    plan != null && plan.pending && openMillis in 0 until PHONE_PLAN_WINDOW_MILLIS

/** How long the details of a result go on asking the phone for ways still coming. */
const val PHONE_PLAN_WINDOW_MILLIS = 30_000L

/** How long the details wait before asking the phone again for a way still coming there. */
const val PHONE_PLAN_POLL_MILLIS = 1_500L
