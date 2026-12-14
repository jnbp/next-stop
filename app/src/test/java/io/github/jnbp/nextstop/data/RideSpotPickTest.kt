package io.github.jnbp.nextstop.data

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The stop position a bus or tram ride is boarded at (see [pickRideSpot]), with the stop area
 * "S Südkreuz" as it is in the bundled osm-berlin.json (© OpenStreetMap contributors, ODbL 1.0),
 * read from the asset itself. The VBB sends "Pos. 1" for the 204 to S+U Zoologischer Garten and
 * the point of the whole station for the stop, 153 m from that position; OpenStreetMap lists
 * the 204 at Pos. 1 and at Pos. 2, and Pos. 2 lies 137 m from that point. The walk went to
 * "Pos. 2" while the ride said "Pos. 1".
 */
class RideSpotPickTest {
    private class Position(val lat: Double, val lon: Double, val number: String?, val lines: List<String>)

    // The point the VBB gives for "S Südkreuz Bhf (Berlin)", where the way of its buses starts.
    private val stationPoint = 52.475501 to 13.365548

    private fun area(name: String): List<Position> {
        val assets = listOf("src/main/assets", "app/src/main/assets").map(::File).first { it.isDirectory }
        val text = File(assets, "osm-berlin.json").readText()
        val start = text.indexOf("{\"n\": \"$name\"").takeIf { it >= 0 } ?: text.indexOf("{\"n\":\"$name\"")
        assertTrue("the stop area $name is in the asset", start >= 0)
        val points = text.substring(text.indexOf("\"p\":", start), text.indexOf("]]}", start) + 2)
        val one = Regex("""\[(\d+\.\d+),\s*(\d+\.\d+),\s*"[bt]+"(?:,\s*"([^"]*)"(?:,\s*\{([^}]*)\})?)?\]""")
        return one.findAll(points).map { match ->
            val lines = Regex("\"([^\"]+)\"").findAll(match.groupValues[4].replace(Regex("\"[bt]\":"), "")).map { it.groupValues[1] }.toList()
            Position(match.groupValues[1].toDouble(), match.groupValues[2].toDouble(), match.groupValues[3].ifEmpty { null }, lines)
        }.toList()
    }

    private fun candidates(positions: List<Position>, line: String) = positions.map {
        SpotCandidate(it, platformNumber(it.number), line in it.lines, PathJoin.meters(stationPoint, it.lat to it.lon))
    }

    @Test
    fun theAssetListsThe204AtTwoPositionsOfSuedkreuz() {
        val positions = area("S Südkreuz")
        assertEquals(listOf("1", "2"), positions.filter { "204" in it.lines }.map { it.number })
        // The position the VBB names lies farther from the point of the station than the other one.
        val byNumber = candidates(positions, "204").associateBy { it.number }
        assertTrue(byNumber.getValue("1").meters > 150.0)
        assertTrue(byNumber.getValue("2").meters < byNumber.getValue("1").meters)
    }

    @Test
    fun theWalkLeadsToThePositionTheRideNames() {
        val pick = pickRideSpot(candidates(area("S Südkreuz"), "204"), wanted = platformNumber("Pos. 1"))
        assertNotNull(pick)
        assertEquals("1", pick!!.item.number)
        assertTrue(pick.labelled)
    }

    @Test
    fun theM46TooAndItsOtherDirection() {
        val positions = area("S Südkreuz")
        assertEquals("1", pickRideSpot(candidates(positions, "M46"), platformNumber("Pos. 1"))!!.item.number)
        assertEquals("3", pickRideSpot(candidates(positions, "M46"), platformNumber("Pos. 3"))!!.item.number)
    }

    @Test
    fun withoutANumberTheLineAndTheNearestDecideAsBefore() {
        // Transitous names no position: of the two that list the 204, the nearer one.
        val pick = pickRideSpot(candidates(area("S Südkreuz"), "204"), wanted = null)!!
        assertEquals("2", pick.item.number)
        assertTrue(pick.labelled)
    }

    @Test
    fun aNumberOpenStreetMapDoesNotHaveKeepsThePlaceButNotItsOtherNumber() {
        // The provider says "Pos. 7", OpenStreetMap numbers the positions 1 to 3: the walk still
        // leads to the position of the line, but is not called by a number the ride does not say.
        val pick = pickRideSpot(candidates(area("S Südkreuz"), "204"), wanted = "7")!!
        assertEquals("2", pick.item.number)
        assertFalse(pick.labelled)
    }

    @Test
    fun aNumberedPositionFarOffIsNotTaken() {
        val far = listOf(SpotCandidate("far", "1", listsLine = true, meters = 900.0), SpotCandidate("near", null, listsLine = false, meters = 20.0))
        val pick = pickRideSpot(far, wanted = "1")!!
        assertEquals("near", pick.item)
        assertTrue(pick.labelled)
    }

    @Test
    fun ofTwoPositionsWithTheNumberTheOneOfTheLineWins() {
        // OpenStreetMap numbers two positions "3" (S+U Alexanderplatz/Memhardstraße: N2/N5/N40 and N42, 67 m apart).
        val twice = listOf(
            SpotCandidate("N42", "3", listsLine = false, meters = 40.0),
            SpotCandidate("N5", "3", listsLine = true, meters = 95.0),
        )
        assertEquals("N5", pickRideSpot(twice, wanted = "3")!!.item)
        // Where neither lists the line, the nearer one.
        assertEquals("N42", pickRideSpot(twice.map { SpotCandidate(it.item, it.number, false, it.meters) }, wanted = "3")!!.item)
    }

    @Test
    fun nothingNearGivesNothing() {
        assertNull(pickRideSpot(listOf(SpotCandidate("a", null, listsLine = false, meters = 80.0)), wanted = null))
        assertNull(pickRideSpot(emptyList<SpotCandidate<String>>(), wanted = "1"))
    }
}
