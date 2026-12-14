package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv162: a night train Berlin Hbf to Augsburg (towards München Hbf) as Transitous sent it on
 * 12.12.: mode OTHER and "?" in every field that names it. Trimmed from the real answer: the
 * fields the app reads of this leg and of the train after it.
 */
class UnnamedNightTrainTest {
    private val from = Stop("de-DELFI_de:11000:900003200", "S+U Berlin Hauptbahnhof", 52.525593, 13.369545, null)
    private val to = Stop("de-DELFI_de:08111:6115_G", "Hauptbahnhof", 48.78478, 9.182757, null)

    private val railModes = """["HIGHSPEED_RAIL","LONG_DISTANCE","COACH","NIGHT_RAIL","REGIONAL_RAIL","TRAM","BUS"]"""

    private fun plan(nightMode: String = "OTHER", nightFromModes: String = railModes, nightToModes: String = railModes): String = """
        {"itineraries":[{"legs":[
          {"mode":"$nightMode",
           "from":{"name":"S+U Berlin Hauptbahnhof","stopId":"de-DELFI_de:11000:900003200","lat":52.525593,"lon":13.369545,"tz":"Europe/Berlin","modes":$nightFromModes},
           "to":{"name":"Augsburg Hbf","stopId":"de-DELFI_de:09761:100","lat":48.36544,"lon":10.88557,"tz":"Europe/Berlin","modes":$nightToModes},
           "duration":24060,"startTime":"2026-12-12T22:59:00Z","endTime":"2026-12-13T05:40:00Z",
           "scheduledStartTime":"2026-12-12T22:59:00Z","scheduledEndTime":"2026-12-13T05:40:00Z","realTime":true,"scheduled":false,
           "headsign":"München Hbf","routeShortName":"?","routeLongName":"?","tripShortName":"?","displayName":"?",
           "agencyName":"","agencyId":"?","tripId":"20261212_22:51_de-DELFI_COMPOSED_2795","intermediateStops":[]},
          {"mode":"LONG_DISTANCE",
           "from":{"name":"Augsburg Hbf","stopId":"de-DELFI_de:09761:100","lat":48.36544,"lon":10.88557,"tz":"Europe/Berlin","track":"5"},
           "to":{"name":"Hauptbahnhof","stopId":"de-DELFI_de:08111:6115_G","lat":48.78478,"lon":9.182757,"tz":"Europe/Berlin"},
           "duration":6300,"startTime":"2026-12-13T05:52:00Z","endTime":"2026-12-13T07:37:00Z",
           "scheduledStartTime":"2026-12-13T05:52:00Z","scheduledEndTime":"2026-12-13T07:37:00Z","realTime":true,"scheduled":true,
           "headsign":"Hauptbahnhof","routeShortName":"62N","routeLongName":"","tripShortName":"000236","displayName":"62N",
           "agencyName":"Österreichische Bundesbahnen","agencyId":"13396","routeType":102,"tripId":"20261212_24:05_de-DELFI_3509165797","intermediateStops":[]}
        ]}]}
    """.trimIndent()

    @Test
    fun placeholdersAreNoValues() {
        listOf("?", " ? ", "-", "–", "unknown", "N/A", "", "  ").forEach { assertTrue(it, isPlaceholderText(it)) }
        listOf("S7", "ICE 1009", "N1334", "62N", "Flix").forEach { assertFalse(it, isPlaceholderText(it)) }
    }

    @Test
    fun theNightTrainIsAnUnnamedLongDistanceTrainNotAQuestionMark() {
        val journey = TransitousSource("test").journeysOfPlan(plan(), from, to).single()
        val night = journey.legs.first()
        assertNull(night.line)
        assertEquals("express", night.product)
        assertEquals("Zug", rideWord(night.product, german = true))
        assertTrue(wantsUnnamedLookup(night))
        assertTrue(wantsKindCheck(night))
        // The train after it keeps its own name.
        assertEquals("62N", journey.legs[1].line)
    }

    @Test
    fun stationNamesAtBothEndsAloneSayRail() {
        // Ends whose lists of modes say nothing of rail, but both named as stations ("Hauptbahnhof", "Hbf").
        val journey = TransitousSource("test").journeysOfPlan(plan(nightFromModes = """["BUS"]""", nightToModes = """["TRAM"]"""), from, to).single()
        assertEquals("express", journey.legs.first().product)
    }

    @Test
    fun inferredModeNeedsRailAtBothEnds() {
        assertEquals("LONG_DISTANCE", inferredOtherMode(listOf("NIGHT_RAIL"), listOf("REGIONAL_RAIL"), null, null, 3 * 3600))
        assertEquals("REGIONAL_RAIL", inferredOtherMode(listOf("RAIL"), listOf("RAIL"), null, null, 1800))
        assertEquals("LONG_DISTANCE", inferredOtherMode(emptyList(), emptyList(), "Leipzig Hbf", "Erfurt Hauptbahnhof", 3 * 3600))
        assertNull(inferredOtherMode(listOf("BUS"), listOf("RAIL"), "Somewhere", "Leipzig Hbf", 3 * 3600))
    }

    private fun run(line: String, direction: String, planned: String, additional: Boolean = false) = Departure(
        line = line, product = "express", direction = direction, time = OffsetDateTime.parse(planned),
        plannedTime = OffsetDateTime.parse(planned), delaySeconds = null, platform = null, cancelled = false,
        tripId = "hafas-$line", additional = additional,
    )

    @Test
    fun matchesTheOneRunLeavingThenTowardsTheSamePlace() {
        val planned = OffsetDateTime.parse("2026-12-12T23:59:00+01:00")
        val board = listOf(
            run("ICE 1009", "München Hbf", "2026-12-12T23:30:00+01:00"),
            run("NJ 40491", "München Hauptbahnhof", "2026-12-13T00:00:00+01:00"),
            run("IC 2068", "Stuttgart Hbf", "2026-12-12T23:59:00+01:00"),
        )
        val match = matchingUnnamedRun(planned, "München Hbf", board)
        assertNotNull(match)
        assertEquals("NJ 40491", unnamedFixOf(match!!).line)
    }

    @Test
    fun noGuessWhenTwoFitOrNoneOrNoDirection() {
        val planned = OffsetDateTime.parse("2026-12-12T23:59:00+01:00")
        val two = listOf(
            run("NJ 40491", "München Hbf", "2026-12-12T23:59:00+01:00"),
            run("EN 491", "München Hbf (tief)", "2026-12-13T00:00:00+01:00"),
        )
        assertNull(matchingUnnamedRun(planned, "München Hbf", two))
        assertNull(matchingUnnamedRun(planned, "München Hbf", listOf(run("NJ 40491", "München Hbf", "2026-12-13T00:05:00+01:00"))))
        assertNull(matchingUnnamedRun(planned, null, listOf(run("NJ 40491", "München Hbf", "2026-12-12T23:59:00+01:00"))))
        assertNull(matchingUnnamedRun(planned, "München Hbf", listOf(run("NJ 40491", "München Hbf", "2026-12-12T23:59:00+01:00", additional = true))))
    }

    @Test
    fun aFoundNameKeepsTheJourneysId() {
        val journey = TransitousSource("test").journeysOfPlan(plan(), from, to).single()
        val before = journeyLegsId(journey.legs)
        val fixed = withKindFixes(journey) { if (it == journey.legs.first().tripId) RideKindFix("NJ 40491", "express", null, null) else null }
        assertEquals("NJ 40491", fixed.legs.first().line)
        assertEquals(before, journeyLegsId(fixed.legs))
    }
}
