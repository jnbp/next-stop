package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.Stopover
import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * rv131 (Warsaw, 11.12.): the coach's leg arrives at Warsaw at 05:00; the line course showed only
 * its departure, 05:15, after a break. A stop with a stop of some minutes now shows its arrival above.
 */
class CourseArrivalTest {
    private fun t(text: String) = OffsetDateTime.parse("2026-12-12T$text:00+01:00")

    private fun stop(arrival: String?, departure: String?, plannedArrival: String? = arrival, plannedDeparture: String? = departure) = Stopover(
        name = "Warszawa",
        arrival = arrival?.let(::t),
        departure = departure?.let(::t),
        plannedArrival = plannedArrival?.let(::t),
        plannedDeparture = plannedDeparture?.let(::t),
    )

    @Test
    fun aLongStopShowsItsArrival() {
        assertEquals(t("05:00"), courseArrivalLine(stop("05:00", "05:15")))
        // By the timetable too, where the live times close the gap.
        assertEquals(t("05:10"), courseArrivalLine(stop("05:10", "05:11", "05:00", "05:15")))
    }

    @Test
    fun anOrdinaryStopShowsOneTime() {
        assertNull(courseArrivalLine(stop("05:00", "05:01")))
        assertNull(courseArrivalLine(stop(null, "21:00")))
        assertNull(courseArrivalLine(stop("08:00", null)))
    }
}
