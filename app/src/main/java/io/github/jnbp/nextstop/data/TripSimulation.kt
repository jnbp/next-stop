package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * rv116: the engine of the simulated live trip of the developer options ("Simulierte Live-Fahrt"),
 * so the Live-Fahrt, its notification, the watch, the estimates ("~09:20" and "Warum geschätzt?"),
 * Plan B, "Wo bin ich?", changes and getting off can be tried at any hour. Pure: no Android, no
 * network, no clock of its own. Everything here runs in scenario time: second 0 is [SIM_BASE].
 *
 * A scenario (see SimScenarios.kt) is a plan of walks and rides of made-up runs between real,
 * neutral Berlin stations, and scripted events that change what the "provider" reports (delays,
 * live data gone, an implausible prognosis, a cancellation, a platform change) and where the
 * vehicles really are (the truth). From both come, at any second, the journey as the provider
 * would send it ([SimEngine.journey]) and where the traveller is ([SimEngine.position]): the
 * app's own logic (plausible, rideState, matchPosition, Plan B) turns them into what it shows,
 * exactly as with live data. The driver (ui/TripSimulationDriver.kt) maps scenario time onto the
 * phone's clock by shifting every time of the journey ([shiftedJourney]), as the app has no clock
 * of its own to inject; searches and runs of the simulated stops are answered here ([SimEngine.answer],
 * [SimEngine.course]) and never reach the network (see SimulatedSource).
 */

/** The start of every scenario's time: a Monday at 09:00 in Berlin. */
val SIM_BASE: OffsetDateTime = OffsetDateTime.parse("2026-03-02T09:00:00+01:00")

/** The mark in front of the ids of simulated stops, runs and journeys. */
const val SIM_PREFIX = "sim:"

/** True for an id of a simulated stop, run or journey. */
fun simId(id: String?): Boolean = id != null && id.startsWith(SIM_PREFIX)

/** True when [journey] is (or contains) a simulated trip: never refreshed, saved or counted. */
fun simulatedJourney(journey: Journey?): Boolean =
    journey != null && (simId(journey.keptId?.id) || journey.legs.any { simId(it.tripId) || simId(it.fromPlace?.id) || simId(it.toPlace?.id) })

/** A real station of the scenarios, by its [key] (the id of its stop is [SIM_PREFIX] + key). */
data class SimStop(val key: String, val name: String, val latitude: Double, val longitude: Double, val products: Set<String> = emptySet()) {
    val stop: Stop get() = Stop(SIM_PREFIX + key, name, latitude, longitude, null, products)
    val spot: Pair<Double, Double> get() = latitude to longitude
}

/** A call of a run at [stop], [minute] minutes after [SIM_BASE], from [platform]. */
data class SimCall(val stop: SimStop, val minute: Double, val platform: String? = null)

/**
 * A run of a line as the timetable has it. Its line also runs every [headwayMinutes] (0: this is
 * the last run, none after it), [runsBefore] times before and [runsAfter] times after: those runs
 * are what Plan B finds. A run of the family is named "[id]#k" (k -1, 1, 2 …).
 */
data class SimRide(
    val id: String,
    val line: String,
    val product: String,
    val direction: String,
    val calls: List<SimCall>,
    val headwayMinutes: Int = 10,
    val runsBefore: Int = 1,
    val runsAfter: Int = 3,
    /** The name the timetable gave the run where the app names it after another source (see Leg.timetableLine). */
    val timetableLine: String? = null,
)

/** One part of the traveller's plan. */
sealed interface SimPart {
    /** On foot from [from] to [to] for [minutes]. */
    data class Walk(val from: SimStop, val to: SimStop, val minutes: Int) : SimPart

    /** On the run [run] (a ride id or "id#k") from its call [board] to its call [alight]. */
    data class Ride(val run: String, val board: Int, val alight: Int) : SimPart
}

