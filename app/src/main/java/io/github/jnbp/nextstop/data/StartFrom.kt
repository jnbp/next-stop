package io.github.jnbp.nextstop.data

/**
 * What the field "Von" holds when the app starts (setting "Start „Von“ beim App-Start"): the
 * nearest stop (as always), nothing, or the current location.
 */
enum class StartFrom { NearestStop, Empty, CurrentLocation }

/** The stored name of a [StartFrom] read back; the nearest stop for anything unknown. */
fun startFromOf(name: String?): StartFrom = StartFrom.entries.firstOrNull { it.name == name } ?: StartFrom.NearestStop

/** What "Von" shows now: the user's own start, the nearest stop, nothing, or the current location. */
enum class StartFromNow { Chosen, NearestStop, Empty, CurrentLocation }

/**
 * What "Von" shows in this run of the app with the setting [setting]: once the user has
 * [chosen] a start (picked one, or a stop by hand) that one; else as set, where the current
 * location needs a real position ([positionKnown], not the fallback point) and until then the
 * nearest stop stands in, as before the setting.
 */
fun startFromNow(setting: StartFrom, chosen: Boolean, positionKnown: Boolean): StartFromNow = when {
    chosen -> StartFromNow.Chosen
    setting == StartFrom.Empty -> StartFromNow.Empty
    setting == StartFrom.CurrentLocation && positionKnown -> StartFromNow.CurrentLocation
    else -> StartFromNow.NearestStop
}

/**
 * What happens to a start the user fixed (a place or stop in "Von") when the app is opened
 * again (setting "Startort beim Öffnen"): [Smart] returns to the own position after a while
 * away or a walk elsewhere (see [resetStartOnOpen]), [AlwaysOwn] returns every time, [KeepLast]
 * keeps it as before.
 */
enum class StartOnOpen { Smart, AlwaysOwn, KeepLast }

/** The stored name of a [StartOnOpen] read back; [StartOnOpen.Smart] for anything unknown. */
fun startOnOpenOf(name: String?): StartOnOpen = StartOnOpen.entries.firstOrNull { it.name == name } ?: StartOnOpen.Smart

/** "Klug zurücksetzen": closed longer than this, a fixed start goes back to the own position. */
const val START_RESET_AWAY_MILLIS = 15 * 60_000L

/** "Klug zurücksetzen": this far from where the start was fixed, it goes back to the own position. */
const val START_RESET_MOVED_METERS = 300.0

/** "Immer mein Standort": a switch to another app shorter than this keeps the start (copying an address). */
const val START_RESET_BRIEF_MILLIS = 60_000L

/**
 * True when, opening the app again after [awayMillis] (null: not known) and [movedMeters] from
 * where the start was fixed (null: not known), the fixed start ([fixed]) goes back to the own
 * position as [mode] says. Never while a trip runs or one planned is near ([busy]).
 */
fun resetStartOnOpen(mode: StartOnOpen, fixed: Boolean, awayMillis: Long?, movedMeters: Double?, busy: Boolean): Boolean {
    if (!fixed || busy) return false
    return when (mode) {
        StartOnOpen.KeepLast -> false
        StartOnOpen.AlwaysOwn -> (awayMillis ?: 0L) >= START_RESET_BRIEF_MILLIS || (movedMeters ?: 0.0) > START_RESET_MOVED_METERS
        StartOnOpen.Smart -> (awayMillis ?: 0L) > START_RESET_AWAY_MILLIS || (movedMeters ?: 0.0) > START_RESET_MOVED_METERS
    }
}

/** A kept fixed start farther than this from the user is "far away" (see [farStartHint]). */
const val FAR_START_METERS = 1_000.0

/** The stop offered as the start instead must be this near to the user. */
const val NEAR_STOP_METERS = 400.0

/**
 * True when the hint "Du bist jetzt am … Als Start nehmen?" shows: switched on ([enabled]), a
 * fixed start kept [startMeters] from the user, far away, and a stop [nearestMeters] near.
 */
