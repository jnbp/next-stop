package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.CompanionPosition
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.PositionFix
import io.github.jnbp.nextstop.data.PositionSample
import io.github.jnbp.nextstop.data.RideTracker
import io.github.jnbp.nextstop.data.matchPosition
import io.github.jnbp.nextstop.data.onBoardRuns
import java.time.OffsetDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Which vehicle of the followed trip the traveller rides, for its marker on the map. The
 * companion's positions say it ([RideTracker]); where there are none (the battery saver stops
 * them, or the trip service runs without the position) the map still knows where the device is
 * while the page shows it, and the marker stood kilometres off at the timetable's place beside the
 * traveller's dot. Those positions are matched here by the same rule ([matchPosition]), for the
 * marker alone: the step of the trip, its times and its alarms do not read it.
 */
internal object MapRide {
    // A position of the page counts this long (ms), a little longer than the pages take them.
    private const val FRESH_MILLIS = 60_000L

    private var fix: PositionFix? = null
    private var running = false

    @Volatile
    private var runs: Set<String> = emptySet()

    @Volatile
    private var at = 0L

    /** True where the traveller is on board the run [tripId] by position at [nowMillis] (wall clock). */
    fun rides(tripId: String, nowMillis: Long): Boolean =
        if (CompanionPosition.fix.value != null) RideTracker.rides(tripId) else nowMillis - at in 0..FRESH_MILLIS && tripId in runs

    /** Takes a position of the page for the followed [journey], matched off the main thread; on the main thread. */
    fun take(scope: CoroutineScope, journey: Journey, sample: PositionSample) {
        if (running || CompanionPosition.fix.value != null) return
        running = true
        val before = fix?.takeIf { it.journeyId == journey.id }
        scope.launch {
            try {
                val now = OffsetDateTime.now()
                val (made, on) = kotlinx.coroutines.withContext(Dispatchers.Default) {
                    val made = matchPosition(journey, sample, now, before)
                    made to onBoardRuns(journey, made, now)
                }
                fix = made
                runs = on
                at = sample.atMillis
            } finally {
                running = false
            }
        }
    }
}
