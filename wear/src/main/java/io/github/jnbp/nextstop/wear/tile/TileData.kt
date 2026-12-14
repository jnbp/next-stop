package io.github.jnbp.nextstop.wear.tile

import android.content.Context
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import io.github.jnbp.nextstop.wear.R
import io.github.jnbp.nextstop.wear.complication.AutoMode
import io.github.jnbp.nextstop.wear.complication.GONE_GRACE_MILLIS
import io.github.jnbp.nextstop.wear.complication.NearestStop
import io.github.jnbp.nextstop.wear.complication.autoMode
import io.github.jnbp.nextstop.wear.complication.keptIsFresh
import io.github.jnbp.nextstop.wear.complication.loadOrNull
import io.github.jnbp.nextstop.wear.data.AutoAppointment
import io.github.jnbp.nextstop.wear.data.AutoInputs
import io.github.jnbp.nextstop.wear.data.AutoKind
import io.github.jnbp.nextstop.wear.data.AutoPoint
import io.github.jnbp.nextstop.wear.data.AutoPosition
import io.github.jnbp.nextstop.wear.data.AutoStop
import io.github.jnbp.nextstop.wear.data.Departure
import io.github.jnbp.nextstop.wear.data.DepartureCache
import io.github.jnbp.nextstop.wear.data.Journey
import io.github.jnbp.nextstop.wear.data.Place
import io.github.jnbp.nextstop.wear.data.Position
import io.github.jnbp.nextstop.wear.data.StepKind
import io.github.jnbp.nextstop.wear.data.SyncedAppointment
import io.github.jnbp.nextstop.wear.data.SyncedPlace
import io.github.jnbp.nextstop.wear.data.SyncedPlaces
import io.github.jnbp.nextstop.wear.data.TransitRouter
import io.github.jnbp.nextstop.wear.data.TripSnapshot
import io.github.jnbp.nextstop.wear.data.WatchStore
import io.github.jnbp.nextstop.wear.data.autoFreshPosition
import io.github.jnbp.nextstop.wear.data.decideAuto
import io.github.jnbp.nextstop.wear.data.habitOf
import io.github.jnbp.nextstop.wear.data.habitSaved
import io.github.jnbp.nextstop.wear.data.habitUses
import io.github.jnbp.nextstop.wear.data.currentPosition
import io.github.jnbp.nextstop.wear.data.metresBetween
import io.github.jnbp.nextstop.wear.data.nextAppointment
import io.github.jnbp.nextstop.wear.ui.positionPlace

/*
 * What the tiles and the complication "Automatisch" show (r34tiles), loaded as the app and the
 * complications load it: journeys and departures through TransitRouter (the phone first, else
 * BVG or Transitous), the nearest stop kept by NearestStop, appointments as the phone sent them
 * (only where its calendar may be read), the position only as known (no fix of its own, no
 * continuous location). Each load is capped by loadOrNull.
 */

/**
 * The journeys a tile showed, so its "Starten" starts the one shown without a new search, and
 * the complication "Automatisch" shows them without a search of its own (r35compl, battery).
 */
internal object TileJourneys {
    private val shown = ConcurrentHashMap<String, List<Journey>>()
    private val keptAt = ConcurrentHashMap<String, Long>()

    fun put(target: Place, journeys: List<Journey>, now: Long = System.currentTimeMillis()) {
        if (shown.size > MAX_KEPT) {
            shown.clear()
            keptAt.clear()
        }
        shown[target.id] = journeys
        keptAt[target.id] = now
    }

    /** The journeys to [target] kept moments ago (keptWayUsable) that have not left at [now]; empty when none. */
    fun kept(target: Place, now: Long): List<Journey> {
        val at = keptAt[target.id] ?: return emptyList()
        if (!keptWayUsable(at, now)) return emptyList()
        return shown[target.id].orEmpty().filter { it.departure >= now - GONE_GRACE_MILLIS }.sortedBy { it.departure }
    }

