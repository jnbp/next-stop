package io.github.jnbp.nextstop.data

/*
 * When the app may load a station pack by itself (see docs/regions.md): only while a page of
 * the app is on screen or a trip runs (rv83; [packAutoDownload]'s foreground is either), and only when the user chose "Automatisch" (the setup's "Automatisch
 * nachladen", the switch on the page "Regionen"); over any network, since the packs are small
 * (0.06 to 3 MB, decided by the owner on 9 December 2026: no Wi-Fi rule); and the small rules around it (the
 * manifest, updates, downloads that a bundled pack outdated, who sees the feature). What a
 * download waits for is in RegionPackQueue.kt. No Android: tested on the JVM
 * (RegionPackPolicyTest); RegionPacks.kt feeds it with what the phone says.
 */

/** Whether the phone has a network the app can use; mobile data counts like Wi-Fi. */
enum class PackNetwork { None, Connected }

/** What the user chose on the page "Regionen". */
data class PackSettings(
    /** "Automatisch laden": the setup's "Automatisch nachladen" turns it on; off until chosen. */
    val autoDownload: Boolean = false,
)

/**
 * Whether the pack of a region is loaded by itself now ("Automatisch laden"): only with the
 * switch on, on screen or during a trip (battery rule), with a network, never for a pack that is there or under
 * way. Which regions: [packAutoPlaces]. Everything else is the user's tap.
 */
fun packAutoDownload(
    installed: Boolean,
    bundled: Boolean,
    busy: Boolean,
    foreground: Boolean,
    network: PackNetwork,
    settings: PackSettings,
): Boolean = !installed && !bundled && !busy && foreground && settings.autoDownload && network != PackNetwork.None

/**
 * The places whose regions "Automatisch laden" loads: where the phone is ([position]) and the
 * places of the last journey search or departure board ([searched]: searching for Zurich brings
 * Switzerland). Not the middle of the map: panning across a continent loads nothing.
 */
fun packAutoPlaces(position: Pair<Double, Double>?, searched: List<Pair<Double, Double>>): List<Pair<Double, Double>> =
    listOfNotNull(position) + searched

/**
 * The downloads "Automatisch laden" queued by itself ([autoIds]) that are no longer wanted: still
 * waiting in the queue, or failed and waiting for their next try, for a region that is not among
 * [wanted] (the regions of packAutoPlaces now; empty with the switch off). Searching one place
 * after another quickly then loads the last one, not a queue of every place on the way.
 * Started, paused and the user's own downloads stay.
 */
fun packAutoStale(jobs: List<PackJob>, autoIds: Set<String>, wanted: Set<String>): List<String> =
    jobs.filter { it.id in autoIds && (it.state == PackJobState.Queued || it.state == PackJobState.Failed) && it.id !in wanted }.map { it.id }

/** The manifest is asked for again at most this often. */
const val MANIFEST_MAX_AGE_MILLIS = 24L * 60 * 60 * 1000

/**
 * Whether the manifest (a few kilobytes) is fetched by itself now: on screen, with a network,
 * older than a day. The page "Regionen" and the step "Deine Region" ask whenever they open.
 */
fun manifestDue(foreground: Boolean, network: PackNetwork, fetchedAt: Long, now: Long): Boolean =
    foreground && network != PackNetwork.None && now - fetchedAt >= MANIFEST_MAX_AGE_MILLIS

/** True when the manifest has a newer build ([available], "2026-12-01") than the one [installed]. ISO days compare as text. */
fun packUpdateAvailable(installed: String, available: String): Boolean =
    available.isNotEmpty() && (installed.isEmpty() || available > installed)

/** [bytes] as megabytes for the card: one decimal below 10 MB ("0,4"), whole numbers from there; [comma] for German. */
fun packMegabytes(bytes: Long, comma: Boolean): String {
    val megabytes = bytes / 1_000_000.0
    val text = when {
        megabytes < 0.05 -> "0.1"
        megabytes < 9.95 -> String.format(java.util.Locale.ROOT, "%.1f", megabytes)
        else -> Math.round(megabytes).toString()
    }
    return if (comma) text.replace('.', ',') else text
}

private val PACK_DAY = Regex("\"generated\"\\s*:\\s*\"(\\d{4}-\\d{2}-\\d{2})\"")

/** The day a bundled station file was built, from its first few hundred characters ([head]: `"generated":"2026-11-14"`); "" where it says none. */
fun bundledPackDay(head: String): String = PACK_DAY.find(head)?.groupValues?.get(1).orEmpty()

/**
 * The downloaded packs that stand in the way of a newer one in the app itself: a file in the
 * app's storage is read before the bundled one, so a download older than (or as old as) the pack
 * an update of the app brought would hide it for ever. [bundledDays]: region to the day its
 * bundled pack was built ([bundledPackDay]); a region the app does not bundle is never listed.
 * ISO days compare as text; a download that does not know its day gives way.
 */
fun shadowedDownloads(installed: List<InstalledRegion>, bundledDays: Map<String, String>): List<String> =
    installed.filter { region ->
        val bundled = bundledDays[region.id].orEmpty()
        bundled.isNotEmpty() && region.dataDate <= bundled
    }.map { it.id }

/** Whether the regions feature shows: for everyone once the build names a pack server, before that behind its developer option. */
fun regionsFeatureOn(hostSet: Boolean, developerPreview: Boolean): Boolean = hostSet || developerPreview

/**
 * Whether the download that runs ([running]) may finish off screen as a user-initiated data
 * transfer job (Android 14 and newer, ui/PackTransferJob.kt). Play allows such jobs only for
 * transfers the user started: not for one "Automatisch laden" queued by itself ([autoIds]),
 * which pauses when the app leaves the screen and goes on when it is back.
 */
fun packTransferFor(running: PackJob?, autoIds: Set<String>): Boolean =
    running != null && running.state == PackJobState.Downloading && running.id !in autoIds
