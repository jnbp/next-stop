package io.github.jnbp.nextstop.data

/**
 * When the hint "Daten: Transitous" is due (see SourceHealth.answered): once when a backend
 * other than the first choice starts to answer, and again when another one does. The same
 * backend is not announced again within [quietMillis], so a first choice that answers one
 * kind of request and fails another does not make the hint come back with every request.
 * The hint itself is shown for [SHOWN_MILLIS] and then goes; it is a note, not a state.
 */
class SourceHintGate(private val quietMillis: Long = QUIET_MILLIS) {
    private var last: Backend? = null
    private var lastAt = 0L

    /** True when the hint for [backend] is to be shown at [now] (any steady clock, ms); counts it as shown then. */
    @Synchronized
    fun due(backend: Backend?, now: Long): Boolean {
        // The first choice answers again: nothing to show, and the last one announced stays
        // known for the quiet time.
        if (backend == null) return false
        if (backend == last && now - lastAt < quietMillis) return false
        last = backend
        lastAt = now
        return true
    }

    companion object {
        /** How long the hint stays on screen (ms). */
        const val SHOWN_MILLIS = 4_000L

        /** How long the same backend is not announced again (ms). */
        const val QUIET_MILLIS = 10 * 60_000L

        /** The one of the app. */
        val shared = SourceHintGate()
    }
}