    /** The first journey to [target] shown that has not left at [now]; null when none is kept (the process was gone). */
    fun next(target: Place, now: Long = System.currentTimeMillis()): Journey? =
        shown[target.id]?.firstOrNull { it.departure >= now - GONE_GRACE_MILLIS }

    private const val MAX_KEPT = 16
}

/** The journeys from where the watch is to a destination. */
internal sealed interface Way {
    class Found(val journeys: List<Journey>) : Way
    data object NoPosition : Way
    data object Failed : Way
}

/** The departures of [stop] ([metres] away): [pale] when kept from earlier (offline, [keptAt]); null departures when none could be loaded. */
internal class Board(val stop: Place?, val metres: Int?, val departures: List<Departure>?, val pale: Boolean, val keptAt: Long = 0L)

/** The next appointment with a place: [place] its location found, [journeys] and [leave] the way there where one was found. */
internal class AppointmentWay(val appointment: SyncedAppointment, val place: Place?, val journeys: List<Journey>, val leave: AppointmentLeave?) {
    val journey: Journey? get() = leave?.let { journeys.getOrNull(it.index) }
}

/** What the automatic tile and complication show, with its data. */
internal sealed interface AutoShown {
    class Trip(val trip: TripSnapshot) : AutoShown
    class Appointment(val way: AppointmentWay) : AutoShown
    /** The way to work in the morning ([toWork]) or home in the evening. */
    class Commute(val target: SyncedPlace, val toWork: Boolean, val journeys: List<Journey>) : AutoShown

    /** The way the user usually takes at this time (a habit of the phone), to [target] shown as [label]. */
    class Habit(val target: Place, val label: String, val journeys: List<Journey>) : AutoShown

    /** The departures nearby; [here] when the watch is at that stop or near home ("An <Stop>"). */
    class Nearby(val board: Board, val here: Boolean = false) : AutoShown
}

/**
 * The automatic choice up to the departures nearby: [shown] where it is something else, else
 * null, with [here] when those are the departures of the stop the watch is at or near home.
 */
internal class AutoBefore(val shown: AutoShown?, val here: Boolean = false)

internal object TileData {
    // The places the locations of appointments resolved to, while the process lives (as the phone's widget).
    private val resolved = ConcurrentHashMap<String, Place>()

    /** True when [trip] is followed and shown (not arrived, not stale), as the complications decide. */
    fun tripRunning(trip: TripSnapshot, now: Long): Boolean =
        autoMode(trip.active, trip.kind == StepKind.Arrived, trip.stale(now)) == AutoMode.Trip

    /** Home and work among the favourites and saved places of the phone. */
    fun homeAndWork(places: SyncedPlaces): Pair<SyncedPlace?, SyncedPlace?> {
        val all = places.favorites + places.saved
        return all.firstOrNull { it.icon == "Home" } to all.firstOrNull { it.icon == "Work" }
    }

    /**
     * The journeys from where the watch is to [target], leaving from now on (kept for "Starten");
     * [offline]: only those a tile kept (TileJourneys), never a search.
     */
    suspend fun way(context: Context, target: Place, results: Int, now: Long, offline: Boolean = false): Way {
        if (offline) return TileJourneys.kept(target, now).let { if (it.isEmpty()) Way.Failed else Way.Found(it) }
        val position = currentPosition(context, waitForFix = false) ?: return Way.NoPosition
        val journeys = journeysFrom(context, position, target, results, now) ?: return Way.Failed
        if (journeys.isEmpty()) return Way.Failed
        TileJourneys.put(target, journeys, now)
        return Way.Found(journeys)
    }

    private suspend fun journeysFrom(context: Context, position: Position, target: Place, results: Int, now: Long): List<Journey>? {
        val from = positionPlace(position.latitude, position.longitude, context.getString(R.string.my_position))
        return loadOrNull("tile journeys") { TransitRouter.journeys(context, from, target, results, WatchStore.comfort.value) }
            ?.filter { it.legs.isNotEmpty() && it.departure >= now - GONE_GRACE_MILLIS }
            ?.sortedBy { it.departure }
    }

