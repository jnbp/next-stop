package io.github.jnbp.nextstop.data

import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/**
 * Runs [block] in [scope] for the values given to [request], one run at a time: a request while
 * a run goes on waits for it, and of the requests that came meanwhile only the newest runs then
 * (conflated), so a burst of them does not pile up runs. A run that fails does not end the job.
 * The worker starts with the first request (r39rev: the places written for the watch after its
 * picks came in, off the listener's thread).
 */
class ConflatedJob<T>(private val scope: CoroutineScope, private val block: suspend (T) -> Unit) {
    private val requests = Channel<T>(Channel.CONFLATED)
    private val started = AtomicBoolean(false)

    fun request(value: T) {
        if (started.compareAndSet(false, true)) {
            scope.launch {
                for (next in requests) {
                    try {
                        block(next)
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // This run failed; the next request runs again.
                    }
                }
            }
        }
        requests.trySend(value)
    }
}
