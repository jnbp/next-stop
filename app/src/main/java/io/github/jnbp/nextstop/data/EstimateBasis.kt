package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime

/*
 * rv111: why a time is the app's estimate ("~09:20", see EstimatedTimes.kt). Each place that
 * estimates a time puts the facts it went by beside the flag it sets ([Stopover.basis] beside
 * [Stopover.estimated], [Leg.arrivalBasis] beside [Leg.arrivalEstimated]), so a tap on the time
 * can say why (see estimateExplanation and EstimateWhySheet). The facts are derived like the
 * time itself: the same data gives the same basis, so equality and the ids of journeys (which
 * go by planned times) stay as they were. Not saved with a kept journey: a time estimated
 * before it was saved has no basis and is explained in general words.
 *
 * Positions stay on the device and are never part of a basis: only stop names, distances
 * along the way and the time of the fix.
 */
sealed interface EstimateBasis {
    /**
     * The provider's prognosis was implausible (see plausibleStops): at [fromStop] the ride was
     * [fromDelaySeconds] late, here the provider says only [providerDelaySeconds] after
     * [runSeconds] of timetable, more than a vehicle can make up; the app keeps [keptDelaySeconds].
     * [tooSoon]: not too fast as such, but reached less than half a minute after the estimated
     * stop before. [planned] is the timetable time here, where known. [fromEstimated]: the delay at
     * [fromStop] is itself the app's estimate there, not the provider's.
     */
    data class Implausible(
        val fromStop: String,
        val fromDelaySeconds: Long,
        val providerDelaySeconds: Long,
        val keptDelaySeconds: Long,
        val runSeconds: Long,
        val planned: OffsetDateTime?,
        val tooSoon: Boolean = false,
        val fromEstimated: Boolean = false,
    ) : EstimateBasis

    /**
     * The first live time right after a stop with only timetable times ([fromStop]) would be
     * reached sooner than the [runSeconds] of the run there allow (see plausibleStops); the app
     * keeps [keptDelaySeconds] where the provider says [providerDelaySeconds].
     */
    data class AfterTimetableStop(
        val fromStop: String,
        val runSeconds: Long,
        val providerDelaySeconds: Long,
        val keptDelaySeconds: Long,
        val planned: OffsetDateTime?,
    ) : EstimateBasis

    /**
     * Staying seated at [changeStop] instead of changing into the next vehicle of [line] (see
     * staySeated): from there the times are those of that vehicle behind, which leaves
     * [changeStop] at [behindDeparture].
     */
    data class StaySeated(val line: String?, val changeStop: String, val behindDeparture: OffsetDateTime?) : EstimateBasis

    /**
     * A ride joined by staying seated whose arrival later times pushed past the departure of the
     * next ride [nextLine] at [nextDeparture]: capped there (see withSeatingInBounds). [reported]
     * is the arrival those times gave, live where [realtime].
     */
    data class BeforeNextRide(
        val nextLine: String?,
        val nextDeparture: OffsetDateTime,
        val reported: OffsetDateTime? = null,
        val realtime: Boolean = true,
    ) : EstimateBasis

    /** A walk that starts when the ride [line] arrives, an arrival the app estimated. */
    data class WalkAfterRide(val line: String?) : EstimateBasis

    /** Live trip: on foot now, the walk counted from now. */
    data object WalkFromNow : EstimateBasis

    /**
     * Live trip, on board by the phone's position (see rideState): the fix of [fixAtMillis],
     * the stop just passed [behindStop] and the next one [aheadStop] (null where unknown),
     * [metersToEnd] along the way to the stop to get off; [providerTime] the time the provider
     * reports (live where [realtime], else the timetable), [planned] the timetable's, [reason]
     * why the own estimate is the main time (null: it is more than a minute off the provider's),
     * [diverted] on a diversion.
     */
    data class Position(
        val fixAtMillis: Long,
        val behindStop: String?,
        val aheadStop: String?,
        val metersToEnd: Int,
        val providerTime: OffsetDateTime?,
        val realtime: Boolean,
        val reason: OwnEtaReason?,
        val diverted: Boolean = false,
        val planned: OffsetDateTime? = null,
    ) : EstimateBasis

    /**
     * Live trip: the ride (or walk) was left by position, so it ended by now whatever its live
     * time says: [reported] that time (live where [realtime]), [planned] the timetable's; [ride] false for a walk.
     */
    data class Left(
        val reported: OffsetDateTime? = null,
        val planned: OffsetDateTime? = null,
        val realtime: Boolean = false,
        val ride: Boolean = true,
    ) : EstimateBasis

    /** Live trip: on board the later ride [nextLine] already, so this part ended before it left (the rest as [Left]). */
    data class EndedBeforeNext(
        val nextLine: String?,
        val reported: OffsetDateTime? = null,
        val planned: OffsetDateTime? = null,
        val realtime: Boolean = false,
        val ride: Boolean = true,
    ) : EstimateBasis

    /**
     * Live trip: the ride [line] was due at [due] (live where [realtime], [planned] the
     * timetable's) and has not left with the traveller: expected any moment.
     */
    data class Overdue(val line: String?, val due: OffsetDateTime, val planned: OffsetDateTime? = null, val realtime: Boolean = false) : EstimateBasis
}
