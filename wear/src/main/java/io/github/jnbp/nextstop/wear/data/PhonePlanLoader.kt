package io.github.jnbp.nextstop.wear.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.delay
import org.json.JSONObject

/**
 * Asks the phone for the plan of a journey of the results while its details are open
 * (r43wway2, see [PhonePlan]): at once, then again while a way is still coming there, for at
 * most [PHONE_PLAN_WINDOW_MILLIS], every [PHONE_PLAN_POLL_MILLIS] (the phone answers at once,
 * it never waits for a way). Ends where no phone answers; cancelled with the details.
 */
object PhonePlanLoader {
    private const val ANSWER_MILLIS = 12_000L

    suspend fun follow(context: Context, token: String, onPlan: (PhonePlan) -> Unit) {
        val opened = System.currentTimeMillis()
        while (true) {
            val answer = PhoneQuery.ask(context, PhoneQuery.KIND_PLAN, JSONObject().put("token", token), ANSWER_MILLIS)
            val plan = parsePhonePlan(answer)
            if (plan == null) {
                if (answer != null) Log.d(LOG_TAG, "plan: the phone had none: ${answer.optString("error")}")
                return
            }
            onPlan(plan)
            if (!askPhonePlanAgain(plan, System.currentTimeMillis() - opened)) return
            delay(PHONE_PLAN_POLL_MILLIS)
        }
    }
}
