package io.github.jnbp.nextstop.data

/**
 * The countdown of the last minute in seconds, as the watch shows it ("in 45 s"): the seconds
 * left, rounded up, while [leftMillis] lies within the last minute; null before it, and from
 * the moment itself on ("now", or the minutes gone).
 */
fun lastMinuteSeconds(leftMillis: Long): Int? =
    if (leftMillis in 1 until LAST_MINUTE_MILLIS) ((leftMillis + 999L) / 1000L).toInt() else null

/**
 * What a countdown [leftMillis] before its moment shows in place of its minutes near it. Where
 * it shows [seconds] (the Live-Fahrt, as on the watch): the seconds left in the last minute
 * ([lastMinuteSeconds]). Elsewhere (departure boards, connections): [LAST_MINUTE_NOW], "now",
 * from the last minute before the moment to the end of the minute after it (where the minutes
 * of the page say 0 = "now" as well); null outside that.
 */
fun lastMinuteLabel(leftMillis: Long, seconds: Boolean): Int? = when {
    seconds -> lastMinuteSeconds(leftMillis)
    leftMillis > -LAST_MINUTE_MILLIS && leftMillis < LAST_MINUTE_MILLIS -> LAST_MINUTE_NOW
    else -> null
}

/**
 * When a countdown to [targetMillis] next changes its label at [nowMillis]: every whole second
 * within the last minute, else the moment the last minute begins; far ahead once the moment
 * is past (the minutes of the page move on by themselves). Without [seconds] ("now", see
 * [lastMinuteLabel]) it wakes only when the last minute begins and when "now" ends, never per second.
 */
fun lastMinuteWakeMillis(nowMillis: Long, targetMillis: Long, seconds: Boolean = true): Long {
    val left = targetMillis - nowMillis
    if (!seconds) {
        return when {
            left >= LAST_MINUTE_MILLIS -> targetMillis - LAST_MINUTE_MILLIS
            left > -LAST_MINUTE_MILLIS -> targetMillis + LAST_MINUTE_MILLIS
            else -> Long.MAX_VALUE
        }
    }
    return when {
        left <= 0L -> Long.MAX_VALUE
        left >= LAST_MINUTE_MILLIS -> targetMillis - LAST_MINUTE_MILLIS
        // The next whole second of the countdown (its label rounds up).
        else -> nowMillis + ((left - 1L) % 1000L) + 1L
    }
}

const val LAST_MINUTE_MILLIS = 60_000L

/** The [lastMinuteLabel] of a countdown that says "now" instead of seconds (never a count of seconds). */
const val LAST_MINUTE_NOW = 0
