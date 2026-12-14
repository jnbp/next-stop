package io.github.jnbp.nextstop.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.jnbp.nextstop.data.AppPrefs
import io.github.jnbp.nextstop.data.CompanionPosition
import io.github.jnbp.nextstop.data.DiagLog
import io.github.jnbp.nextstop.data.FormationRequest
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.PositionSample
import io.github.jnbp.nextstop.data.RideTracker
import io.github.jnbp.nextstop.data.SimAnswers
import io.github.jnbp.nextstop.data.SimClock
import io.github.jnbp.nextstop.data.SimEngine
import io.github.jnbp.nextstop.data.SimEventKind
import io.github.jnbp.nextstop.data.SimPhase
import io.github.jnbp.nextstop.data.SimScenarios
import io.github.jnbp.nextstop.data.SimulatedSource
import io.github.jnbp.nextstop.data.Stop
import io.github.jnbp.nextstop.data.TrainFormation
import io.github.jnbp.nextstop.data.TripCourse
import io.github.jnbp.nextstop.data.TripProgressPin
import io.github.jnbp.nextstop.data.journeysCarryRealtime
import io.github.jnbp.nextstop.data.shiftedCourse
import io.github.jnbp.nextstop.data.shiftedJourney
import io.github.jnbp.nextstop.data.simulatedJourney
import java.time.OffsetDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/*
 * rv116: the driver of the simulated live trip ("Simulierte Live-Fahrt", developer options). It
 * runs a scenario of SimEngine (data/TripSimulation.kt) on the app's own seams, without a fork of
 * any screen:
 *  - the trip: the scenario's journey is the followed trip (TripState.journey), its times put onto
 *    the phone's clock (the app reads the clock everywhere, so the scenario's clock is laid onto it
 *    by a shift of every time: at 10x the journey moves 9 s earlier each second, paused it moves later);
 *    it has no handle to refresh, so the app and the trip service never ask a provider for it;
 *  - the position: a sample per tick into the companion's matching (CompanionLocation.simulated),
 *    as the GPS would bring it; the GPS itself is not started for a simulated trip;
 *  - the searches and runs: RoutingSource and TrainFormationSource answer simulated stops and runs
 *    from here (SimulatedSource), never from the network;
 *  - a way taken on the trip (Plan B, another connection, the rescue) becomes the scenario's plan.
 * Only in the front (the battery rule): in the background the scenario holds and goes on on return.
 * Nothing is stored: the simulation ends with the process, is never resumed after an update, never
 * counted in the statistics (TripStats) and never kept as the trip's mark (TripMark).
 *
 * Entry points for tests and the watch walkthrough: [start], [nextEvent], [jump], [stop] (same
 * process), or from adb (see TripSimulationReceiver): action io.github.jnbp.nextstop.debug.SIMULATE_TRIP
 * with --es scenario berlin-change, and io.github.jnbp.nextstop.debug.SIMULATE_TRIP_STOP.
 */
object TripSimulation {
    private const val TAG = "TripSimulation"

    // One tick of the driver (ms): the trip, the position, the status.
    private const val TICK_MILLIS = 1_000L

    /** The speeds offered: real time, ten and sixty times as fast. */
    val SPEEDS = listOf(1, 10, 60)

    /** What the simulation is doing, for the developer options, the banner and tests; null while none runs. */
    data class Status(
        val scenarioId: String,
        /** The second of the scenario (0 is 09:00 of the scenario's day). */
        val seconds: Int,
        val speed: Int,
        val paused: Boolean,
        val phase: SimPhase,
        /** The kind of the event that happened last; null before the first. */
        val lastEvent: SimEventKind?,
        /** True while there is something left to jump to. */
        val hasNext: Boolean,
    )

    private val state = MutableStateFlow<Status?>(null)

    /** The simulation of the moment; null while none runs. */
    val status: StateFlow<Status?> get() = state

    /** True while a simulation runs: its trip, its positions and its answers are the app's. */
    val active: Boolean get() = engine != null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val lock = Any()

    @Volatile
    private var engine: SimEngine? = null
    @Volatile
    private var clock: SimClock? = null
    @Volatile
    private var shift: Long = 0L
    private var written: Journey? = null
    private var job: Job? = null
    // Paused by the user, not by the app going to the background.
    private var held = false

    /** What the simulation answers in place of the network (see SimulatedSource). */
    private val answers = object : SimAnswers {
        override fun journeys(from: Stop, to: Stop, departure: OffsetDateTime?): List<Journey> = synchronized(lock) {
            val sim = engine ?: return emptyList()
            val by = shift
            val s = clock?.seconds(System.currentTimeMillis()) ?: return emptyList()
            sim.answer(from, to, departure?.minusSeconds(by), s).map { shiftedJourney(it, by) }
        }

        override fun course(tripId: String): TripCourse? = synchronized(lock) {
            val sim = engine ?: return null
            val s = clock?.seconds(System.currentTimeMillis()) ?: return null
            sim.course(tripId, s)?.let { shiftedCourse(it, shift) }
        }

        override fun formation(request: FormationRequest): TrainFormation? = engine?.formation(request.stationName)
    }

