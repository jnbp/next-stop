package io.github.jnbp.nextstop.ui

/*
 * The text of the chip in the status bar of a Live Update (Android 16 on): the number of the
 * step card, short enough for the chip. The platform shows the text only when all of it fits
 * the chip (at most 96 dp with the icon), so anything longer is left out and the chip falls
 * back to the time of the step.
 */

/** The longest text the chip of the status bar is given ("12:07", "5′", "jetzt"). */
const val STATUS_CHIP_MAX_CHARS = 7

/**
 * The chip text for a step [minutes] ahead: [now] under a minute, the minutes ([minutesText],
 * "5′") while near, the clock time ([clock]) from the hour on as [showsClock] says (#148b);
 * null once [arrived], or when the text would not fit the chip.
 */
fun statusChipText(
    arrived: Boolean,
    minutes: Long,
    now: String,
    minutesText: (Long) -> String,
    showsClock: (Long) -> Boolean,
    clock: () -> String,
): String? {
    if (arrived) return null
    val text = when {
        minutes < 1 -> now
        !showsClock(minutes) -> minutesText(minutes)
        else -> clock()
    }.trim()
    return text.takeIf { it.isNotEmpty() && it.length <= STATUS_CHIP_MAX_CHARS }
}

/**
 * Whether the Live Update carries the time of the step: until arrival, also when the chip has
 * no text of its own ([statusChipText] null), so the platform can count down to the step there.
 */
fun statusChipShowsWhen(arrived: Boolean): Boolean = !arrived