fun farStartHint(enabled: Boolean, fixed: Boolean, startMeters: Double?, nearestMeters: Double?): Boolean =
    enabled && fixed && startMeters != null && startMeters > FAR_START_METERS && nearestMeters != null && nearestMeters <= NEAR_STOP_METERS

/**
 * rv136: what the hint under "Von" offers ("Start: [stop · 120 m] [Mein Standort] ✕"): nothing;
 * only the own location ([HereOnly]: no stop near enough, or none known yet); or the stop the
 * user is at and the own location ([StopAndHere], as [farStartHint]).
 */
enum class FarStartOffer { None, HereOnly, StopAndHere }

/**
 * rv136: the hint shows as before when switched on ([enabled]), a start is fixed in "Von" (a
 * stop, a place or an address) and it lies more than [FAR_START_METERS] from the user
 * ([startMeters], null: position not known). The stop is offered where one is [nearestMeters]
 * near (see [farStartHint]); without one the own location alone is still offered: before
 * rv136 no stop within [NEAR_STOP_METERS] meant no hint at all, and an old start stayed.
 */
fun startHint(enabled: Boolean, fixed: Boolean, startMeters: Double?, nearestMeters: Double?): FarStartOffer = when {
    !enabled || !fixed || startMeters == null || startMeters <= FAR_START_METERS -> FarStartOffer.None
    farStartHint(enabled, fixed, startMeters, nearestMeters) -> FarStartOffer.StopAndHere
    else -> FarStartOffer.HereOnly
}

/**
 * rv136: the hint comes once per fixed start and place: for another start ([sameStart] false)
 * always; for the same start again only once the user is more than [FAR_START_METERS] from
 * where it came last ([metersFromLast], null: not known). Before rv136 it came once per start
 * for good, so a start closed with "✕" (or offered once somewhere else) was never offered again,
 * even a day later in another part of town. rv136 review: a hint closed with "✕" ([closedThisVisit])
 * does not come back for the same start while the app stays open (a ride with the app open
 * would otherwise bring it every kilometre); after the next opening the 1 km rule holds again.
 */
fun startHintDue(sameStart: Boolean, metersFromLast: Double?, closedThisVisit: Boolean = false): Boolean =
    !sameStart || (!closedThisVisit && metersFromLast != null && metersFromLast > FAR_START_METERS)

/**
 * rv136: the stop chip of the hint puts "Von" back to following the user ("Mein Standort ·
 * stop", as "Nehmen" did before) where that shows the very stop of the chip: "Von" shows the
 * nearest stop by [setting] and the chip's stop ([chipStopId]) is still the nearest
 * ([nearestId]). Otherwise (setting "leer" or "Aktueller Standort", or the nearest stop changed
 * meanwhile) the stop itself becomes the start, so the tap always gives the stop it named.
 */
fun stopChipFollows(setting: StartFrom, chipStopId: String, nearestId: String?): Boolean =
    setting == StartFrom.NearestStop && chipStopId == nearestId

/** rv89: the small line over the start's name in "Von". */
enum class FromLabel {
    /** "Von": a start fixed, or none known yet. */
    From,

    /** "Mein Standort": the nearest stop to the user's own position. */
    MyLocation,

    /** "Statt deines Standorts": the nearest stop to the fallback point (Alexanderplatz), because no source covers the position. */
    StandIn,
}

/**
 * rv89: what the line over "Von" says: "Mein Standort" where nothing is fixed ([originSet],
 * [viewHeld]), the nearest stop is shown and a real position is known ([positionKnown]); on
 * the fallback point with a known reason ([fallbackSaid]: outside every source, no permission,
 * ...) "Statt deines Standorts", so the stop of Alexanderplatz is not taken for the user's
 * (rel030 said "Mein Standort · Littenstr." for a phone in California); else "Von".
 */
fun startFromLabel(originSet: Boolean, viewHeld: Boolean, shown: StartFromNow, positionKnown: Boolean, fallbackSaid: Boolean): FromLabel = when {
    originSet || viewHeld || shown != StartFromNow.NearestStop -> FromLabel.From
    positionKnown -> FromLabel.MyLocation
    fallbackSaid -> FromLabel.StandIn
    else -> FromLabel.From
}
