package io.github.jnbp.nextstop.wear.data

/*
 * #148b: the watch shows the countdown of a step as the phone does (heroShowsClock there): from
 * an hour on the clock time ("an 15:17" / "um 15:17"), below it the minutes ("45′"), with a
 * minute of hysteresis so it does not flip while the live times move by a minute.
 */

/** From this many minutes ahead the countdown shows the clock time. */
const val WATCH_CLOCK_FROM_MINUTES = 60L

/** The minutes until a time [leftMillis] ahead: the full minutes left, as the phone counts them (see [minutesUntil]). */
fun watchMinutesLeft(leftMillis: Long): Long = (leftMillis / 60_000).coerceAtLeast(0)

/**
 * Whether the countdown shows the clock time with [leftMillis] to go, [showingClock] what it
 * shows now: from [WATCH_CLOCK_FROM_MINUTES] on; once shown, down to one minute less.
 */
fun watchShowsClock(leftMillis: Long, showingClock: Boolean = false): Boolean =
    watchMinutesLeft(leftMillis) >= if (showingClock) WATCH_CLOCK_FROM_MINUTES - 1 else WATCH_CLOCK_FROM_MINUTES

/**
 * r38wlist: the minutes a countdown to [time] shows at [now] (0 = now), or null from
 * [WATCH_CLOCK_FROM_MINUTES] on, where the clock time stands instead ("820'" in a disc read as
 * nothing). The one rule for every countdown of the watch: discs, rows, tiles, complications.
 */
fun watchCountdownMinutes(time: Long, now: Long): Long? =
    watchMinutesLeft(time - now).takeIf { it < WATCH_CLOCK_FROM_MINUTES }

/**
 * The text of a countdown to [time] at [now] by [watchCountdownMinutes]: [nowText] in the last
 * minute, [clockText] of the time from an hour on, else [minutesText] of the minutes.
 */
fun watchCountdownText(time: Long, now: Long, nowText: String, clockText: (Long) -> String, minutesText: (Long) -> String): String {
    val minutes = watchCountdownMinutes(time, now) ?: return clockText(time)
    return if (minutes <= 0L) nowText else minutesText(minutes)
}
