package io.github.jnbp.nextstop.data

import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

/*
 * rv111: the words of the sheet "Why ~09:20?" (see EstimateWhySheet), built from an
 * EstimateBasis as keys of strings with their arguments, so the choice of words and every
 * number in them is a pure function (tested) and the strings stay in the resources (EN, DE).
 */

/** One string of the explanation; the sheet maps each to its resource (see whyStringRes). */
enum class WhyLine {
    // The explanation, one or two of these.
    Implausible, ImplausibleFromEstimate, ImplausibleTooSoon, AfterTimetableStop, StaySeated, StaySeatedNoLine, BeforeNextRide,
    WalkAfterRide, WalkAfterRideNoLine, WalkFromNow, Left, EndedBeforeNext, Overdue, OverdueNoLine,
    PositionNoRealtime, PositionLiveOff, PositionAheadOfLive, PositionDiverted, PositionFinal, PositionPlain,
    PositionPassed, PositionBetween, PositionAhead, PositionLeft, Generic, GenericLive,

    // The facts in the small row, joined by " · ".
    FactPlanned, FactReported, FactNoLive, FactNow, FactProviderDelay, FactKeptDelay, FactFix, FactFixNow,
    FactBehind, FactNextLeaves,

    // What would replace the estimate.
    UntilLive, UntilOwnVehicle, UntilPosition, UntilRideArrives, UntilDeparts,
}

/** One string [line] with its arguments [args], already formatted. */
data class WhyPart(val line: WhyLine, val args: List<String> = emptyList())

/** The sheet's words: [body] (1–3 sentences), [facts] (the small row), [until] (null where nothing will replace it). */
data class WhyExplanation(val body: List<WhyPart>, val facts: List<WhyPart>, val until: WhyPart?)

private val CLOCK: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

/** A clock time as the app shows it, in the offset it carries ("09:20"). */
internal fun whyClock(time: OffsetDateTime): String = time.format(CLOCK)

/** A delay in seconds as whole minutes with their sign, as the app shows delays ("+3′", "−1′" as "-1′", "+0′"). */
internal fun whyDelay(seconds: Long): String = "%+d′".format(Math.floorDiv(seconds + 30, 60L))

/** Whole minutes of [seconds], at least 1. */
internal fun whyMinutes(seconds: Long): Long = maxOf(1L, (seconds / 60.0).roundToLong())

/** A distance along the way: "350 m" (by 50 m), "1.2 km" ("1,2 km" in German) from 1 km on. */
internal fun whyDistance(meters: Int, locale: Locale): String = when {
    meters < 1000 -> "${maxOf(50, ((meters + 25) / 50) * 50)} m"
    else -> String.format(locale, "%.1f km", meters / 1000.0)
}

/** How long ago the fix of [atMillis] was at [nowMillis]: "20 s", "3 min"; null within 5 s (shown as "just now"). */
internal fun whyAge(atMillis: Long, nowMillis: Long): String? {
    val seconds = abs(nowMillis - atMillis) / 1000
    return when {
        seconds < 5 -> null
        seconds < 60 -> "${(seconds / 5) * 5} s"
        else -> "${seconds / 60} min"
    }
}

/**
 * The words that explain why a time is estimated, by its [basis] (null: not known, e.g. a kept
 * journey: general words, [live] those of the live trip), at [nowMillis] (the age of a fix).
 */
