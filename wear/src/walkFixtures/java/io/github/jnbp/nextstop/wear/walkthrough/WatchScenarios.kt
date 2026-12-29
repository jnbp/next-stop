package io.github.jnbp.nextstop.wear.walkthrough

import io.github.jnbp.nextstop.wear.data.ChangeMap
import io.github.jnbp.nextstop.wear.data.ChangeRating
import io.github.jnbp.nextstop.wear.data.NextRide
import io.github.jnbp.nextstop.wear.data.Place
import io.github.jnbp.nextstop.wear.data.PlanBOwn
import io.github.jnbp.nextstop.wear.data.PlanBWay
import io.github.jnbp.nextstop.wear.data.PlanBWays
import io.github.jnbp.nextstop.wear.data.PlanRide
import io.github.jnbp.nextstop.wear.data.Protocol
import io.github.jnbp.nextstop.wear.data.RescueOffer
import io.github.jnbp.nextstop.wear.data.RideStop
import io.github.jnbp.nextstop.wear.data.StepKind
import io.github.jnbp.nextstop.wear.data.TransferComfort
import io.github.jnbp.nextstop.wear.data.TripSnapshot
import io.github.jnbp.nextstop.wear.data.WalkSketch
import io.github.jnbp.nextstop.wear.data.placeJson
import org.json.JSONArray
import org.json.JSONObject

/**
 * rv117: the made-up phone data of the watch walkthrough (wear/src/androidTest, see
 * docs/ui-walkthrough.md): data items as the phone writes them (path and JSON), which the
 * walkthrough feeds through the watch's own path for them (PhoneItems.take), so the watch shows
 * a live trip, a planned one and favourites without a phone. Shared with the unit tests
 * (WatchScenariosTest), which check that every state is taken as meant.
 *
 * One connection through Berlin, built around [now]: S5 from Alexanderplatz to Ostkreuz, a change
 * of four minutes on foot, S9 to Adlershof and three minutes on foot to the end. Only public
 * stations, nothing of anybody's own places.
 */
object WatchScenarios {
    /** The node the made-up states come from: never a real phone's, so a paired phone does not end them (endsShownTrip). */
    const val NODE = "nsw-walkthrough"

    /** The start of every made-up trip key ("walk:toStart"); a real trip of the phone never has it. */
    const val KEY_PREFIX = "walk:"

    /** The states of the live trip the walkthrough shows, in the order of a ride; rv144watchplanb: [Live.GetOff] is on board a minute before the change, [Live.PlanB] on board with the phone's Plan B of the change. */
    enum class Live { ToStart, Boarding, OnBoard, Change, Delayed, Rescue, WalkToEnd, Arrived, PlanB, GetOff }

    /** A data item of the phone: where it lies ([path]) and its text. */
    data class Item(val path: String, val json: String)

    private const val MINUTE = 60_000L

    val alexanderplatz = Place("900100003", "S+U Alexanderplatz", 52.521512, 13.411267)
    val ostkreuz = Place("900120003", "S Ostkreuz", 52.503040, 13.469261)
    val adlershof = Place("900193002", "S Adlershof", 52.434744, 13.541276)
    val friedrichstrasse = Place("900100001", "S+U Friedrichstraße", 52.520270, 13.386925)

    private const val S5_COLOR = 0xFFEB7405L
    private const val S9_COLOR = 0xFF992746L

    /**
     * The favourites and places the phone sends; with [planned] its next planned trip, leaving in [plannedInMinutes];
     * with [location] (latitude, longitude) the phone's last position, as the phone sends it, taken [now].
     */
    fun places(now: Long, planned: Boolean = false, plannedInMinutes: Long = 42, location: Pair<Double, Double>? = null): Item {
        fun list(vararg entries: Pair<Place, String>) = JSONArray().apply {
            entries.forEach { (place, label) -> put(placeJson(place).put("label", label)) }
        }
        val root = JSONObject()
            .put("favorites", list(alexanderplatz to "Alexanderplatz", adlershof to "Adlershof"))
            .put("saved", list(friedrichstrasse to "Friedrichstraße"))
            .put("recent", list(ostkreuz to "Ostkreuz"))
            .put("transferComfort", "Normal")
        if (location != null) root.put("location", JSONObject().put("lat", location.first).put("lon", location.second).put("time", now))
        if (planned) {
            root.put(
                "planned",
                JSONObject()
                    .put("to", "S Adlershof")
                    .put("leave", now + plannedInMinutes * MINUTE)
                    .put("state", "OnTime")
                    .put("delay", 0)
                    .put("lines", JSONArray().put("S5").put("S9")),
            )
        }
        return Item(Protocol.PATH_PLACES, root.toString())
    }

