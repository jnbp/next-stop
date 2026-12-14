package io.github.jnbp.nextstop.data

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RegionManifestTest {
    private val sha = "a".repeat(64)
    private val rawSha = "b".repeat(64)

    private fun file(name: String, url: String = "$name.gz") =
        """{"name":"$name","url":"$url","compression":"gzip","size":100,"sha256":"$sha","rawSize":400,"rawSha256":"$rawSha"}"""

    private fun region(id: String, files: String = file("osm-$id.json"), cover: String = "[[496,60,62],[497,61]]") =
        """{"id":"$id","name":{"de":"Luxemburg","en":"Luxembourg"},"country":"lu","dataDate":"2026-11-30","files":[$files],"cover":$cover}"""

    private fun manifest(regions: String, format: Int = 2) =
        """{"format":$format,"generated":"2026-12-02","attribution":"(c) OpenStreetMap contributors, ODbL 1.0","cell":0.1,"regions":[$regions]}"""

    private fun ok(text: String): RegionManifest = (parseRegionManifest(text) as RegionManifestResult.Ok).manifest

    @Test
    fun readsARegionWithItsFilesAndCover() {
        val manifest = ok(manifest(region("luxembourg", file("osm-luxembourg.json") + "," + file("transfer-walks-luxembourg.json"))))
        assertEquals(2, manifest.format)
        assertEquals("2026-12-02", manifest.generated)
        val region = manifest.region("luxembourg")!!
        assertEquals("Luxemburg", region.name("de"))
        assertEquals("Luxemburg", region.name("de-AT"))
        assertEquals("Luxembourg", region.name("en"))
        assertEquals("Luxembourg", region.name("hu"))
        assertEquals("LU", region.country)
        assertEquals("2026-11-30", region.dataDate)
        assertEquals(200L, region.downloadBytes)
        assertEquals(800L, region.installedBytes)
        assertEquals(4, region.cover.size)
        assertEquals("osm-luxembourg.json.gz", region.files[0].url)
    }

    @Test
    fun readsWhatTheStationFileHoldsWhereTheToolCountedIt() {
        val counted = region("luxembourg").dropLast(1) + ""","stations":{"platforms":120,"entrances":35,"lifts":0}}"""
        assertEquals(StationCounts(platforms = 120, entrances = 35, lifts = 0), ok(manifest(counted)).region("luxembourg")!!.stationCounts)
        // An older manifest says nothing, and a count that is no count is not taken.
        assertNull(ok(manifest(region("luxembourg"))).region("luxembourg")!!.stationCounts)
        val broken = region("luxembourg").dropLast(1) + ""","stations":{"platforms":-1,"entrances":"x"}}"""
        assertNull(ok(manifest(broken)).region("luxembourg")!!.stationCounts)
    }

    @Test
    fun aNewerFormatIsLeftAlone() {
        assertEquals(RegionManifestResult.TooNew(3), parseRegionManifest(manifest(region("luxembourg"), format = 3)))
        assertTrue(parseRegionManifest(manifest(region("luxembourg"), format = 1)) is RegionManifestResult.Invalid)
        assertTrue(parseRegionManifest("<html>not found</html>") is RegionManifestResult.Invalid)
        assertTrue(parseRegionManifest("{}") is RegionManifestResult.Invalid)
    }

    @Test
    fun onlyTheNamesOfTheRegionsOwnPackAreTaken() {
        // A file name that would leave the folder, or that is another region's, drops the region.
        assertNull(ok(manifest(region("luxembourg", file("../shared_prefs/x.xml")))).region("luxembourg"))
        assertNull(ok(manifest(region("luxembourg", file("osm-bayern.json")))).region("luxembourg"))
        assertNull(ok(manifest(region("luxembourg", file("index.json")))).region("luxembourg"))
        assertNull(ok(manifest(region("luxembourg", file("installed.json")))).region("luxembourg"))
        // Without the station file there is no pack.
        assertNull(ok(manifest(region("luxembourg", file("transfer-walks-luxembourg.json")))).region("luxembourg"))
        // The address beside the manifest is a plain name.
        assertNull(ok(manifest(region("luxembourg", file("osm-luxembourg.json", url = "../x.gz")))).region("luxembourg"))
        assertNull(ok(manifest(region("luxembourg", file("osm-luxembourg.json", url = "https://example.org/x.gz")))).region("luxembourg"))
        // Ids are lower-case words joined by hyphens.
        assertNull(ok(manifest(region("Luxembourg"))).region("Luxembourg"))
        assertNull(ok(manifest(region("lux/embourg"))).region("lux/embourg"))
        assertTrue(ok(manifest(region("czech-republic"))).region("czech-republic") != null)
    }

    @Test
    fun aRegionWithoutChecksumsOrCoverIsLeftOut() {
        val noSha = """{"name":"osm-luxembourg.json","url":"a.gz","compression":"gzip","size":100,"sha256":"abc","rawSize":400,"rawSha256":"$rawSha"}"""
        assertNull(ok(manifest(region("luxembourg", noSha))).region("luxembourg"))
        val zstd = """{"name":"osm-luxembourg.json","url":"a.zst","compression":"zstd","size":100,"sha256":"$sha","rawSize":400,"rawSha256":"$rawSha"}"""
        assertNull(ok(manifest(region("luxembourg", zstd))).region("luxembourg"))
        assertNull(ok(manifest(region("luxembourg", cover = "[]"))).region("luxembourg"))
        // The good region beside a bad one stays.
        val both = ok(manifest(region("luxembourg", noSha) + "," + region("hungary")))
        assertEquals(listOf("hungary"), both.regions.map { it.id })
    }

    @Test
    fun aPlaceIsInTheRegionsWhoseCoverHoldsItOrIsTwoKilometresOff() {
        val manifest = ok(
            manifest(region("luxembourg", cover = "[[496,60,62]]") + "," + region("belgium", cover = "[[496,58,59],[497,58,62]]")),
        )
        assertEquals(listOf("luxembourg"), manifest.regionsAt(49.65, 6.13).map { it.id })
        assertEquals(listOf("belgium"), manifest.regionsAt(49.75, 5.85).map { it.id })
        // Just across the edge of a cell: both.
        assertEquals(listOf("luxembourg", "belgium"), manifest.regionsAt(49.69, 6.13).map { it.id })
        assertEquals(emptyList<String>(), manifest.regionsAt(52.52, 13.40).map { it.id })
    }

    @Test
    fun coversWestOfGreenwichAndSouthOfTheEquatorKeepTheirCells() {
        val cover = coverFromRuns(JSONArray("[[514,-3,1],[-338,1510,1511],[-1,-1]]"))
        assertEquals(8, cover.size)
        assertTrue(coverHolds(cover, 51.45, -0.25))
        assertTrue(coverHolds(cover, 51.45, 0.15))
        assertFalse(coverHolds(cover, 51.45, 0.35))
        assertTrue(coverHolds(cover, -33.75, 151.05))
        assertTrue(coverHolds(cover, -0.05, -0.05))
        assertEquals("[[-338,1510,1511],[-1,-1,-1],[514,-3,1]]", coverToRuns(cover).toString())
        assertEquals(cover, coverFromRuns(coverToRuns(cover)))
    }

    @Test
    fun theCellNumberIsTheLoaders() {
        // As OsmStations.regionCell: (row shl 32) + (column and 0xFFFFFFFF).
        assertEquals((525L shl 32) + 134L, regionCoverCell(525, 134))
        assertEquals((525L shl 32) + 0xFFFFFFFEL, regionCoverCell(525, -2))
    }

    @Test
    fun readsWhatTheBuildToolWrites() {
        // tools/build_pack_manifest.py for Luxembourg (Geofabrik extract of 2026-12-01), as it is.
        val text = "{\"format\":2,\"generated\":\"2026-12-02\",\"attribution\":\"© OpenStreetMap contributors, ODbL 1.0, https://www.openstreetmap.org/copyright\",\"cell\":0.1,\"regions\":[{\"id\":\"luxembourg\",\"name\":{\"de\":\"Luxemburg\",\"en\":\"Luxembourg\"},\"country\":\"LU\",\"dataDate\":\"2026-12-01\",\"source\":\"https://download.geofabrik.de/europe/luxembourg-latest.osm.pbf\",\"files\":[{\"name\":\"osm-luxembourg.json\",\"url\":\"20261201-osm-luxembourg.json.gz\",\"compression\":\"gzip\",\"size\":98401,\"sha256\":\"123685c93ce6a4a83626993ec1aa5077fd9a2068c3c69cc6bed253b5924eda99\",\"rawSize\":418798,\"rawSha256\":\"94e728cf427c9b08aaecefd4871cfcad8ef5dc4b70f2308f9c51166d0d6ec152\"},{\"name\":\"transfer-walks-luxembourg.json\",\"url\":\"20261201-transfer-walks-luxembourg.json.gz\",\"compression\":\"gzip\",\"size\":21137,\"sha256\":\"166864bac99e945d865142d539d976a4f81d184bc05e1c5c57005180b338a042\",\"rawSize\":64301,\"rawSha256\":\"461eee25fd67ce205b604d272fbb1bb3c754441f4c720eafc4de5cbd36247901\"},{\"name\":\"transfer-paths-luxembourg.json\",\"url\":\"20261201-transfer-paths-luxembourg.json.gz\",\"compression\":\"gzip\",\"size\":40672,\"sha256\":\"11534856ae25709bdb8546af6a3576cf9f5d98a34b78a9f038ce82d3c06c8072\",\"rawSize\":229060,\"rawSha256\":\"e044e0f4beab0f08a32b498926d14bdd0d7efd98262d07fbc10f4b902bd31e32\"}],\"cover\":[[494,59,63],[495,58,63],[496,58,64],[497,58,65],[498,57,65],[499,57,62],[500,58,61],[501,59,61]]}]}"
        val region = ok(text).region("luxembourg")!!
        assertEquals("Luxemburg", region.nameDe)
        assertEquals("LU", region.country)
        assertEquals("2026-12-01", region.dataDate)
        assertEquals(listOf("osm-luxembourg.json", "transfer-walks-luxembourg.json", "transfer-paths-luxembourg.json"), region.files.map { it.name })
        assertEquals(160_210L, region.downloadBytes)
        assertEquals(712_159L, region.installedBytes)
        assertEquals(48, region.cover.size)
        // Luxembourg's main station is in, Brussels is not.
        assertTrue(region.covers(49.600, 6.134))
        assertFalse(region.covers(50.845, 4.357))
        assertEquals(PackContents(stations = true, walks = true, boarding = false), PackContents.of("luxembourg", region.files.map { it.name }))
    }
}
