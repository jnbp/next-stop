package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * An additional run that stands in for a cancelled run of its line is shown once, as the
 * replacement; line names given only by their number get the letter of their product.
 * As seen at S Julius-Leber-Brücke on 13 November 2026: S1 to Wannsee cancelled, an extra
 * "1" from platform 1 at the same minute.
 */
class ReplacementRunTest {
    private val planned: OffsetDateTime = OffsetDateTime.parse("2026-11-13T13:06:00+01:00")

    private fun departure(
        line: String,
        minutes: Long = 0,
        cancelled: Boolean = false,
        additional: Boolean = false,
        platform: String? = "1",
        direction: String = "S Wannsee",
    ) = Departure(
        line = line,
        product = "suburban",
        direction = direction,
        time = planned.plusMinutes(minutes),
        plannedTime = planned.plusMinutes(minutes),
        delaySeconds = 0,
        platform = platform,
        cancelled = cancelled,
        additional = additional,
    )

    @Test
    fun numberOnlyRapidLinesGetTheirLetter() {
        assertEquals("S1", rapidLineName("1", "suburban"))
        assertEquals("U9", rapidLineName("9", "subway"))
        assertEquals("S41", rapidLineName("S41", "suburban"))
        assertEquals("186", rapidLineName("186", "bus"))
        assertEquals("RE 1", rapidLineName("RE 1", "regional"))
        assertNull(rapidLineName(null, "suburban"))
    }

    @Test
    fun theWordOfTheProductInFrontGoes() {
        assertEquals("50", rapidLineName("Tram 50", "tram"))
        assertEquals("50", rapidLineName("STR 50", "tram"))
        assertEquals("585", rapidLineName("Bus 585", "bus"))
        assertEquals("M48", rapidLineName("Bus M48", "bus"))
        assertEquals("F10", rapidLineName("Fähre F10", "ferry"))
        // Names whose letters are part of the line stay as they are.
        assertEquals("S1", rapidLineName("S1", "suburban"))
        assertEquals("RE1", rapidLineName("RE1", "regional"))
        assertEquals("ICE 27", rapidLineName("ICE 27", "express"))
        assertEquals("FEX", rapidLineName("FEX", "regional"))
        assertEquals("X7", rapidLineName("X7", "bus"))
        assertEquals("Bus", rapidLineName("Bus", "bus"))
        assertEquals("Bus Ost", rapidLineName("Bus Ost", "bus"))
    }

    @Test
    fun replacementTakesThePlaceOfTheCancelledRun() {
        val cancelled = departure("S1", cancelled = true)
        val extra = departure(rapidLineName("1", "suburban")!!, minutes = 1, additional = true)
        val later = departure("S1", minutes = 10)
        val board = mergeReplacements(listOf(cancelled, extra, later))
        assertEquals(2, board.size)
        assertEquals("S1", board[0].replaces)
        assertEquals(false, board[0].cancelled)
        assertEquals(later, board[1])
    }

    @Test
    fun otherPlatformTimeOrDirectionIsNoReplacement() {
        val cancelled = departure("S1", cancelled = true)
        listOf(
            departure("S1", additional = true, platform = "2"),
            departure("S1", minutes = 5, additional = true),
            departure("S2", additional = true),
        ).forEach { extra ->
            val board = mergeReplacements(listOf(cancelled, extra))
            assertEquals(2, board.size)
            assertNull(board.first { it.additional }.replaces)
        }
    }

    private val here = Stop("900000001", "Example Mitte", 52.50, 13.40, null)
    private val north = Stop("900000002", "Example Nord", 52.60, 13.40, null)
    private val nearNorth = Stop("900000003", "Example Halbnord", 52.55, 13.41, null)
    private val south = Stop("900000004", "Example Sued", 52.40, 13.40, null)

    @Test
    fun anAdditionalRunThatEndsEarlierStandsInAsWell() {
        // "S1 Example Nord 13:06 fällt aus" and "S1 Example Halbnord 13:07 Zusatzfahrt", one platform.
        val cancelled = departure("S1", cancelled = true, direction = "Example Nord").copy(stop = here, destination = north)
        val extra = departure("S1", minutes = 1, additional = true, direction = "Example Halbnord").copy(stop = here, destination = nearNorth)
        val board = mergeReplacements(listOf(cancelled, extra))
        assertEquals(1, board.size)
        assertEquals("S1", board[0].replaces)
        assertEquals("Example Halbnord", board[0].direction)
    }