/** What an event changes. The calls are counted in the run from 0; a value holds from [fromCall] on. */
sealed interface SimChange {
    /** The vehicle really runs [seconds] late from [fromCall] on; with [reported], the provider says so too. */
    data class Delay(val run: String, val seconds: Int, val fromCall: Int = 0, val reported: Boolean = true) : SimChange

    /** The provider reports [seconds] (one per call from [fromCall], the last one going on), live; the vehicle is unchanged. */
    data class Reported(val run: String, val seconds: List<Int>, val fromCall: Int = 0) : SimChange

    /** The provider has only the timetable for [run]: no live data. */
    data class LiveMissing(val run: String) : SimChange

    /** The run [run] is cancelled. */
    data class Cancelled(val run: String) : SimChange

    /** The run leaves its call [call] from [platform] instead of the timetable's. */
    data class Platform(val run: String, val call: Int, val platform: String) : SimChange
}

/** What an event is, for its name in the developer options and the banner. */
enum class SimEventKind { Delay, LiveMissing, PassedTime, Implausible, ChangeBroken, Cancelled, Platform, EarlyArrival }

/** At [atSeconds] of scenario time, [changes] happen. */
data class SimEvent(val atSeconds: Int, val kind: SimEventKind, val changes: List<SimChange>)

/**
 * A scenario: its [rides] (the runs of the plan and others), the [plan] and the [events]; it
 * starts at [startSeconds]. With [formation], the train formation of its long-distance runs is
 * answered (see SimEngine.formation).
 */
data class SimScenario(
    val id: String,
    val rides: List<SimRide>,
    val plan: List<SimPart>,
    val events: List<SimEvent>,
    val startSeconds: Int,
    val formation: Boolean = false,
)

/** Where the traveller is, at a second of the scenario. */
enum class SimPhase { Before, Walking, Waiting, OnBoard, Missed, Arrived }

/** The traveller at a second of a scenario: where, how fast (m/s), doing what, in which part of the plan. */
data class SimPosition(val latitude: Double, val longitude: Double, val speed: Float, val phase: SimPhase, val part: Int)

/** The state of a run after the events so far: delays per call (truth and reported), live data, cancelled, platforms. */
data class SimRunState(
    val truth: List<Int>,
    val reported: List<Int>,
    val live: Boolean = true,
    val cancelled: Boolean = false,
    val platforms: Map<Int, String> = emptyMap(),
)

// Walking speed of the router's own walks (m/s) and how far it walks to another stop.
private const val SIM_WALK_SPEED = 1.2
private const val SIM_WALK_METERS = 450.0

// Minutes a change of the router's answers leaves at least.
private const val SIM_CHANGE_MINUTES = 3L

// The traveller needs this long at a stop before the vehicle leaves (s): arriving as it leaves is in time.
private const val SIM_BOARD_SECONDS = 0

// Answers of a search at most.
private const val SIM_ANSWERS = 6

/**
 * One run of a simulation: [scenario] with the plan of the moment (another one after Plan B was
 * taken, see [adopt]). Pure and cheap: every state is worked out anew from the events.
 */
class SimEngine(val scenario: SimScenario) {
    /** The plan the traveller follows now. */
    var plan: List<SimPart> = scenario.plan
        private set

    /** Counts the plans: the id of the journey goes with it. */
    var planVersion: Int = 0
        private set

    private val rides = scenario.rides.associateBy { it.id }

    /** The calls of [run] ("id" or "id#k"), or null where no such run exists. */
    fun calls(run: String): List<SimCall>? {
        val hash = run.indexOf('#')
        val ride = rides[if (hash < 0) run else run.substring(0, hash)] ?: return null
        if (hash < 0) return ride.calls
        val k = run.substring(hash + 1).toIntOrNull() ?: return null
        if (k == 0 || ride.headwayMinutes <= 0 || k < -ride.runsBefore || k > ride.runsAfter) return null
        return ride.calls.map { it.copy(minute = it.minute + k * ride.headwayMinutes) }
    }