fun estimateExplanation(basis: EstimateBasis?, live: Boolean, nowMillis: Long, locale: Locale = Locale.getDefault()): WhyExplanation =
    when (basis) {
        null -> WhyExplanation(
            body = listOf(WhyPart(if (live) WhyLine.GenericLive else WhyLine.Generic)),
            facts = emptyList(),
            until = WhyPart(if (live) WhyLine.UntilPosition else WhyLine.UntilLive),
        )

        is EstimateBasis.Implausible -> WhyExplanation(
            body = listOf(
                if (basis.tooSoon) {
                    WhyPart(WhyLine.ImplausibleTooSoon, listOf(basis.fromStop, whyDelay(basis.keptDelaySeconds)))
                } else {
                    WhyPart(
                        if (basis.fromEstimated) WhyLine.ImplausibleFromEstimate else WhyLine.Implausible,
                        listOf(
                            basis.fromStop, whyDelay(basis.fromDelaySeconds), whyDelay(basis.providerDelaySeconds),
                            whyMinutes(basis.runSeconds).toString(), whyDelay(basis.keptDelaySeconds),
                        ),
                    )
                },
            ),
            facts = delayFacts(basis.planned, basis.providerDelaySeconds, basis.keptDelaySeconds, nowMillis),
            until = WhyPart(WhyLine.UntilLive),
        )

        is EstimateBasis.AfterTimetableStop -> WhyExplanation(
            body = listOf(WhyPart(WhyLine.AfterTimetableStop, listOf(basis.fromStop, whyMinutes(basis.runSeconds).toString()))),
            facts = delayFacts(basis.planned, basis.providerDelaySeconds, basis.keptDelaySeconds, nowMillis),
            until = WhyPart(WhyLine.UntilLive),
        )

        is EstimateBasis.StaySeated -> WhyExplanation(
            body = listOf(
                if (basis.line != null) {
                    WhyPart(WhyLine.StaySeated, listOf(basis.changeStop, basis.line))
                } else {
                    WhyPart(WhyLine.StaySeatedNoLine, listOf(basis.changeStop))
                },
            ),
            // The provider has no time of the own vehicle from the change on.
            facts = listOfNotNull(
                WhyPart(WhyLine.FactNoLive),
                basis.behindDeparture?.let { WhyPart(WhyLine.FactBehind, listOf(basis.changeStop, whyClock(it))) },
            ),
            until = WhyPart(WhyLine.UntilOwnVehicle),
        )

        is EstimateBasis.BeforeNextRide -> WhyExplanation(
            body = listOf(WhyPart(WhyLine.BeforeNextRide, listOf(basis.nextLine ?: "–", whyClock(basis.nextDeparture)))),
            facts = reportedFacts(null, basis.reported, basis.realtime, nowMillis) +
                WhyPart(WhyLine.FactNextLeaves, listOf(basis.nextLine ?: "–", whyClock(basis.nextDeparture))),
            until = WhyPart(WhyLine.UntilOwnVehicle),
        )

        is EstimateBasis.WalkAfterRide -> WhyExplanation(
            body = listOf(
                if (basis.line != null) WhyPart(WhyLine.WalkAfterRide, listOf(basis.line)) else WhyPart(WhyLine.WalkAfterRideNoLine),
            ),
            facts = emptyList(),
            until = WhyPart(WhyLine.UntilRideArrives),
        )

        EstimateBasis.WalkFromNow -> WhyExplanation(listOf(WhyPart(WhyLine.WalkFromNow)), emptyList(), WhyPart(WhyLine.UntilPosition))

        is EstimateBasis.Left -> WhyExplanation(
            body = listOf(WhyPart(WhyLine.Left)),
            facts = if (basis.ride) reportedFacts(basis.planned, basis.reported, basis.realtime, nowMillis) else emptyList(),
            until = null,
        )

        is EstimateBasis.EndedBeforeNext -> WhyExplanation(
            body = listOf(WhyPart(WhyLine.EndedBeforeNext, listOf(basis.nextLine ?: "–"))),
            facts = if (basis.ride) reportedFacts(basis.planned, basis.reported, basis.realtime, nowMillis) else emptyList(),
            until = null,
        )

        is EstimateBasis.Overdue -> WhyExplanation(
            body = listOf(
                if (basis.line != null) {
                    WhyPart(WhyLine.Overdue, listOf(basis.line, whyClock(basis.due)))
                } else {
                    WhyPart(WhyLine.OverdueNoLine, listOf(whyClock(basis.due)))
                },
            ),
            facts = reportedFacts(basis.planned, basis.due, basis.realtime, nowMillis),
            until = WhyPart(WhyLine.UntilDeparts),
        )

        is EstimateBasis.Position -> positionExplanation(basis, nowMillis, locale)
    }

