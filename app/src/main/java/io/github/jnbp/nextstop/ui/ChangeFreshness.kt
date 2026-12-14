package io.github.jnbp.nextstop.ui

import android.os.SystemClock
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import io.github.jnbp.nextstop.data.offerReloadAccepts
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/*
 * r59: the connecting departures of the picked journey are kept fresh by a loop of their own
 * (ConnectionsScreen) and could be reloaded by hand from a freshness control at the end of the
 * chip row "Anschluss" / "Andere Wege" under a change of the journey details. rv90: Plan B took
 * the place of the chips there (see PlanBBlock), and the control went with them; the loop stays.
 */

/**
 * Asks the loop that keeps the connections of the picked journey fresh (ConnectionsScreen) to
 * load them now, as LiveFreshness.ask does for the lists. Process-wide like it; nothing waits
 * for it while no journey is picked.
 */
object OfferReload {
    private val asks = MutableStateFlow(0)

    /** When the last reload of the connections began (elapsed millis), by a tap or by the loop. */
    @Volatile
    private var lastStart: Long? = null

    /**
     * rv59 (review finding 6): true from a tap that asked for a reload until the loop has the
     * answers in (or stops: another journey picked, the page left): the control says
     * "aktualisiert…" meanwhile, as the lists do.
     */
    val reloading = mutableStateOf(false)

    /**
     * rv59: when each change's connections were last answered (wall clock, ms), by offerKey. An
     * answer equal to the one shown does not replace it (Alternatives.madeAt is no part of
     * equals), so without this its age would not start again after a reload.
     */
    private val answers = mutableStateMapOf<String, Long>()

    /** The user asked by a tap; repeated taps within OFFER_RELOAD_DEBOUNCE_MILLIS of the last start are ignored. */
    fun ask() {
        val now = SystemClock.elapsedRealtime()
        if (!offerReloadAccepts(now, lastStart)) return
        lastStart = now
        reloading.value = true
        asks.value++
    }

    /** The loop begins a reload now. */
    fun started() {
        lastStart = SystemClock.elapsedRealtime()
    }

    /** The reload the loop began is done (or no longer runs). */
    fun settle() {
        reloading.value = false
    }

    /** The connections of the change [key] (see offerKey) were answered just now. */
    fun answered(key: String) {
        if (answers.size > MAX_ANSWER_STAMPS) answers.clear()
        answers[key] = System.currentTimeMillis()
    }

    /** When the connections of the change [key] were last answered (see answered), or [madeAt] where that is later. */
    fun answeredAt(key: String, madeAt: Long): Long = maxOf(madeAt, answers[key] ?: 0L)

    /** Waits [millis] before the next round of the loop, or less when the user asks meanwhile. */
    suspend fun await(millis: Long) {
        val seen = asks.value
        withTimeoutOrNull(millis) { asks.first { it != seen } }
    }
}

/** At most this many answer times are kept (see OfferReload.answered); more, and they start afresh. */
private const val MAX_ANSWER_STAMPS = 64

/**
 * rv112 review: asks the loop that keeps the connecting departures of the change ahead fresh in
 * the Live-Fahrt (AppRoot, every OFFER_REFRESH_MILLIS while the trip view is shown) to load them
 * now: a tap on the freshness line of Plan B there. No loop of its own: it only cuts the wait of
 * that loop short, so nothing is loaded where the loop would not run (foreground trip view only).
 */
object LiveOfferReload {
    private val asks = MutableStateFlow(0)

    /** True from a tap until the loop's next round is through (see settleAndAwait). */
    val reloading = mutableStateOf(false)

    /** A tap asks for the connections now (the caller guards against repeats, see planBTap). */
    fun ask() {
        reloading.value = true
        asks.value++
    }

    // The asks the round under way started after (a tap during a round is answered by the next one).
    private var roundSeen = 0

    /**
     * The loop's round is through: waits [millis] before the next one, or less when a tap asks
     * meanwhile; not at all where a tap came while this round ran (its search began before it).
     */
    suspend fun settleAndAwait(millis: Long) {
        val seen = asks.value
        if (seen == roundSeen) {
            reloading.value = false
            withTimeoutOrNull(millis) { asks.first { it != seen } }
        }
        roundSeen = asks.value
    }
}