    private fun rideOf(run: String): SimRide? = rides[run.substringBefore('#')]

    /** Every run of the scenario: each ride and the others of its line. */
    fun runs(): List<String> = scenario.rides.flatMap { ride ->
        if (ride.headwayMinutes <= 0) listOf(ride.id) else (-ride.runsBefore..ride.runsAfter).map { k -> if (k == 0) ride.id else "${ride.id}#$k" }
    }

    /** The states of the runs the events up to second [s] touched. */
    fun world(s: Int): Map<String, SimRunState> {
        val states = HashMap<String, SimRunState>()
        for (event in scenario.events.sortedBy { it.atSeconds }) {
            if (event.atSeconds > s) break
            for (change in event.changes) {
                val run = when (change) {
                    is SimChange.Delay -> change.run
                    is SimChange.Reported -> change.run
                    is SimChange.LiveMissing -> change.run
                    is SimChange.Cancelled -> change.run
                    is SimChange.Platform -> change.run
                }
                val size = calls(run)?.size ?: continue
                val now = states[run] ?: SimRunState(List(size) { 0 }, List(size) { 0 })
                states[run] = when (change) {
                    is SimChange.Delay -> now.copy(
                        truth = now.truth.mapIndexed { i, v -> if (i >= change.fromCall) change.seconds else v },
                        reported = if (change.reported) now.reported.mapIndexed { i, v -> if (i >= change.fromCall) change.seconds else v } else now.reported,
                    )
                    is SimChange.Reported -> now.copy(
                        reported = now.reported.mapIndexed { i, v ->
                            if (i < change.fromCall || change.seconds.isEmpty()) v else change.seconds[min(i - change.fromCall, change.seconds.lastIndex)]
                        },
                        live = true,
                    )
                    is SimChange.LiveMissing -> now.copy(live = false)
                    is SimChange.Cancelled -> now.copy(cancelled = true)
                    is SimChange.Platform -> now.copy(platforms = now.platforms + (change.call to change.platform))
                }
            }
        }
        return states
    }

    private fun state(world: Map<String, SimRunState>, run: String): SimRunState {
        world[run]?.let { return it }
        val size = calls(run)?.size ?: 0
        return SimRunState(List(size) { 0 }, List(size) { 0 })
    }

    /** The seconds of scenario time of [minute]. */
    private fun sec(minute: Double): Int = Math.round(minute * 60).toInt()

    /** The time of second [s] of the scenario. */
    fun at(s: Int): OffsetDateTime = SIM_BASE.plusSeconds(s.toLong())

    /** The second of the scenario of [time]. */
    fun secondOf(time: OffsetDateTime): Int = (time.toEpochSecond() - SIM_BASE.toEpochSecond()).toInt()

    /** Where the vehicle of [run] really is at its call [i] (s). */
    private fun truthAt(run: String, i: Int, world: Map<String, SimRunState>): Int {
        val call = calls(run)!![i]
        return sec(call.minute) + state(world, run).truth[i]
    }

    /** The leg of [run] from call [board] to [alight] as the provider reports it after [world]. */
    fun rideLeg(run: String, board: Int, alight: Int, world: Map<String, SimRunState>): Leg {
        val calls = calls(run)!!
        val ride = rideOf(run)!!
        val st = state(world, run)
        val stops = (board..alight).map { i ->
            val planned = at(sec(calls[i].minute))
            val shown = if (st.live) planned.plusSeconds(st.reported[i].toLong()) else planned
            Stopover(
                name = calls[i].stop.name,
                arrival = shown,
                departure = shown,
                place = calls[i].stop.stop,
                delaySeconds = if (st.live) st.reported[i] else null,
                plannedArrival = planned,
                plannedDeparture = planned,
            )
        }
        val from = calls[board]
        val to = calls[alight]
        return Leg(
            line = ride.line,
            product = ride.product,
            walking = false,
            from = from.stop.name,
            to = to.stop.name,
            departure = stops.first().departure!!,
            plannedDeparture = stops.first().plannedDeparture,
            arrival = stops.last().arrival!!,
            plannedArrival = stops.last().plannedArrival,
            departurePlatform = st.platforms[board] ?: from.platform,
            arrivalPlatform = st.platforms[alight] ?: to.platform,
            direction = ride.direction,
            cancelled = st.cancelled,
            realtime = st.live,
            path = (board..alight).map { calls[it].stop.spot },
            fromPlace = from.stop.stop,
            toPlace = to.stop.stop,
            stopovers = stops,
            tripId = SIM_PREFIX + scenario.id + ":" + run,
            plannedDeparturePlatform = from.platform,
            plannedArrivalPlatform = to.platform,
            timetableLine = ride.timetableLine,
        )
    }

