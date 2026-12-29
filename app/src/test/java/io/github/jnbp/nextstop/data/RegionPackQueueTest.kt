package io.github.jnbp.nextstop.data

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.GZIPOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The download manager on top of the real store, with a host and a phone of the test's own. */
class RegionPackQueueTest {
    private fun sha(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun gzip(bytes: ByteArray): ByteArray = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(bytes) } }.toByteArray()

    private fun bytes(seed: Int, size: Int): ByteArray = java.util.Random(seed.toLong()).let { r -> ByteArray(size).also { r.nextBytes(it) } }

    private val base = "https://packs.example/"

    /** The transport: files by address, a log of what was asked, and a hook that runs while a file is read. */
    private class Host : RegionPackFetcher {
        val files = HashMap<String, ByteArray>()
        val requests = ArrayList<Pair<String, Long>>()
        var down = false
        var whileReading: (url: String) -> Unit = {}

        override fun open(url: String, offset: Long): RegionPackResponse {
            requests += url to offset
            if (down) throw IOException("unreachable")
            val bytes = files[url] ?: throw IOException("HTTP 404")
            val rest = bytes.copyOfRange(offset.toInt(), bytes.size)
            val stream = object : ByteArrayInputStream(rest) {
                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    whileReading(url)
                    // Small blocks, so a download has many places to stop at.
                    return super.read(b, off, minOf(len, 16 * 1024))
                }
            }
            return RegionPackResponse(partial = offset > 0, stream = stream)
        }
    }

    /** A phone: the store in a folder of its own, the conditions the test sets, the queue over both. */
    private inner class Phone(free: Long = 1L shl 40) {
        val dir: File = File.createTempFile("queue", "").let { file ->
            file.delete()
            File(file.path + "-dir/osm-regions").also { it.mkdirs() }
        }
        val host = Host()
        val store = RegionPackStore(dir, freeBytes = { free })
        val packs = HashMap<String, RegionPack>()
        var conditions = PackConditions(foreground = true, network = PackNetwork.Connected)
        var time = 0L
        val started = ArrayList<String>()
        val installed = ArrayList<String>()
        val queue: RegionPackQueue = RegionPackQueue(
            install = { job, onProgress, isCancelled ->
                started += job.id
                store.install(packs.getValue(job.id), base, host, onProgress, isCancelled)
            },
            conditions = { conditions },
            onInstalled = { installed += it },
            clock = { time },
        )

        fun pack(id: String, size: Int, date: String = "2026-12-01", seed: Int = id.hashCode()): RegionPack {
            val raw = bytes(seed, size)
            val packed = gzip(raw)
            val url = "$date-osm-$id.json.gz"
            host.files[base + url] = packed
            return RegionPack(id, id, id, "XX", date, listOf(RegionPackFile("osm-$id.json", url, "gzip", packed.size.toLong(), sha(packed), raw.size.toLong(), sha(raw))), setOf(regionCoverCell(1, 1)))
                .also { packs[id] = it }
        }

        fun add(id: String) = queue.enqueue(id, packs.getValue(id).downloadBytes)

        fun state(id: String): PackJobState? = queue.job(id)?.state
    }

    @Test
    fun theQueueRunsOneAtATimeInOrder() {
        val phone = Phone()
        listOf("alpha", "beta", "gamma").forEach { phone.pack(it, 60_000) }
        val seen = ArrayList<String>()
        phone.host.whileReading = { url ->
            // While one loads, the others wait in the queue.
            val states = phone.queue.jobs.joinToString(" ") { it.id + ":" + it.state }
            if (seen.lastOrNull() != states) seen += states
            assertEquals(1, phone.queue.jobs.count { it.state == PackJobState.Downloading })
            assertTrue(url, phone.queue.jobs.first().let { it.state == PackJobState.Downloading && url.contains(it.id) })
        }
        listOf("alpha", "beta", "gamma").forEach { phone.add(it) }
        assertEquals(listOf(PackJobState.Queued, PackJobState.Queued, PackJobState.Queued), phone.queue.jobs.map { it.state })
        phone.queue.pump()
        assertEquals(listOf("alpha", "beta", "gamma"), phone.started)
        assertEquals(listOf("alpha", "beta", "gamma"), phone.installed)
        assertEquals(emptyList<PackJob>(), phone.queue.jobs)
        assertEquals(listOf("alpha", "beta", "gamma"), phone.store.installed().map { it.id })
        assertEquals("alpha:Downloading beta:Queued gamma:Queued", seen.first())
        assertEquals("gamma:Downloading", seen.last())
    }

    @Test
    fun aDownloadStoppedByTheBackgroundGoesOnWhenTheAppIsBack() {
        val phone = Phone()
        val pack = phone.pack("alpha", 300_000)
        phone.pack("beta", 20_000)
        var reads = 0
        phone.host.whileReading = { if (++reads == 4) phone.conditions = phone.conditions.copy(foreground = false) }
        phone.add("alpha")
        phone.add("beta")
        phone.queue.pump()
        // Both wait, with what was loaded of the first kept; nothing is asked of the host meanwhile.
        val waiting = phone.queue.job("alpha")!!
        assertEquals(PackJobState.Paused, waiting.state)
        assertEquals(PackPause.Background, waiting.pause)
        assertTrue(waiting.loaded in 1 until pack.downloadBytes)
        assertEquals(PackPause.Background, phone.queue.job("beta")!!.pause)
        val asked = phone.host.requests.size
        phone.queue.pump()
        assertEquals(asked, phone.host.requests.size)
        assertEquals(emptyList<InstalledRegion>(), phone.store.installed())
        // Back on screen: it continues where it stopped (a Range request), then the next one runs.
        phone.conditions = phone.conditions.copy(foreground = true)
        phone.queue.conditionsChanged()
        assertEquals(PackJobState.Queued, phone.state("alpha"))
        phone.queue.pump()
        assertTrue(phone.host.requests[asked].second > 0)
        assertEquals(listOf("alpha", "beta"), phone.installed)
        assertEquals(emptyList<PackJob>(), phone.queue.jobs)
    }

    @Test
    fun everyNetworkLoadsAndNothingWaitsForWifi() {
        // Packs are small (0.06 to 3 MB): since rv77 they load over any network, mobile data too.
        val phone = Phone()
        phone.pack("alpha", 30_000)
        phone.pack("beta", 30_000)
        phone.conditions = PackConditions(foreground = true, network = PackNetwork.Connected)
        phone.add("alpha")
        phone.add("beta")
        phone.queue.pump()
        assertEquals(listOf("alpha", "beta"), phone.installed)
        assertEquals(emptyList<PackJob>(), phone.queue.jobs)
        assertEquals(listOf(PackPause.ByUser, PackPause.Background, PackPause.Offline), PackPause.entries.toList())
    }

    @Test
    fun withoutNetworkAJobWaitsAndABrokenTransferIsNotAFailure() {
        val phone = Phone()
        phone.pack("alpha", 30_000)
        phone.conditions = PackConditions(foreground = true, network = PackNetwork.None)
        phone.add("alpha")
        phone.queue.pump()
        assertEquals(PackPause.Offline, phone.queue.job("alpha")!!.pause)
        // The network is back but the host is not: that is a failure with a reason, to try again.
        phone.conditions = PackConditions(foreground = true, network = PackNetwork.Connected)
        phone.host.down = true
        phone.queue.pump()
        assertEquals(PackJobState.Failed, phone.state("alpha"))
        assertEquals(PackFailure.Network, phone.queue.job("alpha")!!.failure)
        // A failed job does not run again by itself.
        phone.queue.pump()
        assertEquals(1, phone.host.requests.size)
        phone.host.down = false
        phone.queue.resume("alpha")
        phone.queue.pump()
        assertEquals(listOf("alpha"), phone.installed)
        // The network goes while a file is read: the transfer breaks off, the job waits for the network.
        phone.pack("beta", 200_000)
        var reads = 0
        phone.host.whileReading = {
            if (++reads == 3) {
                phone.conditions = PackConditions(foreground = true, network = PackNetwork.None)
                throw IOException("connection reset")
            }
        }
        phone.add("beta")
        phone.queue.pump()
        assertEquals(PackJobState.Paused, phone.state("beta"))
        assertEquals(PackPause.Offline, phone.queue.job("beta")!!.pause)
    }

    @Test
    fun theUserPausesResumesAndCancels() {
        val phone = Phone()
        val pack = phone.pack("alpha", 300_000)
        phone.pack("beta", 20_000)
        phone.pack("gamma", 20_000)
        var reads = 0
        phone.host.whileReading = { url -> if (url.contains("alpha") && ++reads == 3) phone.queue.pause("alpha") }
        listOf("alpha", "beta", "gamma").forEach { phone.add(it) }
        phone.queue.pause("gamma")
        phone.queue.pump()
        // The paused one keeps its place and its bytes; the queue went on with the next; a paused one never starts.
        assertEquals(PackPause.ByUser, phone.queue.job("alpha")!!.pause)
        assertTrue(phone.queue.job("alpha")!!.loaded in 1 until pack.downloadBytes)
        assertEquals(listOf("beta"), phone.installed)
        assertEquals(PackPause.ByUser, phone.queue.job("gamma")!!.pause)
        // Nothing the phone says wakes a job the user paused.
        phone.conditions = phone.conditions.copy(foreground = false)
        phone.queue.conditionsChanged()
        phone.conditions = phone.conditions.copy(foreground = true)
        phone.queue.pump()
        assertEquals(listOf("beta"), phone.installed)
        assertTrue(phone.queue.cancel("gamma"))
        assertFalse(phone.queue.cancel("gamma"))
        assertNull(phone.queue.job("gamma"))
        phone.queue.resume("alpha")
        phone.queue.pump()
        assertEquals(listOf("beta", "alpha"), phone.installed)
        // Cancel while it loads: it stops at the next block and is gone from the list.
        phone.pack("delta", 300_000)
        reads = 0
        phone.host.whileReading = { url -> if (url.contains("delta") && ++reads == 2) phone.queue.cancel("delta") }
        phone.add("delta")
        phone.queue.pump()
        assertNull(phone.queue.job("delta"))
        assertFalse(phone.store.installed().any { it.id == "delta" })
    }

    @Test
    fun failuresSayWhy() {
        val phone = Phone()
        val pack = phone.pack("alpha", 50_000)
        // The host has another file than the manifest says.
        val url = base + pack.files.single().url
        val good = phone.host.files.getValue(url)
        phone.host.files[url] = good.copyOf().also { it[it.size / 2] = (it[it.size / 2] + 1).toByte() }
        phone.add("alpha")
        phone.queue.pump()
        assertEquals(PackFailure.Integrity, phone.queue.job("alpha")!!.failure)
        // "Erneut versuchen" once the host is right again.
        phone.host.files[url] = good
        phone.queue.enqueue("alpha", pack.downloadBytes)
        assertEquals(PackJobState.Queued, phone.state("alpha"))
        phone.queue.pump()
        assertEquals(listOf("alpha"), phone.installed)
        // No room on the phone.
        val full = Phone(free = 1_000_000)
        full.pack("alpha", 50_000)
        full.add("alpha")
        full.queue.pump()
        assertEquals(PackFailure.NoSpace, full.queue.job("alpha")!!.failure)
        assertEquals(0, full.host.requests.size)
    }

    @Test
    fun anUpdateReplacesTheInstalledPack() {
        val phone = Phone()
        phone.pack("alpha", 20_000, date = "2026-12-01", seed = 1)
        phone.add("alpha")
        phone.queue.pump()
        val first = File(phone.dir, "osm-alpha.json").readBytes()
        phone.pack("alpha", 30_000, date = "2027-01-15", seed = 2)
        phone.add("alpha")
        phone.queue.pump()
        assertEquals("2027-01-15", phone.store.installed().single().dataDate)
        assertFalse(first.contentEquals(File(phone.dir, "osm-alpha.json").readBytes()))
        assertEquals(listOf("alpha", "alpha"), phone.installed)
    }

    @Test
    fun aStartedDownloadFinishesInTheBackgroundWhereItsTransferIsKeptButNoNewOneStarts() {
        val phone = Phone()
        phone.pack("alpha", 300_000)
        phone.pack("beta", 20_000)
        var reads = 0
        phone.host.whileReading = { if (++reads == 4) phone.conditions = PackConditions(foreground = false, network = PackNetwork.Connected, finishInBackground = true) }
        phone.add("alpha")
        phone.add("beta")
        phone.queue.pump()
        // The one that was loading ends; the next waits for the app to be on screen.
        assertEquals(listOf("alpha"), phone.installed)
        assertEquals(PackJobState.Paused, phone.state("beta"))
        assertEquals(PackPause.Background, phone.queue.job("beta")!!.pause)
        assertEquals(listOf("alpha"), phone.started)
        phone.conditions = PackConditions(foreground = true, network = PackNetwork.Connected)
        phone.queue.pump()
        assertEquals(listOf("alpha", "beta"), phone.installed)
    }

    @Test
    fun theQueueSurvivesARestartOfTheApp() {
        val phone = Phone()
        phone.pack("alpha", 200_000)
        phone.pack("beta", 20_000)
        phone.pack("gamma", 20_000)
        var reads = 0
        phone.host.whileReading = { if (++reads == 3) phone.conditions = phone.conditions.copy(foreground = false) }
        phone.add("alpha")
        phone.add("beta")
        phone.add("gamma")
        phone.queue.pause("gamma")
        phone.queue.pump()
        val line = encodePackJobs(phone.queue.kept())
        assertEquals(3, decodePackJobs(line).size)
        // A new process: the same folder, a queue read from the line.
        val later = RegionPackQueue(
            install = { job, onProgress, isCancelled -> RegionPackStore(phone.dir).install(phone.packs.getValue(job.id), base, phone.host, onProgress, isCancelled) },
            conditions = { PackConditions(foreground = true, network = PackNetwork.Connected) },
        )
        phone.host.whileReading = {}
        later.restore(decodePackJobs(line))
        assertEquals(listOf(PackPause.Background, PackPause.Background, PackPause.ByUser), later.jobs.map { it.pause })
        val asked = phone.host.requests.size
        later.pump()
        // What the first run had loaded is continued, not loaded again; the user's pause holds.
        assertTrue(phone.host.requests[asked].second > 0)
        assertEquals(listOf("alpha", "beta"), RegionPackStore(phone.dir).installed().map { it.id })
        assertEquals(listOf("gamma"), later.jobs.map { it.id })
        assertEquals(emptyList<PackJob>(), decodePackJobs(""))
        assertEquals(emptyList<PackJob>(), decodePackJobs("../x,1,0;alpha,-1,0;beta,1"))
        // A line of an older version ("id,total,metered,user") is still read; its mobile-data mark means nothing now.
        assertEquals(
            listOf(PackJob("alpha", PackJobState.Paused, 0, 10, pause = PackPause.Background), PackJob("beta", PackJobState.Paused, 0, 20, pause = PackPause.ByUser)),
            decodePackJobs("alpha,10,1,0;beta,20,0,1"),
        )
        assertEquals("alpha,10,0;beta,20,1", encodePackJobs(decodePackJobs("alpha,10,1,0;beta,20,0,1")))
    }

    @Test
    fun whyAJobWaits() {
        val online = PackConditions(true, PackNetwork.Connected)
        assertNull(packWaitReason(online))
        assertEquals(PackPause.Background, packWaitReason(online.copy(foreground = false)))
        assertEquals(PackPause.Offline, packWaitReason(PackConditions(true, PackNetwork.None)))
        // In the background only a running download may go on, and only where its transfer is kept.
        val kept = PackConditions(false, PackNetwork.Connected, finishInBackground = true)
        assertNull(packWaitReason(kept, running = true))
        assertEquals(PackPause.Background, packWaitReason(kept, running = false))
        assertEquals(PackPause.Background, packWaitReason(kept.copy(finishInBackground = false), running = true))
        assertEquals(PackPause.Offline, packWaitReason(kept.copy(network = PackNetwork.None), running = true))
    }

    @Test
    fun askedAgainWhileAPauseOrCancelWaitsForItsBlockTheNewAskWins() {
        // Cancel, then Load again before the next block: the download goes on.
        val phone = Phone()
        phone.pack("alpha", 300_000)
        var reads = 0
        phone.host.whileReading = { url ->
            if (url.contains("alpha") && ++reads == 2) {
                phone.queue.cancel("alpha")
                phone.add("alpha")
            }
        }
        phone.add("alpha")
        phone.queue.pump()
        assertEquals(listOf("alpha"), phone.installed)
        // Pause, then Resume before the next block: it does not end paused.
        phone.pack("beta", 300_000)
        reads = 0
        phone.host.whileReading = { url ->
            if (url.contains("beta") && ++reads == 2) {
                phone.queue.pause("beta")
                phone.queue.resume("beta")
            }
        }
        phone.add("beta")
        phone.queue.pump()
        assertEquals(listOf("alpha", "beta"), phone.installed)
        assertNull(phone.queue.job("beta"))
    }

    @Test
    fun aBrokenConnectionIsTriedAgainByItselfLaterAndLater() {
        // The network is there, only this connection breaks off (a train between two cells): not a failure for good.
        val phone = Phone()
        phone.pack("alpha", 200_000)
        var reads = 0
        phone.host.whileReading = { if (++reads == 4) throw IOException("connection reset") }
        phone.add("alpha")
        phone.queue.pump()
        assertEquals(PackJobState.Failed, phone.state("alpha"))
        val wait = phone.queue.millisToRetry()!!
        assertEquals(packRetryWaitMillis(1, PackFailure.Network), wait)
        // Not before its time, and never off screen.
        phone.time += wait - 1
        phone.queue.pump()
        assertEquals(1, phone.host.requests.size)
        phone.time += 1
        phone.conditions = phone.conditions.copy(foreground = false)
        phone.queue.pump()
        assertEquals(1, phone.host.requests.size)
        phone.conditions = phone.conditions.copy(foreground = true)
        phone.queue.pump()
        // What was loaded is continued, not loaded again.
        assertTrue(phone.host.requests[1].second > 0)
        assertEquals(listOf("alpha"), phone.installed)
        assertNull(phone.queue.millisToRetry())
        // A host that stays away is asked less and less often.
        phone.host.down = true
        phone.pack("beta", 20_000)
        phone.add("beta")
        val waits = (1..6).map {
            phone.queue.pump()
            phone.queue.millisToRetry()!!.also { next -> phone.time += next }
        }
        assertEquals(waits.sorted(), waits)
        assertEquals(waits[4], waits[5])
        // The user's own try starts anew.
        phone.queue.enqueue("beta", 0)
        assertEquals(0, phone.queue.job("beta")!!.attempts)
        // Without room there is nothing to hurry for.
        assertEquals(30 * 60_000L, packRetryWaitMillis(1, PackFailure.NoSpace))
    }
}
