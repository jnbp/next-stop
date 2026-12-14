package io.github.jnbp.nextstop.data

import java.time.Duration
import java.time.OffsetDateTime
import kotlin.math.abs

/*
 * Which arrival the live trip shows as its main time (variant A of the analysis
 * "live-eta-accuracy"): the provider's time (live, else the timetable), without "ca.", unless
 * there is a reason to trust the app's own estimate from the position more. The own estimate
 * itself stays what it was ([RideState.time]): the alight reminders and the wake-up alarm keep
 * using it, only what is shown changes (see [RideState.shown]).
 */

/** Why the app's own estimate is the main time of the ride on board. */
enum class OwnEtaReason {
    /** On a diversion (RideDiversion): every time is a guess. */
    Diverted,

    /** The ride has no live times, only the timetable. */
    NoRealtime,

    /** The vehicle runs ahead of its live times (#216): they lag behind. */
    AheadOfLive,

    /** The live times contradict the position and were set aside (or lie in the past already). */
    Discarded,

    /** The provider's prognosis was implausible and replaced by an estimate (see plausible). */
    Implausible,

    /** The last minutes before the arrival ([OWN_ETA_FINAL_SECONDS]): the position knows best there. */
    Final,
}

/** Within this many seconds of the own arrival, the own estimate is the main time (analysis: ~4 min). */
const val OWN_ETA_FINAL_SECONDS = 240L

/** The own estimate is shown beside the provider's time from this difference on (seconds). */
const val OWN_ETA_EXTRA_SECONDS = 120L

/** Within this many seconds (of the provider's time from now) the provider says "now". */
private const val SAME_TIME_SECONDS = 60L

/**
 * The reason why the own arrival [own] is the main time of the ride on board rather than the
 * provider's [provider] at [now], or null: the provider's time is the main time. Only where
 * there is a nameable reason (variant A). Whether it carries "ca." stays as before
 * ([RideState.estimated]: more than a minute from the provider's time, or estimated anyway),
 * so within a minute of each other the own time shows as the same time, as in rel030.
 */
fun ownEtaReason(
    own: OffsetDateTime,
    provider: OffsetDateTime,
    now: OffsetDateTime,
    realtime: Boolean,
    aheadOfLive: Boolean,
    realtimeDiscarded: Boolean,
    diverted: Boolean,
    providerEstimated: Boolean,
    liveLagSeconds: Long? = null,
): OwnEtaReason? {
    val ownLeft = Duration.between(now, own).seconds
    // The provider says "now" (or is past) while the position has minutes of way left.
    val saysNowTooEarly = Duration.between(now, provider).seconds < SAME_TIME_SECONDS && ownLeft >= OWN_ETA_EXTRA_SECONDS
    val lag = livePositionLag(own, provider, liveLagSeconds)
    return when {
        diverted -> OwnEtaReason.Diverted
        !realtime -> OwnEtaReason.NoRealtime
        aheadOfLive || lag < 0 -> OwnEtaReason.AheadOfLive
        realtimeDiscarded || saysNowTooEarly || lag > 0 -> OwnEtaReason.Discarded
        providerEstimated -> OwnEtaReason.Implausible
        ownLeft <= OWN_ETA_FINAL_SECONDS -> OwnEtaReason.Final
        else -> null
    }
}

/** From this lag (s) of the vehicle behind or ahead of its live times at its position, they do not hold (see [livePositionLag]). */
const val LIVE_LAG_SECONDS = 120L

/**
 * The sign of the lag [liveLagSeconds] of the vehicle behind (+1) or ahead of (-1) its live
 * times at its position, where it is [LIVE_LAG_SECONDS] or more and the own arrival [own] is off
 * the provider's [provider] by more than a minute the same way; else 0. Frozen live times (the
 * vehicle stuck, the prognosis not moving) and a vehicle ahead of them on a long ride (#216, where
 * PositionFix.aheadOfLive is not told) show here: the position says where the vehicle really is.
 */
fun livePositionLag(own: OffsetDateTime, provider: OffsetDateTime, liveLagSeconds: Long?): Int {
    val lag = liveLagSeconds ?: return 0
    if (abs(lag) < LIVE_LAG_SECONDS) return 0
    val off = Duration.between(provider, own).seconds
    return when {
        lag > 0 && off > SAME_TIME_SECONDS -> 1
        lag < 0 && off < -SAME_TIME_SECONDS -> -1
        else -> 0
    }
}

/** What the small extra line under the arrival on the phone's live trip says (see [etaExtra]). */
enum class EtaExtraKind {
    /** "laut GPS ca. 17:06": the provider's time is the main one, the position says otherwise. */
    ByGps,

    /** "Fahrplan 17:02": the own estimate is the main one, as the ride has no live times. */
    Timetable,