    /** The times of the connection, all from [now]. */
    private class Times(now: Long) {
        val s5Dep = now + 9 * MINUTE
        val s5Arr = s5Dep + 12 * MINUTE
        val s9Dep = s5Arr + 7 * MINUTE
        val s9Arr = s9Dep + 15 * MINUTE
        val arrival = s9Arr + 3 * MINUTE
    }

    private fun plan(t: Times, delayS9: Int = 0, liveS9: Boolean = true): List<PlanRide> = listOf(
        PlanRide(
            "S5", "suburban", "Strausberg Nord", alexanderplatz.name, ostkreuz.name, t.s5Dep, t.s5Arr,
            departurePlatform = "1", arrivalPlatform = "3", walkBefore = 3, color = S5_COLOR, live = true,
        ),
        PlanRide(
            "S9", "suburban", "Flughafen BER", ostkreuz.name, adlershof.name, t.s9Dep + delayS9 * MINUTE, t.s9Arr + delayS9 * MINUTE,
            departurePlatform = "11", arrivalPlatform = "2", walkBefore = 4, rating = ChangeRating.Comfortable, spare = 3, gap = 7,
            color = S9_COLOR, live = liveS9, changeWalk = 4,
        ),
    )

    private val changeMap = ChangeMap(52.503040, 13.469261, 52.502610, 13.470380, meters = 210, minutes = 4)

    /** The state of the live trip [state] as the phone writes it at [now]. */
    fun live(state: Live, now: Long): Item = Item(Protocol.PATH_TRIP, snapshot(state, now).toJson())