    private fun walkLeg(from: SimStop, to: SimStop, start: OffsetDateTime, minutes: Long): Leg = Leg(
        line = null,
        product = "walking",
        walking = true,
        from = from.name,
        to = to.name,
        departure = start,
        plannedDeparture = start,
        arrival = start.plusMinutes(minutes),
        plannedArrival = start.plusMinutes(minutes),
        departurePlatform = null,
        arrivalPlatform = null,
        direction = null,
        cancelled = false,
        path = listOf(from.spot, to.spot),
        fromPlace = from.stop,
        toPlace = to.stop,
        walkMeters = simMeters(from.spot, to.spot).toInt(),
    )

    /** The legs of [parts] as the provider reports them after [world]; [id] the id the journey keeps. */
    fun journeyOf(parts: List<SimPart>, world: Map<String, SimRunState>, id: String? = null): Journey {
        val legs = ArrayList<Leg>()
        for ((index, part) in parts.withIndex()) {
            when (part) {
                is SimPart.Ride -> legs += rideLeg(part.run, part.board, part.alight, world)
                is SimPart.Walk -> {
                    val before = legs.lastOrNull()
                    val start = if (before != null) {
                        before.arrival
                    } else {
                        // A walk to the first ride: it ends a minute before the timetable's departure.
                        val next = parts.drop(index + 1).firstOrNull { it is SimPart.Ride } as SimPart.Ride?
                        val departure = next?.let { at(sec(calls(it.run)!![it.board].minute)) } ?: at(scenario.startSeconds)
                        departure.minusMinutes(part.minutes + 1L)
                    }
                    legs += walkLeg(part.from, part.to, start, part.minutes.toLong())
                }
            }
        }
        val journey = Journey(legs)
        return if (id == null) journey else journey.copy(keptId = KeptJourneyId(id, journeyRideShape(legs), loose = true))
    }

    /** The followed journey at second [s] as the provider would report it: the plan of the moment, its id kept whatever its times. */
    fun journey(s: Int): Journey = journeyOf(plan, world(s), SIM_PREFIX + scenario.id + ":" + planVersion)

    /** When the walk [part] of the plan starts by the truth, the walk before the first ride as planned. */
    private fun leadStart(index: Int): Int {
        val next = plan.drop(index + 1).firstOrNull { it is SimPart.Ride } as SimPart.Ride?
        val walk = plan[index] as SimPart.Walk
        val departure = next?.let { sec(calls(it.run)!![it.board].minute) } ?: scenario.startSeconds
        return departure - (walk.minutes + 1) * 60
    }

