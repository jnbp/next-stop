package io.github.jnbp.nextstop.ui

import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * rv79: the searches of a journey search (one per level of change time) asked at once and
 * handed over as they come, instead of all of them awaited: Dresden to Berlin at Transitous
 * showed nothing until the slowest of three long-distance searches had answered.
 *
 * Every key of [keys] is fetched at the same time. The first batch goes to [onBatch] once the
 * answer for [preferred] (the level the user chose) is there, or failed; or once any answer is
 * there and [soloWaitMillis] have passed since the start; or once all are there. After that,
 * every further answer goes on its own. Only answers go to [onBatch] (never failures), in the
 * caller's context and one after the other, with true for the first batch. Returns what each
 * key gave, in the order they came.
 */
internal suspend fun <K, P> fetchAsTheyCome(
    keys: Collection<K>,
    preferred: K,
    soloWaitMillis: Long,
    fetch: suspend (K) -> P,
    clock: () -> Long = System::currentTimeMillis,
    /** rv131: an answer that found nothing; it never opens the first batch alone while others may still find some. */
    empty: (P) -> Boolean = { false },
    onBatch: suspend (List<Pair<K, P>>, Boolean) -> Unit,
): List<Pair<K, Result<P>>> = coroutineScope {
    val started = clock()
    val arrivals = Channel<Pair<K, Result<P>>>(Channel.UNLIMITED)
    keys.forEach { key ->
        launch {
            val result = try {
                Result.success(fetch(key))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
            arrivals.send(key to result)
        }
    }
    val all = ArrayList<Pair<K, Result<P>>>(keys.size)
    val held = ArrayList<Pair<K, P>>()
    var shown = false
    while (all.size < keys.size) {
        // rv131 (Warsaw, 11.12.): "Keine Verbindungen gefunden", then the connections a moment
        // later. Before the first batch only an answer that found something counts: one that
        // found nothing waits for the others (the list goes on loading), and shows alone only
        // once all are there.
        val found = held.any { !empty(it.second) }
        // Before the first batch, an answer that is there waits no longer than the solo wait.
        val wait = if (!shown && found) (soloWaitMillis - (clock() - started)).coerceAtLeast(0L) else null
        val next = if (wait == null) arrivals.receive() else withTimeoutOrNull(wait) { arrivals.receive() }
        if (next != null) {
            all.add(next)
            next.second.getOrNull()?.let { held.add(next.first to it) }
        }
        val anyFound = held.any { !empty(it.second) }
        val ready = shown || all.size == keys.size || (anyFound && (next == null || all.any { it.first == preferred }))
        if (ready && held.isNotEmpty()) {
            val batch = held.toList()
            held.clear()
            onBatch(batch, !shown)
            shown = true
        }
    }
    all
}

/**
 * rv79 review: the paging references once a journey search has ended. Where its levels were shown
 * as they came ([shownEarly]), each level's reference was added with it and moved on with any
 * earlier or later page loaded meanwhile, so [current] stands (setting those of the first pages
 * again asked for a page already shown); else those of the pages [found].
 */
internal fun <K, R> searchEndRefs(shownEarly: Boolean, current: Map<K, R>, found: List<Pair<K, R?>>): Map<K, R> =
    if (shownEarly) current else found.mapNotNull { (level, ref) -> ref?.let { level to it } }.toMap()
