package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** How full a ride is expected to be, and the hints shown as icons. */
class RideHintsTest {
    @Test
    fun loadFactors() {
        assertEquals(Occupancy.Low, Occupancy.fromLoadFactor("low-to-medium"))
        assertEquals(Occupancy.Medium, Occupancy.fromLoadFactor("high"))
        assertEquals(Occupancy.High, Occupancy.fromLoadFactor("very-high"))
        assertEquals(Occupancy.Full, Occupancy.fromLoadFactor("exceptionally-high"))
        assertNull(Occupancy.fromLoadFactor(null))
        assertNull(Occupancy.fromLoadFactor("unknown"))
        assertEquals(3, Occupancy.Full.segments)
    }

    @Test
    fun featuresByCodeAndWords() {
        assertEquals(setOf(RideFeature.BikeCarriage), rideFeatures(listOf("FB" to "Fahrradmitnahme begrenzt möglich")))
        assertEquals(setOf(RideFeature.StepFree), rideFeatures(listOf("bf" to null)))
        assertEquals(
            setOf(RideFeature.BikeCarriage, RideFeature.StepFree),
            rideFeatures(listOf(null to "Bicycle conveyance", "RG" to "Behindertengerechtes Fahrzeug")),
        )
    }

    @Test
    fun negationsAndNothing() {
        assertEquals(emptySet<RideFeature>(), rideFeatures(listOf(null to "Fahrradmitnahme nicht möglich")))
        assertEquals(emptySet<RideFeature>(), rideFeatures(emptyList()))
        assertEquals(emptySet<RideFeature>(), rideFeatures(listOf("XY" to "Komfort-Check-in möglich")))
    }

    @Test
    fun theBikeChipShowsTheProvidersOwnWords() {
        // #248: the bicycle hint among others, by its HAFAS code or by its words.
        assertEquals(
            "Fahrradmitnahme begrenzt möglich",
            bikeRemarkText(listOf("bf" to "barrierefrei", "FB" to "Fahrradmitnahme begrenzt möglich", "WV" to "WLAN verfügbar")),
        )
        assertEquals("Bicycles allowed (limited space)", bikeRemarkText(listOf(null to "Bicycles allowed (limited space)")))
        assertEquals("mit Reservierung", bikeRemarkText(listOf("FR" to "  mit Reservierung  ")))
    }

    @Test
    fun aHintThatAllowsBikesComesBeforeOneThatDoesNot() {
        assertEquals(
            "Fahrradmitnahme möglich",
            bikeRemarkText(listOf(null to "Fahrradmitnahme nicht möglich", "FK" to "Fahrradmitnahme möglich")),
        )
        // Only the opposite: still the provider's words.
        assertEquals("Fahrradmitnahme nicht möglich", bikeRemarkText(listOf(null to "Fahrradmitnahme nicht möglich")))
    }

    @Test
    fun withoutAWordedBikeHintTheGenericTextStandsAlone() {
        assertNull(bikeRemarkText(emptyList()))
        assertNull(bikeRemarkText(listOf("FB" to null, "FK" to "  ")))
        assertNull(bikeRemarkText(listOf("bf" to "barrierefrei", "WV" to "WLAN verfügbar")))
    }

    @Test
    fun theVbbApisAttributeNotesGiveTheBikeChip() {
        // #264: the official VBB API sends bicycles as an attribute note ("A"), not a HAFAS ReST remark.
        val notes = listOf(
            Triple("A", "FB", "Fahrradmitnahme begrenzt möglich"),
            Triple("A", "EH", "Fahrzeuggebundene Einstiegshilfe vorhanden"),
            Triple("R", null, "Bauarbeiten: Fahrrad nicht barrierefrei"),
        )
        val hints = vbbNoteHints(notes)
        assertEquals(listOf("FB" to "Fahrradmitnahme begrenzt möglich", "EH" to "Fahrzeuggebundene Einstiegshilfe vorhanden"), hints)
        assertEquals(setOf(RideFeature.BikeCarriage, RideFeature.StepFree), rideFeatures(hints))
        assertEquals("Fahrradmitnahme begrenzt möglich", bikeRemarkText(hints))
    }

    @Test
    fun aVbbNoteWithoutTypeCountsAsAnAttribute() {
        assertEquals(setOf(RideFeature.BikeCarriage), rideFeatures(vbbNoteHints(listOf(Triple(null, "FK", null)))))
        assertEquals(emptyList<Pair<String?, String?>>(), vbbNoteHints(listOf(Triple("M", "FB", "Fahrrad"))))
    }

    // ---- the boarding hint only while its change can still be made ----

    private val noon: java.time.OffsetDateTime = java.time.OffsetDateTime.parse("2026-12-01T12:00:00+01:00")

    private fun rideAt(line: String, departure: java.time.OffsetDateTime, arrival: java.time.OffsetDateTime, cancelled: Boolean = false) = Leg(
        line = line, product = "suburban", walking = false, from = "A", to = "B", departure = departure, plannedDeparture = departure,
        arrival = arrival, plannedArrival = arrival, departurePlatform = null, arrivalPlatform = null, direction = null, cancelled = cancelled,
    )

