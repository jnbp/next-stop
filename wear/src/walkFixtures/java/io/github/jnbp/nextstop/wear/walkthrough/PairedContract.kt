package io.github.jnbp.nextstop.wear.walkthrough

import io.github.jnbp.nextstop.wear.data.TripSnapshot

/**
 * rv117: the paired part of the watch walkthrough (-Pnextstop.wear.paired=on, docs/ui-walkthrough.md):
 * before the test runs, the build (wear/build.gradle.kts, task wearPairedPhoneTrip) asks the
 * phone emulator to start its simulated live trip and writes what came of it into [STATUS_FILE]
 * on the watch, which the test reads.
 *
 * The phone's side (ui.TripSimulationReceiver of the phone app, rv116): a broadcast receiver in
 * the package "io.github.jnbp.nextstop" for the action [ACTION_START] with the extra
 * [EXTRA_SCENARIO] (a scenario id, [DEFAULT_SCENARIO] if none is given) starts
 * TripSimulation.start(scenarioId), making room for a trip that runs ("replace", default true);
 * [ACTION_STOP] ends it. It takes the broadcast only from the shell (android.permission.DUMP),
 * acts only in a debug build or with the developer options unlocked, and answers result 1 where
 * it started the trip, 0 where it did not (locked, no such scenario). The simulated trip goes to
 * the watch as every trip does (data item /nextstop/trip), marked "sim" ([TripSnapshot.simulated]).
 * Where the phone app has no such receiver the build writes "skipped" and the step is noted as
 * skipped, not failed.
 */
object PairedContract {
    const val PHONE_PACKAGE = "io.github.jnbp.nextstop"
    const val ACTION_START = "io.github.jnbp.nextstop.debug.SIMULATE_TRIP"
    const val ACTION_STOP = "io.github.jnbp.nextstop.debug.SIMULATE_TRIP_STOP"
    const val EXTRA_SCENARIO = "scenario"
    const val DEFAULT_SCENARIO = "berlin-change"

    /** Written by the build on the watch, read by the test over the shell. */
    const val STATUS_FILE = "/data/local/tmp/nextstop-wear-paired.txt"

    /** How long the watch may take to show the phone's trip, by default (runner argument nextstopPairedWait, seconds). */
    const val DEFAULT_WAIT_SECONDS = 60

    /** States of the phone's trip older than this before the start count as left over from earlier. */
    const val START_SLACK_MILLIS = 60_000L

    /** What the build wrote: started (when, by the phone's clock in epoch ms, and which scenario), or skipped and why. */
    sealed class Status {
        data class Started(val at: Long, val scenario: String) : Status()
        data class Skipped(val reason: String) : Status()
    }

    /**
     * Reads [STATUS_FILE]: "started <epoch ms> <scenario>" or "skipped <reason>"; anything else
     * (no file: the build did not run the paired part) is skipped with a reason that says so.
     */
    fun parse(text: String?): Status {
        val line = text?.lineSequence()?.map { it.trim() }?.firstOrNull { it.isNotEmpty() }
            ?: return Status.Skipped("no status from the build (run with -Pnextstop.wear.paired=on)")
        val parts = line.split(Regex("\\s+"), limit = 3)
        return when (parts[0]) {
            "started" -> {
                val at = parts.getOrNull(1)?.toLongOrNull()
                if (at == null || at <= 0) Status.Skipped("unreadable status: $line") else Status.Started(at, parts.getOrNull(2)?.trim().orEmpty().ifEmpty { DEFAULT_SCENARIO })
            }
            "skipped" -> Status.Skipped(parts.drop(1).joinToString(" ").ifEmpty { "no reason given" })
            else -> Status.Skipped("unreadable status: $line")
        }
    }

    /**
     * True when [trip] is the phone's trip of this run: running, of the phone, not one of the
     * walkthrough's own made-up states, and written after [startedAt] (less [START_SLACK_MILLIS]
     * for the clocks of the two emulators; a state without a time of writing counts).
     */
    fun isPhoneTrip(trip: TripSnapshot, startedAt: Long, now: Long): Boolean {
        if (!trip.active || !trip.fromPhone || trip.stale(now)) return false
        // rv116: the phone marks its simulated trip ("sim"): a real trip of the phone is not the one asked for.
        if (!trip.simulated) return false
        if (trip.node == WatchScenarios.NODE || trip.tripKey?.startsWith(WatchScenarios.KEY_PREFIX) == true) return false
        return trip.updated == 0L || trip.updated >= startedAt - START_SLACK_MILLIS
    }
}
