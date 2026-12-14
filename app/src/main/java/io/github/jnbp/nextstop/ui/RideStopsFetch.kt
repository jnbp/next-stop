package io.github.jnbp.nextstop.ui

import androidx.compose.runtime.mutableStateMapOf
import io.github.jnbp.nextstop.data.Journey

/**
 * r64: the requests for the stops of the rides of a journey (the search leaves them out), by
 * [rideStopsKey], for the time the app runs. The detail asks when it opens (see stopsFetchDue)
 * and shows from this whether the stops between are still on their way or not available (see
 * unknownStopsNote). Read in composition, so a row turns as the answer comes.
 */
object RideStopsFetch {
    private val records = mutableStateMapOf<String, StopsFetch>()

    /** The last request for the rides of [journey], or null. */
    fun of(journey: Journey): StopsFetch? = records[rideStopsKey(journey.legs)]

    /** True when the detail of [journey] asks for its stops now. */
    fun due(journey: Journey, now: Long = System.currentTimeMillis()): Boolean = stopsFetchDue(of(journey), now)

    /** A request for the stops of [journey] has started. */
    fun pending(journey: Journey) = mark(journey, StopsFetch(StopsFetchState.Pending, System.currentTimeMillis()))

    /** The request for [journey] has failed (or there is nothing to ask with). */
    fun failed(journey: Journey) = mark(journey, StopsFetch(StopsFetchState.Failed, System.currentTimeMillis()))

    /** The request for [journey] was answered with [fresh]: complete when every ride came with its stops. */
    fun answered(journey: Journey, fresh: Journey) {
        val now = System.currentTimeMillis()
        memory.keep(fresh.legs, now)
        mark(journey, StopsFetch(StopsFetchState.Answered, now, complete = !rideStopsMissing(fresh.legs)))
    }

    /** rv64: [journey] with the stops of its rides answered in the last minutes, or null (see RideStopsMemory). */
    fun remembered(journey: Journey): Journey? = memory.filled(journey, System.currentTimeMillis())

    private val memory = RideStopsMemory()

    private fun mark(journey: Journey, fetch: StopsFetch) {
        if (records.size >= MAX_KEPT) records.clear()
        records[rideStopsKey(journey.legs)] = fetch
    }

    private const val MAX_KEPT = 200
}