    /** Where the traveller really is at second [s]: they follow the plan by the truth, and stay where a ride left without them. */
    fun position(s: Int): SimPosition {
        val world = world(s)
        var ready = Int.MIN_VALUE
        var last: SimStop? = null
        for ((index, part) in plan.withIndex()) {
            when (part) {
                is SimPart.Walk -> {
                    val start = if (ready == Int.MIN_VALUE) leadStart(index) else ready
                    val end = start + part.minutes * 60
                    if (s < start) return SimPosition(part.from.latitude, part.from.longitude, 0f, if (index == 0) SimPhase.Before else SimPhase.Waiting, index)
                    if (s < end) {
                        val f = (s - start).toDouble() / (end - start)
                        val (lat, lon) = lerp(part.from.spot, part.to.spot, f)
                        return SimPosition(lat, lon, (simMeters(part.from.spot, part.to.spot) / (end - start)).toFloat(), SimPhase.Walking, index)
                    }
                    ready = end
                    last = part.to
                }
                is SimPart.Ride -> {
                    val calls = calls(part.run)!!
                    val board = calls[part.board].stop
                    val departs = truthAt(part.run, part.board, world)
                    val st = state(world, part.run)
                    if (st.cancelled || (ready != Int.MIN_VALUE && departs < ready + SIM_BOARD_SECONDS)) {
                        // Gone without the traveller: they stay at its stop.
                        return SimPosition(board.latitude, board.longitude, 0f, if (s < ready) SimPhase.Walking else SimPhase.Missed, index)
                    }
                    if (s < departs) return SimPosition(board.latitude, board.longitude, 0f, if (ready == Int.MIN_VALUE && index == 0) SimPhase.Before else SimPhase.Waiting, index)
                    val arrives = truthAt(part.run, part.alight, world)
                    if (s < arrives) {
                        for (i in part.board until part.alight) {
                            val a = truthAt(part.run, i, world)
                            val b = truthAt(part.run, i + 1, world)
                            if (s < b) {
                                val f = if (b > a) ((s - a).toDouble() / (b - a)).coerceIn(0.0, 1.0) else 1.0
                                val (lat, lon) = lerp(calls[i].stop.spot, calls[i + 1].stop.spot, f)
                                val speed = if (b > a && s >= a) simMeters(calls[i].stop.spot, calls[i + 1].stop.spot) / (b - a) else 0.0
                                return SimPosition(lat, lon, speed.toFloat(), SimPhase.OnBoard, index)
                            }
                        }
                    }
                    ready = arrives
                    last = calls[part.alight].stop
                }
            }
        }
        val end = last ?: return SimPosition(0.0, 0.0, 0f, SimPhase.Arrived, plan.size)
        return SimPosition(end.latitude, end.longitude, 0f, SimPhase.Arrived, plan.size)
    }

    /**
     * The seconds worth jumping to after [s]: the events, and when each ride of the plan really
     * leaves and arrives (a little before, to see the moment). Sorted, without doubles.
     */
    fun marks(s: Int): List<Int> {
        val world = world(Int.MAX_VALUE)
        val rideMarks = plan.filterIsInstance<SimPart.Ride>().flatMap { part ->
            listOf(truthAt(part.run, part.board, world) - 30, truthAt(part.run, part.alight, world) - 90)
        }
        return (scenario.events.map { it.atSeconds } + rideMarks).filter { it > s }.distinct().sorted()
    }

    /** The next second worth jumping to after [s] (see [marks]); null at the end. */
    fun nextMark(s: Int): Int? = marks(s).firstOrNull()

    /** The second at which the traveller arrives by the truth (or the last mark), for the end of the run. */
    fun endSeconds(): Int {
        val world = world(Int.MAX_VALUE)
        val last = plan.lastOrNull()
        val lastRide = plan.filterIsInstance<SimPart.Ride>().lastOrNull() ?: return scenario.startSeconds
        val arrives = truthAt(lastRide.run, lastRide.alight, world)
        return if (last is SimPart.Walk && plan.last() !== lastRide) arrives + last.minutes * 60 else arrives
    }

    /** The event that happened last at or before [s]; null before the first. */
    fun lastEvent(s: Int): SimEvent? = scenario.events.filter { it.atSeconds <= s }.maxByOrNull { it.atSeconds }

