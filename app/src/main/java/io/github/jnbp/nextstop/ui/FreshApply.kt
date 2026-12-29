package io.github.jnbp.nextstop.ui

import kotlinx.coroutines.flow.MutableStateFlow

/** What became of a fresh answer for the followed trip (see [applyFresh]). */
enum class FreshApplied {
    /** The fresh journey is in the state now. */
    Applied,

    /** The trip is still the same, but the state kept changing under it; the next round brings it in. */
    Kept,

    /** The state holds another trip by now (or none): the answer is for a trip no longer followed. */
    OtherTrip,
}

/** How often a fresh answer is tried again when the followed journey changed under it. */
const val FRESH_APPLY_ATTEMPTS = 3

/**
 * Puts [refined] (the fresh answer for [known], already refined against it) into [state].
 *
 * While the answer was under way, cheap overlays (the names and live times of RideKindFixes and
 * RealtimeOverlays, tracks lent by the TrackCache) may have replaced the followed journey with a
 * new object of the same trip. A plain compareAndSet against [known] then fails and the fresh
 * answer was lost, for minutes at times. Here: where [state] still holds [known], [refined] goes
 * in as it is; where it holds another object of the same trip ([sameTrip]), [overlay] (those
 * cheap overlays, no request) is applied to [refined] and that goes in instead, tried up to
 * [attempts] times while the state keeps moving. Another trip (or none) is never touched.
 */
fun <T : Any> applyFresh(
    state: MutableStateFlow<T?>,
    known: T,
    refined: T,
    sameTrip: (T, T) -> Boolean,
    overlay: (T) -> T,
    attempts: Int = FRESH_APPLY_ATTEMPTS,
): FreshApplied {
    repeat(attempts) {
        val current = state.value ?: return FreshApplied.OtherTrip
        if (current !== known && !sameTrip(current, known)) return FreshApplied.OtherTrip
        val next = if (current === known) refined else overlay(refined)
        if (state.compareAndSet(current, next)) return FreshApplied.Applied
    }
    return FreshApplied.Kept
}

/**
 * Whether a fresh answer that ended as [applied] counts for the freshness of the trip: yes
 * whenever it was for the trip still followed, also where the state moved too often to take it
 * in this round (the data shown is that young; the next round puts it in).
 */
fun freshCounts(applied: FreshApplied): Boolean = applied != FreshApplied.OtherTrip

/**
 * Whether the age of the trip's live data stays when [followed] (its id; null: none) is the trip
 * followed now: only where the last fresh answer was for that very trip ([markedFor]). A new trip,
 * from any start, never shows the age of the one before; a fresh answer that gave the same trip
 * another id keeps its age, as it was marked for that id.
 */
fun tripAgeStays(markedFor: String?, followed: String?): Boolean = followed != null && followed == markedFor

/** The age of the followed trip's live data (LiveSource.Trip), with the trip it is for. */
internal object TripFreshness {
    // The id of the trip the last mark was for; null: none, or cleared. Marks come from the
    // service's loop off the main thread, follows from the main thread: both hold the lock, so a
    // new id seen between the check and the clear can never wipe a mark set just then.
    private var markedFor: String? = null

    /** A fresh answer for the trip [id] came in just now (see LiveFreshness.mark). */
    @Synchronized
    fun marked(id: String?, realtime: Boolean?) {
        markedFor = id
        LiveFreshness.mark(LiveSource.Trip, realtime)
    }

    /** The trip [id] is followed now (null: none): the age is cleared unless it is for this trip (see [tripAgeStays]). */
    @Synchronized
    fun follows(id: String?) {
        if (tripAgeStays(markedFor, id)) return
        markedFor = null
        LiveFreshness.clear(LiveSource.Trip)
    }
}

/** Before [next] becomes the followed trip: the age of another trip's data goes (see [TripFreshness.follows]). */
internal fun clearTripFreshnessFor(next: io.github.jnbp.nextstop.data.Journey) = TripFreshness.follows(next.id)

/**
 * The cheap overlays the app puts on the followed journey after an answer, put again on a fresh
 * answer where they replaced the journey meanwhile (see applyFresh): the names and live times known
 * (withKnownRuns, the collector of RideKindFixes in AppRoot), the tracks lent by now
 * (withLentTracks, the collector of TrackCache) and the stand-in held for a cancelled ride
 * (ReplacementRuns, which keeps the journey's id): a stand-in found while the answer was under way
 * is not undone by it. No request; the journey itself where nothing changes.
 */
internal fun withFollowedOverlays(journey: io.github.jnbp.nextstop.data.Journey): io.github.jnbp.nextstop.data.Journey =
    ReplacementRuns.applied(io.github.jnbp.nextstop.data.withLentTracks(io.github.jnbp.nextstop.data.withKnownRuns(journey)))
