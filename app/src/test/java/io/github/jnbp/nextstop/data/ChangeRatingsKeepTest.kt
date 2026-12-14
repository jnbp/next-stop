package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The rated changes of a journey are worked out once, however many journeys a search has loaded (see ChangeRatings). */
class ChangeRatingsKeepTest {
    private val start = OffsetDateTime.parse("2026-11-14T08:00:00+01:00")
    private val a = Stop("100", "Stop A", 52.40, 13.30, null)
    private val b = Stop("200", "Hub", 52.45, 13.35, null)
    private val c = Stop("300", "Far", 52.50, 13.40, null)

    private fun journey(i: Int): Journey {
        val t = start.plusMinutes(i * 3L)
        return Journey(
            listOf(
                Leg("B1", "bus", false, a.name, b.name, t, t, t.plusMinutes(10), t.plusMinutes(10), "1", "2", null, false, fromPlace = a, toPlace = b, tripId = "b-$i"),
                Leg("T1", "regional", false, b.name, c.name, t.plusMinutes(14), t.plusMinutes(14), t.plusMinutes(30), t.plusMinutes(30), "3", "4", null, false, fromPlace = b, toPlace = c, tripId = "t-$i"),
            ),
        )
    }

    @Test
    fun manyLoadedJourneysAreRatedOnceEach() {
        // Some hours of pages: more journeys than a small table of kept answers holds.
        val journeys = (0 until 600).map { journey(it) }
        journeys.forEach { journeyChangesOf(it) }
        val before = ChangeRatings.computed
        // Every view asks again: the filter of the levels, the tags, the columns of the chart.
        repeat(3) { journeys.forEach { journeyComfort(it) } }
        assertEquals(0L, ChangeRatings.computed - before)
    }

    @Test
    fun anotherSettingRatesAgain() {
        val one = journey(1)
        journeyChangesOf(one)
        val before = ChangeRatings.computed
        ChangeRatings.clear()
        journeyChangesOf(one)
        assertTrue(ChangeRatings.computed > before)
        assertEquals(journeyChangesOf(one), journeyChangesOf(journey(1)))
    }

    @Test
    fun aCopyOfAJourneyKeepsItsRating() {
        // r47 review: the copies of every selection pass (grouped ones, the level of the search) were rated anew.
        val journeys = (0 until 50).map { journey(1000 + it) }
        journeys.forEach { journeyChangesOf(it) }
        val before = ChangeRatings.computed
        val copies = journeys.map { it.copy(groupedAlternatives = 2) } + journeys.map { it.copy(foundLevel = TransferComfort.Risky) }
        for (copy in copies) assertEquals(1, journeyChangesOf(copy).size)
        assertEquals(0L, ChangeRatings.computed - before)
    }

    @Test
    fun aRefreshWithoutNewsKeepsTheRatingOnItsOwnLegs() {
        val first = journey(2000)
        val rated = journeyChangesOf(first).single()
        val before = ChangeRatings.computed
        val reused = ChangeRatings.reused
        // The same journey read again from the provider: other objects, the same content, another notice.
        val again = Journey(journey(2000).legs.map { it.copy(warnings = listOf(Warning("Note", "Text"))) })
        val change = journeyChangesOf(again).single()
        assertEquals(0L, ChangeRatings.computed - before)
        assertEquals(1L, ChangeRatings.reused - reused)
        assertEquals(rated.tightness, change.tightness)
        assertEquals(rated.spare, change.spare)
        assertEquals(rated.walkMinutes, change.walkMinutes)
        // The change holds the legs of the journey asked for, not those of the one rated before.
        assertTrue(change.arriving === again.legs[0] && change.next === again.legs[1])
        // Fresh live data the rating reads (the train two minutes late) is rated anew.
        val late = Journey(journey(2000).legs.mapIndexed { index, leg -> if (index == 0) leg.copy(arrival = leg.arrival.plusMinutes(2)) else leg })
        val lateChange = journeyChangesOf(late).single()
        assertEquals(1L, ChangeRatings.computed - before)
        assertEquals(rated.spare - 2, lateChange.spare)
        // And another platform too.
        journeyChangesOf(Journey(journey(2000).legs.mapIndexed { index, leg -> if (index == 1) leg.copy(departurePlatform = "9") else leg }))
        assertEquals(2L, ChangeRatings.computed - before)
    }