    /**
     * Starts the scenario [scenarioId] at [speed] as the followed trip and opens it. A trip of the
     * traveller that runs is ended only with [replaceTrip] (its statistics kept as with "Beenden");
     * else nothing starts. False where nothing started (no such scenario, a trip runs). On the main thread.
     */
    fun start(context: Context, scenarioId: String, speed: Int = 1, replaceTrip: Boolean = false): Boolean {
        val scenario = SimScenarios.byId(scenarioId) ?: return false
        val app = context.applicationContext
        val followed = TripState.journey.value
        if (followed != null && !simulatedJourney(followed)) {
            if (!replaceTrip) return false
            endFollowedTrip(app)
        }
        halt(app, endTrip = false)
        // The GPS of a real trip this one takes the place of goes off (its service runs on for the
        // simulated trip): no real position is matched against the made-up trip, and no GPS runs for it.
        CompanionLocation.stop()
        val now = System.currentTimeMillis()
        synchronized(lock) {
            engine = SimEngine(scenario)
            clock = SimClock(scenario.startSeconds, now, speed.coerceIn(1, 600))
            shift = clock!!.shift(now)
        }
        held = false
        SimulatedSource.answers = answers
        // A trip of its own: none of the last trip's extras, a fresh "Wo bin ich?".
        TripProgressPin.clear()
        ReplacementRuns.clear()
        ConnectionRescue.clear()
        TripState.everyMinute.value = false
        TripState.shortcutAlert.value = false
        written = null
        tick(app)
        if (tripNotificationsAllowed(app)) startTripService(app)
        TripState.openRequested.value = true
        DiagLog.i(TAG) { "simulation $scenarioId started at ${speed}x" }
        job = scope.launch { run(app) }
        return true
    }

    /** Ends the simulation and its trip (as "Beenden" of the trip, without statistics). */
    fun stop(context: Context) {
        halt(context.applicationContext, endTrip = true)
    }

    /** Holds the scenario's clock: the trip stands still (its times move with the phone's clock). */
    fun pause() {
        held = true
        clock?.pause(System.currentTimeMillis())
        publish()
    }

    /** Lets the scenario's clock run again. */
    fun resume() {
        held = false
        clock?.resume(System.currentTimeMillis())
        publish()
    }

    /** Runs the scenario at [speed] times real time. */
    fun setSpeed(speed: Int) {
        clock?.setSpeed(speed, System.currentTimeMillis())
        publish()
    }

    /** Jumps to the next event or the next departure or arrival of a ride (see SimEngine.marks); false at the end. */
    fun nextEvent(context: Context): Boolean {
        val sim = engine ?: return false
        val now = System.currentTimeMillis()
        val target = sim.nextMark(clock?.seconds(now) ?: return false) ?: return false
        jump(context, target)
        return true
    }

    /** Jumps to second [seconds] of the scenario (0 is its 09:00), forward or back. */
    fun jump(context: Context, seconds: Int) {
        clock?.jump(seconds, System.currentTimeMillis())
        tick(context.applicationContext)
    }

    /** The loop of the driver: a tick per second while the app is in front. */
    private suspend fun run(context: Context) {
        while (engine != null) {
            if (!AppVisibility.visible.value) {
                // The battery rule: in the background the scenario holds, and goes on in front.
                clock?.pause(System.currentTimeMillis())
                AppVisibility.awaitVisible()
                if (!held) clock?.resume(System.currentTimeMillis())
            }
            tick(context)
            delay(TICK_MILLIS)
        }
    }

    /** One step: a way taken is adopted, the trip and the position follow the scenario's clock. */
    private fun tick(context: Context) {
        val sim = engine ?: return
        val time = clock ?: return
        val now = System.currentTimeMillis()
        val current = TripState.journey.value
        val before = written
        if (before != null && current !== before) {
            when {
                // Ended on the trip ("Beenden", the watch, the notification): the simulation ends with it.
                current == null -> {
                    halt(context, endTrip = false)
                    return
                }
                // Another way of the scenario taken (Plan B, another connection): the new plan.
                simulatedJourney(current) -> synchronized(lock) {
                    if (!sim.adopt(shiftedJourney(current, -shift))) DiagLog.w(TAG) { "way taken is no way of the scenario" }
                }
                // A real trip took its place: the simulation steps aside, the trip stays.
                else -> {
                    halt(context, endTrip = false)
                    return
                }
            }
        }
        val s: Int
        val journey: Journey
        synchronized(lock) {
            s = time.seconds(now)
            shift = time.shift(now)
            journey = shiftedJourney(sim.journey(s), shift)
        }
        TripState.journey.value = journey
        written = TripState.journey.value
        LiveFreshness.mark(LiveSource.Trip, journeysCarryRealtime(listOf(journey)))
        val position = sim.position(s)
        if (position.phase != SimPhase.Arrived || position.latitude != 0.0) {
            CompanionLocation.simulated(
                context,
                PositionSample(
                    latitude = position.latitude,
                    longitude = position.longitude,
                    accuracy = SAMPLE_ACCURACY,
                    speed = position.speed,
                    atMillis = now,
                ),
            )
        }
        publish(s, position.phase)
    }

