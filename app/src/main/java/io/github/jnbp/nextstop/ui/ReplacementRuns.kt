package io.github.jnbp.nextstop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.DiagLog
import io.github.jnbp.nextstop.data.HeldReplacement
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.TransitSource
import io.github.jnbp.nextstop.data.cancelledRideAhead
import io.github.jnbp.nextstop.data.holdsFor
import io.github.jnbp.nextstop.data.replacedRideKey
import io.github.jnbp.nextstop.data.replacementCandidates
import io.github.jnbp.nextstop.data.replacementRide
import io.github.jnbp.nextstop.data.replacementRideFresh
import io.github.jnbp.nextstop.data.withHeldReplacement
import io.github.jnbp.nextstop.data.withReplacementRide
import io.github.jnbp.nextstop.ui.theme.AppColors
import java.time.OffsetDateTime
import kotlinx.coroutines.CancellationException

/**
 * The followed trip goes on with the run that stands in for its cancelled ride (see
 * data/ReplacementRide.kt). The trip service calls [check] after each refresh of the trip,
 * so this runs only while a trip is followed (its foreground service), and asks the network
 * only while the ride to board is cancelled: the board of its stop at most once a minute, and
 * the stops of the runs that may stand in. A stand-in found is put into [TripState.journey]
 * and kept over the refreshes of the journey ([held], [applied]); its own live times come
 * with the stops of its run, once per refresh until it arrives.
 */
object ReplacementRuns {
    private const val TAG = "ReplacementRuns"

    // The board of the stop of a cancelled ride is asked again after this long (ms) at the earliest.
    private const val BOARD_AGAIN_MILLIS = 60_000L

    // The runs on that board from this long (min) before the planned departure of the ride.
    private const val BOARD_BEFORE_MINUTES = 4L
    private const val BOARD_RESULTS = 40

    // The runs of a board whose stops are looked at, at most.
    private const val MAX_RUNS = 2

    // A stand-in may take twice as long as the cancelled ride and this (s) on top, not more.
    private const val MAX_LONGER_SECONDS = 600L

    @Volatile
    private var held: HeldReplacement? = null

    @Volatile
    private var askedKey: String? = null

    @Volatile
    private var askedAt = 0L

    /** [fresh] (the followed journey as just loaded again) with the stand-in kept for it, if any. */
    fun applied(fresh: Journey, known: Journey? = null): Journey {
        if (held == null && known != null) adopt(fresh, known)
        return withHeldReplacement(fresh, held)
    }

    /**
     * After the process was started anew nothing is held, while the kept trip [known] still
     * carries its stand-in ([Leg.replaces]) and [fresh] comes with the cancelled ride again:
     * the stand-in is held once more, so a ride in progress does not fall back to "cancelled".
     */
    private fun adopt(fresh: Journey, known: Journey) {
        if (fresh.id != known.id || fresh.legs.size != known.legs.size) return
        val index = known.legs.indexOfFirst { it.replaces != null && !it.walking }
        if (index < 0) return
        val ride = known.legs[index]
        val cancelled = fresh.legs[index]
        if (cancelled.walking || !cancelled.cancelled || cancelled.from != ride.from || cancelled.to != ride.to) return
        if (replacedRideKey(cancelled).substringBefore('|') != replacedRideKey(ride.copy(line = ride.replaces)).substringBefore('|')) return
        held = HeldReplacement(fresh.id, index, replacedRideKey(cancelled), ride)
    }

    /**
     * Looks after the cancelled ride ahead of [followed]: finds its stand-in on the board of
     * its stop, or brings the times of the one found before up to date.
     */
    suspend fun check(source: TransitSource, followed: Journey, now: OffsetDateTime = OffsetDateTime.now()) {
        val kept = held?.takeIf { holdsFor(followed, it) }
        if (kept == null) held = null
        if (kept != null) {
            val ride = followed.legs[kept.index]
            if (ride.replaces == null || !ride.arrival.isAfter(now)) return
            val trip = ride.tripId ?: return
            val stops = try {
                source.tripStopovers(trip)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return
            }
            val fresh = replacementRideFresh(ride, stops)
            if (fresh == ride) return
            held = kept.copy(ride = fresh)
            TripState.journey.compareAndSet(followed, withReplacementRide(followed, kept.index, fresh))
            return
        }
        val index = cancelledRideAhead(followed, now) ?: return
        val leg = followed.legs[index]
        val stop = leg.fromPlace ?: return
        val key = "${followed.id}|${replacedRideKey(leg)}"
        val clock = System.currentTimeMillis()
        if (askedKey == key && clock - askedAt < BOARD_AGAIN_MILLIS) return
        askedKey = key
        askedAt = clock
        try {
            val board = source.departures(
                stopId = stop.id,
                results = BOARD_RESULTS,
                products = setOf(leg.product),
                time = (leg.plannedDeparture ?: leg.departure).minusMinutes(BOARD_BEFORE_MINUTES),
            )
            for (run in replacementCandidates(leg, board).take(MAX_RUNS)) {
                val ride = replacementRide(leg, run, source.tripStopovers(run.tripId ?: continue)) ?: continue
                // Gone already, or far longer under way than the ride it stands in for (the long
                // way round): no way on.
                if (ride.departure.isBefore(now)) continue
                val plannedSeconds = java.time.Duration.between(leg.plannedDeparture ?: leg.departure, leg.plannedArrival ?: leg.arrival).seconds
                if (java.time.Duration.between(ride.departure, ride.arrival).seconds > 2 * plannedSeconds + MAX_LONGER_SECONDS) continue
                val found = HeldReplacement(followed.id, index, replacedRideKey(leg), ride)
                if (TripState.journey.compareAndSet(followed, withReplacementRide(followed, index, ride))) {
                    held = found
                    DiagLog.i(TAG) { "a cancelled ride goes on as a replacement run" }
                }
                return
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            DiagLog.i(TAG) { "looking for a replacement run failed: ${e.javaClass.simpleName}" }
        }
    }

    /** The trip ended: nothing is kept. */
    fun clear() {
        held = null
        askedKey = null
    }
}

/**
 * The short note on a ride of the followed trip that stands in for the cancelled ride of its
 * line ([Leg.replaces]): "Fährt als Ersatzfahrt".
 */
@Composable
fun ReplacementRideTag(leg: Leg, modifier: Modifier = Modifier) {
    val line = leg.replaces ?: return
    val text = stringResource(R.string.replacement_ride_note)
    val spoken = stringResource(R.string.replacement_ride_note_spoken, shortLine(line) ?: line)
    Text(
        text = text,
        color = AppColors.Ink,
        fontWeight = FontWeight.Bold,
        fontSize = 12.sp,
        maxLines = 1,
        softWrap = false,
        modifier = modifier
            .semantics { contentDescription = spoken }
            .clip(RoundedCornerShape(6.dp))
            .background(AppColors.Chip)
            .padding(horizontal = 6.dp, vertical = 1.dp),
    )
}
