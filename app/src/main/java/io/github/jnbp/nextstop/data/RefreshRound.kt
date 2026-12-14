package io.github.jnbp.nextstop.data

/**
 * The answers of one round of refreshing the journeys of a search, by the handle asked for: a
 * handle asked twice in the round (journeys made in the app from one found by the provider share
 * its handle for their first part, see spliceJourney) is loaded once. Also an answer that failed
 * (null) is not asked again in the same round. Pure logic, no Android.
 */
class RefreshRound<T : Any> {
    private val answers = HashMap<String, T?>()

    /** How many answers were really loaded in this round. */
    var loaded = 0
        private set

    /** The answer for [key]: the one of this round where it was asked already, else [load]ed now. */
    suspend fun get(key: String, load: suspend () -> T?): T? {
        if (answers.containsKey(key)) return answers[key]
        loaded++
        val answer = load()
        answers[key] = answer
        return answer
    }
}

/**
 * True when a journey last refreshed at [lastMillis] (null: never) may be refreshed again at
 * [nowMillis]: at least [minMillis] later. A clock that went back counts as due.
 */
fun refreshDue(lastMillis: Long?, nowMillis: Long, minMillis: Long): Boolean =
    lastMillis == null || nowMillis < lastMillis || nowMillis - lastMillis >= minMillis