    /** [live] as the model, for the unit tests and the facts of the report. */
    fun snapshot(state: Live, now: Long): TripSnapshot {
        val t = Times(now)
        val base = TripSnapshot(
            active = true,
            fromPhone = true,
            destination = adlershof.name,
            target = adlershof,
            arrival = t.arrival,
            tripKey = KEY_PREFIX + "berlin",
            // rv122: started a moment ago, as a trip the phone has just begun (5 minutes was the very edge
            // of AUTO_OPEN_WINDOW_MILLIS: the watch did not take it as new, see startedOnPhone).
            started = now - 2 * MINUTE,
            updated = now,
            liveAt = now,
            realtime = true,
            plan = plan(t),
            planWalkEnd = 3,
            node = NODE,
        )
        val s9Next = NextRide(
            "S9", "suburban", "Flughafen BER", ostkreuz.name, "11", t.s9Dep, 4,
            rating = ChangeRating.Comfortable, spare = 3, gap = 7, map = changeMap, color = S9_COLOR,
        )
        val s5Stops = listOf(
            RideStop(alexanderplatz.name, t.s5Dep), RideStop("S Jannowitzbrücke", t.s5Dep + 2 * MINUTE),
            RideStop("S Ostbahnhof", t.s5Dep + 4 * MINUTE), RideStop("S Warschauer Straße", t.s5Dep + 7 * MINUTE),
            RideStop(ostkreuz.name, t.s5Arr),
        )
        return when (state) {
            Live.ToStart -> base.copy(
                kind = StepKind.Board, line = "S5", product = "suburban", direction = "Strausberg Nord",
                place = alexanderplatz.name, platform = "1", time = t.s5Dep, planIndex = 0, color = S5_COLOR,
                rideTo = ostkreuz.name, rideArrival = t.s5Arr, stops = s5Stops,
                walk = WalkSketch("Start", alexanderplatz.name, 52.523000, 13.414000, 52.521512, 13.411267, 3),
            )
            Live.Boarding -> base.copy(
                kind = StepKind.Board, line = "S5", product = "suburban", direction = "Strausberg Nord",
                place = alexanderplatz.name, platform = "1", time = now + MINUTE, planIndex = 0, color = S5_COLOR,
                rideTo = ostkreuz.name, rideArrival = t.s5Arr, stops = s5Stops, waiting = true, boardPart = 2,
            )
            Live.OnBoard -> base.copy(
                kind = StepKind.GetOff, line = "S5", product = "suburban", direction = "Strausberg Nord",
                place = ostkreuz.name, platform = "3", time = t.s5Arr, planIndex = 0, color = S5_COLOR,
                stopsLeft = 3, change = true, next = s9Next, stops = s5Stops, progress = 0.3f,
            )
            Live.Change -> base.copy(
                kind = StepKind.Board, line = "S9", product = "suburban", direction = "Flughafen BER",
                place = ostkreuz.name, platform = "11", time = t.s9Dep, planIndex = 1, color = S9_COLOR,
                rideTo = adlershof.name, rideArrival = t.s9Arr, rating = ChangeRating.Tight, spare = 1, gap = 5,
                map = changeMap,
            )
            // Late, and the time of now the phone's estimate from the position ("ca."/"~").
            Live.Delayed -> base.copy(
                kind = StepKind.GetOff, line = "S9", product = "suburban", direction = "Flughafen BER",
                place = adlershof.name, platform = "2", time = t.s9Arr + 6 * MINUTE, delayMinutes = 6, planIndex = 1,
                color = S9_COLOR, stopsLeft = 5, estimated = true, plan = plan(t, delayS9 = 6), progress = 0.2f,
            )
            Live.Rescue -> snapshot(Live.Change, now).copy(
                delayMinutes = 0,
                rescue = RescueOffer(KEY_PREFIX + "rescue", "S8", "suburban", t.s9Dep + 3 * MINUTE, "12", ostkreuz.name),
            )
            Live.WalkToEnd -> base.copy(
                kind = StepKind.WalkToEnd, place = adlershof.name, time = t.arrival, planIndex = 2,
                walk = WalkSketch(adlershof.name, "Ziel", 52.434744, 13.541276, 52.433500, 13.545000, 3),
            )
            Live.Arrived -> base.copy(kind = StepKind.Arrived, place = adlershof.name, time = now, planIndex = 2, arrival = now)
            // The next stop is the one to get off at, in a minute.
            Live.GetOff -> snapshot(Live.OnBoard, now).copy(
                time = now + MINUTE, stopsLeft = 1, progress = 0.45f,
                stops = s5Stops.mapIndexed { index, stop -> stop.copy(time = now + MINUTE - (s5Stops.lastIndex - index) * 3 * MINUTE) },
            )
            // rv144watchplanb: on board, and the phone's Live-Fahrt found three other ways on from the change.
            Live.PlanB -> snapshot(Live.OnBoard, now).copy(planB = planB(t, now))
        }
    }

    private const val S8_COLOR = 0xFF55A822L
    private const val S85_COLOR = 0xFF55A822L

    /** rv144watchplanb: the phone's Plan B of the change at Ostkreuz: the plan (S9) and three ways, the first 6′ later and tight. */
    private fun planB(t: Times, now: Long): PlanBWays = PlanBWays(
        ride = 1,
        own = PlanBOwn("S9", "suburban", t.s9Dep, t.arrival, TransferComfort.Normal, S9_COLOR),
        ways = listOf(
            PlanBWay(
                KEY_PREFIX + "planb-s8", "S8", "suburban", t.s9Dep + 3 * MINUTE, t.arrival + 6 * MINUTE, 6, ostkreuz.name, "12",
                walkMinutes = 2, level = TransferComfort.Risky, color = S8_COLOR,
            ),
            PlanBWay(KEY_PREFIX + "planb-s9", "S9", "suburban", t.s9Dep + 10 * MINUTE, t.arrival + 10 * MINUTE, 10, ostkreuz.name, "11", walkMinutes = 4, level = TransferComfort.Relaxed, color = S9_COLOR),
            PlanBWay(KEY_PREFIX + "planb-s85", "S85", "suburban", t.s9Dep + 8 * MINUTE, t.arrival + 11 * MINUTE, 11, ostkreuz.name, "12", walkMinutes = 2, level = TransferComfort.Normal, color = S85_COLOR),
        ),
        at = now - 20_000L,
    )

    /** The end of the made-up trip, as the phone writes it when a trip is over: no trip, from the same node. */
    fun ended(now: Long): Item = Item(
        Protocol.PATH_TRIP,
        TripSnapshot.NONE.copy(fromPhone = true, tripKey = KEY_PREFIX + "berlin", updated = now, node = NODE).toJson(),
    )
}
