package io.github.jnbp.nextstop.data

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.GZIPOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RegionPackStoreTest {
    private fun tempDir(): File = File.createTempFile("packs", "").let { file ->
        file.delete()
        File(file.path + "-dir/osm-regions").also { it.mkdirs() }
    }

    private fun sha(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun gzip(bytes: ByteArray): ByteArray = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(bytes) } }.toByteArray()

    // A host with files: counts the requests and can break off after some bytes.
    private class Host(val files: MutableMap<String, ByteArray> = HashMap()) : RegionPackFetcher {
        val requests = ArrayList<Pair<String, Long>>()
        var breakAfter: Int = -1
        var ranges = true

        override fun open(url: String, offset: Long): RegionPackResponse {
            requests += url to offset
            val bytes = files[url] ?: throw IOException("HTTP 404")
            val from = if (ranges) offset.toInt() else 0
            val rest = bytes.copyOfRange(from, bytes.size)
            val limit = breakAfter
            val stream = if (limit in 0 until rest.size) {
                object : ByteArrayInputStream(rest, 0, limit) {
                    override fun read(b: ByteArray, off: Int, len: Int): Int {
                        val n = super.read(b, off, len)
                        if (n < 0) throw IOException("connection reset")
                        return n
                    }
                }
            } else {
                ByteArrayInputStream(rest)
            }
            return RegionPackResponse(partial = ranges && offset > 0, stream = stream)
        }
    }

    private val base = "https://packs.example/"
    private val cover = setOf(regionCoverCell(496, 61))

    private fun pack(host: Host, id: String, contents: Map<String, ByteArray>, date: String = "2026-11-30"): RegionPack {
        val files = contents.map { (name, raw) ->
            val packed = gzip(raw)
            val url = "$name.$date.gz"
            host.files[base + url] = packed
            RegionPackFile(name, url, "gzip", packed.size.toLong(), sha(packed), raw.size.toLong(), sha(raw))
        }
        return RegionPack(id, "Luxemburg", "Luxembourg", "LU", date, files, cover)
    }

    private fun bytes(seed: Int, size: Int): ByteArray = java.util.Random(seed.toLong()).let { r -> ByteArray(size).also { r.nextBytes(it) } }

    @Test
    fun installsAPackAndCountsItsBytes() {
        val dir = tempDir()
        val host = Host()
        val station = "{\"stations\":[]}".toByteArray()
        val walks = bytes(1, 5000)
        val pack = pack(host, "luxembourg", mapOf("osm-luxembourg.json" to station, "transfer-walks-luxembourg.json" to walks))
        val store = RegionPackStore(dir)
        val progress = ArrayList<Pair<Long, Long>>()
        val result = store.install(pack, base, host, onProgress = { a, b -> progress += a to b })
        assertEquals(RegionInstallResult.Installed, result)
        assertEquals("{\"stations\":[]}", File(dir, "osm-luxembourg.json").readText())
        assertTrue(File(dir, "transfer-walks-luxembourg.json").readBytes().contentEquals(walks))
        val installed = store.installed().single()
        assertEquals("luxembourg", installed.id)
        assertEquals("2026-11-30", installed.dataDate)
        assertEquals((station.size + walks.size).toLong(), installed.bytes)
        assertEquals(installed.bytes, store.usedBytes())
        assertEquals(cover, installed.cover)
        assertEquals(mapOf("luxembourg" to cover), RegionPackStore.installedCovers(dir))
        assertEquals(pack.downloadBytes to pack.downloadBytes, progress.last())
        // Nothing of the download is left.
        assertEquals(0L, store.pendingBytes())
    }

    @Test
    fun aBrokenDownloadIsContinuedWhereItStopped() {
        val dir = tempDir()
        val host = Host()
        val pack = pack(host, "luxembourg", mapOf("osm-luxembourg.json" to bytes(2, 300_000)))
        val store = RegionPackStore(dir)
        host.breakAfter = 100_000
        val first = store.install(pack, base, host)
        assertTrue(first is RegionInstallResult.NetworkFailed)
        assertEquals(emptyList<InstalledRegion>(), store.installed())
        assertFalse(File(dir, "osm-luxembourg.json").exists())
        val kept = store.pendingBytes()
        assertTrue("kept $kept", kept >= 65_536)
        host.breakAfter = -1
        assertEquals(RegionInstallResult.Installed, store.install(pack, base, host))
        // The second request asked for the rest only.
        assertEquals(kept, host.requests.last().second)
        assertEquals(300_000L, File(dir, "osm-luxembourg.json").length())
    }

    @Test
    fun aHostWithoutRangesStartsOver() {
        val dir = tempDir()
        val host = Host()
        val pack = pack(host, "luxembourg", mapOf("osm-luxembourg.json" to bytes(3, 300_000)))
        val store = RegionPackStore(dir)
        host.breakAfter = 100_000
        store.install(pack, base, host)
        host.breakAfter = -1
        host.ranges = false
        assertEquals(RegionInstallResult.Installed, store.install(pack, base, host))
        assertTrue(File(dir, "osm-luxembourg.json").readBytes().contentEquals(bytes(3, 300_000)))
    }

    @Test
    fun aFileThatIsNotTheManifestsIsThrownAway() {
        val dir = tempDir()
        val host = Host()
        val pack = pack(host, "luxembourg", mapOf("osm-luxembourg.json" to bytes(4, 20_000)))
        val url = base + pack.files[0].url
        val good = host.files[url]!!
        // One byte changed on the way.
        host.files[url] = good.copyOf().also { it[it.size / 2] = (it[it.size / 2] + 1).toByte() }
        val store = RegionPackStore(dir)
        assertEquals(RegionInstallResult.IntegrityFailed(pack.files[0].url), store.install(pack, base, host))
        assertFalse(File(dir, "osm-luxembourg.json").exists())
        assertEquals(0L, store.pendingBytes())
        // Longer than announced: stopped, not written to the end.
        host.files[url] = good + ByteArray(500_000)
        assertTrue(store.install(pack, base, host) is RegionInstallResult.NetworkFailed)
        assertTrue(store.pendingBytes() <= good.size + 65_536L)
        // The right bytes, but the manifest promises another unpacked file.
        host.files[url] = good
        val lying = pack.copy(files = listOf(pack.files[0].copy(rawSha256 = "0".repeat(64))))
        assertEquals(RegionInstallResult.IntegrityFailed("osm-luxembourg.json"), store.install(lying, base, host))
        assertFalse(File(dir, "osm-luxembourg.json").exists())
        assertEquals(emptyList<InstalledRegion>(), store.installed())
    }

    @Test
    fun anArchiveThatUnpacksLargerThanAnnouncedIsStopped() {
        val dir = tempDir()
        val host = Host()
        val raw = ByteArray(5_000_000)
        val packed = gzip(raw)
        host.files[base + "bomb.gz"] = packed
        val file = RegionPackFile("osm-luxembourg.json", "bomb.gz", "gzip", packed.size.toLong(), sha(packed), 1000, sha(raw))
        val store = RegionPackStore(dir)
        val result = store.install(RegionPack("luxembourg", "L", "L", "LU", "", listOf(file), cover), base, host)
        assertEquals(RegionInstallResult.IntegrityFailed("bomb.gz"), result)
        assertTrue(dir.walkTopDown().filter { it.isFile }.all { it.length() < 200_000 })
    }

    @Test
    fun anUpdateReplacesThePackOnlyWhenTheNewOneIsWhole() {
        val dir = tempDir()
        val host = Host()
        val store = RegionPackStore(dir)
        val old = pack(host, "luxembourg", mapOf("osm-luxembourg.json" to "old".toByteArray(), "transfer-paths-luxembourg.json" to "paths".toByteArray()))
        assertEquals(RegionInstallResult.Installed, store.install(old, base, host))
        val new = pack(host, "luxembourg", mapOf("osm-luxembourg.json" to bytes(5, 200_000)), date = "2027-01-15")
        host.breakAfter = 1000
        assertTrue(store.install(new, base, host) is RegionInstallResult.NetworkFailed)
        assertEquals("old", File(dir, "osm-luxembourg.json").readText())
        assertEquals("2026-11-30", store.installed().single().dataDate)
        host.breakAfter = -1
        assertEquals(RegionInstallResult.Installed, store.install(new, base, host))
        assertEquals("2027-01-15", store.installed().single().dataDate)
        assertEquals(200_000L, File(dir, "osm-luxembourg.json").length())
        // A file the new version no longer has is gone.
        assertFalse(File(dir, "transfer-paths-luxembourg.json").exists())
        assertEquals(listOf("osm-luxembourg.json"), store.installed().single().files)
    }

    @Test
    fun deleteRemovesTheFilesOfThatRegionOnly() {
        val dir = tempDir()
        val host = Host()
        val store = RegionPackStore(dir)
        store.install(pack(host, "luxembourg", mapOf("osm-luxembourg.json" to "l".toByteArray(), "osm-change-positions-luxembourg.ndjson" to "c".toByteArray())), base, host)
        store.install(pack(host, "hungary", mapOf("osm-hungary.json" to "hh".toByteArray())), base, host)
        assertEquals(listOf("luxembourg", "hungary"), store.installed().map { it.id })
        assertTrue(store.delete("luxembourg"))
        assertFalse(store.delete("luxembourg"))
        assertFalse(File(dir, "osm-luxembourg.json").exists())
        assertFalse(File(dir, "osm-change-positions-luxembourg.ndjson").exists())
        assertEquals("hh", File(dir, "osm-hungary.json").readText())
        assertEquals(listOf("hungary"), store.installed().map { it.id })
        assertEquals(2L, store.usedBytes())
    }

    @Test
    fun anInstallThatDiedHalfwayIsClearedAway() {
        val dir = tempDir()
        val host = Host()
        val store = RegionPackStore(dir)
        store.install(pack(host, "hungary", mapOf("osm-hungary.json" to "hh".toByteArray())), base, host)
        // As a process leaves it that died between the first file moved and the note "installed".
        File(dir, "transfer-walks-luxembourg.json").writeText("half")
        val state = File(dir, RegionPackStore.STATE_FILE)
        val text = state.readText()
        state.writeText(
            text.replace(
                "\"regions\":[",
                "\"regions\":[{\"id\":\"luxembourg\",\"nameDe\":\"L\",\"nameEn\":\"L\",\"dataDate\":\"\",\"state\":\"installing\"," +
                    "\"files\":[\"transfer-walks-luxembourg.json\",\"osm-luxembourg.json\",\"../outside.txt\"],\"cover\":[[496,61,61]]},",
            ),
        )
        val outside = File(dir.parentFile, "outside.txt").also { it.writeText("keep") }
        val again = RegionPackStore(dir)
        assertEquals(listOf("hungary"), again.installed().map { it.id })
        assertFalse(File(dir, "transfer-walks-luxembourg.json").exists())
        assertTrue(outside.exists())
        assertEquals(setOf("hungary"), RegionPackStore.installedCovers(dir).keys)
    }

    @Test
    fun noRoomAndCancelLeaveNothingInstalled() {
        val dir = tempDir()
        val host = Host()
        val pack = pack(host, "luxembourg", mapOf("osm-luxembourg.json" to bytes(6, 300_000)))
        val tight = RegionPackStore(dir, freeBytes = { 1_000_000L })
        val result = tight.install(pack, base, host)
        assertTrue(result is RegionInstallResult.NoSpace)
        assertEquals(0, host.requests.size)
        val store = RegionPackStore(dir)
        var asked = 0
        assertEquals(RegionInstallResult.Cancelled, store.install(pack, base, host, isCancelled = { ++asked > 3 }))
        assertEquals(emptyList<InstalledRegion>(), store.installed())
        store.clearPending()
        assertEquals(0L, store.pendingBytes())
    }

    // A phone whose storage takes [room] bytes more and then says it is full.
    private class FullDisk(var room: Long) {
        val open: (File, Boolean) -> java.io.OutputStream = { file, append ->
            val real = java.io.FileOutputStream(file, append)
            object : java.io.OutputStream() {
                override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)

                override fun write(b: ByteArray, off: Int, len: Int) {
                    if (len > room) throw IOException("write failed: ENOSPC (No space left on device)")
                    room -= len
                    real.write(b, off, len)
                }

                override fun close() = real.close()
            }
        }
    }

    @Test
    fun aFullDiskIsNoSpaceNotABrokenNetworkOrFile() {
        val dir = tempDir()
        val host = Host()
        val pack = pack(host, "luxembourg", mapOf("osm-luxembourg.json" to bytes(7, 400_000)))
        // Full while the download is written: the check before said there was room (another app filled it).
        val downloading = FullDisk(100_000)
        var store = RegionPackStore(dir, freeBytes = { if (downloading.room < 100_000) 0L else 1L shl 40 }, output = downloading.open)
        assertTrue(store.install(pack, base, host) is RegionInstallResult.NoSpace)
        assertEquals(emptyList<InstalledRegion>(), store.installed())
        // Full while the checked download is unpacked: the download itself stays for the next try.
        val unpacking = FullDisk(pack.downloadBytes + 100_000)
        store = RegionPackStore(dir, freeBytes = { 1L shl 40 }, output = unpacking.open)
        val before = host.requests.size
        assertTrue(store.install(pack, base, host) is RegionInstallResult.NoSpace)
        assertTrue(store.pendingBytes() >= pack.downloadBytes)
        // With room again nothing is asked of the host a second time beyond what was missing.
        store = RegionPackStore(dir)
        assertEquals(RegionInstallResult.Installed, store.install(pack, base, host))
        assertEquals(before + 1, host.requests.size - 0)
        assertEquals(400_000L, File(dir, "osm-luxembourg.json").length())
    }

    @Test
    fun aFileThatCannotBeWrittenIsAStorageFailure() {
        val dir = tempDir()
        val host = Host()
        val pack = pack(host, "luxembourg", mapOf("osm-luxembourg.json" to bytes(8, 50_000)))
        val store = RegionPackStore(dir, freeBytes = { 1L shl 40 }, output = { _, _ -> throw IOException("read-only file system") })
        val result = store.install(pack, base, host)
        assertTrue(result.toString(), result is RegionInstallResult.StorageFailed)
    }

    @Test
    fun anUpdateThatDiedHalfwayLeavesTheVersionBefore() {
        val dir = tempDir()
        val host = Host()
        val store = RegionPackStore(dir)
        val old = pack(host, "luxembourg", mapOf("osm-luxembourg.json" to "old".toByteArray(), "transfer-walks-luxembourg.json" to "walks".toByteArray()))
        assertEquals(RegionInstallResult.Installed, store.install(old, base, host))
        val state = File(dir, RegionPackStore.STATE_FILE)
        val installedNote = org.json.JSONObject(state.readText()).getJSONArray("regions").getJSONObject(0)
        // As a process leaves it that died in the middle of an update: noted as "replacing" with
        // the version before, the old station file moved aside, a new walks file half in place,
        // a file only the new version has.
        fun dying(stationAside: Boolean) {
            val replacing = org.json.JSONObject(installedNote.toString())
                .put("state", "replacing").put("dataDate", "2027-01-15")
                .put("files", org.json.JSONArray(listOf("osm-luxembourg.json", "transfer-walks-luxembourg.json", "transfer-paths-luxembourg.json")))
                .put("previous", org.json.JSONObject(installedNote.toString()))
            state.writeText(org.json.JSONObject().put("format", 1).put("regions", org.json.JSONArray().put(replacing)).toString())
            if (stationAside) {
                File(dir, "osm-luxembourg.json").renameTo(File(dir, "osm-luxembourg.json.old"))
                File(dir, "transfer-walks-luxembourg.json").renameTo(File(dir, "transfer-walks-luxembourg.json.old"))
                File(dir, "transfer-walks-luxembourg.json").writeText("new walks")
                File(dir, "transfer-paths-luxembourg.json").writeText("new paths")
            }
        }
        for (aside in listOf(true, false)) {
            dying(aside)
            val again = RegionPackStore(dir)
            val back = again.installed().single()
            assertEquals("2026-11-30", back.dataDate)
            assertEquals(listOf("osm-luxembourg.json", "transfer-walks-luxembourg.json"), back.files)
            assertEquals("old", File(dir, "osm-luxembourg.json").readText())
            assertEquals("walks", File(dir, "transfer-walks-luxembourg.json").readText())
            assertFalse(File(dir, "transfer-paths-luxembourg.json").exists())
            assertFalse(File(dir, "osm-luxembourg.json.old").exists())
            assertEquals(setOf("luxembourg"), RegionPackStore.installedCovers(dir).keys)
        }
        // And an update that goes through leaves nothing aside.
        val new = pack(host, "luxembourg", mapOf("osm-luxembourg.json" to "new".toByteArray()), date = "2027-01-15")
        assertEquals(RegionInstallResult.Installed, RegionPackStore(dir).install(new, base, host))
        assertEquals(listOf("installed.json", "osm-luxembourg.json"), dir.list()!!.filter { !it.startsWith(".") }.sorted())
        assertEquals("new", File(dir, "osm-luxembourg.json").readText())
    }

    @Test
    fun hasRegionsReadsTheNoteWithoutChangingIt() {
        // rv69: whether a region is on the phone, asked at the start of the app before the download manager runs.
        val dir = tempDir()
        assertFalse(RegionPackStore(dir).hasRegions())
        val state = File(dir, RegionPackStore.STATE_FILE)
        // Only one being installed (a broken first download): none yet, and the note stays as it was.
        val installing = """{"format":1,"regions":[{"id":"hamburg","state":"installing","files":["osm-hamburg.json"]}]}"""
        state.writeText(installing)
        assertFalse(RegionPackStore(dir).hasRegions())
        assertEquals(installing, state.readText())
        // An update under way keeps the version before it: a region is there.
        state.writeText("""{"format":1,"regions":[{"id":"hamburg","state":"replacing","files":[],"previous":{"id":"hamburg","files":["osm-hamburg.json"]}}]}""")
        assertTrue(RegionPackStore(dir).hasRegions())
        state.writeText("""{"format":1,"regions":[{"id":"berlin","state":"installed","files":["osm-berlin.json"]}]}""")
        assertTrue(RegionPackStore(dir).hasRegions())
    }
}
