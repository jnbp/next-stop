package io.github.jnbp.nextstop.data

import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/*
 * rv138: provider failover during an outage. While the BVG's HAFAS answered nothing (503 and
 * timeouts, 11 Dec), every search waited its full share for it (10 s for journeys) before
 * Transitous stood in, search after search. SourceHealth does not help there: it rests a backend
 * within its family, and a family with one backend in use is asked anyway.
 *
 * The breaker works per provider family (DataSource): after [ProviderBreaker.failuresToOpen]
 * failures in a row (a timeout, no connection, a server error 5xx; not "nothing found", not a
 * refused request 4xx), the later one within [ProviderBreaker.windowMillis] of the one before,
 * it is open for [ProviderBreaker.openMillis]: a request that another family could answer in its
 * place (journeys, stops nearby: RoutingSource's stand-in) waits only
 * [ProviderBreaker.QUICK_MILLIS] for it, and a place search no longer waits for it in full.
 * The request is still sent, as before: an outage costs no extra request (battery rule), and an
 * answer within the short wait closes the breaker at once. When the open time is over, the next
 * request waits in full again (probation): its answer closes the breaker, its failure opens it
 * once more. Nothing is asked to find out whether the provider is back.
 *
 * What stands in is the other provider's own data with its own live flags; the breaker marks
 * nothing as live and changes no data, only how long a failing provider is waited for.
 */

/** How a provider family fared lately (see the comment above); one per process by default ([shared]). */
class ProviderBreaker(
    private val clock: () -> Long = System::currentTimeMillis,
    val failuresToOpen: Int = 2,
    val windowMillis: Long = 60_000L,
    val openMillis: Long = 60_000L,
) {
    enum class State {
        /** Waited for in full. */
        Closed,

        /** Failing: waited for briefly where another family can stand in. */
        Open,

        /** Was open: the next request waits in full and decides. */
        Probation,
    }

    private class Entry {
        var failures = 0
        var lastFailure = 0L
        var opened = false
        var openUntil = 0L
    }

    private val entries = ConcurrentHashMap<DataSource, Entry>()

    fun state(source: DataSource): State {
        val entry = entries[source] ?: return State.Closed
        synchronized(entry) {
            if (!entry.opened) return State.Closed
            return if (clock() < entry.openUntil) State.Open else State.Probation
        }
    }

    /** True while [source] is waited for briefly only. */
    fun open(source: DataSource): Boolean = state(source) == State.Open

    /** [source] answered: waited for in full again. */
    fun succeeded(source: DataSource) {
        entries.remove(source)
    }

    /** [source] failed (see [counts] for what is a failure). */
    fun failed(source: DataSource) {
        val now = clock()
        val entry = entries.getOrPut(source) { Entry() }
        synchronized(entry) {
            if (entry.opened) {
                // Open: the short waits that fail change nothing (it is tried in full when the time is over).
                // Probation: the request waited in full and failed: open again.
                if (now >= entry.openUntil) entry.openUntil = now + openMillis
                entry.lastFailure = now
                return
            }
            entry.failures = if (entry.failures > 0 && now - entry.lastFailure <= windowMillis) entry.failures + 1 else 1
            entry.lastFailure = now
            if (entry.failures >= failuresToOpen) {
                entry.opened = true
                entry.openUntil = now + openMillis
            }
        }
    }

    /** Notes [error] of a request to [source] where it is a failure of the provider (see [counts]). */
    fun failed(source: DataSource, error: Throwable) {
        if (counts(error)) failed(source)
    }

    /** Forgets everything (a changed setting, a retry asked for by hand). */
    fun reset() {
        entries.clear()
    }

    companion object {
        /** How long a provider whose breaker is open is waited for where another can stand in. */
        const val QUICK_MILLIS = 3_000L

        /** The one of the app. */
        val shared = ProviderBreaker()

        /**
         * True where [error] says the provider is failing: a timeout, no connection, a server
         * error (5xx). Not "nothing found" or another refused request (4xx), not a backend that is
         * not set up or cannot answer this kind of request, not an answer that could not be read.
         */
        fun counts(error: Throwable): Boolean {
            if (error is SourceUnreachableException) {
                // Only where a backend was asked and failed; none set up is no failure of the provider.
                if (error.tried.isEmpty()) return false
                return counts(error.cause ?: return false)
            }
            return when (val cause = error) {
                // rv138 review: a request cut by the short wait of an open breaker is no new failure
                // (a slow provider is not failing; and one cut just after the open time must not open
                // it again before a request has waited in full).
                is BriefWaitException -> false
                is HttpStatusException -> cause.code >= 500
                is VbbApiException -> cause.status >= 500
                is NotConfiguredException, is NotSupportedException -> false
                is IOException -> true
                else -> false
            }
        }
    }
}

/**
 * rv138 review: a request to [key] cut after the short wait of an open breaker (ProviderBreaker.QUICK_MILLIS):
 * not reached for this request (an IOException), but no failure the breaker counts (see ProviderBreaker.counts).
 */
class BriefWaitException(key: String, millis: Long) : IOException("$key did not answer within the brief wait of $millis ms")