    @Test
    fun theHintStaysWhileTheChangeCanBeMade() {
        val arriving = rideAt("S1", noon, noon.plusMinutes(10))
        org.junit.Assert.assertTrue(boardingHintHolds(arriving, rideAt("S2", noon.plusMinutes(14), noon.plusMinutes(30))))
        // Arriving in the minute it leaves is still rated as a change, not as "zu spät".
        org.junit.Assert.assertTrue(boardingHintHolds(arriving, rideAt("S2", noon.plusMinutes(10), noon.plusMinutes(30))))
        org.junit.Assert.assertTrue(boardingHintHolds(arriving, rideAt("S2", noon.plusMinutes(13), noon.plusMinutes(30)), walkMinutes = 3))
    }

    @Test
    fun theHintGoesOnceTheChangeIsMissedByTheLiveTimes() {
        // The S1 is 9 minutes late by now: the S2 leaves before it arrives ("zu spät").
        val late = rideAt("S1", noon.plusMinutes(9), noon.plusMinutes(19))
        val next = rideAt("S2", noon.plusMinutes(14), noon.plusMinutes(30))
        org.junit.Assert.assertFalse(boardingHintHolds(late, next))
        // Before the walk to it is done: too late as well, as ChangeTime.possible says.
        val arriving = rideAt("S1", noon, noon.plusMinutes(10))
        org.junit.Assert.assertFalse(boardingHintHolds(arriving, rideAt("S2", noon.plusMinutes(12), noon.plusMinutes(30)), walkMinutes = 3))
        assertEquals(changeTime(arriving, next, 3).possible, boardingHintHolds(arriving, next, 3))
        // A cancelled connection is no reason to board anywhere either.
        org.junit.Assert.assertFalse(boardingHintHolds(arriving, rideAt("S2", noon.plusMinutes(14), noon.plusMinutes(30), cancelled = true)))
    }

    @Test
    fun oneLatePollDoesNotTakeTheHintAwayButTwoDo() {
        BoardingHintGrace.clear()
        val next = rideAt("S2", noon.plusMinutes(14), noon.plusMinutes(30))
        val onTime = rideAt("S1", noon, noon.plusMinutes(10))
        // The same ride by later live times (its timetable stays).
        val late = onTime.copy(departure = noon.plusMinutes(9), arrival = noon.plusMinutes(19))
        val t = 1_000_000L
        org.junit.Assert.assertTrue(boardingHintShown(onTime, next, nowMillis = t))
        // One poll 30 s later says the S1 is 9 minutes late, the next one says it is not: the hint stays.
        org.junit.Assert.assertTrue(boardingHintShown(late, next, nowMillis = t + 30_000))
        org.junit.Assert.assertTrue(boardingHintShown(late, next, nowMillis = t + 50_000))
        org.junit.Assert.assertTrue(boardingHintShown(onTime, next, nowMillis = t + 60_000))
        // Late on two polls in a row: gone, as the rating says "zu spät".
        org.junit.Assert.assertTrue(boardingHintShown(late, next, nowMillis = t + 90_000))
        org.junit.Assert.assertTrue(boardingHintShown(late, next, nowMillis = t + 120_000))
        org.junit.Assert.assertFalse(boardingHintShown(late, next, nowMillis = t + 135_000))
        org.junit.Assert.assertFalse(boardingHintShown(late, next, nowMillis = t + 150_000))
        // Back in time: back.
        org.junit.Assert.assertTrue(boardingHintShown(onTime, next, nowMillis = t + 180_000))
        BoardingHintGrace.clear()
    }

    @Test
    fun aChangeMissedFromTheStartOrCancelledGetsNoGrace() {
        BoardingHintGrace.clear()
        val next = rideAt("S2", noon.plusMinutes(14), noon.plusMinutes(30))
        val onTime = rideAt("S1", noon, noon.plusMinutes(10))
        val late = onTime.copy(departure = noon.plusMinutes(9), arrival = noon.plusMinutes(19))
        org.junit.Assert.assertFalse(boardingHintShown(late, next, nowMillis = 5_000L))
        org.junit.Assert.assertTrue(boardingHintShown(onTime, next, nowMillis = 10_000L))
        val cancelled = rideAt("S2", noon.plusMinutes(14), noon.plusMinutes(30), cancelled = true)
        org.junit.Assert.assertFalse(boardingHintShown(onTime, cancelled, nowMillis = 11_000L))
        // Another walk is another question: the short hint (no walk) does not keep the one with a walk alive.
        org.junit.Assert.assertTrue(boardingHintShown(onTime, rideAt("S2", noon.plusMinutes(12), noon.plusMinutes(30)), 0, nowMillis = 12_000L))
        org.junit.Assert.assertFalse(boardingHintShown(onTime, rideAt("S2", noon.plusMinutes(12), noon.plusMinutes(30)), 3, nowMillis = 13_000L))
        BoardingHintGrace.clear()
    }
}
