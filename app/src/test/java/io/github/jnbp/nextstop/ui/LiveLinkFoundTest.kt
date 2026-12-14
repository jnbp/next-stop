package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.Stop
import java.io.File
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv96: a ride the app found at VBB HAFAS or public-transport-enabler (a tagged trip id) has no
 * trip in the live link, but its line, direction, planned minute and the VBB number of its
 * boarding stop: the live page looks for its trip at the BVG by those (findableRide in
 * web/shared/core.js), as the route page does. The link format (v3) stays as it is;
 * web/test/fixtures/live-v3-found.json holds the JSON for such a ride, which the page's tests read
 * and write again byte for byte.
 */
class LiveLinkFoundTest {
    private val t0 = 1794640320L
    private fun at(seconds: Long): OffsetDateTime = OffsetDateTime.ofInstant(Instant.ofEpochSecond(seconds), ZoneOffset.ofHours(1))

    private val alex = Stop("900100003", "S+U Alexanderplatz", 52.52151, 13.41127, null)
    private val ostkreuz = Stop("900120003", "S Ostkreuz", 52.50303, 13.46902, null)

    private fun ride(trip: String) = Leg(
        "S5", "suburban", false, "S+U Alexanderplatz", "S Ostkreuz", at(t0 + 420), at(t0 + 300), at(t0 + 960), at(t0 + 840),
        null, null, "Strausberg Nord", false, fromPlace = alex, toPlace = ostkreuz, tripId = trip, realtime = true,
    )

    private fun fixture(name: String): String =
        listOf("../web/test/fixtures/$name", "web/test/fixtures/$name").map(::File).first { it.exists() }.readText().trim()

    @Test
    fun aTaggedRideGoesWithoutItsTripButFindable() {
        for (trip in listOf("vbb~1|999|0|86|14112026", "pte~S5#1234")) {
            val leg = liveLeg(ride(trip))
            assertNull(leg.provider)
            assertNull(leg.trip)
            assertEquals("S5", leg.line)
            assertEquals("Strausberg Nord", leg.direction)
            assertEquals("900100003", leg.from.id)
            assertEquals(t0 + 300, leg.from.time)
            assertTrue(pageFindsTrip(leg.line, leg.from.id))
        }
        // A trip of the BVG itself stays as it was.
        assertEquals("bvg", liveLeg(ride("1|31911|21|86|14112026")).provider)
    }

    @Test
    fun theJsonIsTheFixtureOfThePage() {
        val json = liveLinkCompactJson(
            name = null,
            legs = listOf(liveLeg(ride("vbb~1|999|0|86|14112026"))),
            destination = LivePlace("S Ostkreuz", null, 52.50303, 13.46902, null, 0),
            created = t0 - 600,
        )
        assertEquals(fixture("live-v3-found.json"), json)
    }
}
