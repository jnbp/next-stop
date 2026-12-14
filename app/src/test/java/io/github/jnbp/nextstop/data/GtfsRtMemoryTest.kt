package io.github.jnbp.nextstop.data

import java.lang.management.ManagementFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The reader of a large GTFS-RT feed allocates far less than the feed while it keeps only a few
 * trips: a feed of all of Berlin-Brandenburg (about 8 MB, 7700 entities) is read every 45 s
 * while the app shows rides, and copies of every entity (several per entity before) filled the
 * heap so the GC stalled the main thread (an ANR on the emulator).
 */
class GtfsRtMemoryTest {
    // A feed like the VBB's: [count] trips of [stops] stops each.
    private fun bigFeed(count: Int, stops: Int): ByteArray = rtFeed(
        1_763_640_000,
        *Array(count) { n -> rtTrip("trip-$n", List(stops) { s -> "de:12063:9000${s % 97}:${n % 13}:1" to (s * 7 % 300) }) },
    )

    private fun allocatedBytes(): Long {
        val bean = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
        return bean.getThreadAllocatedBytes(Thread.currentThread().id)
    }

    @Test
    fun aLargeFeedKeepingFewTripsAllocatesLessThanHalfItsSize() {
        val bytes = bigFeed(7_680, 24)
        assertTrue("the feed is about as large as the VBB's: ${bytes.size}", bytes.size > 6_000_000)
        val wanted = (0 until 8).map { "trip-${it * 900}" }.toHashSet()
        val want = RtWant(keepTrip = { it in wanted }, alerts = false)
        // Once to load the classes.
        readGtfsRt(bytes.inputStream(), want)
        val input = bytes.inputStream()
        val before = allocatedBytes()
        val feed = readGtfsRt(input, want)
        val allocated = allocatedBytes() - before
        assertEquals(7_680, feed.entities)
        assertEquals(wanted, feed.trips.map { it.tripId }.toSet())
        assertEquals(24, feed.trips.first().stops.size)
        assertTrue("allocated $allocated bytes for a feed of ${bytes.size}", allocated < bytes.size / 2)
    }
}
