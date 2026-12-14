package io.github.jnbp.nextstop.wear.complication

/*
 * What a short slot or a ring (SHORT_TEXT, RANGED_VALUE) shows in each state of a complication
 * (r48tile): a title (the line, or a short word) above a value. A bare clock time looked like a
 * second clock on the face, so none of the states shows one: a countdown is minutes ("4′",
 * "0′", "2h", see slotCountdownLabel), and the one clock time left (an appointment without a
 * way to it) always keeps its word. Kept free of Android classes (SlotFacesTest).
 */

/** The placeholder of the countdown in a text of a slide. */
const val COUNTDOWN = "^1"

/** The text of a slot that has nothing to say beside its icon. */
const val SLOT_DASH = "–"

/** The [title] and the [text] of a short slot or a ring; with [titleFirst] the title wins over an icon (see textSlotExtras). */
data class SlotText(val title: String?, val text: String, val titleFirst: Boolean = false)

/** A departure (nearby, favourite, automatic): the [line] above the minutes. */
fun departureSlot(line: String): SlotText = SlotText(shortLabel(line).ifEmpty { null }, COUNTDOWN)

/** A way ("Heim", "Arbeit", a usual destination, or the lines of the connection home): [label] above the minutes. */
fun waySlot(label: String): SlotText = SlotText(shortLabel(label).ifEmpty { null }, COUNTDOWN)

/** The running trip: the minutes of its step, under the [line] in the automatic complication ([auto]); else beside the icon. */
fun tripSlot(auto: Boolean, line: String?): SlotText =
    SlotText(line?.takeIf { auto }?.let { shortLabel(it) }?.ifEmpty { null }, COUNTDOWN)

/** An appointment with a way to it: [word] ("los") above the minutes until it is time to leave. */
fun leaveSlot(word: String): SlotText = SlotText(shortLabel(word), COUNTDOWN)

/** An appointment without a way: its [start] as a clock time, always under [word] ("Termin"). */
fun appointmentSlot(word: String, start: String): SlotText = SlotText(shortLabel(word), start, titleFirst = true)

/**
 * A state without a time (no departures, no position, nothing chosen, times run out):
 * [shortText] (a compact stop name) beside the icon, the icon alone for "" ([hasIcon]), else a dash.
 */
fun messageSlot(shortText: String?, hasIcon: Boolean): SlotText =
    SlotText(null, shortText?.takeIf { it.isNotEmpty() || hasIcon } ?: SLOT_DASH)

/** What the face gets for a slot: the title or the icon (never both), and the text. */
data class SlotShown<I>(val title: String?, val text: String, val icon: I?)

/**
 * [slot] as the face gets it: its countdown replaced by [countdown] (see slotCountdownLabel),
 * and the slide's [icon] or its title by textSlotExtras.
 */
fun <I> slotShown(slot: SlotText, countdown: String, icon: I?, appIcon: I): SlotShown<I> {
    val (shownIcon, shownTitle) = textSlotExtras(icon, slot.title, appIcon, slot.titleFirst)
    return SlotShown(shownTitle, slot.text.replace(COUNTDOWN, countdown), shownIcon)
}

/** True when [text] reads as a clock time ("17:59"). */
fun isClockText(text: String): Boolean = CLOCK_TEXT.matches(text.trim())

private val CLOCK_TEXT = Regex("\\d{1,2}[:.]\\d{2}")