    /** The nearest stop (as kept by NearestStop, no fix of its own) with its board. */
    suspend fun nearby(context: Context, now: Long): Board {
        val stop = NearestStop.find(context, now) ?: return Board(null, null, null, pale = false)
        val position = currentPosition(context, waitForFix = false)
        val lat = stop.latitude
        val lon = stop.longitude
        val metres = if (position != null && lat != null && lon != null) {
            metresBetween(position.latitude, position.longitude, lat, lon)
        } else {
            stop.distanceMeters
        }
        return board(context, stop, metres, now)
    }

    /** The board of [stop]: what the app kept moments ago, else loaded now, else kept from earlier (pale). */
    suspend fun board(context: Context, stop: Place, metres: Int?, now: Long): Board {
        val kept = DepartureCache.get(context, stop.id)?.takeIf { keptIsFresh(it.timeMillis, now) }?.departures
        val loaded = kept ?: loadOrNull("tile departures of ${stop.id}") { TransitRouter.departures(context, stop, results = BOARD_DEPARTURES) }
        if (loaded != null) {
            if (kept == null) DepartureCache.put(context, stop.id, loaded)
            return Board(stop, metres, loaded, pale = false)
        }
        val old = DepartureCache.get(context, stop.id)
        return Board(stop, metres, old?.departures, pale = old != null, keptAt = old?.timeMillis ?: 0L)
    }

    /**
     * The next appointment with a location the phone sent, and the way there when it is close
     * enough to search; null without one. [offline]: only the place and journeys kept from a
     * tile's search (r35compl), never a request.
     */
    suspend fun appointment(context: Context, now: Long, offline: Boolean = false): AppointmentWay? {
        val next = nextAppointment(WatchStore.places.value.appointments, now) ?: return null
        if (offline) {
            val place = resolved[next.location] ?: return AppointmentWay(next, null, emptyList(), null)
            val journeys = TileJourneys.kept(place, now)
            return AppointmentWay(next, place, journeys, appointmentLeave(journeys.map { it.departure }, journeys.map { it.arrival }, next.begin))
        }
        val position = currentPosition(context, waitForFix = false)
        val place = resolved[next.location]
            ?: loadOrNull("appointment place") { TransitRouter.searchPlaces(context, next.location, results = 1, near = position) }
                ?.firstOrNull()
                ?.also { resolved[next.location] = it }
        // Journeys leave from now on: an appointment far ahead gets no way yet.
        if (place == null || position == null || next.begin - now > APPOINTMENT_SEARCH_MILLIS) return AppointmentWay(next, place, emptyList(), null)
        val journeys = journeysFrom(context, position, place, APPOINTMENT_JOURNEYS, now).orEmpty()
        if (journeys.isNotEmpty()) TileJourneys.put(place, journeys, now)
        val leave = appointmentLeave(journeys.map { it.departure }, journeys.map { it.arrival }, next.begin)
        return AppointmentWay(next, place, journeys, leave)
    }

    /** The automatic choice (data/AutoChoice.kt) with the data of what it picked. */
    suspend fun auto(context: Context, now: Long): AutoShown {
        val before = autoBeforeNearby(context, now)
        return before.shown ?: AutoShown.Nearby(nearby(context, now), before.here)
    }

