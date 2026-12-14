package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r40board: where to board a regional train, whose length the app does not know (one railcar
 * or a long double-deck train). The regional platform "2;3" of Berlin Ostbahnhof as mapped in
 * osm-berlin.json (© OpenStreetMap contributors, ODbL 1.0), about 430 m long, with no line on it
 * (the assets name lines only at platforms of the S-Bahn and U-Bahn).
 */
class BoardingRegionalTest {
    private val west = 52.511514 to 13.431155
    private val east = 52.509608 to 13.436828
    private val middle = ((west.first + east.first) / 2) to ((west.second + east.second) / 2)

    // A point on the way in from the west (towards Jannowitzbrücke): the train runs east.
    private val fromWest = 52.5150 to 13.4185

    // A point [meters] from the east end of the platform back along it.
    private fun back(meters: Double): Pair<Double, Double> {
        val share = meters / BoardingGeometry.distance(west, east)
        return (east.first + (west.first - east.first) * share) to (east.second + (west.second - east.second) * share)
    }

    private fun decide(exit: Pair<Double, Double>, product: String = "regional") =
        BoardingGeometry.platformEstimate(west, east, fromWest, exit, product)

    @Test
    fun exitAtTheFrontEndIsTheFrontForAnyLength() {
        assertEquals(2, decide(east).estimate?.part)
        assertEquals(2, decide(back(10.0), "express").estimate?.part)
    }

    @Test
    fun exitAtTheRearEndIsTheRearForAnyLength() {
        assertEquals(0, decide(west).estimate?.part)
        assertEquals(0, decide(middle).estimate?.part)
    }

    @Test
    fun exitWhereTheLengthDecidesGivesNone() {
        // 100 m behind the front end: the middle of a long train, behind a railcar.
        val decision = decide(back(100.0))
        assertNull(decision.estimate)
        assertTrue(decision.unclear)
        assertTrue(decision.reason.startsWith("length unknown"))
    }

    @Test
    fun trainsOfKnownLengthStayAsTheyWere() {
        // The S-Bahn (147 m) on the same geometry: an estimate as before, never refused for its length.
        val decision = decide(back(100.0), "suburban")
        assertFalse(decision.unclear)
        assertEquals(1, decision.estimate?.part)
    }

    @Test
    fun unlinedPlatformsAreThoseOfTrains() {
        val regional = OsmPlatform(west, east, "2;3", null, emptyList())
        val sBahn = OsmPlatform(52.51123 to 13.433798, 52.510093 to 13.436463, "8;9", null, listOf("S3", "S5"))
        assertEquals(listOf(regional), unlinedPlatforms(listOf(sBahn, regional)))
        // The S-Bahn keeps finding its own platform by its line, never the regional one.
        assertEquals(listOf(sBahn), platformsOfLine("S5", null, listOf(sBahn, regional)))
        // A regional train finds its platform by its number only; without one, none.
        assertEquals(listOf(regional), platformsOfLine("RE1", "3", listOf(sBahn, regional)))
        assertEquals(emptyList<OsmPlatform>(), platformsOfLine("RE1", null, listOf(sBahn, regional)))
    }
}