    /** The scenario's stop nearest to [stop]: itself where it is one, else one within a short walk; null else. */
    fun stopFor(stop: Stop): SimStop? {
        val all = scenario.rides.flatMap { ride -> ride.calls.map { it.stop } } +
            plan.filterIsInstance<SimPart.Walk>().flatMap { listOf(it.from, it.to) }
        if (simId(stop.id)) all.firstOrNull { SIM_PREFIX + it.key == stop.id }?.let { return it }
        val spot = stop.position ?: return null
        return all.minByOrNull { simMeters(it.spot, spot) }?.takeIf { simMeters(it.spot, spot) <= SIM_WALK_METERS * 3 }
    }

    /**
     * What a search from [from] to [to] leaving at [departure] finds at second [s] (Plan B, the
     * other ways at a change, the rescue): the runs of the scenario that are not cancelled, direct
     * or with one change, with a short walk before the first ride and between two where the stops
     * differ. In scenario time; the earliest arrivals first.
     */
    fun answer(from: Stop, to: Stop, departure: OffsetDateTime?, s: Int): List<Journey> {
        val start = stopFor(from) ?: return emptyList()
        val goal = stopFor(to) ?: return emptyList()
        val world = world(s)
        val leave = departure ?: at(s)
        val runs = runs().filter { !state(world, it).cancelled }
        val found = ArrayList<Journey>()
        // Before the first ride: a walk to a stop near the start.
        fun walkMinutes(a: SimStop, b: SimStop): Long = if (a.key == b.key) 0L else ceil(simMeters(a.spot, b.spot) / SIM_WALK_SPEED / 60.0).toLong() + 1
        fun near(a: SimStop, b: SimStop): Boolean = a.key == b.key || simMeters(a.spot, b.spot) <= SIM_WALK_METERS
        for (first in runs) {
            val calls1 = calls(first) ?: continue
            for (i in calls1.indices) {
                if (!near(start, calls1[i].stop)) continue
                val lead = walkMinutes(start, calls1[i].stop)
                for (j in i + 1 until calls1.size) {
                    val leg1 = rideLeg(first, i, j, world)
                    if (leg1.departure.isBefore(leave.plusMinutes(lead))) break
                    val head = if (lead > 0) listOf(walkLeg(start, calls1[i].stop, leg1.departure.minusMinutes(lead), lead)) else emptyList()
                    if (calls1[j].stop.key == goal.key) {
                        found += Journey(head + leg1)
                        continue
                    }
                    for (second in runs) {
                        if (rideOf(second)?.line == rideOf(first)?.line) continue
                        val calls2 = calls(second) ?: continue
                        for (k in calls2.indices) {
                            if (!near(calls1[j].stop, calls2[k].stop)) continue
                            val goalAt = (k + 1 until calls2.size).firstOrNull { calls2[it].stop.key == goal.key } ?: continue
                            val leg2 = rideLeg(second, k, goalAt, world)
                            val walk = walkMinutes(calls1[j].stop, calls2[k].stop)
                            if (leg2.departure.isBefore(leg1.arrival.plusMinutes(max(walk, SIM_CHANGE_MINUTES)))) continue
                            val middle = if (walk > 0) listOf(walkLeg(calls1[j].stop, calls2[k].stop, leg1.arrival, walk)) else emptyList()
                            found += Journey(head + leg1 + middle + leg2)
                        }
                    }
                }
            }
        }
        return found.distinctBy { it.id }
            .sortedWith(compareBy<Journey>({ it.arrival }, { it.transfers }, { it.departure }))
            // One journey per first run: its fastest way on.
            .distinctBy { it.rides.first().tripId }
            .take(SIM_ANSWERS)
            .sortedBy { it.departure }
    }

    /** The whole run [tripId] ("sim:<scenario>:<run>") as the provider reports it at second [s]; null for another. */
    fun course(tripId: String, s: Int): TripCourse? {
        val run = tripId.removePrefix(SIM_PREFIX + scenario.id + ":").takeIf { it != tripId } ?: return null
        val calls = calls(run) ?: return null
        val ride = rideOf(run) ?: return null
        val leg = rideLeg(run, 0, calls.lastIndex, world(s))
        return TripCourse(
            tripId = tripId,
            line = ride.line,
            product = ride.product,
            direction = ride.direction,
            stops = leg.stopovers,
            path = leg.path,
        )
    }