/**
 * The compact row of what the provider says against the clock: "Plan 12:30 · operator reports
 * 12:40 · now 12:50" ("now" only once the reported time has passed and the clock shows a later
 * minute); without a live time of the
 * provider ([realtime] false or no [reported]) "no live time from the operator", the timetable's
 * time then being [planned] or, without one, [reported].
 */
internal fun reportedFacts(planned: OffsetDateTime?, reported: OffsetDateTime?, realtime: Boolean, nowMillis: Long): List<WhyPart> {
    val live = reported?.takeIf { realtime }
    val plan = planned ?: reported?.takeIf { !realtime }
    val now = live?.let { OffsetDateTime.ofInstant(Instant.ofEpochMilli(nowMillis), it.offset) }
    return listOfNotNull(
        plan?.let { WhyPart(WhyLine.FactPlanned, listOf(whyClock(it))) },
        if (live != null) WhyPart(WhyLine.FactReported, listOf(whyClock(live))) else WhyPart(WhyLine.FactNoLive),
        now?.takeIf { live!!.isBefore(it) && whyClock(live) != whyClock(it) }?.let { WhyPart(WhyLine.FactNow, listOf(whyClock(it))) },
    )
}

// "Plan 09:12 · operator reports 09:15 · estimated +8′"
private fun delayFacts(planned: OffsetDateTime?, provider: Long, kept: Long, nowMillis: Long): List<WhyPart> =
    if (planned != null) {
        reportedFacts(planned, planned.plusSeconds(provider), true, nowMillis) + WhyPart(WhyLine.FactKeptDelay, listOf(whyDelay(kept)))
    } else {
        listOf(WhyPart(WhyLine.FactProviderDelay, listOf(whyDelay(provider))), WhyPart(WhyLine.FactKeptDelay, listOf(whyDelay(kept))))
    }

private fun positionExplanation(basis: EstimateBasis.Position, nowMillis: Long, locale: Locale): WhyExplanation {
    val provider = basis.providerTime?.let { whyClock(it) }
    // The live time the provider reports has passed while the position has the traveller still on board.
    val passed = basis.realtime && basis.providerTime != null && basis.providerTime.toInstant().toEpochMilli() < nowMillis
    val why = when {
        basis.diverted || basis.reason == OwnEtaReason.Diverted -> WhyPart(WhyLine.PositionDiverted)
        basis.reason == OwnEtaReason.NoRealtime -> WhyPart(WhyLine.PositionNoRealtime)
        passed && provider != null -> WhyPart(WhyLine.PositionPassed, listOf(provider))
        basis.reason == OwnEtaReason.AheadOfLive -> WhyPart(WhyLine.PositionAheadOfLive)
        basis.reason == OwnEtaReason.Discarded && provider != null -> WhyPart(WhyLine.PositionLiveOff, listOf(provider))
        basis.reason == OwnEtaReason.Final -> WhyPart(WhyLine.PositionFinal)
        else -> WhyPart(WhyLine.PositionPlain)
    }
    val toGo = whyDistance(basis.metersToEnd, locale)
    val where = when {
        basis.behindStop != null && basis.aheadStop != null -> WhyPart(WhyLine.PositionBetween, listOf(basis.behindStop, basis.aheadStop, toGo))
        basis.aheadStop != null -> WhyPart(WhyLine.PositionAhead, listOf(basis.aheadStop, toGo))
        else -> WhyPart(WhyLine.PositionLeft, listOf(toGo))
    }
    val age = whyAge(basis.fixAtMillis, nowMillis)
    // Where and how far stand in the sentence above; the row: how old the location is, and what the provider says.
    val facts = listOf(if (age != null) WhyPart(WhyLine.FactFix, listOf(age)) else WhyPart(WhyLine.FactFixNow)) +
        reportedFacts(basis.planned, basis.providerTime, basis.realtime, nowMillis)
    return WhyExplanation(listOf(why, where), facts, WhyPart(WhyLine.UntilPosition))
}
