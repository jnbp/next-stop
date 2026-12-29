package io.github.jnbp.nextstop.data

/*
 * The download manager of the station packs (docs/regions.md): a queue of regions to load,
 * worked off one at a time on top of RegionPackStore. A job is queued, downloading, paused
 * (by the user, or because the rules of RegionPackPolicy do not allow it now: the app is in the
 * background (a download that runs may end there where its transfer is kept), there is no network) or failed with a
 * reason. A job the rules stopped goes on by itself once they allow it again; what was
 * loaded is kept by the store and continued. A job that failed is tried again by itself, later
 * and later (packRetryWaitMillis): one connection that broke off on a train was a failure for good
 * before, and the user was sent to the settings for it. No Android and no threads of its own: [pump] works
 * on the thread that calls it, so the tests drive it step by step with a host of their own
 * (RegionPackQueueTest).
 */

enum class PackJobState { Queued, Downloading, Paused, Failed }

/** Why a job waits. Only [ByUser] needs the user to go on; the others end by themselves. */
enum class PackPause { ByUser, Background, Offline }

/** Why a job did not end well, as the page says it. */
enum class PackFailure { Network, Integrity, NoSpace, Storage }

/**
 * What the phone says now. [finishInBackground]: the platform keeps a transfer that started on
 * screen going when the app leaves it (on Android 14 and newer a user-initiated data transfer
 * job with its notification, see ui/PackTransferJob.kt); then the download that runs may end,
 * but none starts.
 */
data class PackConditions(val foreground: Boolean, val network: PackNetwork, val finishInBackground: Boolean = false)

data class PackJob(
    val id: String,
    val state: PackJobState,
    /** Bytes loaded and bytes of the whole download; 0 of 0 before the first block. */
    val loaded: Long = 0,
    val total: Long = 0,
    val pause: PackPause? = null,
    val failure: PackFailure? = null,
    /** How often it was tried by itself and failed since the user (or "Automatisch laden") asked for it. */
    val attempts: Int = 0,
    /** For a failed job: when it is tried again by itself (the clock of the queue, ms); null for none. */
    val retryAt: Long? = null,
)

// The waits before the first, second, … try a failed download makes by itself; then always the last (ms).
private val PACK_RETRY_WAITS_MILLIS = longArrayOf(15_000L, 60_000L, 5 * 60_000L, 30 * 60_000L, 2 * 60 * 60_000L)

/**
 * How long a download that failed [attempts] times in a row (1: once) because of [failure] waits
 * before it is tried again: soon after a connection that broke off, then less and less often. A
 * phone without room or that cannot write is no matter of seconds: at least half an hour.
 */
fun packRetryWaitMillis(attempts: Int, failure: PackFailure?): Long {
    val wait = PACK_RETRY_WAITS_MILLIS[(attempts - 1).coerceIn(0, PACK_RETRY_WAITS_MILLIS.lastIndex)]
    return if (failure == PackFailure.NoSpace || failure == PackFailure.Storage) maxOf(wait, 30 * 60_000L) else wait
}

/**
 * Why a job may not run under [conditions]; null where it may. Any network will do. Off screen
 * only a job that is [running] goes on, and only where its transfer is kept ([PackConditions.finishInBackground]):
 * downloads start only while the app is on screen.
 */
fun packWaitReason(conditions: PackConditions, running: Boolean = false): PackPause? = when {
    !conditions.foreground && !(running && conditions.finishInBackground) -> PackPause.Background
    conditions.network == PackNetwork.None -> PackPause.Offline
    else -> null
}

fun packFailureOf(result: RegionInstallResult): PackFailure? = when (result) {
    is RegionInstallResult.NetworkFailed -> PackFailure.Network
    is RegionInstallResult.IntegrityFailed -> PackFailure.Integrity
    is RegionInstallResult.NoSpace -> PackFailure.NoSpace
    is RegionInstallResult.StorageFailed -> PackFailure.Storage
    RegionInstallResult.Installed, RegionInstallResult.Cancelled -> null
}

