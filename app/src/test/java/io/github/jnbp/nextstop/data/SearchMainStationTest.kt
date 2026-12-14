package io.github.jnbp.nextstop.data

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * "Leipzig Hauptbahnhof" typed in Berlin gave an empty list (rv75): the regional provider found
 * "Leipzig Hbf", but its hit outside its area was dropped because the provider for all of
 * Germany was in use (which had failed), and the block of far stations did not take "Hbf" for
 * "Hauptbahnhof".
 */
class SearchMainStationTest {
    private val berlin = 52.52 to 13.40
    private val leipzigHbf = Stop("900000123456", "Leipzig Hbf", 51.345, 12.382, null, products = setOf("express", "regional"))
    private val leipzigMesse = Stop("tr:de-l-messe", "Leipzig Messe", 51.396, 12.389, null, products = setOf("express", "regional"))

    @Test
    fun aFailedNationalProviderDoesNotDropTheRegionalHit() {
        val found = listOf(
            DataSource.Bvg to Result.success(listOf(leipzigHbf)),
            DataSource.Transitous to Result.failure<List<Stop>>(IOException("geocode failed")),
        )
        val merged = mergeSearch("Leipzig Hauptbahnhof", found, Result.failure(IOException("photon")), 8, null, berlin, covered = { _, _ -> true })
        assertEquals(listOf("Leipzig Hbf"), merged.map { it.name })
    }

    @Test
    fun aRegionalHitOutsideItsAreaComesAfterTheNationalOnes() {
        val found = listOf(
            DataSource.Bvg to Result.success(listOf(leipzigHbf)),
            DataSource.Transitous to Result.success(listOf(leipzigMesse)),
        )
        val merged = mergeSearch("Leipzig", found, Result.success(emptyList()), 8, null, berlin, covered = { _, _ -> true })
        assertTrue(merged.map { it.name }.containsAll(listOf("Leipzig Hbf", "Leipzig Messe")))
    }

    @Test
    fun regionalHitsOutsideOnlyFillRowsLeftOver() {
        // Six regional hits in its area, five outside it, three of the national provider, ten rows:
        // the hits in the area keep the rows they had before (the outside ones do not count for the share).
        val inside = (1..6).map { Stop("90000000010$it", "Example Lane $it", 52.50 + it * 0.01, 13.30 + it * 0.01, null) }
        val outside = (1..5).map { Stop("90000000020$it", "Example Lane Far $it", 51.30 + it * 0.01, 12.30 + it * 0.01, null) }
        val national = (1..3).map { Stop("tr:x$it", "Example Lane South $it", 48.10 + it * 0.01, 11.50 + it * 0.01, null) }
        val found = listOf(
            DataSource.Bvg to Result.success(inside + outside),
            DataSource.Transitous to Result.success(national),
        )
        // The share of the rows, without a region (rv114: with one, the namesakes outside it go, see below).
        val merged = mergeSearch("Example Lane", found, Result.success(emptyList()), 10, null, null, covered = { _, _ -> true })
        assertEquals(10, merged.size)
        assertEquals(6, merged.count { it in inside })
        assertEquals(3, merged.count { it in national })
        // rv114: local first: in Berlin, the namesakes of the text far outside it are left out.
        val local = mergeSearch("Example Lane", found, Result.success(emptyList()), 10, null, berlin, covered = { _, _ -> true })
        assertEquals(inside, local)
    }

    @Test
    fun theSameStationFromBothProvidersShowsOnce() {
        val twin = leipzigHbf.copy(id = "tr:de-l-hbf", name = "Leipzig Hauptbahnhof")
        val found = listOf(
            DataSource.Bvg to Result.success(listOf(leipzigHbf)),
            DataSource.Transitous to Result.success(listOf(twin)),
        )
        assertEquals(1, mergeSearch("Leipzig Hauptbahnhof", found, Result.success(emptyList()), 8, null, berlin, covered = { _, _ -> true }).size)
    }

    @Test
    fun hauptbahnhofAndHbfAreOneWord() {
        val tokens = searchTokens("Leipzig Hauptbahnhof")
        assertTrue(placeScore(tokens, leipzigHbf, null) > 0)
        assertTrue(placeScore(searchTokens("Leipzig Hbf"), leipzigHbf.copy(name = "Leipzig Hauptbahnhof"), null) > 0)
        // Typing on: "Leipzig Haupt" still finds it.
        assertTrue(placeScore(searchTokens("Leipzig Haupt"), leipzigHbf, null) > 0)
    }

    @Test
    fun theFarBlockTakesHbfForHauptbahnhof() {
        val blocks = longDistanceBlocks("Leipzig Hauptbahnhof", emptyList(), listOf(leipzigHbf), berlin)
        assertEquals(listOf("Leipzig Hbf"), blocks.far.map { it.name })
    }
}
