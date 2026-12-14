package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.Tightness
import io.github.jnbp.nextstop.data.TransferComfort
import io.github.jnbp.nextstop.data.journeyReachable

/**
 * The word a column of the connections chart shows with its total time: the category of the
 * journey ("Relaxed", "Normal", "Knapp", "Sprint") where every connection is shown with its
 * category, else only a warning where its tightest change is risky (a normal change needs no
 * mark, its category would call it "normal" too). A cancelled journey shows none; one with a
 * change missed by the live times (see journeyReachable) shows "zu spät" in place of its
 * category (r43: it showed "Sprint" with the planned arrival of the change it misses).
 */
internal sealed interface ChartLevelWord {
    data class Level(val level: TransferComfort) : ChartLevelWord
    data class Warning(val tightness: Tightness) : ChartLevelWord
    data object Missed : ChartLevelWord
    /** rv134: a column shown only if you hurry (see hurryPace): "jetzt los" (Knapp) or "hopp hopp" (Sprint). */
    data class Hurry(val pace: TransferComfort) : ChartLevelWord
}

/**
 * rv134: the word of a column to hurry for ([hurry], see JourneySelection.hurry) in place of the
 * word of its level; a cancelled or missed one keeps its own (they show no hurry anyway).
 */
internal fun chartWordWithHurry(word: ChartLevelWord?, hurry: TransferComfort?, cancelled: Boolean, missed: Boolean): ChartLevelWord? =
    if (hurry == null || cancelled || missed) word else ChartLevelWord.Hurry(hurry)

/**
 * The word of a column (see ChartLevelWord) for its [level], its [tightest] change and whether it
 * is [cancelled] or [missed]. rv130: without the levels as a choice ([levelsShown] false, see
 * LocalLevelsShown) no column names its category; only the warnings stay.
 */
internal fun chartLevelWord(level: TransferComfort?, tightest: Tightness?, cancelled: Boolean, missed: Boolean = false, levelsShown: Boolean = true): ChartLevelWord? = when {
    cancelled -> null
    missed -> ChartLevelWord.Missed
    level != null && levelsShown -> ChartLevelWord.Level(level)
    tightest == Tightness.Risky || tightest == Tightness.VeryRisky -> ChartLevelWord.Warning(tightest)
    else -> null
}

/**
 * True when [journey] is shown although a change of it is missed by the live times (see
 * journeyReachable) and it is not cancelled: greyed with "zu spät", in the chart and in the
 * list alike (r43 review: the list showed it as any other).
 */
internal fun journeyMissed(journey: Journey): Boolean = !journey.cancelled && !journeyReachable(journey)

/**
 * The level whose name the note over the chart and the list names (see JourneySelection.tighterShown):
 * null where the chosen level shows its own journeys or nothing is shown.
 */
internal fun tighterShownNote(selection: JourneySelection): TransferComfort? =
    selection.tighterShown?.takeIf { !selection.shown.isNullOrEmpty() }

/**
 * Whether a column below the chart keeps the line of its level word empty when it has none
 * (rv98 review): the notes under the word ("sonst 20:42", "entspannt: schon 14:31") stand in one
 * row across the columns then. A cancelled column has none of them and keeps its room for its tag.
 */
internal fun keepsLevelWordLine(word: ChartLevelWord?, cancelled: Boolean): Boolean = word == null && !cancelled
