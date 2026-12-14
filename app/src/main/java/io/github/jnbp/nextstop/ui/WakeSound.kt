package io.github.jnbp.nextstop.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import io.github.jnbp.nextstop.data.AppPrefs
import io.github.jnbp.nextstop.data.DiagLog
import io.github.jnbp.nextstop.data.WAKE_PAUSE_MS
import io.github.jnbp.nextstop.data.WAKE_ROUND_MS
import io.github.jnbp.nextstop.data.WakeSoundChoice
import io.github.jnbp.nextstop.data.wakeRingOver
import io.github.jnbp.nextstop.data.wakeRingPhase

/**
 * The ringing of the wake-up alarm on the phone, played by the app itself like an alarm clock
 * (not by the notification, whose sound Android plays once at most and may lower or leave out):
 * vibration first, after 15 s the alarm sound on the stream of alarms, rising gently to the
 * alarm volume, in rounds (see [wakeRingPhase]) until [stop]. On the stream of alarms it rings
 * in silent and vibrate mode as alarm clocks do; Do Not Disturb lets it through where alarms
 * are allowed. A partial wake lock keeps the timeline going with the screen off. During a phone
 * call (or while one rings) only the vibration goes on. After [io.github.jnbp.nextstop.data.WAKE_MAX_ROUNDS]
 * rounds it falls silent by itself and lets go of the wake lock, until [stop] and the next [start].
 */
object WakeSound {
    private const val TAG = "WakeSound"
    private const val TICK_MS = 250L
    private val VIBRATION = longArrayOf(0, 800, 400, 800, 400, 800, 1200)

    private val main = Handler(Looper.getMainLooper())
    private var startedAt = 0L
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var vibrating = false
    private var wakeLock: PowerManager.WakeLock? = null
    private var focus: AudioFocusRequest? = null
    private var choice: WakeSoundChoice = WakeSoundChoice.DeviceAlarm
    private var app: Context? = null
    private var round = -1L
    // No sound could be opened in this ringing: not tried again four times a second.
    private var soundFailed = false

    private val alarmAttributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    /** True while a ringing runs (also in the quiet pause between rounds). */
    @Volatile
    var running: Boolean = false
        private set

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            val elapsed = SystemClock.elapsedRealtime() - startedAt
            if (wakeRingOver(elapsed)) {
                // Rung its longest: silent, and the device may sleep. Still "running", so the
                // rings of every minute do not start it again; stop() ends it for good.
                silence()
                DiagLog.i(TAG) { "rang its longest" }
                return
            }
            apply(elapsed)
            main.postDelayed(this, TICK_MS)
        }
    }

    /** Starts ringing, from the start of the timeline; a ringing that runs goes on as it is. */
    fun start(context: Context) {
        val appContext = context.applicationContext
        main.post {
            if (running) return@post
            app = appContext
            choice = WakeSoundChoice.of(AppPrefs(appContext).wakeAlarmSound)
            startedAt = SystemClock.elapsedRealtime()
            running = true
            round = -1L
            soundFailed = false
            holdWake(appContext)
            DiagLog.i(TAG) { "starts" }
            tick.run()
        }
    }

    /** Stops the sound and the vibration at once and lets go of everything. */
    fun stop() {
        main.post {
            if (!running) return@post
            running = false
            silence()
            wakeLock = null
            app = null
            DiagLog.i(TAG) { "stops" }
        }
    }

    // No sound, no vibration, no wake lock, no ticks.
    private fun silence() {
        main.removeCallbacks(tick)
        releasePlayer()
        stopVibration()
        wakeLock?.let { if (it.isHeld) it.release() }
    }

    private fun apply(elapsed: Long) {
        val context = app ?: return
        // Each round holds the device awake for itself (the lock times out, never held for good).
        val thisRound = elapsed / (WAKE_ROUND_MS + WAKE_PAUSE_MS)
        if (thisRound != round) {
            round = thisRound
            wakeLock?.acquire(WAKE_ROUND_MS + WAKE_PAUSE_MS + 30_000L)
        }
        val phase = wakeRingPhase(elapsed)
        if (phase.vibrate) startVibration(context) else stopVibration()
        val volume = phase.volume
        if (volume == null || choice == WakeSoundChoice.VibrateOnly || inCall(context)) {
            releasePlayer()
        } else {
            val playing = player ?: if (soundFailed) null else openPlayer(context).also { player = it; soundFailed = it == null }
            playing?.setVolume(volume, volume)
        }
    }

    // The chosen sound, else the alarm sound of the device, else any default sound there is.
    private fun openPlayer(context: Context): MediaPlayer? {
        val chosen = (choice as? WakeSoundChoice.Chosen)?.uri?.let(Uri::parse)
        val candidates = listOfNotNull(
            chosen,
            RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_ALARM),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
        ).distinct()
        requestFocus(context)
        for (uri in candidates) {
            val made = MediaPlayer()
            try {
                made.setAudioAttributes(alarmAttributes)
                made.setDataSource(context, uri)
                made.isLooping = true
                made.setVolume(0f, 0f)
                made.prepare()
                made.start()
                return made
            } catch (e: Exception) {
                DiagLog.w(TAG) { "sound not playable: ${e.javaClass.simpleName}" }
                made.release()
            }
        }
        abandonFocus()
        return null
    }

    // A phone call runs or rings: the alarm does not ring into it (the vibration goes on).
    private fun inCall(context: Context): Boolean = when (context.getSystemService(AudioManager::class.java)?.mode) {
        AudioManager.MODE_IN_CALL, AudioManager.MODE_IN_COMMUNICATION, AudioManager.MODE_RINGTONE -> true
        else -> false
    }

    private fun releasePlayer() {
        player?.let {
            try {
                it.stop()
            } catch (e: IllegalStateException) {
                // Not started: released all the same.
            }
            it.release()
        }
        player = null
        abandonFocus()
    }

    private fun requestFocus(context: Context) {
        if (focus != null) return
        val manager = context.getSystemService(AudioManager::class.java) ?: return
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(alarmAttributes)
            .build()
        manager.requestAudioFocus(request)
        focus = request
    }

    private fun abandonFocus() {
        val request = focus ?: return
        app?.getSystemService(AudioManager::class.java)?.abandonAudioFocusRequest(request)
        focus = null
    }

    private fun startVibration(context: Context) {
        if (vibrating) return
        val device = vibrator ?: context.getSystemService(VibratorManager::class.java)?.defaultVibrator?.also { vibrator = it }
        if (device == null || !device.hasVibrator()) return
        val effect = VibrationEffect.createWaveform(VIBRATION, 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            device.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            @Suppress("DEPRECATION")
            device.vibrate(effect, alarmAttributes)
        }
        vibrating = true
    }

    private fun stopVibration() {
        if (!vibrating) return
        vibrator?.cancel()
        vibrating = false
    }

    private fun holdWake(context: Context) {
        val power = context.getSystemService(PowerManager::class.java) ?: return
        // Taken with a time-out at the start of every round (see apply).
        wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "nextstop:wake-alarm").apply { setReferenceCounted(false) }
    }
}
