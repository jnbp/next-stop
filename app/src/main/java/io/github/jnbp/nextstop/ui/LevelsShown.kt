package io.github.jnbp.nextstop.ui

import androidx.compose.runtime.compositionLocalOf

/*
 * rv130 (owner, Pixel 6 Pro): with "Umstiegszeiten wählen" off (AppPrefs.transferChoice) nobody
 * picks a transfer level, so the app does not speak in levels either: no "Relaxed" word over the
 * columns, on the cards of the list or in Plan B, no "Relaxed: los um 14:26" earlier start under
 * a column, in the list or in the details, and the changes of the live trip say only their
 * minutes ("8′ zum Umsteigen"). What warns stays: "zu spät", and "Knapp"/"Sprint" over a column
 * whose change is risky (see chartLevelWord). Notifications name no level at all.
 */

/** True while the transfer levels are a choice of the user (AppPrefs.transferChoice); true unless provided. */
val LocalLevelsShown = compositionLocalOf { true }

/**
 * This view without the hints that name a level: the earlier starts ("Relaxed: los um 14:26")
 * and the room the chart keeps for them, when [levelsShown] is false; itself otherwise. The
 * "sonst 20:42" of a missed change stays: it says when one arrives, not how relaxed.
 */
fun JourneyMissView.forLevels(levelsShown: Boolean): JourneyMissView =
    if (levelsShown || (earlierStarts.isEmpty() && !earlierStartRoom)) {
        this
    } else if (tails.isEmpty() && fallbacks.isEmpty() && notes.isEmpty() && foldLegs.isEmpty() && hurry.isEmpty()) {
        JourneyMissView.EMPTY
    } else {
        // rv134: the columns to hurry for stay marked (their words name no level then, see hurryWordRes).
        JourneyMissView(tails, fallbacks, notes, foldLegs, hurry = hurry)
    }

/** The view of rule 3 of this selection for the setting of the levels (see forLevels). */
fun JourneySelection.missViewFor(levelsShown: Boolean): JourneyMissView = missView.forLevels(levelsShown)

/**
 * rv130 review: whether a level word of [level] is shown: always while the levels are a choice
 * ([levelsShown]); without the choice only the warnings, "Knapp" and "Sprint", as over the
 * columns of the chart (see chartLevelWord): in Plan B, on the changes of the live trip, and
 * in what a screen reader says of them.
 */
fun levelWordShown(level: io.github.jnbp.nextstop.data.TransferComfort, levelsShown: Boolean): Boolean =
    levelsShown || level == io.github.jnbp.nextstop.data.TransferComfort.Risky || level == io.github.jnbp.nextstop.data.TransferComfort.VeryRisky