    @Test
    fun theOtherWayIsNoReplacementWhereThePlacesTell() {
        // Same line and minute, the cancelled run without a platform any more: the places decide.
        val cancelled = departure("S1", cancelled = true, direction = "Example Nord", platform = null).copy(stop = here, destination = north)
        val back = departure("S1", minutes = 1, additional = true, direction = "Example Sued", platform = "2").copy(stop = here, destination = south)
        val board = mergeReplacements(listOf(cancelled, back))
        assertEquals(2, board.size)
        assertNull(board.first { it.additional }.replaces)
        assertEquals(false, sameHeading(back, cancelled))
        assertEquals(true, sameHeading(back.copy(destination = nearNorth), cancelled))
        assertNull(sameHeading(back.copy(destination = null), cancelled))
    }

    @Test
    fun platformsCountOnlyWhereBothAreKnown() {
        val extra = departure("S1", minutes = 1, additional = true, platform = "Gleis 1")
        // No platform on the cancelled run, or the same one written otherwise: one row.
        listOf(null, "", "1", "Gl. 1").forEach { platform ->
            val board = mergeReplacements(listOf(departure("S1", cancelled = true, platform = platform), extra))
            assertEquals("platform $platform", 1, board.size)
            assertEquals("S1", board[0].replaces)
        }
        assertEquals(2, mergeReplacements(listOf(departure("S1", cancelled = true, platform = "2"), extra)).size)
    }

    @Test
    fun aCancelledRingTrainAndTheExtraRunToAStationOnTheRing() {
        // "S41 Ring 22:15 fällt aus" and "S41 Example Halbnord 22:16 Zusatzfahrt, Gleis 11".
        val ring = departure("S41", cancelled = true, direction = "Ring", platform = null)
        val extra = departure("S41", minutes = 1, additional = true, direction = "Example Halbnord", platform = "11")
        val next = departure("S41", minutes = 5, direction = "Ring", platform = "11")
        val board = mergeReplacements(listOf(ring, extra, next))
        assertEquals(listOf("Example Halbnord", "Ring"), board.map { it.direction })
        assertEquals("S41", board[0].replaces)
        assertNull(board[1].replaces)
    }

    @Test
    fun onARingARunNotAnnouncedAsAdditionalStandsInToo() {
        val ring = departure("S41", cancelled = true, direction = "Ringbahn S41", platform = "11")
        val short = departure("S41", minutes = 2, direction = "Example Halbnord", platform = "11")
        assertEquals(true, ringRun(ring))
        assertEquals(false, ringRun(short))
        val board = mergeReplacements(listOf(ring, short))
        assertEquals(1, board.size)
        assertEquals("S41", board[0].replaces)
        // The other ring line, another platform or the next ring train are no stand-in.
        assertEquals(2, mergeReplacements(listOf(ring, short.copy(line = "S42"))).size)
        assertEquals(2, mergeReplacements(listOf(ring, short.copy(platform = "12"))).size)
        assertEquals(2, mergeReplacements(listOf(ring, departure("S41", minutes = 2, direction = "Ring", platform = "11"))).size)
        // Away from a ring a regular run to elsewhere is just another train.
        val plain = departure("S1", cancelled = true, direction = "Example Nord")
        assertEquals(2, mergeReplacements(listOf(plain, departure("S1", minutes = 2, direction = "Example Halbnord"))).size)
        assertEquals(false, ringRun(departure("S1", direction = "Springfeld")))
    }

    @Test
    fun ofTwoCancelledRunsTheNearerInTimeIsReplaced() {
        val first = departure("S1", minutes = -2, cancelled = true)
        val second = departure("S1", minutes = 1, cancelled = true)
        val extra = departure("S1", minutes = 1, additional = true)
        val board = mergeReplacements(listOf(first, second, extra))
        assertEquals(2, board.size)
        assertEquals(true, board[0].cancelled)
        assertEquals(planned.plusMinutes(-2), board[0].plannedTime)
    }

