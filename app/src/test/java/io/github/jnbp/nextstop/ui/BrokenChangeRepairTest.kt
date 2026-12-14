package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.ChangeRatings
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.Stop
import io.github.jnbp.nextstop.data.TransferComfort
import io.github.jnbp.nextstop.data.brokenChange
import io.github.jnbp.nextstop.data.journeyComfort
import io.github.jnbp.nextstop.data.journeyReachable
import io.github.jnbp.nextstop.data.repairFor
import io.github.jnbp.nextstop.data.repairRequests
import io.github.jnbp.nextstop.data.repairedJourney
import io.github.jnbp.nextstop.data.repairedJourneys
import io.github.jnbp.nextstop.data.withLeadWalkOnTime
import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv72, bug A of Play 0.3.0: a long-distance train from Berlin Hbf to Dresden Hbf runs +42 and
 * the S-Bahn planned there leaves before it arrives. The chart must not offer the broken journey
 * as a Sprint column: it shows the same delayed train with the next way on that can be caught
 * by the live times, with live times throughout. Public stations only; times as on a weekday
 * morning (RJ every two hours, S-Bahn every half hour per line).
 */
class BrokenChangeRepairTest {
    private fun t(hm: String): OffsetDateTime = OffsetDateTime.parse("2026-12-08T$hm:00+01:00")
    private val berlinHbf = Stop("de-DELFI_de:11000:900003201", "Berlin Hbf", 52.5251, 13.3694, null)
    private val dresdenHbf = Stop("de-DELFI_de:14612:28", "Dresden Hbf", 51.0405, 13.7320, null)
    private val neustadt = Stop("de-DELFI_de:14612:5", "Dresden-Neustadt", 51.0654, 13.7409, null)

    private fun ride(line: String, product: String, from: Stop, to: Stop, leaves: String, arrives: String, delay: Long = 0, trip: String = "$line-$leaves") = Leg(
        line, product, false, from.name, to.name, t(leaves), t(leaves), t(arrives).plusMinutes(delay), t(arrives),
        null, null, to.name, false, fromPlace = from, toPlace = to, tripId = trip, realtime = true,
    )

    // RJ 171 07:27 Berlin Hbf, 09:13 Dresden Hbf (+[delay]), then the S1 at 09:21.
    private fun train(delay: Long) = ride("RJ 171", "express", berlinHbf, dresdenHbf, "07:27", "09:13", delay, trip = "rj171")
    private fun broken(delay: Long = 42) = Journey(listOf(train(delay), ride("S1", "suburban", dresdenHbf, neustadt, "09:21", "09:29")))

    // The connecting search from Dresden Hbf (as the provider answers it, from 09:55 on and a little before).
    private val page = listOf(
        Journey(listOf(ride("S1", "suburban", dresdenHbf, neustadt, "09:51", "09:59"))),
        Journey(listOf(ride("S2", "suburban", dresdenHbf, neustadt, "09:57", "10:05"))),
        Journey(listOf(ride("S1", "suburban", dresdenHbf, neustadt, "10:21", "10:29"))),
        Journey(listOf(ride("S2", "suburban", dresdenHbf, neustadt, "10:27", "10:35"))),
    )

    @Test
    fun theBrokenJourneyIsMissedNotSprint() {
        ChangeRatings.clear()
        val journey = broken()
        assertFalse(journeyReachable(journey))
        assertTrue(journeyMissed(journey))
        assertEquals(ChartLevelWord.Missed, chartLevelWord(TransferComfort.VeryRisky, null, journey.cancelled, journeyMissed(journey)))
        // Never a column of its own at any level, also at Sprint (where it showed in 0.3.0): only
        // where nothing else is left it stands greyed with "zu spät" (onlyMissed).
        for (level in TransferComfort.entries) {
            val selection = journeySelection(listOf(journey), level, now = t("07:50"))
            assertTrue(level.name, selection.onlyMissed || selection.shown.orEmpty().none { it.id == journey.id })
            assertTrue(level.name, journeySelection(listOf(journey, Journey(listOf(ride("RE 50", "regional", berlinHbf, neustadt, "08:05", "10:40")))), level, now = t("07:50")).shown.orEmpty().none { it.id == journey.id })
        }
    }

