package io.github.jnbp.nextstop.data

import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull

/**
 * One request of a search asked of several sources at once (see [gatherAnswers]): [key] names
 * it; [awaited] is true for a source that covers the place asked about, whose answer is waited
 * for in full; the others (a local provider far from its area, OpenStreetMap's extra places)
 * only add what they have by the time the awaited ones answered and a short grace after.
 */
class GatherTask<K, T>(val key: K, val awaited: Boolean, val run: suspend () -> T)

/** A source that did not answer in its time: its answer is left out, the others count (rv79). */
class LateAnswerException(key: String, millis: Long) : IOException("$key did not answer within $millis ms")

/**
 * The answers of [tasks], asked all at once (rv79: a search in Dresden waited for the slowest
 * of BVG, Transitous and OpenStreetMap, also for a provider that cannot cover the place).
 *
 * The awaited tasks get up to [capMillis]. Once one of them has answered, the others still
 * running get [graceMillis] more and are then left out ([LateAnswerException]); before that,
 * [early] is told what is there, so the caller can show it at once. Only an answer that is
 * [useful] counts as one (rv79 review: an empty answer of Transitous left OpenStreetMap, then the
 * only source with the address asked for, 1.5 s). Where the awaited tasks all ended without a
 * useful answer, the others get [emptyGraceMillis] more (within [capMillis]); where none of them
 * ended (or there are none), what is left of [capMillis]. A task that throws gives its failure as
 * its result.
 *
 * The requests run in [scope], not in the caller's: the clients block on their connections,
 * which a cancellation cannot cut, and the caller must not wait for an answer it no longer
 * wants. Everything still running when this returns, or when the caller is cancelled, is
 * cancelled (a late answer is dropped).
 */
suspend fun <K, T> gatherAnswers(
    tasks: List<GatherTask<K, T>>,
    graceMillis: Long,
    capMillis: Long,
    scope: CoroutineScope = GATHER_SCOPE,
    clock: () -> Long = System::currentTimeMillis,
    emptyGraceMillis: Long = capMillis,
    useful: (T) -> Boolean = { true },
    early: (suspend (Map<K, Result<T>>) -> Unit)? = null,
): Map<K, Result<T>> {
    val started = clock()
    val running: List<Pair<GatherTask<K, T>, Deferred<Result<T>>>> = tasks.map { task ->
        task to scope.async {
            try {
                Result.success(task.run())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }
    fun answers(): Map<K, Result<T>> = running.associate { (task, answer) ->
        val result = if (answer.isCompleted && !answer.isCancelled) answer.getCompletedResult() else Result.failure(LateAnswerException(task.key.toString(), clock() - started))
        task.key to result
    }
    fun usefulAnswer(answer: Deferred<Result<T>>): Boolean =
        answer.isCompleted && !answer.isCancelled && answer.getCompletedResult().getOrNull()?.let(useful) == true
    fun primaryAnswered(): Boolean = running.any { (task, answer) -> task.awaited && usefulAnswer(answer) }
    try {
        withTimeoutOrNull(capMillis) { running.filter { it.first.awaited }.forEach { it.second.join() } }
        var answered = primaryAnswered()
        if (answered && running.any { !it.second.isCompleted }) early?.invoke(answers())
        val awaited = running.filter { it.first.awaited }
        var deadline = when {
            answered -> clock() + graceMillis
            awaited.isNotEmpty() && awaited.all { it.second.isCompleted } -> minOf(started + capMillis, clock() + emptyGraceMillis)
            else -> started + capMillis
        }
        while (true) {
            val pending = running.filter { !it.second.isCompleted }
            if (pending.isEmpty()) break
            // No awaited source answered: the first answer of another one starts the grace.
            if (!answered && running.any { (_, answer) -> usefulAnswer(answer) }) {
                answered = true
                early?.invoke(answers())
                deadline = minOf(deadline, clock() + graceMillis)
            }
            val left = deadline - clock()
            if (left <= 0L) break
            withTimeoutOrNull(left) { select<Unit> { pending.forEach { (_, answer) -> answer.onJoin {} } } } ?: break
        }
        return answers()
    } finally {
        running.forEach { (_, answer) -> if (!answer.isCompleted) answer.cancel() }
    }
}

// The answer of a request that has ended (see gatherAnswers): its tasks never fail, they hold the failure.
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
private fun <T> Deferred<Result<T>>.getCompletedResult(): Result<T> = getCompleted()

// The requests of gathered searches run here (see gatherAnswers); each is a Job of its own.
private val GATHER_SCOPE = CoroutineScope(SupervisorJob() + Dispatchers.IO)

/**
 * rv82: the answers of [tasks] of equal rank (the stops of a "nearby" board, the stops added to
 * a board), asked all at once and handed to [publish] as they come: after the first useful one
 * (and [settleMillis], so answers close together come as one), and again with each later one.
 * Before, such a list waited for the slowest of its requests, also one that hung for the whole
 * read timeout. [publish] gets only what has ended so far (successes and failures, nothing for
 * the ones still running) and is not called once all have ended: the returned map is the last
 * word, with [LateAnswerException] for those still running after [capMillis] (they are cancelled;
 * a blocking request runs on and its answer is dropped). [publish] is never called with only
 * failures, so a list shown is not replaced by an error before every request had its say.
 */
suspend fun <K, T> gatherAsTheyCome(
    tasks: List<GatherTask<K, T>>,
    capMillis: Long,
    settleMillis: Long = SourcePolicy.SETTLE_MILLIS,
    scope: CoroutineScope = GATHER_SCOPE,
    clock: () -> Long = System::currentTimeMillis,
    publish: suspend (Map<K, Result<T>>) -> Unit,
): Map<K, Result<T>> {
    val started = clock()
    val running: List<Pair<GatherTask<K, T>, Deferred<Result<T>>>> = tasks.map { task ->
        task to scope.async {
            try {
                Result.success(task.run())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }
    fun ended(): Map<K, Result<T>> = running.filter { it.second.isCompleted && !it.second.isCancelled }
        .associate { (task, answer) -> task.key to answer.getCompletedResult() }
    try {
        var shown = 0
        while (true) {
            val pending = running.filter { !it.second.isCompleted }
            if (pending.isEmpty()) break
            val left = started + capMillis - clock()
            if (left <= 0L) break
            withTimeoutOrNull(left) { select<Unit> { pending.forEach { (_, answer) -> answer.onJoin {} } } } ?: break
            // Answers close together are shown together.
            val settle = minOf(settleMillis, started + capMillis - clock())
            if (settle > 0L && running.any { !it.second.isCompleted }) {
                withTimeoutOrNull(settle) { running.filter { !it.second.isCompleted }.forEach { it.second.join() } }
            }
            val now = ended()
            if (now.size == running.size) break
            if (now.size > shown && now.values.any { it.isSuccess }) {
                shown = now.size
                publish(now)
            }
        }
        return running.associate { (task, answer) ->
            task.key to if (answer.isCompleted && !answer.isCancelled) answer.getCompletedResult() else Result.failure(LateAnswerException(task.key.toString(), clock() - started))
        }
    } finally {
        running.forEach { (_, answer) -> if (!answer.isCompleted) answer.cancel() }
    }
}
