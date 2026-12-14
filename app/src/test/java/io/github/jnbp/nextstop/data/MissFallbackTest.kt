package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** r44: the parts of the fallbacks of rule 3 (MissFallback.kt), on journeys of real charts (see R44Real). */
class MissFallbackTest {
    private val buch = R44Real.buchAlex
    private val boards = R44Real.buchAlexBoards

    @Test
    fun ringLapsAreOtherRuns() {
        // S42 keeps its trip id round the ring: the same trip an hour later is another run.
        val s42 = R44Real.antonNow.first().rides[1]
        assertEquals("S42", s42.line)
        val lapLater = s42.copy(departure = s42.departure.plusMinutes(60), plannedDeparture = s42.plannedDeparture?.plusMinutes(60))
        assertTrue(missSameTrip(s42, s42.copy(departure = s42.departure.plusMinutes(1))))
        assertFalse(missSameTrip(s42, lapLater))
    }

    @Test
    fun numberedTrainsOfOneProductAreOneLine() {
        val ice = R44Real.gesundKoeln.first().rides.single { it.line == "ICE 852" }
        assertTrue(missLineEq(ice, ice.copy(line = "ICE 1605")))
        assertFalse(missLineEq(ice, ice.copy(line = "ICE 1605", product = "regional")))
        val re = R44Real.gesundKoeln.first().rides.first()
        assertFalse(missLineEq(re, re.copy(line = "RE7")))
    }

    @Test
    fun theKeyIsTheOneOfTheTighterSearches() {
        val b = buch.first { it.rides.map { r -> r.line } == listOf("S2", "U2") }
        val change = missChanges(b).single()
        assertEquals("${change.stop.id}@S2:${change.arriving.plannedArrival}", change.key)
        assertTrue(change.key in boards)
    }

    @Test
    fun unknownWithoutABoard() {
        val b = buch.first { it.rides.map { r -> r.line } == listOf("S2", "U2") }
        val none = missFallbacks(b, MissInputs.EMPTY, buch)
        assertEquals(1, none.size)
        assertFalse(none.single().known)
        assertNull(missColumnTail(b, none))
    }

    @Test
    fun boardRequestsOncePerChangeAndCapped() {
        val requests = missBoardRequests(buch, emptySet(), 100)
        assertEquals(requests.map { it.key }.distinct(), requests.map { it.key })
        assertEquals(boards.keys, requests.map { it.key }.toSet())
        assertEquals(1, missBoardRequests(buch, emptySet(), 1).size)
        assertTrue(missBoardRequests(buch, requests.map { it.key }.toSet(), 100).isEmpty())
    }

    @Test
    fun aRunToAnotherTerminusGetsItsCourseAsked() {
        // B's U2 goes to Ruhleben; the next U2 after a missed change ends at Theodor-Heuss-Platz.
        val b = buch.first { it.rides.map { r -> r.line } == listOf("S2", "U2") && it.rides[1].direction == "Ruhleben" }
        val change = missChanges(b).single()
        val bare = boards[change.key]!!.map { it.copy(stopsAfter = null) }
        val ask = runsWithoutCourse(bare, change.next, change.threshold)
        assertTrue(ask.isNotEmpty())
        assertTrue(ask.all { it.leg.direction != "Ruhleben" && it.leg.line == "U2" })
        // With a course that reaches where B gets off, the run serves.
        val course = listOf(
            Stopover(change.stop.name, null, ask.first().leg.departure, change.next.fromPlace),
            Stopover(change.next.to, ask.first().leg.departure.plusMinutes(11), null, change.next.toPlace),
        )
        val after = stopsAfterBoarding(course, change.next.fromPlace!!, ask.first().leg.departure)
        assertNotNull(after)
        assertTrue(runServes(ask.first().copy(stopsAfter = after), change.next))
    }

    @Test
    fun aDepartureBecomesARun() {
        val stop = buch.first().rides.first().fromPlace!!
        val at = OffsetDateTime.parse("2026-11-21T19:34:00+01:00")
        val departure = Departure("U2", "subway", "Theodor-Heuss-Platz", at, at, 0, null, false, tripId = "t")
        val run = nextRunOf(departure, stop)!!
        assertEquals(stop, run.leg.fromPlace)
        assertEquals("Theodor-Heuss-Platz", run.leg.direction)
        assertNull(nextRunOf(departure.copy(time = null, plannedTime = null), stop))
    }
}