    /**
     * The plan of [journey] (in scenario time), taken where the traveller took another way (Plan B,
     * another connection at a change): its walks and the simulated runs of its rides. False, and
     * the plan unchanged, where a ride is not one of the scenario's runs.
     */
    fun adopt(journey: Journey): Boolean {
        val parts = ArrayList<SimPart>()
        for (leg in journey.legs) {
            if (leg.walking) {
                val from = leg.fromPlace?.let { stopFor(it) } ?: return false
                val to = leg.toPlace?.let { stopFor(it) } ?: return false
                val minutes = java.time.Duration.between(leg.departure, leg.arrival).toMinutes().toInt().coerceAtLeast(1)
                parts += SimPart.Walk(from, to, minutes)
                continue
            }
            val run = leg.tripId?.removePrefix(SIM_PREFIX + scenario.id + ":")?.takeIf { it != leg.tripId } ?: return false
            val calls = calls(run) ?: return false
            val board = calls.indexOfFirst { it.stop.name == leg.from }.takeIf { it >= 0 } ?: return false
            val alight = (board + 1 until calls.size).firstOrNull { calls[it].stop.name == leg.to } ?: return false
            parts += SimPart.Ride(run, board, alight)
        }
        if (parts.none { it is SimPart.Ride }) return false
        if (parts == plan) return true
        plan = parts
        planVersion++
        return true
    }

    /**
     * The train formation of a long-distance run of a scenario with [SimScenario.formation], at the
     * station [stationName]: ten cars, first class at the front; null for anything else.
     */
    fun formation(stationName: String): TrainFormation? {
        if (!scenario.formation) return null
        val call = scenario.rides.filter { it.product == "express" }.flatMap { it.calls }.firstOrNull { it.stop.name == stationName } ?: return null
        val sectors = listOf("A", "B", "C", "D", "E", "F").mapIndexed { i, name -> FormationSector(name, i * 70.0, (i + 1) * 70.0) }
        val cars = (0 until 10).map { i ->
            val start = 20.0 + i * 37.0
            val power = i == 0 || i == 9
            FormationCar(
                number = if (power) null else (i).toString(),
                start = start,
                end = start + 36.0,
                sector = sectors.firstOrNull { start + 18 >= it.start && start + 18 < it.end }?.name,
                kind = if (power) CarKind.PowerCar else CarKind.Passenger,
                firstClass = i in 1..2,
                secondClass = i >= 3 && !power,
                bistro = i == 3,
                closed = false,
            )
        }
        return TrainFormation(platform = call.platform, sectors = sectors, cars = cars, frontAtEnd = false, changed = false)
    }
}

/**
 * [journey] with every time moved by [seconds]: how the driver puts scenario time onto the clock
 * of the phone (and, with the opposite sign, takes a journey of the app back into scenario time).
 * The id a journey keeps stays (see KeptJourneyId.loose), so a shift is no new journey.
 */
fun shiftedJourney(journey: Journey, seconds: Long): Journey {
    if (seconds == 0L) return journey
    return journey.copy(legs = journey.legs.map { shiftedLeg(it, seconds) })
}

/** [course] with every time moved by [seconds] (see [shiftedJourney]). */
fun shiftedCourse(course: TripCourse, seconds: Long): TripCourse =
    if (seconds == 0L) course else course.copy(stops = course.stops.map { shiftedStop(it, seconds) })

private fun shiftedLeg(leg: Leg, seconds: Long): Leg = leg.copy(
    departure = leg.departure.plusSeconds(seconds),
    plannedDeparture = leg.plannedDeparture?.plusSeconds(seconds),
    arrival = leg.arrival.plusSeconds(seconds),
    plannedArrival = leg.plannedArrival?.plusSeconds(seconds),
    stopovers = leg.stopovers.map { shiftedStop(it, seconds) },
)

