package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A whole realtime feed is downloaded only for a ride that is on or soon, and rarely over mobile data. */
class FeedPaceTest {
    private val base = OffsetDateTime.of(2026, 12, 20, 6, 0, 0, 0, ZoneOffset.ofHours(1))

    private fun millis(minutes: Long) = base.plusMinutes(minutes).toInstant().toEpochMilli()

    private fun leg(from: Long, to: Long, planned: Long = to) = Leg(
        line = "S1", product = "suburban", walking = false, from = "Friedrichstraße", to = "Südkreuz",
        departure = base.plusMinutes(from), plannedDeparture = base.plusMinutes(from),
        arrival = base.plusMinutes(to), plannedArrival = base.plusMinutes(planned),
        departurePlatform = null, arrivalPlatform = null, direction = null, cancelled = false,
    )

    @Test
    fun aRideOverLongAgoAsksForNoFeed() {
        // The first S-Bahn of a day's journey: over after 20 minutes, followed for nine hours more.
        val ride = leg(0, 20)
        assertTrue(overlayAskWorth(ride, millis(-30)))
        assertTrue(overlayAskWorth(ride, millis(10)))
        assertTrue(overlayAskWorth(ride, millis(24)))
        assertFalse(overlayAskWorth(ride, millis(40)))
        assertFalse(overlayAskWorth(ride, millis(9 * 60)))
        assertFalse(overlayAskWorth(ride, millis(-120)))
    }

    @Test
    fun aLateRideStillAsks() {
        assertTrue(overlayAskWorth(leg(0, 50, planned = 20), millis(45)))
    }

    /** Nine hours followed on mobile data, asked for every 30 s: the downloads and their bytes. */
    private fun download(metered: Boolean, bytes: Long, ride: Leg): Pair<Int, Long> {
        var count = 0
        var last = Long.MIN_VALUE / 2
        for (second in 0L..9 * 3600 step 30) {
            val now = millis(0) + second * 1000
            if (!overlayAskWorth(ride, now) || !feedDue(now - last, 45_000L, metered, count * bytes)) continue
            last = now
            count++
        }
        return count to count * bytes
    }

    @Test
    fun nineHoursStayFarBelowTheGoal() {
        val (count, bytes) = download(metered = true, bytes = 2_000_000L, ride = leg(0, 20))
        assertTrue("$count downloads", count in 3..6)
        assertTrue("$bytes bytes", bytes <= 12_000_000L)
        // Even a ride of the feed for the whole day ends at the daily limit.
        assertTrue(download(metered = true, bytes = 2_000_000L, ride = leg(0, 540)).second <= METERED_FEED_DAY_BYTES)
    }

    @Test
    fun wifiKeepsTheFeedsOwnPace() {
        assertTrue(feedDue(45_000L, 45_000L, metered = false, meteredToday = Long.MAX_VALUE))
        assertFalse(feedDue(44_000L, 45_000L, metered = false, meteredToday = 0))
        assertFalse(feedDue(60_000L, 45_000L, metered = true, meteredToday = 0))
    }

    @Test
    fun ridesFarFromNowAreLoadedLessOften() {
        val now = base
        assertEquals(20_000L, tripKeepMillis(now.minusMinutes(10), now.plusMinutes(30), now))
        assertEquals(20_000L, tripKeepMillis(now.plusMinutes(60), now.plusMinutes(90), now))
        // Late by an hour and a half: still loaded like a ride that is on.
        assertEquals(20_000L, tripKeepMillis(now.minusMinutes(200), now.minusMinutes(90), now))
        assertEquals(120_000L, tripKeepMillis(now.plusMinutes(100), now.plusMinutes(200), now))
        assertEquals(900_000L, tripKeepMillis(now.minusMinutes(300), now.minusMinutes(130), now))
    }

    @Test
    fun theSpanOfTheVehiclesStartsAtAQuarterOfAMinute() {
        assertEquals(base.plusSeconds(30), vehicleSpanStart(base.plusSeconds(44).plusNanos(5)))
        // Two requests in a row have one address.
        assertEquals(vehicleSpanStart(base.plusSeconds(31)), vehicleSpanStart(base.plusSeconds(32)))
    }
}