    private fun publish(seconds: Int? = null, phase: SimPhase? = null) {
        val sim = engine ?: return
        val time = clock ?: return
        val s = seconds ?: time.seconds(System.currentTimeMillis())
        state.value = Status(
            scenarioId = sim.scenario.id,
            seconds = s,
            speed = time.speed,
            paused = time.paused,
            phase = phase ?: state.value?.phase ?: SimPhase.Before,
            lastEvent = sim.lastEvent(s)?.kind,
            hasNext = sim.nextMark(s) != null,
        )
    }

    /** Stops the driver; with [endTrip] its trip ends too. Positions and answers of the simulation go. */
    private fun halt(context: Context, endTrip: Boolean) {
        val was = engine != null
        job?.cancel()
        job = null
        synchronized(lock) {
            engine = null
            clock = null
        }
        SimulatedSource.answers = null
        state.value = null
        written = null
        if (!was) return
        if (endTrip && simulatedJourney(TripState.journey.value)) endFollowedTrip(context)
        // The positions of the simulation must not stand for the traveller's.
        CompanionPosition.clear()
        RideTracker.clear()
        TripProgressPin.clear()
        // A real trip that took the place of the simulation gets its own positions again.
        if (TripState.journey.value?.let { !simulatedJourney(it) } == true && TripState.serviceRunning.value) CompanionLocation.start(context)
        DiagLog.i(TAG) { "simulation ended" }
    }

    // The accuracy of a simulated position (m): a good fix outdoors.
    private const val SAMPLE_ACCURACY = 8f
}

/**
 * rv116: the simulated live trip from adb, for the UI walkthroughs of the phone and the watch
 * (wear: wearPairedPhoneTrip, docs/ui-walkthrough.md "Watch"). Protected three ways: the receiver
 * is exported but asks for android.permission.DUMP, which only the shell and the system hold (no
 * other app can send to it); it acts only in a debug build or with the hidden developer options
 * unlocked; and the simulation itself runs only while the app is in front (it holds in the background).
 *
 * [ACTION_SIMULATE_TRIP]: extra "scenario" (default [DEFAULT_SIM_SCENARIO]; see SimScenarios),
 * "speed" (1, 10, 60; default 1), "replace" (default true: a trip that runs makes room), or
 * "command" next / pause / resume / speed for the running simulation. [ACTION_SIMULATE_TRIP_STOP]
 * ends it. The result code is 1 where the command did something, 0 else.
 *   adb shell am start -n io.github.jnbp.nextstop/.MainActivity
 *   adb shell am broadcast -a io.github.jnbp.nextstop.debug.SIMULATE_TRIP -p io.github.jnbp.nextstop --es scenario berlin-change
 *   adb shell am broadcast -a io.github.jnbp.nextstop.debug.SIMULATE_TRIP_STOP -p io.github.jnbp.nextstop
 */
class TripSimulationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != ACTION_SIMULATE_TRIP && action != ACTION_SIMULATE_TRIP_STOP) return
        if (!io.github.jnbp.nextstop.BuildConfig.DEBUG && !AppPrefs(context).developerOptions) {
            DiagLog.w("TripSimulation") { "adb command refused: developer options locked" }
            resultCode = 0
            return
        }
        if (!AppVisibility.visible.value) DiagLog.w("TripSimulation") { "adb command with the app in the background: the simulation holds until it is in front" }
        val done = if (action == ACTION_SIMULATE_TRIP_STOP) {
            TripSimulation.active.also { TripSimulation.stop(context) }
        } else {
            when (intent.getStringExtra("command") ?: "start") {
                "start" -> TripSimulation.start(
                    context,
                    intent.getStringExtra("scenario") ?: DEFAULT_SIM_SCENARIO,
                    intent.getIntExtra("speed", 1),
                    intent.getBooleanExtra("replace", true),
                )
                "next" -> TripSimulation.nextEvent(context)
                "pause" -> TripSimulation.active.also { TripSimulation.pause() }
                "resume" -> TripSimulation.active.also { TripSimulation.resume() }
                "speed" -> TripSimulation.active.also { TripSimulation.setSpeed(intent.getIntExtra("speed", 1)) }
                else -> false
            }
        }
        resultCode = if (done) 1 else 0
    }
}

/** The actions of [TripSimulationReceiver]: start (or steer) the simulated live trip, and end it. */
const val ACTION_SIMULATE_TRIP = "io.github.jnbp.nextstop.debug.SIMULATE_TRIP"
const val ACTION_SIMULATE_TRIP_STOP = "io.github.jnbp.nextstop.debug.SIMULATE_TRIP_STOP"

/** The scenario of a start from adb without one: the one the watch walkthrough expects. */
const val DEFAULT_SIM_SCENARIO = "berlin-change"
