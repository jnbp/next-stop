package io.github.jnbp.nextstop.data

import java.time.Duration
import java.time.OffsetDateTime

/*
 * The "relaxed buffer" of a fixed transfer level: with a level chosen, the more relaxed journeys
 * shown beside those of the level itself are only worth a look while they get there not much
 * later than the best journey of that level. A conservative post-filter of the shown list (see
 * journeySelection); the searches themselves stay as they are.
 */

/** The minutes a more relaxed journey may arrive after the best one of the chosen level, by default. */
const val RELAXED_BUFFER_DEFAULT_MINUTES = 10

/** The most minutes the setting takes (typed in); 0 is off (every more relaxed journey shows). */
const val RELAXED_BUFFER_MAX_MINUTES = 60

/** The end of the slider of the setting; more can be typed in, up to [RELAXED_BUFFER_MAX_MINUTES]. */
const val RELAXED_BUFFER_SLIDER_MAX = 30

/**
 * The journey of the chosen level that makes a more relaxed one go (see selectionPass) may leave
 * up to this many minutes before it: one the traveller can still take instead of it.
 */
const val RELAXED_BUFFER_EARLIER_MINUTES = 5L

/** [minutes] as the setting takes them: any whole minute from 0 (off) to [RELAXED_BUFFER_MAX_MINUTES]. */
fun relaxedBufferOf(minutes: Int): Int = minutes.coerceIn(0, RELAXED_BUFFER_MAX_MINUTES)

/** True when the setting offers to go back to [RELAXED_BUFFER_DEFAULT_MINUTES]: [minutes] (as stored) differ. */
fun relaxedBufferResetShown(minutes: Int): Boolean = relaxedBufferOf(minutes) != RELAXED_BUFFER_DEFAULT_MINUTES

/**
 * True when a more relaxed journey arriving [lateByMinutes] after the best one of the chosen
 * level still shows with a buffer of [bufferMinutes] (as [withinRelaxedBuffer] decides: 0 is off,
 * the end itself still counts). For the example of the setting.
 */
fun relaxedShown(lateByMinutes: Int, bufferMinutes: Int): Boolean = bufferMinutes <= 0 || lateByMinutes <= bufferMinutes

/**
 * [journeys] without the more relaxed ones that arrive too late: of the journeys whose level
 * ([levelOf], by default [journeyComfort]) is more relaxed than [chosen], those arriving more
 * than [bufferMinutes] after the earliest arrival of a journey at [chosen] itself go; of those
 * at [chosen] only one that leaves no earlier than the relaxed one counts (r47: one the
 * traveller can take instead; it was one still under way, see below). Journeys
 * at [chosen] or tighter always stay; so does everything when [bufferMinutes] is 0 or less (off),
 * when [chosen] is the most relaxed level, or when no journey is at [chosen] (then all the
 * relaxed ones show). Kept in any case, as in withoutClearlyWorse: journeys whose id is in
 * [keep] (the open or followed one), those the user swapped ([Journey.userSwap]) and those that
 * carry a kept identity ([Journey.keptId]), and direct journeys ([direct]: no change, staying on
 * board included), which never go. Journeys that cannot be done (cancelled, a missed change: see
 * journeyReachable) do not count as the best one.
 * With [now], a journey of [chosen] that has left already (before [now]) counts as the best one
 * for none: it cannot be taken any more (r42: the page of earlier journeys loaded up front
 * brought a Sprint journey gone before the search, and seconds after the opening every relaxed
 * one beside the knapp journey still to come went).
 * The order is kept; [journeys] itself where nothing goes.
 */
fun withinRelaxedBuffer(
    journeys: List<Journey>,
    chosen: TransferComfort,
    bufferMinutes: Int,
    keep: Set<String> = emptySet(),
    levelOf: (Journey) -> TransferComfort = ::journeyComfort,
    direct: (Journey) -> Boolean = { journeyChangesOf(it).isEmpty() },
    now: OffsetDateTime? = null,
): List<Journey> {
    if (bufferMinutes <= 0 || chosen.ordinal == 0 || journeys.size < 2) return journeys
    val levels = journeys.map(levelOf)
    // The journeys at [chosen] by departure, and from each on the earliest arrival of those
    // leaving then or later. The best one for a journey is the earliest arrival of a journey of
    // the level the traveller can take instead: one that leaves no earlier (within the
    // OUTRUN_LEAVE_SLACK_SECONDS of the chart's minute). r47: it was the earliest one still under
    // way when the journey leaves, so a Sprint journey that left 20 minutes before a knapp one
    // hid it, and with the few Sprint journeys a search has (see newExtras) an hour of the chart
    // went empty. Hours of pages leafed through still do not hide the afternoon behind the best
    // journey of the morning (r40).
    val atLevel = journeys.indices
        .filter { levels[it] == chosen && journeyReachable(journeys[it]) }
        .filter { now == null || !journeys[it].departure.isBefore(now) }
        .sortedBy { journeys[it].departure.toEpochSecond() }
    if (atLevel.isEmpty()) return journeys
    val departures = LongArray(atLevel.size) { journeys[atLevel[it]].departure.toEpochSecond() }
    val bestFrom = LongArray(atLevel.size)
    for (at in atLevel.indices.reversed()) {
        val arrives = journeys[atLevel[at]].arrival.toEpochSecond()
        bestFrom[at] = if (at == atLevel.lastIndex) arrives else minOf(arrives, bestFrom[at + 1])
    }
    val buffer = bufferMinutes * 60L
    fun tooLate(journey: Journey): Boolean {
        val from = journey.departure.toEpochSecond() - OUTRUN_LEAVE_SLACK_SECONDS
        var low = 0
        var high = departures.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (departures[mid] < from) low = mid + 1 else high = mid
        }
        if (low >= departures.size) return false
        return journey.arrival.toEpochSecond() > bestFrom[low] + buffer
    }
    val kept = journeys.filterIndexed { index, journey ->
        levels[index].ordinal >= chosen.ordinal ||
            journey.userSwap || journey.keptId != null || journey.id in keep ||
            journey.legs.isEmpty() || !tooLate(journey) || direct(journey)
    }
    return if (kept.size == journeys.size) journeys else kept
}