    @Test
    fun oneRepairSearchFromTheLiveArrivalAndAgainWhenTheDelayGrows() {
        ChangeRatings.clear()
        val requests = repairRequests(listOf(broken()), emptySet())
        assertEquals(1, requests.size)
        val request = requests.single()
        assertEquals("Dresden Hbf", request.stop.name)
        assertEquals(t("09:55"), request.from)
        assertEquals(1, request.journeys.single().second)
        // Asked once for this delay; a delay that grows asks again.
        assertTrue(repairRequests(listOf(broken()), setOf(request.key)).isEmpty())
        assertEquals(t("10:03"), repairRequests(listOf(broken(50)), setOf(request.key)).single().from)
        // A journey whose change works needs none.
        assertTrue(repairRequests(listOf(broken(0)), emptySet()).isEmpty())
        assertNull(brokenChange(broken(0)))
    }

    @Test
    fun theRepairIsTheSameTrainWithTheNextSensibleWayOnInLiveTimes() {
        ChangeRatings.clear()
        val journey = broken()
        val repaired = repairedJourney(journey, 1, page)
        assertNotNull(repaired)
        repaired!!
        assertTrue(journeyReachable(repaired))
        // The very delayed train, then not the S2 two minutes after it (only running) but the S1 of 10:21.
        assertSame(journey.legs[0], repaired.legs[0])
        assertEquals(listOf("RJ 171", "S1"), repaired.rides.map { it.line })
        assertEquals(t("10:21"), repaired.rides[1].departure)
        // Live times: it leaves when the train leaves (the header's "vor x′"), and gets there with the S1.
        assertEquals(journey.departure, repaired.departure)
        assertEquals(t("10:29"), repaired.arrival)
        // Where only the S2 two minutes after the arrival is left, that one (it can be caught).
        val tight = repairedJourney(journey, 1, page.subList(0, 2))
        assertEquals(t("09:57"), tight!!.rides[1].departure)
        assertEquals(TransferComfort.VeryRisky, journeyComfort(tight))
        // Nothing that can be caught: no repair.
        assertNull(repairedJourney(journey, 1, page.subList(0, 1)))
    }

    @Test
    fun theChartShowsTheRepairInPlaceOfTheBrokenJourneyAtEveryLevel() {
        ChangeRatings.clear()
        val journey = broken()
        val request = repairRequests(listOf(journey), emptySet()).single()
        val list = withTighterJourneys(listOf(journey), repairedJourneys(request, page))
        assertEquals(2, list.size)
        for (level in TransferComfort.entries) {
            val shown = journeySelection(list, level, now = t("07:50")).shown.orEmpty()
            assertEquals(level.name, listOf("RJ 171>S1 10:21"), shown.map { j -> j.rides.joinToString(">") { it.line.orEmpty() } + " " + j.rides.last().departure.toLocalTime() })
        }
    }

    @Test
    fun theDetailsOfTheBrokenJourneyOfferTheRepair() {
        ChangeRatings.clear()
        val journey = broken()
        val repaired = repairedJourney(journey, 1, page)!!
        val other = Journey(listOf(ride("RE 50", "regional", berlinHbf, neustadt, "08:05", "10:40")))
        // Offered from the list of the search: the repair, not the other train nor the broken journey itself.
        assertSame(repaired, repairFor(journey, listOf(journey, other, repaired)))
        // Nothing to offer before the repair search answered, nor for a journey that works.
        assertNull(repairFor(journey, listOf(journey, other)))
        assertNull(repairFor(broken(0), listOf(broken(0), repaired)))
    }

    // rv72 review: a change on foot to another stop (the tram in front of the station, made-up stop).
    private val tramStop = Stop("de-DELFI_de:14612:9001", "Dresden Bahnhofsvorplatz", 51.0418, 13.7329, null)
    private val postplatz = Stop("de-DELFI_de:14612:9002", "Dresden Altmarktplatz", 51.0505, 13.7373, null)
    private fun walk(from: Stop, to: Stop, leaves: String, arrives: String) = Leg(
        null, "walk", true, from.name, to.name, t(leaves), null, t(arrives), null, null, null, null, false, fromPlace = from, toPlace = to,
    )