    /**
     * The automatic choice up to its departures nearby, which the complication loads its own way
     * (with the favourite stop as a fallback, #235). It decides with the twin of the phone's
     * choice (decideAuto) from what the watch knows: the trip, the next appointment the phone
     * sent with the way there (as the phone, from AUTO_APPOINTMENT_LOOKAHEAD_MINUTES ahead),
     * home and work, the position as known (no fix of its own), the nearest stop kept by
     * NearestStop (only with a fresh position, the only one decideAuto takes for it) and the
     * habits the phone sent. A pick whose content cannot be loaded (no connection) gives way to
     * the next one, as on the phone.
     *
     * [offline] (the complication, refreshed by the system in the background, r35compl): no
     * journey search and no place search; the ways and the appointment come only from what a
     * tile kept (TileJourneys), else the pick gives way to the next one (in the end the
     * departures nearby).
     */
    suspend fun autoBeforeNearby(context: Context, now: Long, offline: Boolean = false): AutoBefore {
        val trip = WatchStore.trip.value
        if (tripRunning(trip, now)) return AutoBefore(AutoShown.Trip(trip))
        val places = WatchStore.places.value
        val (home, work) = homeAndWork(places)
        val zone = ZoneId.systemDefault()
        val next = nextAppointment(places.appointments, now)
        val appointment = if (next != null && next.begin - now <= AUTO_APPOINTMENT_LOOKAHEAD_MINUTES * 60_000L) appointment(context, now, offline) else null
        val position = currentPosition(context, waitForFix = false)
        val here = position?.let { AutoPosition(AutoPoint(it.latitude, it.longitude), it.timeMillis) }
        val nearest = if (autoFreshPosition(here, now) != null) NearestStop.find(context, now) else null
        val inputs = AutoInputs(
            now = now,
            zone = zone,
            tripRunning = false,
            appointment = appointment?.let { AutoAppointment(it.appointment.begin, it.leave?.time) },
            home = home?.place?.let { pointOf(it) },
            work = work?.place?.let { pointOf(it) },
            position = here,
            nearestStop = nearest?.let { AutoStop(it.name, pointOf(it), it.distanceMeters) },
            uses = habitUses(places.habits, now, zone),
            saved = habitSaved(places.habits),
        )
        val skip = mutableSetOf<AutoKind>()
        while (true) {
            val decision = decideAuto(inputs, skip)
            val shown: AutoBefore? = when (decision.kind) {
                AutoKind.Nearby -> return AutoBefore(null)
                AutoKind.Trip -> null
                AutoKind.Appointment -> appointment?.let { AutoBefore(AutoShown.Appointment(it)) }
                AutoKind.Habit -> decision.routeKey?.let { habitOf(places.habits, it) }?.let { habit ->
                    (way(context, habit.target, results = 2, now = now, offline = offline) as? Way.Found)?.let { AutoBefore(AutoShown.Habit(habit.target, habit.label, it.journeys)) }
                }
                AutoKind.AtStop -> if (nearest == null) null else AutoBefore(null, here = true)
                AutoKind.ToWork -> work?.let { target ->
                    (way(context, target.place, results = 2, now = now, offline = offline) as? Way.Found)?.let { AutoBefore(AutoShown.Commute(target, toWork = true, journeys = it.journeys)) }
                }
                AutoKind.ToHome -> home?.let { target ->
                    (way(context, target.place, results = 2, now = now, offline = offline) as? Way.Found)?.let { AutoBefore(AutoShown.Commute(target, toWork = false, journeys = it.journeys)) }
                }
                AutoKind.NearHome -> AutoBefore(null, here = true)
            }
            if (shown != null) return shown
            skip += decision.kind
        }
    }

    private fun pointOf(place: Place): AutoPoint? {
        val lat = place.latitude ?: return null
        val lon = place.longitude ?: return null
        return AutoPoint(lat, lon)
    }

    // Departures loaded for a board (some are cancelled or gone).
    private const val BOARD_DEPARTURES = 8

    // Journeys searched to an appointment, and how far ahead (ms) it may start to be searched at all.
    private const val APPOINTMENT_JOURNEYS = 4
    private const val APPOINTMENT_SEARCH_MILLIS = 3 * 60 * 60_000L

    // How far ahead an appointment is loaded for the automatic choice (the phone's widget: the same).
    private const val AUTO_APPOINTMENT_LOOKAHEAD_MINUTES = 240L
}
