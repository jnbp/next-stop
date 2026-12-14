package io.github.jnbp.nextstop.data

import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A tiny protocol-buffer writer for the tests: fields in the order given. */
internal class PbOut {
    private val out = ByteArrayOutputStream()

    private fun raw(value: Long) {
        var v = value
        while (true) {
            if (v and 0x7fL.inv() == 0L) {
                out.write(v.toInt())
                return
            }
            out.write(((v and 0x7f) or 0x80).toInt())
            v = v ushr 7
        }
    }

    fun varint(field: Int, value: Long): PbOut = apply { raw((field shl 3).toLong()); raw(value) }
    fun bytes(field: Int, value: ByteArray): PbOut = apply { raw(((field shl 3) or 2).toLong()); raw(value.size.toLong()); out.write(value) }
    fun text(field: Int, value: String): PbOut = bytes(field, value.toByteArray(Charsets.UTF_8))
    fun message(field: Int, build: PbOut.() -> Unit): PbOut = bytes(field, PbOut().apply(build).toBytes())
    fun fixed32(field: Int, value: Int): PbOut = apply {
        raw(((field shl 3) or 5).toLong())
        for (i in 0 until 4) out.write((value ushr (8 * i)) and 0xff)
    }
    fun toBytes(): ByteArray = out.toByteArray()
}

/** A GTFS-RT feed of [entities] (each a FeedEntity body) with the header time [timestamp]. */
internal fun rtFeed(timestamp: Long, vararg entities: PbOut.() -> Unit): ByteArray = PbOut().apply {
    message(1) { text(1, "2.0"); varint(2, 0); varint(3, timestamp) }
    entities.forEach { message(2, it) }
}.toBytes()

/** A FeedEntity with a TripUpdate of [tripId] whose stops are (stop id, departure delay seconds). */
internal fun rtTrip(tripId: String, stops: List<Pair<String, Int>>, cancelled: Boolean = false, timestamp: Long? = null): PbOut.() -> Unit = {
    text(1, "e-$tripId")
    message(3) {
        message(1) { text(1, tripId); text(3, "20261120"); if (cancelled) varint(4, 3) }
        stops.forEachIndexed { index, (stop, delay) ->
            message(2) {
                varint(1, (index + 1).toLong())
                message(2) { varint(1, delay.toLong()) }
                message(3) { varint(1, delay.toLong()) }
                text(4, stop)
            }
        }
        if (timestamp != null) varint(4, timestamp)
    }
}

class GtfsRtTest {
    @Test
    fun readsTripUpdatesWithDelaysAndTheHeaderTime() {
        val feed = decodeGtfsRt(rtFeed(1_763_640_000, rtTrip("123", listOf("de:11000:900100001::2" to 120, "de:11000:900100003::1" to 180), timestamp = 1_763_639_990)))
        assertEquals(1_763_640_000L, feed.timestamp)
        assertEquals(1, feed.entities)
        val trip = feed.trips.single()
        assertEquals("123", trip.tripId)
        assertEquals("20261120", trip.startDate)
        assertEquals(1_763_639_990L, trip.timestamp)
        assertFalse(trip.cancelled)
        assertEquals(listOf(120, 180), trip.stops.map { it.departureDelay })
        assertEquals("de:11000:900100003::1", trip.stops[1].stopId)
        assertEquals(2, trip.stops[1].stopSequence)
    }

    @Test
    fun negativeDelaysAreEarly() {
        val feed = decodeGtfsRt(rtFeed(1, rtTrip("9", listOf("a" to -60))))
        assertEquals(-60, feed.trips.single().stops.single().arrivalDelay)
    }

    @Test
    fun aCancelledTripIsMarked() {
        val feed = decodeGtfsRt(rtFeed(1, rtTrip("7", emptyList(), cancelled = true)))
        assertTrue(feed.trips.single().cancelled)
    }

    @Test
    fun unwantedTripsAreSkippedAndAlertsCanBeLeftOut() {
        val bytes = rtFeed(
            1,
            rtTrip("keep", listOf("a" to 60)),
            rtTrip("drop", listOf("b" to 60)),
            {
                text(1, "alert-1")
                message(5) { message(10) { message(1) { text(1, "Bauarbeiten") } } }
            },
        )
        val feed = decodeGtfsRt(bytes, RtWant(keepTrip = { it == "keep" }, alerts = false))
        assertEquals(listOf("keep"), feed.trips.map { it.tripId })
        assertTrue(feed.alerts.isEmpty())
        assertEquals(3, feed.entities)
    }

    @Test
    fun readsAlertsWithGermanTextPeriodsAndInformedEntities() {
        val bytes = rtFeed(
            1,
            {
                text(1, "a1")
                message(5) {
                    message(1) { varint(1, 100); varint(2, 200) }
                    message(5) { text(5, "de:11000:900100001") }
                    message(5) { text(2, "route-7"); message(4) { text(1, "trip-9") } }
                    varint(6, 9)
                    varint(7, 4)
                    message(10) {
                        message(1) { text(1, "Construction"); text(2, "en") }
                        message(1) { text(1, "Bauarbeiten"); text(2, "de") }
                    }
                    message(11) { message(1) { text(1, "Ersatzverkehr mit Bussen") } }
                }
            },
        )
        val alert = decodeGtfsRt(bytes).alerts.single()
        assertEquals("a1", alert.id)
        assertEquals("Bauarbeiten", alert.header)
        assertEquals("Ersatzverkehr mit Bussen", alert.description)
        assertEquals(listOf(100L to 200L), alert.periods)
        assertEquals("de:11000:900100001", alert.informed[0].stopId)
        assertEquals("route-7", alert.informed[1].routeId)
        assertEquals("trip-9", alert.informed[1].tripId)
        assertEquals(4, alert.effect)
    }

    @Test
    fun unknownFieldsOfEveryWireTypeAreSkipped() {
        val bytes = PbOut().apply {
            fixed32(9, 42)
            message(1) { varint(3, 5); fixed32(15, 1) }
            message(2) { text(1, "x"); varint(99, 1); message(3) { message(1) { text(1, "t") } } }
        }.toBytes()
        val feed = decodeGtfsRt(bytes)
        assertEquals(5L, feed.timestamp)
        assertEquals("t", feed.trips.single().tripId)
    }

    @Test
    fun aTruncatedFeedFails() {
        val bytes = rtFeed(1, rtTrip("1", listOf("a" to 1)))
        val failed = try {
            decodeGtfsRt(bytes.copyOf(bytes.size - 3))
            false
        } catch (e: java.io.IOException) {
            true
        }
        assertTrue(failed)
    }

    @Test
    fun anEmptyFeedHasNothing() {
        val feed = decodeGtfsRt(ByteArray(0))
        assertNull(feed.timestamp)
        assertTrue(feed.trips.isEmpty())
    }
}
