package io.github.jnbp.nextstop.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The tile index of a pack: scanned once, then only the things of the tiles asked for are
 * copied out; what cannot be placed comes with every read. Made-up places in whole degrees.
 */
class PackTilesTest {
    private fun tile(latitude: Double, longitude: Double): Long = Math.floor(latitude).toLong() * 1000 + Math.floor(longitude).toLong()

    private val a = tile(10.5, 20.5)
    private val b = tile(11.5, 20.5)
    private val c = tile(10.5, 21.5)

    private val pack = """
        {"license":"x","stations":[
          {"name":"Alpha \"}{[","ids":[],"lat":10.5,"lon":20.5,"platforms":[{"a":[10.5,20.5,10.6,20.6]}]},
          {"name":"Beta","lat":11.5,"lon":20.5},
          null,
          {"name":"No place","ids":["x"]}
        ],
        "stops":[{"name":"Gamma","pos":"1","lat":10.2,"lon":21.7,"mode":"b"},{"name":"Delta","pos":"2","lon":20.1,"lat":11.9}],
        "lineColors":[["bus","1","ff0000",10.5,20.5]],
        "stopAreas":[
          {"n":"Area A","p":[[10.4,20.4,"b","",{"b":["1"]}],[11.4,20.4,"b"]]},
          {"n":"Area late","p":[null,[11.1,20.1,"t"]]},
          {"n":"Area odd","p":[["10.0","20.0"]]},
          {"n":"Area C","ids":["de:1:2"],"p":[[10.9,21.9,"t","3",{"t":["M1"],"b":["2"]}]]}
        ],
        "generated":"2026"}
    """.trimIndent()

    private fun read(index: PackTiles, text: String, tiles: Set<Long>, colors: Boolean = false): JSONObject? =
        index.read(text.toByteArray(Charsets.UTF_8).inputStream(), tiles, colors)?.let { JSONObject(String(it, Charsets.UTF_8)) }

    private fun names(doc: JSONObject, section: String, key: String = "name"): List<String> {
        val array = doc.optJSONArray(section) ?: return emptyList()
        return (0 until array.length()).map { array.getJSONObject(it).optString(key) }
    }

    @Test
    fun firstReadKeepsOnlyTheTilesAskedForAndTheUnplaced() {
        val index = PackTiles(::tile)
        val doc = read(index, pack, setOf(a))!!
        assertTrue(index.indexed)
        assertEquals(listOf("Alpha \"}{[", "No place"), names(doc, "stations"))
        assertEquals(emptyList<String>(), names(doc, "stops"))
        // A stop area by its first position (a null one skipped); one whose first is not numbers is unplaced.
        assertEquals(listOf("Area A", "Area odd"), names(doc, "stopAreas", "n"))
        assertFalse(doc.has("lineColors"))
        assertFalse(doc.has("license"))
        assertEquals(setOf(a, b, c), index.tilesWithThings())
        assertEquals(9, index.things)
    }

    @Test
    fun laterReadsComeFromTheIndexAndMatchAFreshScan() {
        val index = PackTiles(::tile)
        read(index, pack, setOf(a))
        for (tiles in listOf(setOf(b), setOf(c), setOf(b, c), setOf(a))) {
            val later = read(index, pack, tiles)!!
            val fresh = read(PackTiles(::tile), pack, tiles)!!
            assertEquals(fresh.toString(), later.toString())
        }
        val bc = read(index, pack, setOf(b, c))!!
        assertEquals(listOf("Beta", "No place"), names(bc, "stations"))
        assertEquals(listOf("Gamma", "Delta"), names(bc, "stops"))
        assertEquals(listOf("Area late", "Area odd", "Area C"), names(bc, "stopAreas", "n"))
        // Whole things, nested values included.
        assertEquals("M1", bc.getJSONArray("stopAreas").getJSONObject(2).getJSONArray("p").getJSONArray(0).getJSONObject(4).getJSONArray("t").getString(0))
    }

    @Test
    fun theColoursComeOnlyWhenAskedForInTheirPlace() {
        val first = read(PackTiles(::tile), pack, setOf(c), colors = true)!!
        assertEquals("ff0000", first.getJSONArray("lineColors").getJSONArray(0).getString(2))
        val index = PackTiles(::tile)
        read(index, pack, setOf(c))
        val later = read(index, pack, setOf(c), colors = true)!!
        assertEquals(first.toString(), later.toString())
        assertFalse(read(index, pack, setOf(c))!!.has("lineColors"))
    }

    @Test
    fun anotherFileIsNotReadByTheOldIndex() {
        val index = PackTiles(::tile)
        read(index, pack, setOf(a))
        val other = pack.replace("\"license\":\"x\"", "\"license\":\"a longer licence text\"")
        assertNull(read(index, other, setOf(b)))
        assertFalse(index.indexed)
        // The next read, with the file opened anew, scans it again.
        assertEquals(listOf("Beta", "No place"), names(read(index, other, setOf(b))!!, "stations"))
        assertTrue(index.indexed)
    }

    @Test
    fun aFileTheScanCannotFollowGivesNull() {
        assertNull(read(PackTiles(::tile), "{\"stations\":[{\"name\":\"cut", setOf(a)))
        assertNull(read(PackTiles(::tile), "[1,2]", setOf(a)))
    }

    @Test
    fun anEmptyRequestStillBringsTheUnplaced() {
        val doc = read(PackTiles(::tile), pack, emptySet())!!
        assertEquals(listOf("No place"), names(doc, "stations"))
        assertEquals(listOf("Area odd"), names(doc, "stopAreas", "n"))
    }

    @Test
    fun plainDecimalsAsParseDouble() {
        val random = java.util.Random(7)
        val texts = (0 until 20000).map { "%.${random.nextInt(9)}f".format(java.util.Locale.ROOT, (random.nextDouble() - 0.5) * 360) } +
            listOf("0", "-0", "-0.0", "52.", "1.0000000000000002", "123456789012345", "1234567890123456", "0.1", "0.30000000000000004", "13.000000")
        for (text in texts) {
            val bytes = text.toByteArray(Charsets.ISO_8859_1)
            val quick = plainDecimal(bytes, bytes.size)
            if (!quick.isNaN()) assertEquals(text, java.lang.Double.parseDouble(text).toRawBits(), quick.toRawBits())
        }
        for (text in listOf("", "-", ".", "1e5", "1.2.3", "abc")) assertTrue(text, plainDecimal(text.toByteArray(), text.length).isNaN())
    }

    @Test
    fun aReplacedPackForgetsOnlyItsOwnTiles() {
        assertFalse(packReplaced(null, "asset"))
        assertFalse(packReplaced("file:10:1", "file:10:1"))
        assertTrue(packReplaced("asset", "file:10:1"))
        assertTrue(packReplaced("file:10:1", "file:10:2"))
        assertTrue(packReplaced("file:10:1", "asset"))
        val tried = hashSetOf("alpha" to 1L, "alpha" to 2L, "beta" to 1L)
        forgetRegionTiles(tried, "alpha")
        assertEquals(setOf("beta" to 1L), tried)
    }
}