    @Test
    fun aChangeOnFootToAnotherStopIsAskedFromTheStationTheTrainArrivesAt() {
        ChangeRatings.clear()
        val journey = Journey(listOf(train(42), walk(dresdenHbf, tramStop, "09:13", "09:17"), ride("11", "tram", tramStop, postplatz, "09:21", "09:28")))
        val change = brokenChange(journey)
        assertNotNull(change)
        val request = repairRequests(listOf(journey), emptySet()).single()
        // Asked from where the train arrives, from its live arrival on: the way on comes with its walk to the tram.
        assertEquals("Dresden Hbf", request.stop.name)
        assertEquals(t("09:55"), request.from)
        val onward = listOf(
            Journey(listOf(walk(dresdenHbf, tramStop, "09:55", "09:59"), ride("11", "tram", tramStop, postplatz, "10:01", "10:08"))),
            Journey(listOf(walk(dresdenHbf, tramStop, "09:55", "09:59"), ride("11", "tram", tramStop, postplatz, "10:11", "10:18"))),
        )
        val repaired = repairedJourney(journey, request.journeys.single().second, onward)
        assertNotNull(repaired)
        repaired!!
        assertTrue(journeyReachable(repaired))
        assertEquals(listOf("RJ 171", "11"), repaired.rides.map { it.line })
        // The walk to the tram stays in the journey (no jump from the train to the tram stop).
        assertTrue(repaired.legs[1].walking)
        assertEquals("Dresden Bahnhofsvorplatz", repaired.legs[1].to)
        // A search from the tram stop itself would give nothing that starts where the train arrives.
        val fromTramStop = listOf(Journey(listOf(ride("11", "tram", tramStop, postplatz, "10:01", "10:08"))))
        assertNull(repairedJourney(journey, 1, fromTramStop))
    }

    // rv73: with rv71 the walk before the first ride follows that ride's delay (Journey.withLeadWalkOnTime),
    // so Journey.departure is the live time to leave. The repair keeps that walk and the key of its search.
    private val invalidenpark = Stop("de-DELFI_de:11000:900007104", "Berlin Invalidenpark", 52.5291, 13.3790, null)

    @Test
    fun aLeadWalkOnTheTrainsDelayKeepsItsRepair() {
        ChangeRatings.clear()
        val late = Leg(
            "RJ 171", "express", false, berlinHbf.name, dresdenHbf.name, t("08:07"), t("07:27"), t("09:55"), t("09:13"),
            null, null, dresdenHbf.name, false, fromPlace = berlinHbf, toPlace = dresdenHbf, tripId = "rj171", realtime = true,
        )
        val raw = Journey(listOf(walk(invalidenpark, berlinHbf, "07:15", "07:25"), late, ride("S1", "suburban", dresdenHbf, neustadt, "09:21", "09:29")))
        val live = raw.withLeadWalkOnTime()
        assertEquals(t("07:55"), live.departure)
        assertEquals(raw.id, live.id)
        // The search is keyed by the live arrival of the train alone: the same with the walk moved or not.
        val request = repairRequests(listOf(live), emptySet()).single()
        assertEquals(repairRequests(listOf(raw), emptySet()).single().key, request.key)
        assertEquals(t("09:55"), request.from)
        assertEquals(2, request.journeys.single().second)
        val repaired = repairedJourneys(request, page).single()
        assertTrue(journeyReachable(repaired))
        assertSame(live.legs[0], repaired.legs[0])
        assertEquals(t("07:55"), repaired.departure)
        assertEquals(t("10:21"), repaired.rides[1].departure)
        // Applied again (overlays, plausible) it stays the same journey.
        assertEquals(repaired.id, repaired.withLeadWalkOnTime().id)
        assertEquals(repaired.departure, repaired.withLeadWalkOnTime().departure)
        // Shown in place of the broken one, also where its planned walk start lies before now.
        val list = withTighterJourneys(listOf(live), listOf(repaired))
        for (level in TransferComfort.entries) {
            val shown = journeySelection(list, level, now = t("07:50")).shown.orEmpty()
            assertEquals(level.name, listOf(repaired.id), shown.map { it.id })
        }
    }
}