    @Test
    fun additionalRunDoublingARegularRunThatGoesShowsOnce() {
        // As on the watch at an S-Bahn station: "S1 S Oranienburg 13 min" and "1 S Oranienburg 13 min".
        val regular = departure("S1", direction = "S Oranienburg")
        val extra = departure(rapidLineName("1", "suburban")!!, additional = true, direction = "S Oranienburg")
        val other = departure("S1", direction = "S Zehlendorf", platform = "2")
        assertEquals(listOf(regular, other), mergeReplacements(listOf(regular, extra, other)))
        assertEquals(listOf(regular), mergeReplacements(listOf(extra, regular)))
    }

    @Test
    fun additionalRunAMinuteApartOrElsewhereStays() {
        val regular = departure("S1", direction = "S Oranienburg")
        listOf(
            departure("S1", minutes = 2, additional = true, direction = "S Oranienburg"),
            departure("S1", additional = true, direction = "S Oranienburg", platform = "2"),
            departure("S1", additional = true, direction = "S Wannsee"),
            departure("S2", additional = true, direction = "S Oranienburg"),
        ).forEach { extra -> assertEquals(2, mergeReplacements(listOf(regular, extra)).size) }
    }

    @Test
    fun replacementOfACancelledRunIsNotTakenForADouble() {
        val cancelled = departure("S1", cancelled = true)
        val extra = departure("S1", additional = true)
        val board = mergeReplacements(listOf(cancelled, extra))
        assertEquals(1, board.size)
        assertEquals("S1", board[0].replaces)
    }

    private fun stop(id: String) = Stop("9000$id", "Stop $id", 52.0, 13.0, null)
    private val juliusLeber = stop("57104")
    private val steglitz = stop("62202")
    private val target = stop("62999")

    private fun ride(line: String, product: String, from: Stop, to: Stop, leaves: Long, arrives: Long, cancelled: Boolean = false) = Leg(
        line, product, false, from.name, to.name, planned.plusMinutes(leaves), planned.plusMinutes(leaves),
        planned.plusMinutes(arrives), planned.plusMinutes(arrives), "1", null, null, cancelled,
        fromPlace = from, toPlace = to,
    )

    @Test
    fun journeyWithTheReplacementHidesTheCancelledOne() {
        val bus = ride("186", "bus", steglitz, target, 20, 30)
        val cancelled = Journey(listOf(ride("S1", "suburban", juliusLeber, steglitz, 0, 8, cancelled = true), bus))
        val replacement = Journey(listOf(ride("S1", "suburban", juliusLeber, steglitz, 1, 9), bus))
        val other = Journey(listOf(ride("S1", "suburban", juliusLeber, steglitz, 10, 18), ride("186", "bus", steglitz, target, 30, 40)))
        assertEquals(listOf(replacement, other), withoutReplacedJourneys(listOf(cancelled, replacement, other)))
        // Without the replacement the cancelled journey stays, so the user sees it is gone.
        assertEquals(listOf(cancelled, other), withoutReplacedJourneys(listOf(cancelled, other)))
        // Another bus after the replacement is another journey.
        val otherBus = Journey(listOf(ride("S1", "suburban", juliusLeber, steglitz, 1, 9), ride("186", "bus", steglitz, target, 25, 35)))
        assertEquals(2, withoutReplacedJourneys(listOf(cancelled, otherBus)).size)
    }

    @Test
    fun replacementAtAnotherStopOfTheSameStationMeetsTheCancelledRun() {
        val onePlatform = Stop("900062202", "S+U Rathaus Steglitz", 52.456164, 13.321717, null)
        val otherPlatform = Stop("de:11000:900062202::2", "S+U Rathaus Steglitz", 52.456200, 13.321800, null)
        val nearSameName = Stop("900099999", "Rathaus Steglitz", 52.456500, 13.321900, null)
        val farSameName = Stop("900099998", "Rathaus Steglitz", 52.470000, 13.340000, null)
        val cancelled = departure("S1", cancelled = true).copy(stop = onePlatform)
        listOf(onePlatform, otherPlatform, nearSameName).forEach { place ->
            val extra = departure("S1", minutes = 1, additional = true).copy(stop = place)
            val board = mergeDepartures(listOf(listOf(cancelled), listOf(extra)))
            assertEquals(1, board.size)
            assertEquals("S1", board[0].replaces)
        }
        // A stop far away with the same name is another place.
        val far = departure("S1", minutes = 1, additional = true).copy(stop = farSameName)
        assertEquals(2, mergeDepartures(listOf(listOf(cancelled), listOf(far))).size)
    }
}
