package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The records of the change positions by the track a train runs on: a line the records do not
 * list at a station (a diversion) finds the record of the lines that run on its track, where
 * the stations before and after both fit. Made-up stations and numbers.
 */
class ChangePositionTrackTest {
    private val west = "900990001"
    private val hub = "900990002"
    private val east = "900990003"
    private val north = "900990004"

    private fun record(fromLines: String, previous: String, toLines: String, next: String, position: Double, same: Boolean = false) =
        """{"fromStation":{"id":"900000${hub.drop(3)}","name":"S Hub"},"fromLines":[$fromLines],""" +
            """"previousStation":{"id":"900000${previous.drop(3)}","name":"S P$previous"},"fromPosition":$position,""" +
            """"toStation":{"id":"900000${hub.drop(3)}","name":"S Hub"},"toLines":[$toLines],""" +
            """"nextStation":{"id":"900000${next.drop(3)}","name":"S N$next"},"toPosition":0.5,"samePlatform":$same}"""

    private fun load() = ChangePositions.loadForTest(
        listOf(
            // From the west on the branch line, to the main line towards the north: the front.
            record("\"S71\",\"S72\"", west, "\"S8\",\"S9\"", north, 0.9),
            // The other direction: from the north to the branch line towards the west.
            record("\"S8\",\"S9\"", north, "\"S71\",\"S72\"", west, 0.2),
        ),
    )

    private fun query(fromLine: String, previous: String?, toLine: String, next: String?, previousCertain: Boolean = true, nextCertain: Boolean = true) =
        ChangeQuery(
            fromStation = hub, fromLine = fromLine, previousStation = previous,
            toStation = hub, toLine = toLine, nextStation = next,
            previousCertain = previousCertain, nextCertain = nextCertain,
        )

    @Test
    fun aListedLineStillFindsItsRecord() {
        load()
        assertEquals(2, ChangePositions.find(query("S71", west, "S9", north))?.part)
    }

    @Test
    fun aDivertedLineOnTheSameTrackFindsTheRecord() {
        load()
        // A Ring train led over the branch: the same track from the west, the same position.
        val found = ChangePositions.find(query("S42", west, "S9", north))
        assertNotNull(found)
        assertEquals(2, found!!.part)
        // And a departing line the records do not list, on the track they name.
        assertEquals(0, ChangePositions.find(query("S9", north, "S47", west))?.part)
    }

    @Test
    fun aDivertedLineInADirectionWithoutRecordFindsNone() {
        load()
        // From the west, but on to the east: no record for that way.
        assertNull(ChangePositions.find(query("S42", west, "S9", east)))
    }

    @Test
    fun aDivertedLineNeedsBothNeighboursKnown() {
        load()
        assertNull(ChangePositions.find(query("S42", null, "S9", north)))
        // A guess of the station after that fits no record decides nothing by the track.
        assertNull(ChangePositions.find(query("S42", west, "S9", east, nextCertain = false)))
        // A guess that fits a record is confirmed by it.
        assertEquals(2, ChangePositions.find(query("S42", west, "S9", north, nextCertain = false))?.part)
    }

    @Test
    fun anotherFamilyIsNeverTakenByTheTrack() {
        load()
        assertNull(ChangePositions.find(query("U7", west, "S9", north)))
        assertNull(ChangePositions.find(query("RE1", west, "S9", north)))
    }

    @Test
    fun lineFamilies() {
        assertEquals("S", lineFamily("S42"))
        assertEquals("U", lineFamily("U12"))
        assertEquals("R", lineFamily("RE1"))
        assertEquals("R", lineFamily("RB23"))
        assertEquals("FEX", lineFamily("FEX"))
        assertEquals("", lineFamily("100"))
        assertEquals(false, lineFamilyIn(setOf("S8"), "100"))
    }
}
