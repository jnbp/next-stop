package io.github.jnbp.nextstop.data

import java.time.Duration
import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The few journeys a tighter level adds count per hour around them, not over every page loaded
 * (r40): hours of pages ahead get their own. Made-up stops only.
 */
class NewExtrasWindowTest {
    private val start: OffsetDateTime = OffsetDateTime.parse("2026-01-01T07:00:00+01:00")
    private val a = Stop("900000001", "Stop 1", 52.0, 13.0, null)
    private val b = Stop("900000002", "Stop 2", 52.0, 13.0, null)

    // One ride each, every [n] times 5 minutes: all new beside nothing shown.
    private fun extra(n: Int): Journey {
        val leaves = start.plusMinutes(n * 5L)
        return Journey(listOf(Leg("U$n", "subway", false, a.name, b.name, leaves, leaves, leaves.plusMinutes(9), leaves.plusMinutes(9), null, null, null, false, fromPlace = a, toPlace = b, tripId = "u-$n")))
    }

    @Test
    fun pagesFarAheadGetTheirExtrasToo() {
        // Eight hours of pages, twelve extras an hour.
        val hidden = (0 until 96).map { extra(it) }
        val extras = newExtras(hidden, emptyList())
        // Some in the afternoon, eight hours on, not only the first six of the morning.
        assertTrue("extras far ahead", extras.any { Duration.between(start, it.departure).toHours() >= 7 })
        // No more than TIGHTER_EXTRA_CAP within any hour.
        for (journey in extras) {
            val near = extras.count { other ->
                val after = Duration.between(journey.departure, other.departure)
                !after.isNegative && after < Duration.ofMinutes(TIGHTER_EXTRA_WINDOW_MINUTES)
            }
            assertTrue("$near near ${journey.departure}", near <= TIGHTER_EXTRA_CAP)
        }
        // Within one hour as before: the first six.
        assertEquals(hidden.take(TIGHTER_EXTRA_CAP), newExtras(hidden.take(12), emptyList()))
    }
}
