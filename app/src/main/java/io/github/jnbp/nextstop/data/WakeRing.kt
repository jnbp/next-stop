package io.github.jnbp.nextstop.data

/** The phone first only vibrates this long when the wake-up alarm starts ringing. */
const val WAKE_VIBRATE_ONLY_MS = 15_000L

/** Then the sound rises from quiet to the full alarm volume over this long. */
const val WAKE_RISE_MS = 45_000L

/** One round of ringing (vibration, then sound) lasts this long at most... */
const val WAKE_ROUND_MS = 120_000L

/** ...then it is quiet this long before the next round, until "Ich bin wach" or the end of the ride. */
const val WAKE_PAUSE_MS = 60_000L

/**
 * After this many rounds (15 min) the phone stops ringing by itself, also where nothing else
 * stops it (a test ring, a trip that does not end): never an alarm that rings for good. The
 * notification and the watch stay until "Ich bin wach" or the end of the ride.
 */
const val WAKE_MAX_ROUNDS = 5

/** The whole time the phone rings at most (see [WAKE_MAX_ROUNDS]). */
const val WAKE_RING_MAX_MS = WAKE_MAX_ROUNDS * (WAKE_ROUND_MS + WAKE_PAUSE_MS)

/** True once the ringing has run its longest ([WAKE_RING_MAX_MS]): from then on it is silent. */
fun wakeRingOver(elapsedMs: Long): Boolean = elapsedMs >= WAKE_RING_MAX_MS

// The sound starts this quiet (a share of the alarm volume the user set).
private const val WAKE_START_VOLUME = 0.06f

/**
 * What the phone does [elapsedMs] after the wake-up alarm started ringing: it vibrates from the
 * start, the sound comes in after [WAKE_VIBRATE_ONLY_MS] and rises gently over [WAKE_RISE_MS]
 * to the full alarm volume ([volume] is the share of it, null: no sound). After
 * [WAKE_ROUND_MS] a round ends: [WAKE_PAUSE_MS] quiet, then the next round, as long as it rings,
 * at most [WAKE_MAX_ROUNDS] rounds.
 */
data class WakeRingPhase(val vibrate: Boolean, val volume: Float?)

fun wakeRingPhase(elapsedMs: Long): WakeRingPhase {
    if (wakeRingOver(elapsedMs)) return WakeRingPhase(vibrate = false, volume = null)
    val t = elapsedMs.coerceAtLeast(0L) % (WAKE_ROUND_MS + WAKE_PAUSE_MS)
    if (t >= WAKE_ROUND_MS) return WakeRingPhase(vibrate = false, volume = null)
    if (t < WAKE_VIBRATE_ONLY_MS) return WakeRingPhase(vibrate = true, volume = null)
    val share = ((t - WAKE_VIBRATE_ONLY_MS).toFloat() / WAKE_RISE_MS).coerceIn(0f, 1f)
    // Eased in: the first seconds stay soft, the end is the full volume.
    val volume = WAKE_START_VOLUME + (1f - WAKE_START_VOLUME) * share * share
    return WakeRingPhase(vibrate = true, volume = volume)
}

/**
 * The sound the wake-up alarm rings with, from the setting [stored]: null (never chosen) is the
 * device's alarm sound, an empty text is "Nur Vibration", anything else the sound chosen.
 */
sealed class WakeSoundChoice {
    object DeviceAlarm : WakeSoundChoice()
    object VibrateOnly : WakeSoundChoice()
    data class Chosen(val uri: String) : WakeSoundChoice()

    companion object {
        fun of(stored: String?): WakeSoundChoice = when {
            stored == null -> DeviceAlarm
            stored.isEmpty() -> VibrateOnly
            else -> Chosen(stored)
        }
    }
}
