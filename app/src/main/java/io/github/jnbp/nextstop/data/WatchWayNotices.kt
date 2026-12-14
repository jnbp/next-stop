package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime

/*
 * The disruptions on the user's own ways in short, for the watch's tile "Störungen" (r35stoer):
 * PhoneBridge.syncPlaces sends them as "wayNotices". Nothing is looked up for it: only what the
 * disruption watch and "My routes" found already (the stored status of the routes and
 * connections with the bell, the notices around the favourite and saved places and the belled
 * favourite stops), and only where that is fresh ([WATCH_WAY_NOTICES_MAX_AGE_MILLIS]). At most
 * [WATCH_WAY_NOTICES_MAX] short notices, a few KB. Plain Kotlin (WatchWayNoticesTest).
 */

/** One notice for the watch: the lines it is about ([line], empty for a station) with the kind of the first, its [title] and [body]. */
data class WatchWayNotice(val line: String, val product: String, val title: String, val body: String)

/** What was found on one of the user's ways (a route, a place): when it was looked at, and its notices. */
data class WayNoticeSource(val checkedMillis: Long, val notices: List<Disruption>)

/** The summary for the watch: the newest look at any of the ways ([checkedMillis]) and the [notices] on them. */
data class WatchWayNotices(val checkedMillis: Long, val notices: List<WatchWayNotice>)

/** At most this many notices go to the watch. */
const val WATCH_WAY_NOTICES_MAX = 5

/** A notice's text is cut to this many characters for the tile's detail page. */
const val WATCH_WAY_NOTICE_BODY_MAX = 400

/** What was looked at longer ago than this counts as not known (no "all is well" from old data). */
const val WATCH_WAY_NOTICES_MAX_AGE_MILLIS = 4 * 60 * 60_000L

// The lines named in front of a notice on the tile ("S41, S42").
private const val WATCH_WAY_NOTICE_LINES = 2

/**
 * The summary of [sources] at [nowMillis] ([now]): null when none of them was looked at within
 * [maxAgeMillis] (the watch then knows nothing, rather than "all is well"); else the notices of
 * the fresh ones in their order (the ways first, as the caller lists them), each once (see
 * [mergeDisruptions]), only those that hold at [now], at most [max].
 */
fun watchWayNotices(
    sources: List<WayNoticeSource>,
    nowMillis: Long,
    now: OffsetDateTime,
    maxAgeMillis: Long = WATCH_WAY_NOTICES_MAX_AGE_MILLIS,
    max: Int = WATCH_WAY_NOTICES_MAX,
): WatchWayNotices? {
    val fresh = sources.filter { nowMillis - it.checkedMillis <= maxAgeMillis }
    if (fresh.isEmpty()) return null
    val notices = mergeDisruptions(fresh.map { it.notices })
        .filter { holdsAt(it, now) }
        .mapNotNull { watchWayNotice(it) }
        .take(max.coerceAtLeast(0))
    return WatchWayNotices(fresh.maxOf { it.checkedMillis }, notices)
}

/** True when [item] holds at [now]: not over yet and already begun (where the provider says so). */
internal fun holdsAt(item: Disruption, now: OffsetDateTime): Boolean {
    val until = item.validUntil
    val from = item.validFrom
    return (until == null || !until.isBefore(now)) && (from == null || !from.isAfter(now))
}

/** [item] in short for the watch; null when it has no words at all. */
internal fun watchWayNotice(item: Disruption): WatchWayNotice? {
    val title = cutNotice(item.summary.trim().ifEmpty { item.text.trim() }, WATCH_NOTICE_TITLE_MAX)
    if (title.isEmpty()) return null
    val body = cutNotice(item.text.trim(), WATCH_WAY_NOTICE_BODY_MAX).takeIf { it != title }.orEmpty()
    val badges = item.badges.distinctBy { it.line }
    return WatchWayNotice(
        line = badges.take(WATCH_WAY_NOTICE_LINES).joinToString(", ") { it.line },
        product = badges.firstOrNull()?.product.orEmpty(),
        title = title,
        body = body,
    )
}