class RegionPackQueue(
    /** Loads and installs the region of the job (RegionPackStore.install); blocking. */
    private val install: (job: PackJob, onProgress: (loaded: Long, total: Long) -> Unit, isCancelled: () -> Boolean) -> RegionInstallResult,
    private val conditions: () -> PackConditions,
    /** Told every change of the jobs, on the thread that made it. */
    private val onChange: (List<PackJob>) -> Unit = {},
    /** Told a region that was installed, on the pumping thread, before the next job starts. */
    private val onInstalled: (id: String) -> Unit = {},
    /** The clock of the retries, in milliseconds: one that only goes forward. */
    private val clock: () -> Long = { System.nanoTime() / 1_000_000L },
) {
    private val lock = Any()
    private val list = ArrayList<PackJob>()
    private var pumping = false

    // What the user asked of the job that is downloading: pause it, or drop it.
    private var stopPause: String? = null
    private var stopCancel: String? = null

    /** The jobs in the order they are worked off. */
    val jobs: List<PackJob> get() = synchronized(lock) { list.toList() }

    fun job(id: String): PackJob? = synchronized(lock) { list.firstOrNull { it.id == id } }

    private fun changed() {
        onChange(synchronized(lock) { list.toList() })
    }

    private fun replace(id: String, change: (PackJob) -> PackJob?) {
        synchronized(lock) {
            val index = list.indexOfFirst { it.id == id }
            if (index < 0) return
            val next = change(list[index])
            if (next == null) list.removeAt(index) else list[index] = next
        }
    }

    /**
     * Puts the region at the end of the queue, or wakes its job: a failed one is tried again, a
     * paused one goes on. Does not start anything: call [pump].
     */
    fun enqueue(id: String, total: Long) {
        synchronized(lock) {
            val index = list.indexOfFirst { it.id == id }
            if (index < 0) {
                list += PackJob(id, PackJobState.Queued, 0, total)
            } else {
                val job = list[index]
                list[index] = if (job.state == PackJobState.Downloading) {
                    // Asked again while a pause or a cancel of it waits for its next block: the new ask wins.
                    if (stopPause == id) stopPause = null
                    if (stopCancel == id) stopCancel = null
                    job
                } else {
                    job.copy(state = PackJobState.Queued, total = if (total > 0) total else job.total, pause = null, failure = null, attempts = 0, retryAt = null)
                }
            }
        }
        changed()
    }

    /** The user holds the job: it stays in the list with what it has loaded until [resume]. */
    fun pause(id: String) {
        synchronized(lock) {
            val job = list.firstOrNull { it.id == id } ?: return
            when (job.state) {
                PackJobState.Downloading -> stopPause = id
                PackJobState.Queued, PackJobState.Paused -> replace(id) { it.copy(state = PackJobState.Paused, pause = PackPause.ByUser) }
                PackJobState.Failed -> Unit
            }
        }
        changed()
    }

    /** A paused (or failed) job goes back into the queue. */
    fun resume(id: String) {
        val job = job(id) ?: return
        enqueue(id, job.total)
    }

    /** Drops the job. One that is downloading stops at its next block; true when there was a job. */
    fun cancel(id: String): Boolean {
        val found = synchronized(lock) {
            val job = list.firstOrNull { it.id == id } ?: return false
            if (job.state == PackJobState.Downloading) stopCancel = id else list.remove(job)
            true
        }
        changed()
        return found
    }

    /** Drops every job. */
    fun cancelAll() {
        synchronized(lock) {
            list.firstOrNull { it.state == PackJobState.Downloading }?.let { stopCancel = it.id }
            list.removeAll { it.state != PackJobState.Downloading }
        }
        changed()
    }

    /** True while the job [id] is being dropped or there is one at all. */
    fun busy(id: String): Boolean = job(id) != null

    /**
     * The phone says something new (the app came to the screen or left it, the network changed):
     * jobs that may not run now wait with the reason, jobs that waited for this are queued again,
     * and so are failed ones whose wait is over ([PackJob.retryAt]). Jobs the user paused stay as
     * they are. Call [pump] afterwards.
     */
    fun conditionsChanged() {
        val now = conditions()
        val time = clock()
        synchronized(lock) {
            for (index in list.indices) {
                val job = list[index]
                val waits = packWaitReason(now)
                list[index] = when {
                    job.state == PackJobState.Queued && waits != null -> job.copy(state = PackJobState.Paused, pause = waits)
                    job.state == PackJobState.Paused && job.pause != PackPause.ByUser ->
                        if (waits == null) job.copy(state = PackJobState.Queued, pause = null) else job.copy(pause = waits)
                    job.state == PackJobState.Failed && waits == null && job.retryAt != null && job.retryAt <= time ->
                        job.copy(state = PackJobState.Queued, failure = null, retryAt = null)
                    else -> job
                }
            }
        }
        changed()
    }

    /**
     * Works the queue off on this thread, one job at a time, until no job may run. Returns at
     * once when another thread is at it already. Blocking: never on the main thread.
     */
    fun pump() {
        synchronized(lock) {
            if (pumping) return
            pumping = true
        }
        try {
            while (true) {
                conditionsChanged()
                val job = synchronized(lock) {
                    val next = list.firstOrNull { it.state == PackJobState.Queued }
                    if (next == null) {
                        // Under the same lock as the look: a job queued after this finds nobody pumping and is pumped by its own call.
                        pumping = false
                        return
                    }
                    stopPause = null
                    stopCancel = null
                    next.copy(state = PackJobState.Downloading, pause = null, failure = null).also { started -> list[list.indexOf(next)] = started }
                }
                changed()
                val result = try {
                    install(
                        job,
                        { loaded, total ->
                            replace(job.id) { it.copy(loaded = loaded, total = total) }
                            changed()
                        },
                        {
                            val asked = synchronized(lock) { stopPause == job.id || stopCancel == job.id }
                            asked || packWaitReason(conditions(), running = true) != null
                        },
                    )
                } catch (e: Exception) {
                    RegionInstallResult.StorageFailed(e.message ?: e.javaClass.simpleName)
                }
                val now = conditions()
                var installed = false
                synchronized(lock) {
                    val cancelled = stopCancel == job.id
                    val paused = stopPause == job.id
                    stopCancel = null
                    stopPause = null
                    replace(job.id) { current ->
                        val waits = packWaitReason(now)
                        when {
                            result is RegionInstallResult.Installed -> {
                                installed = true
                                null
                            }
                            cancelled -> null
                            paused -> current.copy(state = PackJobState.Paused, pause = PackPause.ByUser)
                            // Stopped by the rules, or broken off because the network went: it waits and goes on by itself.
                            result is RegionInstallResult.Cancelled || (result is RegionInstallResult.NetworkFailed && waits != null) ->
                                if (waits != null) current.copy(state = PackJobState.Paused, pause = waits) else current.copy(state = PackJobState.Queued)
                            else -> {
                                val failure = packFailureOf(result)
                                val attempts = current.attempts + 1
                                current.copy(state = PackJobState.Failed, failure = failure, pause = null, attempts = attempts, retryAt = clock() + packRetryWaitMillis(attempts, failure))
                            }
                        }
                    }
                }
                if (installed) onInstalled(job.id)
                changed()
            }
        } catch (e: Throwable) {
            synchronized(lock) { pumping = false }
            throw e
        }
    }

    /** The jobs to keep across a restart of the app ([encodePackJobs]); a failed one is simply tried again then. */
    fun kept(): List<PackJob> = jobs

    /** How long until a failed job may be tried again (ms, 0: now); null where none waits for that. */
    fun millisToRetry(): Long? {
        val at = jobs.mapNotNull { job -> job.retryAt?.takeIf { job.state == PackJobState.Failed } }.minOrNull() ?: return null
        return (at - clock()).coerceAtLeast(0L)
    }

    /** Jobs of an earlier run of the app: they wait until [conditionsChanged] and [pump] take them up. */
    fun restore(jobs: List<PackJob>) {
        synchronized(lock) {
            for (job in jobs) {
                if (list.any { it.id == job.id }) continue
                val byUser = job.pause == PackPause.ByUser
                list += job.copy(state = PackJobState.Paused, pause = if (byUser) PackPause.ByUser else PackPause.Background, failure = null)
            }
        }
        changed()
    }
}

private val JOB_ID = Regex("[a-z0-9]+(-[a-z0-9]+)*")

/** The jobs as one line for the preferences: "id,total,user;..." (user: 1 where the user paused it). */
fun encodePackJobs(jobs: List<PackJob>): String = jobs.joinToString(";") { job ->
    listOf(job.id, job.total.toString(), if (job.pause == PackPause.ByUser) "1" else "0").joinToString(",")
}

/**
 * The inverse of [encodePackJobs]; anything not well formed is left out. A line of a version
 * before rv77 ("id,total,metered,user") is read too: its mark for mobile data means nothing now.
 */
fun decodePackJobs(text: String): List<PackJob> = text.split(';').mapNotNull { part ->
    val fields = part.split(',')
    val id = fields.getOrNull(0).orEmpty()
    val total = fields.getOrNull(1)?.toLongOrNull()
    if ((fields.size != 3 && fields.size != 4) || !JOB_ID.matches(id) || total == null || total < 0) {
        null
    } else {
        PackJob(id, PackJobState.Paused, 0, total, pause = if (fields.last() == "1") PackPause.ByUser else PackPause.Background)
    }
}.distinctBy { it.id }
