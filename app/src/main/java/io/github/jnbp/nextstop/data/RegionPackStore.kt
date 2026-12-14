package io.github.jnbp.nextstop.data

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import org.json.JSONArray
import org.json.JSONObject

/*
 * The station packs the user has downloaded (pack format 2, see docs/regions.md). They lie as
 * plain files in the app's files under osm-regions/, with the names the loaders have always
 * looked for there (OsmStations.regionStream, ChangePositions.readRegion: a file there wins over
 * the assets), so nothing that reads a pack changes. This class only puts them there and takes
 * them away again:
 *
 *  - download into osm-regions/.incoming/<region>/ (a part file per pack file, continued where it
 *    stopped), checked against the size and SHA-256 of the manifest;
 *  - unpack (gzip) beside it, checked against the size and SHA-256 of the unpacked file;
 *  - install: the region is noted as "installing" in installed.json, the files are moved into
 *    place (the station file last, the loaders go by it), then it is noted as "installed". A
 *    process that dies in between leaves a region that says "installing": [recover] removes its
 *    files on the next start, so a pack is there whole or not at all;
 *  - replace (an update): the region is noted as "replacing" together with what was installed,
 *    the old files are moved aside (<name>.old), the new ones moved in, then it is noted as
 *    "installed" and the old files go. A process that dies in between leaves "replacing":
 *    [recover] puts the old files back, so an update that did not finish leaves the version
 *    before it, not nothing.
 *
 * What went wrong is told apart by where it went wrong: reading from the host (network), a
 * file that is not the manifest's (integrity), writing to the phone (no space when the
 * storage is nearly full, else storage).
 *
 * No Android here (java.io only): tested on the JVM with a folder and a fetcher of its own
 * (RegionPackStoreTest).
 */

/** Where the bytes of a pack come from. [open] asks for the file from [offset] on. */
fun interface RegionPackFetcher {
    @Throws(IOException::class)
    fun open(url: String, offset: Long): RegionPackResponse
}

/** [partial] true: the stream starts at the offset asked for (HTTP 206); false: at the start of the file (200). */
class RegionPackResponse(val partial: Boolean, val stream: InputStream)

/** A region as it is installed. */
data class InstalledRegion(
    val id: String,
    val nameDe: String,
    val nameEn: String,
    val dataDate: String,
    val files: List<String>,
    /** The bytes its files take in the app's storage. */
    val bytes: Long,
    val cover: Set<Long>,
) {
    fun name(language: String): String = if (language.lowercase().startsWith("de")) nameDe else nameEn
}

sealed class RegionInstallResult {
    object Installed : RegionInstallResult()
    object Cancelled : RegionInstallResult()

    /** The host could not be reached or the transfer broke off; what was loaded is kept for the next try. */
    data class NetworkFailed(val message: String) : RegionInstallResult()

    /** A file was not what the manifest promised; it was thrown away. */
    data class IntegrityFailed(val file: String) : RegionInstallResult()

    /** Not enough room: [neededBytes] against [freeBytes]. */
    data class NoSpace(val neededBytes: Long, val freeBytes: Long) : RegionInstallResult()

    data class StorageFailed(val message: String) : RegionInstallResult()
}

