package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime

/*
 * rv104: the disruption notices of a ride stay put between refreshes. A journey is asked again
 * every few minutes (its live times, its stops on the way, a refresh of the search), and the
 * answer does not always carry the notices the first one had: another backend of the family
 * stands in (one that sends no remarks for this ride), a refresh of a Transitous journey reads
 * its rides from their trips (where MOTIS puts the alerts elsewhere than in the plan), or the
 * alert feed of an overlay has lapsed meanwhile. Taken as sent, a notice ("Kein Halt: ...")
 * came and went from one refresh to the next, and with it the hatching of the ride in the chart.
 *
 * Here a ride keeps the notices known for it that the fresh answer leaves out, unless
 *  - their validity has ended, or
 *  - the fresh answer came from the same backend and names notices of the ride itself (not
 *    only of its stops, such as a lift): that backend said what holds now, so a notice it no
 *    longer names is gone, or
 *  - the ride was cancelled then and runs now, or the other way round (rv104 review).
 * Notices are the same by their id, else by their words; from another backend also by the same
 * headline or start of the text (see [noticeAlreadySaid]).
 */

/**
 * The same ride whichever backend sent it: its line and its planned departure and arrival.
 * Run ids differ between backends (each tags its own), the planned times and the line do not.
 * Null for a walk or a ride without planned times.
 */
internal fun noticeRideKey(leg: Leg): String? {
    if (leg.walking) return null
    val departure = leg.plannedDeparture ?: return null
    val arrival = leg.plannedArrival ?: return null
    val line = leg.line?.trim()?.replace(Regex("\\s+"), " ")?.lowercase().orEmpty()
    return "$line|${departure.toInstant()}|${arrival.toInstant()}"
}

/** True while [warning] may still hold at [now]: no end, or an end still ahead. */
internal fun noticeStillValid(warning: Warning, now: OffsetDateTime): Boolean = warning.validUntil?.isBefore(now) != true

/** The backend a ride came from (by the tag of its run id); null without a run id. */
private fun noticeBackend(leg: Leg): Backend? = leg.tripId?.let { backendOfHandle(it) }

/** True when [a] and [b] are one notice: the same provider id, else the same words. */
internal fun sameNotice(a: Warning, b: Warning): Boolean =
    if (a.id != null && b.id != null) a.id == b.id else a.summary == b.summary && a.text == b.text && a.original == b.original

/** Letters and digits of [text], lower case, its start: the words of a notice however a backend spaces or marks them. */
private fun noticeWords(text: String): String = text.lowercase().filter { it.isLetterOrDigit() }.take(60)

/**
 * True when [fresh] already says what [old] says: the same notice (see [sameNotice]), or, from
 * another backend with an id of its own, the same headline or the same start of the text (as
 * newWarnings tells the notice of an overlay from one already there). Else a backend standing in
 * with its own ids showed the same notice twice, and a planned trip told it again as news.
 */
internal fun noticeAlreadySaid(fresh: Warning, old: Warning): Boolean {
    if (sameNotice(fresh, old)) return true
    val headline = noticeWords(old.summary)
    if (headline.length >= 8 && headline == noticeWords(fresh.summary)) return true
    val text = noticeWords(old.text)
    return text.length >= 20 && text == noticeWords(fresh.text)
}

/** The notices known for a ride, the backend that sent them and whether the ride was cancelled then. */
private class KnownRideNotices(val backend: Backend?, val warnings: List<Warning>, val cancelled: Boolean)

/**
 * [fresh] (journeys just loaded) where every ride takes the notices of the same ride in [known]
 * (the journeys shown until now) that it leaves out, as above. The same list, and the same
 * journeys, where nothing is kept.
 */
fun withKnownNotices(fresh: List<Journey>, known: List<Journey>, now: OffsetDateTime = OffsetDateTime.now()): List<Journey> {
    if (fresh.isEmpty() || known.isEmpty()) return fresh
    val notices = HashMap<String, KnownRideNotices>()
    for (journey in known) {
        for (leg in journey.legs) {
            if (leg.warnings.isEmpty()) continue
            val key = noticeRideKey(leg) ?: continue
            val before = notices[key]
            notices[key] = if (before == null) {
                KnownRideNotices(noticeBackend(leg), leg.warnings, leg.cancelled)
            } else {
                // The same ride in another journey shown: what it knows more joins (never twice).
                val more = leg.warnings.filter { warning -> before.warnings.none { sameNotice(it, warning) } }
                if (more.isEmpty()) before else KnownRideNotices(before.backend, before.warnings + more, before.cancelled)
            }
        }
    }
    if (notices.isEmpty()) return fresh
    var changed = false
    val result = fresh.map { journey ->
        withNotices(journey, notices, now).also { if (it !== journey) changed = true }
    }
    return if (changed) result else fresh
}

/** [fresh] with the notices of the same rides in [known] that it leaves out (see [withKnownNotices]). */
fun withKnownNotices(fresh: Journey, known: Journey?, now: OffsetDateTime = OffsetDateTime.now()): Journey =
    if (known == null) fresh else withKnownNotices(listOf(fresh), listOf(known), now).first()

/** The notices of [known] that [leg] (fresh) leaves out and that still hold (see above). */
private fun keptNotices(leg: Leg, known: KnownRideNotices, now: OffsetDateTime): List<Warning> {
    // A ride cancelled then and running now (or the other way round): what was said then
    // ("Fahrt fällt aus") is about another state of it, so nothing of it is kept.
    if (leg.cancelled != known.cancelled) return emptyList()
    val backend = noticeBackend(leg)
    val explicit = backend != null && backend == known.backend && leg.warnings.any { it.stop == null }
    if (explicit) return emptyList()
    return known.warnings.filter { old -> noticeStillValid(old, now) && leg.warnings.none { noticeAlreadySaid(it, old) } }
}

private fun withNotices(journey: Journey, notices: Map<String, KnownRideNotices>, now: OffsetDateTime): Journey {
    var changed = false
    val legs = journey.legs.map { leg ->
        if (leg.walking) return@map leg
        val known = noticeRideKey(leg)?.let { notices[it] } ?: return@map leg
        val kept = keptNotices(leg, known, now)
        if (kept.isEmpty()) {
            leg
        } else {
            changed = true
            leg.copy(warnings = leg.warnings + kept)
        }
    }
    return if (changed) journey.copy(legs = legs) else journey
}