private fun shiftedStop(stop: Stopover, seconds: Long): Stopover = stop.copy(
    arrival = stop.arrival?.plusSeconds(seconds),
    departure = stop.departure?.plusSeconds(seconds),
    plannedArrival = stop.plannedArrival?.plusSeconds(seconds),
    plannedDeparture = stop.plannedDeparture?.plusSeconds(seconds),
)

/**
 * The clock of a simulation: scenario seconds from the phone's clock ([realMillis]), at [speed]
 * times real time, held while [paused]. Pure: the caller passes the time.
 */
class SimClock(startSeconds: Int, realMillis: Long, speed: Int = 1) {
    private var anchorReal = realMillis
    private var anchorSeconds = startSeconds.toDouble()

    /** How many times faster than real time the scenario runs (1, 10, 60). */
    var speed: Int = speed
        private set

    /** True while held. */
    var paused: Boolean = false
        private set

    /** The scenario second at [realMillis]. */
    fun seconds(realMillis: Long): Int = exact(realMillis).toInt()

    private fun exact(realMillis: Long): Double =
        if (paused) anchorSeconds else anchorSeconds + (realMillis - anchorReal).coerceAtLeast(0L) / 1000.0 * speed

    private fun rebase(realMillis: Long) {
        anchorSeconds = exact(realMillis)
        anchorReal = realMillis
    }

    fun setSpeed(value: Int, realMillis: Long) {
        rebase(realMillis)
        speed = value.coerceIn(1, 600)
    }

    fun pause(realMillis: Long) {
        rebase(realMillis)
        paused = true
    }

    fun resume(realMillis: Long) {
        rebase(realMillis)
        paused = false
    }

    /** Goes to scenario second [seconds] at once (forward or back). */
    fun jump(seconds: Int, realMillis: Long) {
        anchorSeconds = seconds.toDouble()
        anchorReal = realMillis
    }

    /**
     * The shift (s) that puts the scenario onto the phone's clock at [realMillis]: a time t of the
     * scenario shows as t + shift. Whole seconds.
     */
    fun shift(realMillis: Long): Long = realMillis / 1000 - (SIM_BASE.toEpochSecond() + seconds(realMillis))
}

/** The distance between two points (m). */
private fun simMeters(a: Pair<Double, Double>, b: Pair<Double, Double>): Double {
    val r = 6_371_000.0
    val dLat = Math.toRadians(b.first - a.first)
    val dLon = Math.toRadians(b.second - a.second)
    val h = sin(dLat / 2) * sin(dLat / 2) + cos(Math.toRadians(a.first)) * cos(Math.toRadians(b.first)) * sin(dLon / 2) * sin(dLon / 2)
    return 2 * r * asin(sqrt(min(1.0, abs(h))))
}

private fun lerp(a: Pair<Double, Double>, b: Pair<Double, Double>, f: Double): Pair<Double, Double> =
    (a.first + (b.first - a.first) * f) to (a.second + (b.second - a.second) * f)

/**
 * What answers for the simulated trip in place of the network while a simulation runs (set by
 * the driver): searches from or to a simulated stop, the runs of simulated rides and the train
 * formation at their stations. Without a simulation such requests find nothing; they never reach
 * a provider (see RoutingSource, TrainFormationSource).
 */
interface SimAnswers {
    fun journeys(from: Stop, to: Stop, departure: OffsetDateTime?): List<Journey>
    fun course(tripId: String): TripCourse?
    fun formation(request: FormationRequest): TrainFormation?
}

/** The answers of the running simulation; null without one. */
object SimulatedSource {
    @Volatile
    var answers: SimAnswers? = null

    /** True when a request for [from]/[to] belongs to the simulation: it is answered here, never by the network. */
    fun owns(vararg ids: String?): Boolean = ids.any { simId(it) }
}
