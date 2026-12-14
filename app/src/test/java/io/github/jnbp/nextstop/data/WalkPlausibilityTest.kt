package io.github.jnbp.nextstop.data

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One plausibility rule for every computed walk (see [implausibleWalk]): far longer than its
 * straight line, or far longer than the typical walk of its station, it is not used. Checked
 * on made-up walks and over every complex of the bundled change walks.
 */
class WalkPlausibilityTest {
    @Test
    fun aWayFarLongerThanItsStraightLineIsImplausible() {
        // 140 m apart, 11 minutes (825 m at 75 m/min).
        assertTrue(implausibleWalk(660, 140.0))
        // Down to the U-Bahn: 20 m apart, 3 minutes with stairs, is fine.
        assertFalse(implausibleWalk(180, 20.0))
        // Long but straight: 900 m apart, 13 minutes.
        assertFalse(implausibleWalk(780, 900.0))
    }

    @Test
    fun aWalkFarLongerThanTheStationsTypicalOneIsImplausible() {
        assertTrue(implausibleWalk(1440, 700.0, typicalSeconds = 240))
        assertFalse(implausibleWalk(700, 700.0, typicalSeconds = 240))
        // A big station whose walks are long anyway.
        assertFalse(implausibleWalk(800, 700.0, typicalSeconds = 400))
        // A stop at the far end of a big station (or of an airport): 13 minutes for 820 m apart
        // is long for the station, but runs about as far as its ends lie apart; it stays.
        assertFalse(implausibleWalk(810, 820.0, typicalSeconds = 265))
        assertFalse(implausibleWalk(690, 450.0, typicalSeconds = 228))
    }

    @Test
    fun anImplausibleMeasuredWalkBecomesAnEstimateAndAStepFreeOneIsDropped() {
        val wrong = plausibleTransferWalk(TransferWalk(1440, null, false), 150.0, 200)
        assertTrue(wrong.estimate)
        val free = plausibleTransferWalk(TransferWalk(120, 1000, false), 100.0, 120)
        assertFalse(free.estimate)
        assertNull(free.stepFreeSeconds)
        val fine = TransferWalk(120, 150, false)
        assertEquals(fine, plausibleTransferWalk(fine, 100.0, 120))
    }

    @Test
    fun theStraightLineBetweenPlatformsAndStops() {
        // A platform axis from west to east, a stop 100 m north of its middle.
        val axis = doubleArrayOf(52.5, 13.4, 52.5, 13.403)
        val north = 52.5 + 100.0 / 111_320.0 to 13.4015
        val meters = endsMeters(listOf(axis), listOf(north), 0, 1)!!
        assertEquals(100.0, meters, 1.0)
        assertNull(endsMeters(listOf(axis), listOf(north), 0, 5))
    }

    /**
     * Every bundled change walk as the app reads it (Berlin and every state): none that a change
     * or a map uses is implausible. Prints the numbers per pack.
     */
    @Test
    fun noUsedWalkOfAnyPackIsImplausible() {
        val assets = assetsDir() ?: return
        val files = listOf(File(assets, "transfer-walks-berlin.json")) +
            (File(assets, "osm-regions").listFiles { f -> f.name.startsWith("transfer-walks-") }?.sortedBy { it.name } ?: emptyList())
        var total = 0
        var dropped = 0
        for (file in files) {
            val index = TransferWalkIndex.parse(file.readText())
            var walks = 0
            var estimates = 0
            var longest = 0
            for (station in index.stations) {
                val size = station.platforms.size + station.stops.size
                val pairs = (0 until size).flatMap { i -> (i + 1 until size).mapNotNull { j -> station.walk(i, j)?.let { Triple(i, j, it) } } }
                // The typical walk as the app reads the complex: the median of all its walks.
                val typical = typicalSeconds(pairs.map { it.third.seconds })
                for ((i, j, walk) in pairs) {
                    walks++
                    if (walk.estimate) {
                        estimates++
                        continue
                    }
                    longest = maxOf(longest, walk.seconds)
                    val straight = endsMeters(station.platforms, station.stops, i, j)!!
                    assertFalse("${station.name} $i-$j ${walk.seconds}s", implausibleWalk(walk.seconds, straight, typical))
                }
            }
            total += walks
            dropped += estimates
            println("WALKS ${file.name}: ${index.stations.size} complexes, $walks walks, $estimates not used (estimate or implausible), longest used ${longest}s")
        }
        println("WALKS total $total, not used $dropped")
    }

    private fun assetsDir(): File? = listOfNotNull(System.getenv("W")?.let { "$it/app/src/main/assets" }, "app/src/main/assets", "../app/src/main/assets", "src/main/assets")
        .map { File(it) }
        .firstOrNull { File(it, "transfer-walks-berlin.json").exists() }
}
