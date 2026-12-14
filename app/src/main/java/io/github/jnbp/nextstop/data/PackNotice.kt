package io.github.jnbp.nextstop.data

/*
 * What the quiet download notification of the station packs shows (docs/regions.md, "The
 * notification"): the download that runs with its progress, then "geladen" or "nicht geladen".
 * A download that waits (for a network, for the app to be on screen) or is cancelled takes it away.
 * No Android: tested on the JVM (PackNoticeTest); ui/PackNotifications.kt posts it.
 */

sealed interface PackNotice {
    /** The region [id] is loading; [percent] in steps of ten (0 while its size is not known). */
    data class Progress(val id: String, val percent: Int) : PackNotice

    /** The pack of [id] is on the phone. */
    data class Done(val id: String) : PackNotice

    /** The download of [id] ended without the pack. */
    data class Failed(val id: String) : PackNotice
}

/** [loaded] of [total] bytes as a percentage in steps of ten (so the notification changes at most ten times); -1 without a total. */
fun packProgressPercent(loaded: Long, total: Long): Int =
    if (total <= 0) -1 else ((loaded.coerceAtLeast(0) * 100 / total).coerceAtMost(100) / 10 * 10).toInt()

/**
 * What the notification shows after a change of the [jobs] of the download manager, given what
 * it shows now ([shown]; null: nothing); [installed]: the region that was installed just now.
 * The download that runs comes first; then the end of the one that was shown; an end stays until
 * the next download; progress of a job that no longer runs goes.
 */
fun nextPackNotice(shown: PackNotice?, jobs: List<PackJob>, installed: String? = null): PackNotice? {
    val running = jobs.firstOrNull { it.state == PackJobState.Downloading }
    return when {
        running != null -> PackNotice.Progress(running.id, packProgressPercent(running.loaded, running.total).let { if (running.total <= 0) 0 else it })
        installed != null -> PackNotice.Done(installed)
        shown is PackNotice.Progress && jobs.any { it.id == shown.id && it.state == PackJobState.Failed } -> PackNotice.Failed(shown.id)
        shown is PackNotice.Progress -> null
        else -> shown
    }
}
