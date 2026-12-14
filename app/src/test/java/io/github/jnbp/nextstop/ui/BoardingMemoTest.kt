package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.ChangePositions
import io.github.jnbp.nextstop.data.DiagLog
import io.github.jnbp.nextstop.data.DiagSink
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.Stop
import io.github.jnbp.nextstop.data.Stopover
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.OffsetDateTime

/**
 * The memo of where to board (r38anr): a trip asks each change from many places (the hints on
 * the phone, the notification, the widget, every write of the watch's state); it is worked out
 * once and worked out anew when the dataset is read again. Made-up stations and numbers.
 */
class BoardingMemoTest {
    private val time = OffsetDateTime.parse("2026-11-20T21:00:00+01:00")
    private val west = Stop("900990001", "S West", null, null, null)
    private val hub = Stop("900990002", "S Hub", null, null, null)
    private val north = Stop("900990004", "S North", null, null, null)
    private val logs = ArrayList<String>()

    private fun record(position: Double) =
        """{"fromStation":{"id":"900990002","name":"S Hub"},"fromLines":["S71"],""" +
            """"previousStation":{"id":"900990001","name":"S West"},"fromPosition":$position,""" +
            """"toStation":{"id":"900990002","name":"S Hub"},"toLines":["S9"],""" +
            """"nextStation":{"id":"900990004","name":"S North"},"toPosition":0.5,"samePlatform":false}"""

    private fun ride(line: String, from: Stop, to: Stop) = Leg(
        line = line, product = "suburban", walking = false, from = from.name, to = to.name,
        departure = time, plannedDeparture = time, arrival = time.plusMinutes(4), plannedArrival = time.plusMinutes(4),
        departurePlatform = null, arrivalPlatform = null, direction = null, cancelled = false, path = emptyList(),
        fromPlace = from, toPlace = to, tripId = "$line-trip",
        stopovers = listOf(Stopover(from.name, time, time, from), Stopover(to.name, time, time, to)),
    )

    private val arriving = ride("S71", west, hub)
    private val next = ride("S9", hub, north)

    // How often the position was worked out: the lookup says once per answer which way it went.
    private fun computed() = logs.count { it.startsWith("boarding S71 -> S9") }

    // The log on and the memo empty around each test (set up here, not in a @Before, as some runners skip those).
    private fun logged(block: () -> Unit) {
        DiagLog.verbose = true
        DiagLog.sink = DiagSink { _, _, message, _ -> synchronized(logs) { logs.add(message) } }
        BoardingMemo.clear()
        try {
            block()
        } finally {
            DiagLog.sink = null
            DiagLog.verbose = false
            BoardingMemo.clear()
        }
    }

    @Test
    fun aChangeAskedManyTimesIsWorkedOutOnce() = logged {
        ChangePositions.loadForTest(listOf(record(0.9)))
        repeat(50) { assertEquals(2, boardingPositionOf(arriving, next)?.part) }
        assertEquals(1, computed())
    }

    @Test
    fun noAnswerIsKeptToo() = logged {
        ChangePositions.loadForTest(emptyList())
        repeat(20) { assertNull(boardingPositionOf(arriving, next)) }
        assertEquals(1, computed())
    }

    @Test
    fun theDatasetReadAgainGivesTheNewAnswer() = logged {
        ChangePositions.loadForTest(listOf(record(0.9)))
        assertEquals(2, boardingPositionOf(arriving, next)?.part)
        ChangePositions.loadForTest(listOf(record(0.1)))
        assertEquals(0, boardingPositionOf(arriving, next)?.part)
        assertEquals(2, computed())
    }

    @Test
    fun otherStopsOfTheSameRidesAreAskedOnTheirOwn() = logged {
        ChangePositions.loadForTest(listOf(record(0.9)))
        boardingPositionOf(arriving, next)
        // A refreshed journey brings new legs (and the stops of a ride loaded later): asked anew.
        boardingPositionOf(arriving.copy(), next)
        boardingPositionOf(arriving, next, arrivingStops = arriving.stopovers.toList())
        assertEquals(3, computed())
    }
}
