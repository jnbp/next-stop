package io.github.jnbp.nextstop.data

/*
 * rv110: how a clock time the app estimated is marked, the same in every view and in the
 * legend of the times (see TimesFooter): "~" right before the time ("~09:20"), set in italics
 * and in the colour of estimates by the views. The app estimates a time where the provider's
 * live time is missing or cannot be right (see plausible), and on a live trip from the phone's
 * position (see byRide).
 */

/** The mark in front of a clock time the app estimated. */
const val ESTIMATED_MARK = "~"

/** [clock] ("09:20") as an estimated time: "~09:20", the mark kept to the time. */
fun estimatedClockText(clock: String): String = ESTIMATED_MARK + clock

/**
 * Whether the page of [journey] can show a time the app estimated: an estimated arrival or an
 * estimated stop on the way, by the plausible times the page shows (see Leg.plausible).
 */
fun journeyShowsEstimates(journey: Journey): Boolean = journey.legs.any { leg ->
    val shown = if (leg.walking) leg else leg.plausible()
    shown.arrivalEstimated || shown.stopovers.any { it.estimated }
}

/**
 * [text] as it is read out: each mark right before a time ("~09:20") said as [about] ("ca.
 * 09:20"), as before the mark (#277), since a screen reader would say "tilde" or nothing.
 */
fun spokenEstimatedTimes(text: String, about: String): String =
    if (ESTIMATED_MARK !in text) text else text.replace(Regex(Regex.escape(ESTIMATED_MARK) + "(?=\\d)"), "$about ")