    @Test
    fun theTablesAreBounded() {
        val tables = RatingTables(most = 8)
        val kept = (0 until 40).map { journey(3000 + it) }
        for (one in kept) tables.keep(one.legs, KeptRating(RatedChanges(emptyList(), emptyList()), 1, 1), ratingKeyOf(one.legs))
        assertEquals(8, tables.size)
        assertTrue(tables.ofLegs(kept.last().legs) != null && tables.ofLegs(kept.first().legs) == null)
        assertTrue(tables.ofContent(ratingKeyOf(journey(3039).legs)) != null && tables.ofContent(ratingKeyOf(kept.first().legs)) == null)
    }

    @Test
    fun dataComingInPiecesClearsTheKeptRatingsOnce() {
        // r47 review: every tile of a pack was other data and dropped every kept answer.
        val one = journey(4000)
        journeyChangesOf(one)
        val lookup = transferWalkSeconds
        try {
            val clearings = ChangeRatings.clearings
            val before = ChangeRatings.computed
            ChangeRatings.holdData()
            repeat(5) {
                transferWalkSeconds = { _, _ -> null }
                journeyChangesOf(one)
            }
            assertEquals(0L, ChangeRatings.computed - before)
            assertEquals(clearings, ChangeRatings.clearings)
            ChangeRatings.releaseData()
            assertEquals(clearings + 1, ChangeRatings.clearings)
            journeyChangesOf(one)
            assertEquals(1L, ChangeRatings.computed - before)
            // Nothing came in: no clearing.
            ChangeRatings.holdData()
            ChangeRatings.releaseData()
            assertEquals(clearings + 1, ChangeRatings.clearings)
        } finally {
            transferWalkSeconds = lookup
        }
    }

    @Test
    fun theKeyOfTheLegsIsMadeOfTheirValuesNotOfHashCodes() {
        // r49 (review): "Aa" and "BB" have one hashCode; two trips, lines or stops named so are not one journey.
        assertEquals("Aa".hashCode(), "BB".hashCode())
        fun legs(trip: String, stop: Stop = b, platform: String = "2", first: String = "x", second: String = "yz") = listOf(
            Leg("B1", "bus", false, a.name, stop.name, start, start, start.plusMinutes(10), start.plusMinutes(10), "1", platform, first, false, fromPlace = a, toPlace = stop, tripId = trip),
            Leg("T1", "regional", false, stop.name, c.name, start.plusMinutes(14), start.plusMinutes(14), start.plusMinutes(30), start.plusMinutes(30), "3", "4", second, false, fromPlace = stop, toPlace = c, tripId = "t"),
        )
        val base = ratingKeyOf(legs("Aa"))
        // The same values in other objects: the same key.
        assertEquals(base, ratingKeyOf(legs(String(charArrayOf('A', 'a')), b.copy())))
        assertEquals(base.hashCode(), ratingKeyOf(legs("Aa")).hashCode())
        assertTrue(base != ratingKeyOf(legs("BB")))
        assertTrue(base != ratingKeyOf(legs("Aa", platform = "BB")) && ratingKeyOf(legs("Aa", platform = "Aa")) != ratingKeyOf(legs("Aa", platform = "BB")))
        // A stop of another name with the same hashCode of the name, and one a little further on.
        assertTrue(ratingKeyOf(legs("Aa", b.copy(name = "Aa"))) != ratingKeyOf(legs("Aa", b.copy(name = "BB"))))
        assertTrue(base != ratingKeyOf(legs("Aa", b.copy(latitude = 52.4501))))
        // Where one string ends and the next begins counts.
        assertTrue(ratingKeyOf(legs("Aa", first = "xy", second = "z")) != ratingKeyOf(legs("Aa", first = "x", second = "yz")))
        // Stopovers and the products of a stop (a set: in any order).
        val withStops = legs("Aa").map { it.copy(stopovers = listOf(Stopover("Aa", start, start, null))) }
        val otherStops = legs("Aa").map { it.copy(stopovers = listOf(Stopover("BB", start, start, null))) }
        assertTrue(ratingKeyOf(withStops) != ratingKeyOf(otherStops))
        assertEquals(ratingKeyOf(legs("Aa", b.copy(products = linkedSetOf("bus", "tram")))), ratingKeyOf(legs("Aa", b.copy(products = linkedSetOf("tram", "bus")))))
    }
}
