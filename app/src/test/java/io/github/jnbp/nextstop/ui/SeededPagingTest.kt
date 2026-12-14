package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.Leg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.OffsetDateTime
import java.time.ZoneOffset

/** rv157: a trip opened without a search gets one, and the chart never guesses its ends. */
class SeededPagingTest {
    private val base = OffsetDateTime.of(2026, 12, 19, 21, 27, 0, 0, ZoneOffset.ofHours(1))

    private fun ride(from: Long, to: Long, line: String) = Leg(
        line = line, product = "nationalExpress", walking = false, from = "A", to = "B",
        departure = base.plusMinutes(from), plannedDeparture = null,
        arrival = base.plusMinutes(to), plannedArrival = null,
        departurePlatform = null, arrivalPlatform = null, direction = null, cancelled = false,
    )

    @Test
    fun withoutASearchAnEdgeAsksOneInsteadOfSayingTheEnd() {
        assertEquals(RefLessEdge.Search, refLessEdge(searched = false))
        assertEquals(RefLessEdge.End, refLessEdge(searched = true))
    }

    @Test
    fun theOpenedJourneyStaysThePickedCopyWhenTheSearchFindsItAgain() {
        val seeded = Journey(listOf(ride(0, 450, "ICE 699")), refreshToken = "opened")
        val again = Journey(listOf(ride(0, 450, "ICE 699")), refreshToken = "fresh")
        val other = Journey(listOf(ride(17, 620, "ICE 273")))
        val merged = withSeeded(listOf(again, other), seeded)
        assertEquals(2, merged.size)
        assertEquals("opened", merged.first { it.legs.first().line == "ICE 699" }.refreshToken)
        assertTrue(merged.any { it.id == seeded.id })
    }

    @Test
    fun theOpenedJourneyIsNotDroppedWhenTheSearchMissesIt() {
        val seeded = Journey(listOf(ride(0, 450, "ICE 699")))
        val other = Journey(listOf(ride(17, 620, "ICE 273")))
        val merged = withSeeded(listOf(other), seeded)
        assertEquals(listOf(seeded.id, other.id), merged.map { it.id })
        assertEquals(listOf(other), withSeeded(listOf(other), null))
    }

    @Test
    fun bothEdgeBadgesAtOnceAreStackedNotSideBySide() {
        assertTrue(edgeBadgesStacked(earlierShown = true, laterShown = true))
        assertFalse(edgeBadgesStacked(earlierShown = true, laterShown = false))
        assertFalse(edgeBadgesStacked(earlierShown = false, laterShown = true))
    }

    private fun source(name: String): String =
        listOf(File("src/main/java/io/github/jnbp/nextstop/ui/$name"), File("app/src/main/java/io/github/jnbp/nextstop/ui/$name"))
            .first { it.exists() }.readText()

    @Test
    fun anEdgeWithoutReferencesSaysTheEndOnlyAfterASearch() {
        val root = source("AppRoot.kt")
        // Both edges route a missing reference through refLessEdge, never straight to End.
        val guarded = Regex("""references\.isEmpty\(\)\)\s*\{\s*if \(refLessEdge\(paging\.searched\)""").findAll(root).count()
        assertEquals(2, guarded)
        // Opening a planned or imported trip seeds it and asks a search around it.
        val open = root.substringAfter("fun openPlannedJourney(").substringBefore("\n    }\n")
        assertTrue(open.contains("paging.seeded = journey"))
        assertTrue(open.contains("searchJourneys(keepView = true, quiet = true)"))
    }
}