    /** "Echtzeit 17:12 hängt hinterher" (#216). */
    LiveLags,

    /** "Echtzeit 17:12 passt nicht zur Position". */
    LiveOff,

    /** "Umleitung – Zeit unsicher" (no time). */
    Diversion,

    /** "Echtzeit 17:12": the last minutes, the live time still differs. */
    Live,
}

/** The extra line: its [kind] and the time it names (null for [EtaExtraKind.Diversion]). */
data class EtaExtra(val kind: EtaExtraKind, val time: OffsetDateTime?)

/**
 * The extra line of the arrival of the ride on board in [state] (see [RideState.shown]): with
 * the provider's time as the main one, the own estimate where it differs by
 * [OWN_ETA_EXTRA_SECONDS] or more; with the own estimate as the main one, its reason with the
 * provider's time. Null where there is nothing to say, and off board or without a position.
 */
fun etaExtra(state: RideState): EtaExtra? {
    if (state.stage != RideStage.OnBoard || !state.byPosition) return null
    val own = state.time ?: return null
    val provider = state.providerTime ?: return null
    val differs = abs(Duration.between(provider, own).seconds) >= OWN_ETA_EXTRA_SECONDS
    return when (state.ownReason) {
        null -> if (differs) EtaExtra(EtaExtraKind.ByGps, own) else null
        OwnEtaReason.Diverted -> EtaExtra(EtaExtraKind.Diversion, null)
        OwnEtaReason.NoRealtime -> if (differs) EtaExtra(EtaExtraKind.Timetable, provider) else null
        OwnEtaReason.AheadOfLive -> EtaExtra(EtaExtraKind.LiveLags, provider)
        OwnEtaReason.Discarded -> EtaExtra(EtaExtraKind.LiveOff, provider)
        // The provider's own time is not known any more there (plausible replaced it).
        OwnEtaReason.Implausible -> null
        OwnEtaReason.Final -> if (differs) EtaExtra(EtaExtraKind.Live, provider) else null
    }
}

/**
 * "Anschluss neu berechnen (ab ca. 17:06 laut GPS)": the own arrival of the ride on board in
 * [state] at its end, from which a new search for the way on starts, or null where none is
 * offered. Offered on board by position before a change ([changeAfter]: another ride follows
 * the ride on board) when the own estimate arrives [OWN_ETA_EXTRA_SECONDS] or more after the
 * shown time (see [RideState.shown]), or when by the own estimate the change no longer works
 * ([changeWorksByOwn]) while by the shown time it does ([changeWorksByProvider]); never where
 * it is broken by the shown time already (the rescue, #98).
 */
fun gpsReplanFrom(state: RideState, changeAfter: Boolean, changeWorksByOwn: Boolean, changeWorksByProvider: Boolean): OffsetDateTime? {
    if (!changeAfter || state.stage != RideStage.OnBoard || !state.byPosition) return null
    // Broken by the shown time already: the rescue's matter (#98), not this offer.
    if (!changeWorksByProvider) return null
    val own = state.time ?: return null
    // Later than shown: where the own estimate is the main time already, the change card, the
    // rescue and the ways offered go by it, nothing to recalculate.
    val shown = state.shown().time ?: return null
    val later = Duration.between(shown, own).seconds >= OWN_ETA_EXTRA_SECONDS
    val atRisk = !changeWorksByOwn
    return if (later || atRisk) own else null
}

/** The automatic check of the way on asks again at one change no sooner than this (ms). */
const val GPS_REPLAN_CHECK_GAP_MILLIS = 120_000L

/**
 * When the automatic check of the way on from the own arrival ("Anschluss automatisch nach
 * GPS-Ankunft prüfen") runs at a change: once as the offer of [gpsReplanFrom] appears, and
 * again only where the own arrival moved on by another [OWN_ETA_EXTRA_SECONDS] and
 * [GPS_REPLAN_CHECK_GAP_MILLIS] have passed: never a loop. Keyed by journey and change; only
 * fed during an active live trip (the battery rule). Nothing is switched by it.
 */
class GpsReplanGate {
    private class Done(val atMillis: Long, val from: OffsetDateTime)

    private val done = HashMap<String, Done>()

    /** True when a check at [key] for the own arrival [from] is due at [nowMillis]; it counts as made then. */
    @Synchronized
    fun take(key: String, from: OffsetDateTime, nowMillis: Long): Boolean {
        val last = done[key]
        if (last != null) {
            if (nowMillis - last.atMillis < GPS_REPLAN_CHECK_GAP_MILLIS) return false
            if (Duration.between(last.from, from).seconds < OWN_ETA_EXTRA_SECONDS) return false
        }
        done[key] = Done(nowMillis, from)
        return true
    }

    @Synchronized
    fun clear() = done.clear()
}