class RegionPackStore(
    /** The folder of the packs in the app's files (filesDir/osm-regions). */
    private val dir: File,
    private val freeBytes: () -> Long = { dir.also { it.mkdirs() }.usableSpace },
    /** Opens a file of the store for writing ([append]: after what it has); a test puts a full disk here. */
    private val output: (file: File, append: Boolean) -> java.io.OutputStream = { file, append -> java.io.FileOutputStream(file, append) },
) {
    private val stateFile = File(dir, STATE_FILE)
    private val incoming = File(dir, INCOMING_DIR)

    /** The regions installed, by name. Also clears away what a broken install left ([recover]). */
    @Synchronized
    fun installed(): List<InstalledRegion> {
        recover()
        return readState().filter { it.state == STATE_INSTALLED }.map { it.toInstalled() }
    }

    /**
     * Whether a region is on the phone (installed, or being updated with the version before it
     * kept), by the note alone: it changes nothing, unlike [installed], so it may be asked beside
     * the download manager's store (the start of the app, rv69).
     */
    @Synchronized
    fun hasRegions(): Boolean = readState().any { it.state == STATE_INSTALLED || it.previous != null }

    @Synchronized
    fun installedRegion(id: String): InstalledRegion? = installed().firstOrNull { it.id == id }

    /** The bytes of all installed packs. */
    fun usedBytes(): Long = installed().sumOf { it.bytes }

    /** The bytes of downloads that were begun and not finished (kept to be continued). */
    @Synchronized
    fun pendingBytes(): Long = incoming.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    /** Throws away the downloads that were begun and not finished. */
    @Synchronized
    fun clearPending() {
        incoming.deleteRecursively()
    }

    /** Throws away what was loaded of [id] and not installed (its download was cancelled). */
    @Synchronized
    fun discardPending(id: String) {
        if (regionPackFileNames(id).isNotEmpty() && !id.contains('/') && !id.contains("..")) File(incoming, id).deleteRecursively()
    }

    /**
     * Removes the files of a region whose install did not finish (its entry says "installing").
     * Cheap when there is nothing to do: one small file read.
     */
    @Synchronized
    fun recover() {
        val state = readState()
        val broken = state.filter { it.state != STATE_INSTALLED }
        if (broken.isEmpty()) return
        val restored = ArrayList<Entry>()
        for (entry in broken) {
            val previous = entry.previous
            if (entry.state == STATE_REPLACING && previous != null) {
                // An update that did not finish: the version before it comes back.
                val allowed = regionPackFileNames(entry.id)
                for (name in entry.files.filter { it in allowed && it !in previous.files }) File(dir, name).delete()
                // The station file last: the loaders take a region as there by it.
                for (name in previous.files.filter { it in allowed }.sortedBy { it == "osm-${entry.id}.json" }) {
                    val aside = File(dir, name + OLD_SUFFIX)
                    // Not moved aside yet: the file in place is still the old one.
                    if (!aside.isFile) continue
                    val place = File(dir, name)
                    place.delete()
                    if (!aside.renameTo(place)) {
                        aside.copyTo(place, overwrite = true)
                        aside.delete()
                    }
                }
                restored += previous
            } else {
                removeFiles(entry.id, entry.files)
            }
        }
        writeState(state.filter { it.state == STATE_INSTALLED } + restored)
    }

    /**
     * Downloads, checks and installs [pack] from [baseUrl] (ends with "/"). [onProgress] is told
     * the bytes loaded and the bytes of the whole download; [isCancelled] is asked between
     * blocks. A region installed already is replaced only when everything new is there and
     * checked. Blocking: call it off the main thread.
     */
    fun install(
        pack: RegionPack,
        baseUrl: String,
        fetcher: RegionPackFetcher,
        onProgress: (loaded: Long, total: Long) -> Unit = { _, _ -> },
        isCancelled: () -> Boolean = { false },
    ): RegionInstallResult {
        val work = File(incoming, pack.id)
        try {
            if (!work.isDirectory && !work.mkdirs()) return RegionInstallResult.StorageFailed("cannot create ${work.name}")
            // Parts of an older manifest (another checksum) are of no use any more.
            val partNames = pack.files.map { partName(it) }.toSet()
            work.listFiles()?.filter { it.name !in partNames }?.forEach { it.deleteRecursively() }
            val have = pack.files.sumOf { File(work, partName(it)).length().coerceAtMost(it.size) }
            val needed = (pack.downloadBytes - have) + pack.installedBytes + SPACE_MARGIN
            val free = freeBytes()
            if (free < needed) return RegionInstallResult.NoSpace(needed, free)
            val total = pack.downloadBytes
            var loaded = have
            onProgress(loaded, total)
            for (file in pack.files) {
                val part = File(work, partName(file))
                if (part.length() > file.size) part.delete()
                val before = part.length()
                if (before < file.size) {
                    try {
                        download(baseUrl + file.url, part, file.size, fetcher, isCancelled) { now ->
                            onProgress(loaded - before + now, total)
                        }
                    } catch (e: CancelledDownload) {
                        return RegionInstallResult.Cancelled
                    } catch (e: WriteFailed) {
                        return writeProblem(e, pack)
                    } catch (e: IOException) {
                        return RegionInstallResult.NetworkFailed(e.message ?: e.javaClass.simpleName)
                    }
                    loaded += part.length() - before
                }
                if (part.length() != file.size || sha256(part) != file.sha256) {
                    part.delete()
                    return RegionInstallResult.IntegrityFailed(file.url)
                }
            }
            // Unpack beside the parts and check what comes out.
            val ready = File(work, "ready")
            ready.deleteRecursively()
            if (!ready.mkdirs()) return RegionInstallResult.StorageFailed("cannot create ready")
            for (file in pack.files) {
                if (isCancelled()) return RegionInstallResult.Cancelled
                val part = File(work, partName(file))
                val out = File(ready, file.name)
                try {
                    unpack(part, out, file.compression, file.rawSize)
                } catch (e: WriteFailed) {
                    // The phone could not take the file: the download is good and kept for the next try.
                    ready.deleteRecursively()
                    return writeProblem(e, pack)
                } catch (e: IOException) {
                    part.delete()
                    return RegionInstallResult.IntegrityFailed(file.url)
                }
                if (out.length() != file.rawSize || sha256(out) != file.rawSha256) {
                    part.delete()
                    return RegionInstallResult.IntegrityFailed(file.name)
                }
            }
            return commit(pack, ready).also { if (it is RegionInstallResult.Installed) work.deleteRecursively() }
        } catch (e: IOException) {
            // Moving the checked files into place failed: what was there before comes back.
            recover()
            return writeProblem(e, pack)
        } catch (e: SecurityException) {
            return RegionInstallResult.StorageFailed(e.message ?: e.javaClass.simpleName)
        }
    }

    // A write to the phone failed: "no space" where the storage is (nearly) full, whatever the
    // system called it, else a storage failure. Never a network or integrity failure: the host
    // and the file were fine.
    private fun writeProblem(e: IOException, pack: RegionPack): RegionInstallResult {
        val free = try {
            freeBytes()
        } catch (e2: Exception) {
            Long.MAX_VALUE
        }
        val message = (e.cause ?: e).message ?: e.javaClass.simpleName
        val full = free < SPACE_LOW || message.contains("ENOSPC") || message.contains("No space left", ignoreCase = true)
        return if (full) RegionInstallResult.NoSpace(pack.installedBytes + SPACE_MARGIN, free) else RegionInstallResult.StorageFailed(message)
    }

    /** Removes the pack of [id]; true when it was installed. What is in memory stays until the app is closed. */
    @Synchronized
    fun delete(id: String): Boolean {
        val state = readState()
        val entry = state.firstOrNull { it.id == id } ?: return false
        // The note first: a process that dies now leaves files nobody counts, which the next
        // install of the region overwrites, never a region that says it is there and is not.
        writeState(state.filter { it.id != id })
        removeFiles(id, entry.files + (entry.previous?.files ?: emptyList()))
        File(incoming, id).deleteRecursively()
        return true
    }

    // The checked files of [ready] into place; see the top of this file.
    @Synchronized
    private fun commit(pack: RegionPack, ready: File): RegionInstallResult {
        val names = pack.files.map { it.name }
        val before = readState()
        val old = before.firstOrNull { it.id == pack.id && it.state == STATE_INSTALLED }
        val others = before.filter { it.id != pack.id }
        val station = "osm-${pack.id}.json"
        // What an earlier update left aside after it was done.
        regionPackFileNames(pack.id).forEach { File(dir, it + OLD_SUFFIX).delete() }
        val entry = Entry(pack.id, pack.nameDe, pack.nameEn, pack.dataDate, if (old == null) STATE_INSTALLING else STATE_REPLACING, names, pack.cover, old)
        writeState(others + entry)
        if (old != null) {
            // The old version aside, the station file first (no loader starts on half a pack).
            // It comes back from there should this not finish ([recover]).
            for (name in old.files.sortedBy { it != station }) {
                val place = File(dir, name)
                if (place.isFile && !place.renameTo(File(dir, name + OLD_SUFFIX))) throw IOException("cannot move $name aside")
            }
        }
        // The station file last: the loaders take a region as there by it.
        for (name in names.sortedBy { it == station }) {
            val from = File(ready, name)
            val to = File(dir, name)
            if (!from.renameTo(to)) {
                // Across file systems or over a file held open: copy, then drop the source.
                from.copyTo(to, overwrite = true)
                from.delete()
            }
        }
        writeState(others + entry.copy(state = STATE_INSTALLED, files = names))
        // Only now the version before goes: until the note above, a start of the app brings it back.
        old?.files?.forEach { File(dir, it + OLD_SUFFIX).delete() }
        return RegionInstallResult.Installed
    }

    private fun removeFiles(id: String, files: List<String>) {
        val allowed = regionPackFileNames(id)
        // The station file first, so no loader starts on a pack that is on its way out.
        for (name in files.filter { it in allowed }.distinct().sortedBy { it != "osm-$id.json" }) {
            File(dir, name).delete()
            File(dir, name + OLD_SUFFIX).delete()
        }
    }

    private class CancelledDownload : IOException("cancelled")

    // Writing to the phone failed (the storage is full, or the file cannot be written), as opposed to reading from the host.
    private class WriteFailed(cause: IOException) : IOException(cause.message, cause)

    private inline fun <T> writing(block: () -> T): T = try {
        block()
    } catch (e: IOException) {
        throw WriteFailed(e)
    }

    private fun download(
        url: String,
        part: File,
        size: Long,
        fetcher: RegionPackFetcher,
        isCancelled: () -> Boolean,
        onBytes: (Long) -> Unit,
    ) {
        if (isCancelled()) throw CancelledDownload()
        val offset = part.length()
        val response = fetcher.open(url, offset)
        response.stream.use { input ->
            // A host that does not continue sends the whole file: start over.
            val append = response.partial && offset > 0
            writing { output(part, append) }.use { output ->
                var written = if (append) offset else 0L
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    if (isCancelled()) throw CancelledDownload()
                    val read = input.read(buffer)
                    if (read < 0) break
                    written += read
                    // More than the manifest says is not the file: stop before the storage fills.
                    if (written > size) throw IOException("longer than announced")
                    writing { output.write(buffer, 0, read) }
                    onBytes(written)
                }
            }
        }
        if (part.length() < size) throw IOException("ended early")
    }

    private fun unpack(part: File, out: File, compression: String, rawSize: Long) {
        if (compression == "none") {
            writing { part.copyTo(out, overwrite = true) }
            return
        }
        GZIPInputStream(part.inputStream().buffered(64 * 1024)).use { input ->
            writing { output(out, false) }.use { output ->
                val buffer = ByteArray(64 * 1024)
                var written = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    written += read
                    // Never more than announced, whatever the archive claims to hold.
                    if (written > rawSize) throw IOException("unpacks larger than announced")
                    writing { output.write(buffer, 0, read) }
                }
            }
        }
    }

    private class Entry(
        val id: String,
        val nameDe: String,
        val nameEn: String,
        val dataDate: String,
        val state: String,
        val files: List<String>,
        val cover: Set<Long>,
        /** While "replacing": the version that was installed, to come back should the update not finish. */
        val previous: Entry? = null,
    ) {
        fun copy(state: String, files: List<String>) = Entry(id, nameDe, nameEn, dataDate, state, files, cover)
    }

    private fun Entry.toInstalled() = InstalledRegion(
        id = id,
        nameDe = nameDe,
        nameEn = nameEn,
        dataDate = dataDate,
        files = files,
        bytes = files.sumOf { File(dir, it).length() },
        cover = cover,
    )

    private fun readState(): List<Entry> {
        if (!stateFile.isFile) return emptyList()
        return try {
            val list = JSONObject(stateFile.readText()).optJSONArray("regions") ?: JSONArray()
            (0 until list.length()).mapNotNull { i -> list.optJSONObject(i)?.let { readEntry(it, null) } }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun readEntry(json: JSONObject, idOfOuter: String?): Entry? {
        val id = idOfOuter ?: json.optString("id", "")
        if (id.isEmpty()) return null
        val allowed = regionPackFileNames(id)
        val files = json.optJSONArray("files") ?: JSONArray()
        return Entry(
            id = id,
            nameDe = json.optString("nameDe", id),
            nameEn = json.optString("nameEn", id),
            dataDate = json.optString("dataDate", ""),
            state = if (idOfOuter != null) STATE_INSTALLED else json.optString("state", STATE_INSTALLING),
            files = (0 until files.length()).map { files.optString(it, "") }.filter { it in allowed },
            cover = coverFromRuns(json.optJSONArray("cover")),
            previous = if (idOfOuter != null) null else json.optJSONObject("previous")?.let { readEntry(it, id) },
        )
    }

    private fun entryJson(entry: Entry): JSONObject {
        val json = JSONObject()
            .put("id", entry.id)
            .put("nameDe", entry.nameDe)
            .put("nameEn", entry.nameEn)
            .put("dataDate", entry.dataDate)
            .put("state", entry.state)
            .put("files", JSONArray().also { array -> entry.files.forEach { array.put(it) } })
            .put("cover", coverToRuns(entry.cover))
        entry.previous?.let { json.put("previous", entryJson(it)) }
        return json
    }

    // Written beside and moved over the old one, so the note is the old or the new one, never half of one.
    private fun writeState(entries: List<Entry>) {
        dir.mkdirs()
        val list = JSONArray()
        for (entry in entries) list.put(entryJson(entry))
        val text = JSONObject().put("format", 1).put("regions", list).toString()
        val next = File(dir, "$STATE_FILE.new")
        next.writeText(text)
        if (!next.renameTo(stateFile)) {
            stateFile.writeText(text)
            next.delete()
        }
    }

    companion object {
        const val STATE_FILE = "installed.json"
        private const val INCOMING_DIR = ".incoming"
        private const val STATE_INSTALLED = "installed"
        private const val STATE_INSTALLING = "installing"
        private const val STATE_REPLACING = "replacing"

        // The version before an update while the new one moves in: "<name>.old" beside it.
        private const val OLD_SUFFIX = ".old"

        // Less free room than this after a failed write: the storage is full, whatever the system called the failure.
        private const val SPACE_LOW = 1L * 1024 * 1024

        // Room left free beyond what a pack needs.
        private const val SPACE_MARGIN = 8L * 1024 * 1024

        // The part file of a pack file: by its checksum, so a part of an older build is not continued.
        private fun partName(file: RegionPackFile): String = "${file.url}.${file.sha256.take(12)}.part"

        fun sha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }

        /**
         * The covers of the regions installed in [dir], for the loader's index of where each
         * pack has things (OsmStations.readRegionIndex); empty where none is installed.
         */
        fun installedCovers(dir: File): Map<String, Set<Long>> =
            // Read only, nothing cleared away: this is another object than the one that installs
            // (its own lock), and a region noted as "installing" may be on its way in just now.
            if (!File(dir, STATE_FILE).isFile) {
                emptyMap()
            } else {
                RegionPackStore(dir).readState().filter { it.state == STATE_INSTALLED }.associate { it.id to it.cover }
            }
    }
}
