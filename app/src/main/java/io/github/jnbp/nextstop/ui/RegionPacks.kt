package io.github.jnbp.nextstop.ui

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import io.github.jnbp.nextstop.BuildConfig
import io.github.jnbp.nextstop.data.AppLanguage
import io.github.jnbp.nextstop.data.AppUserAgent
import io.github.jnbp.nextstop.data.BundledRegion
import io.github.jnbp.nextstop.data.ChangePositions
import io.github.jnbp.nextstop.data.DiagLog
import io.github.jnbp.nextstop.data.NetKind
import io.github.jnbp.nextstop.data.countedInput
import io.github.jnbp.nextstop.data.GERMAN_REGION_NAMES
import io.github.jnbp.nextstop.data.HereCard
import io.github.jnbp.nextstop.data.InstalledRegion
import io.github.jnbp.nextstop.data.OsmStations
import io.github.jnbp.nextstop.data.PackConditions
import io.github.jnbp.nextstop.data.PackJob
import io.github.jnbp.nextstop.data.PackJobState
import io.github.jnbp.nextstop.data.PackNetwork
import io.github.jnbp.nextstop.data.PackSettings
import io.github.jnbp.nextstop.data.RegionCoverage
import io.github.jnbp.nextstop.data.RegionInstallResult
import io.github.jnbp.nextstop.data.RegionManifest
import io.github.jnbp.nextstop.data.RegionManifestResult
import io.github.jnbp.nextstop.data.RegionPackFetcher
import io.github.jnbp.nextstop.data.RegionPackQueue
import io.github.jnbp.nextstop.data.RegionPackResponse
import io.github.jnbp.nextstop.data.RegionPackState
import io.github.jnbp.nextstop.data.RegionPackStore
import io.github.jnbp.nextstop.data.RegionRow
import io.github.jnbp.nextstop.data.StopZones
import io.github.jnbp.nextstop.data.berlinBuiltIn
import io.github.jnbp.nextstop.data.bundledPackDay
import io.github.jnbp.nextstop.data.bundledRegions
import io.github.jnbp.nextstop.data.coverFromRuns
import io.github.jnbp.nextstop.data.decodePackJobs
import io.github.jnbp.nextstop.data.encodePackJobs
import io.github.jnbp.nextstop.data.hereCard
import io.github.jnbp.nextstop.data.manifestDue
import io.github.jnbp.nextstop.data.packAutoDownload
import io.github.jnbp.nextstop.data.packAutoPlaces
import io.github.jnbp.nextstop.data.packAutoStale
import io.github.jnbp.nextstop.data.packTransferFor
import io.github.jnbp.nextstop.data.parseRegionCoverage
import io.github.jnbp.nextstop.data.nearestRegionOfCountry
import io.github.jnbp.nextstop.data.parseRegionManifest
import io.github.jnbp.nextstop.data.ratedByRuleOfThumb
import io.github.jnbp.nextstop.data.mapPlaceAt
import io.github.jnbp.nextstop.data.regionOfPlace
import io.github.jnbp.nextstop.data.regionDistanceKm
import io.github.jnbp.nextstop.data.regionHere
import io.github.jnbp.nextstop.data.regionRows
import io.github.jnbp.nextstop.data.regionsFeatureOn
import io.github.jnbp.nextstop.data.shadowedDownloads
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/*
 * The regions in the running app (docs/regions.md): what is on the phone, what the host offers,
 * the download manager, and "here": the region the user is in or looks at, with its card. The
 * rules are in data/RegionPackPolicy.kt (only on screen or during a trip, by itself only with
 * "Automatisch laden"; any network), data/RegionPackQueue.kt (one download at a time; a download the rules stop waits
 * and goes on) and data/RegionOverview.kt (where "here" is, when its card shows); the files in
 * data/RegionPackStore.kt. This object joins them to the phone: its network, the host
 * (BuildConfig.REGION_PACKS_BASE_URL, one build constant; empty: nothing is asked of any host
 * and nothing can be loaded), the preferences and the loader (OsmStations reads a pack from the
 * app's files before the one in the assets).
 *
 * Who sees it ([State.featureOn]): everyone once the build names a host; before that only with
 * the developer option "Regionen-Pakete (Vorschau)". With the feature off nothing is fetched,
 * offered or shown. What is always kept is where the app last looked, for the one line in the
 * sheet "How transfers are rated" that says when changes there are rated by rules of thumb
 * ([State.ruleOfThumb]).
 */
object RegionPacks {
    private const val LOG_TAG = "RegionPacks"
    private const val DIR = "osm-regions"
    private const val MANIFEST_NAME = "manifest.json"
    private const val MANIFEST_CACHE = "manifest-cache.json"
    private const val COVERAGE_ASSET = "region-coverage.json"
    private const val PREFS = "region_packs"
    private const val KEY_PREVIEW = "preview"
    private const val KEY_AUTO = "auto"
    private const val KEY_OLD_WIFI_ONLY = "wifiOnly"
    private const val KEY_MANIFEST_AT = "manifestAt"
    private const val KEY_HERE_SEEN = "hereSeen"
    private const val KEY_QUEUE = "queue"
    private const val KEY_AUTO_IDS = "autoIds"
    private const val TIMEOUT_MILLIS = 15_000
    private const val NOT_OFFERED = "not offered"

    // A host that did not answer is not asked again by itself before this (the page "Regionen" asks at once).
    private const val MANIFEST_RETRY_MILLIS = 10L * 60 * 1000

    // The manifest is small; more than this is not one.
    // rv105world: the manifest of the whole world (some 250 regions) is about 0.5 MB; room to grow.
    private const val MANIFEST_MAX_BYTES = 4 * 1024 * 1024

    // What the phone says (on screen, the network) is asked again at most this often while a file loads.
    private const val CONDITIONS_MILLIS = 1_000L

    // Berlin as OsmStations has it built in (tools/regions.py BERLIN_BOX).
    private fun inBerlin(latitude: Double, longitude: Double): Boolean = latitude in 52.33..52.68 && longitude in 13.08..13.77

    private const val BERLIN = "berlin"

    // Where the app has measured walks built in: Berlin's box where Berlin is built in, else nowhere.
    private fun inBuiltInWalks(latitude: Double, longitude: Double): Boolean = shared.value.berlinBuiltIn && inBerlin(latitude, longitude)

    // Berlin's pack came or went (where it is not built in): the loaders read it anew.
    private suspend fun reloadBerlin(context: Context) {
        OsmStations.reloadBase(context)
        ChangePositions.reloadBase(context)
    }

    enum class ManifestProblem { NotReachable, TooNew, Invalid }

    data class State(
        /** The developer option "Regionen-Pakete (Vorschau)"; only asked while [hostSet] is false. */
        val preview: Boolean = false,
        /** False where the build names no host: nothing can be loaded. */
        val hostSet: Boolean = false,
        val settings: PackSettings = PackSettings(),
        val manifest: RegionManifest? = null,
        val manifestProblem: ManifestProblem? = null,
        val manifestLoading: Boolean = false,
        val installed: List<InstalledRegion> = emptyList(),
        val bundled: List<BundledRegion> = emptyList(),
        val coverage: RegionCoverage = RegionCoverage.EMPTY,
        /** The download manager: the regions queued, loading, paused or failed, in their order. */
        val jobs: List<PackJob> = emptyList(),
        /** "Here": the id of the region the user is in or looks at; null where the app knows none. */
        val hereId: String? = null,
        /** True where [hereId] is where the phone is, false where it is only looked at (a search, the map). */
        val hereByPosition: Boolean = false,
        /** The regions whose card "Hier" was closed: it does not come again. */
        val hereSeen: Set<String> = emptySet(),
        /** True where [hereId], only looked at, is where the last journey search or departure board was (not only the map). */
        val hereSearched: Boolean = false,
        /** The region whose card was shown in this run of the app while only looked at: the one such card of the run (see hereCard). */
        val lookedCard: String? = null,
        /** True where the app last looked at a place whose changes are rated by rules of thumb. */
        val ruleOfThumb: Boolean = false,
        /** True where this build has Berlin's station data built in; false: Berlin is a pack to download like the others. */
        val berlinBuiltIn: Boolean = true,
    ) {
        /** Whether anything of the regions shows: for everyone with a host in the build, else behind the developer option. */
        val featureOn: Boolean get() = regionsFeatureOn(hostSet, preview)

        /** The bytes of the downloaded packs on the phone. */
        val usedBytes: Long get() = installed.sumOf { it.bytes }

        /** Every region the app knows, as the page lists them (see regionRows). */
        val rows: List<RegionRow> get() = rowsOf(this)

        val here: RegionRow? get() = hereId?.let { id -> rows.firstOrNull { it.id == id } }

        fun job(id: String): PackJob? = jobs.firstOrNull { it.id == id }

        /** True where the host has a pack of [id] this build can load. */
        fun canLoad(id: String): Boolean = hostSet && manifest?.region(id) != null

        /** What the card "Hier" does now. */
        val card: HereCard
            get() {
                val row = if (featureOn) here else null
                return hereCard(
                    row,
                    dismissed = row != null && row.id in hereSeen,
                    job = row?.let { job(it.id) },
                    canLoad = row != null && canLoad(row.id),
                    byPosition = hereByPosition,
                    searched = hereSearched,
                    sessionCard = lookedCard,
                )
            }
    }

    // The rows of the last state asked: they change with four of its fields only, not with every block of a download.
    private var rowsFor: List<Any?> = emptyList()
    private var rowsKept: List<RegionRow> = emptyList()

    @Synchronized
    private fun rowsOf(state: State): List<RegionRow> {
        val key = listOf(state.manifest, state.installed, state.bundled, state.coverage, state.berlinBuiltIn)
        if (key.size != rowsFor.size || key.indices.any { key[it] !== rowsFor[it] }) {
            rowsKept = regionRows(
                state.manifest, state.installed, state.bundled, state.coverage, GERMAN_REGION_NAMES, ::countryDisplayName,
                berlinBuiltIn = state.berlinBuiltIn,
            )
            rowsFor = key
        }
        return rowsKept
    }

    /** The name of a country in German or English ("Luxemburg"); its code where the phone knows none. */
    fun countryDisplayName(code: String, german: Boolean): String =
        Locale("", code).getDisplayCountry(if (german) Locale.GERMAN else Locale.ENGLISH).ifBlank { code }

    private val shared = MutableStateFlow(State())
    val state: StateFlow<State> get() = shared

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var app: Context? = null

    @Volatile
    private var store: RegionPackStore? = null

    // Where the app last looked (the ends of a search, the middle of the map, a followed trip).
    @Volatile
    private var lastPoints: List<Pair<Double, Double>> = emptyList()

    // The places of the last journey search or departure board (a subset of what [lastPoints] was then).
    @Volatile
    private var searchedPoints: List<Pair<Double, Double>> = emptyList()

    // Where the phone is, as the start page knows it; null while it does not.
    @Volatile
    private var position: Pair<Double, Double>? = null

    // Debug builds only: a country to stand in, for the UI walkthrough (see debugHere).
    @Volatile
    private var debugCountry: String? = null

    // When the host was last asked for the manifest by itself, in this process (0: not yet).
    @Volatile
    private var manifestAskedAt = 0L

    // The cells of the bundled packs by region, and of those among them that have measured walks (for [State.ruleOfThumb]).
    @Volatile
    private var bundledCoverById: Map<String, Set<Long>> = emptyMap()

    @Volatile
    private var bundledWalkCovers: List<Set<Long>> = emptyList()

    @Volatile
    private var conditionsNow = PackConditions(foreground = false, network = PackNetwork.None)

    @Volatile
    private var conditionsAt = 0L

    @Volatile
    private var queueLine = ""

    // The download the transfer job was asked for (PackTransferJob): asked once per download.
    @Volatile
    private var transferAskedFor: String? = null

    // The downloads "Automatisch laden" queued by itself (reconsider), kept with the queue. Only a
    // download the user started may finish off screen as a user-initiated data transfer job (Play
    // policy, packTransferFor); these pause there and go on when the app is back. A user's own
    // ask for one of them (download, resume) makes it theirs.
    private val autoIds: MutableSet<String> = java.util.Collections.synchronizedSet(LinkedHashSet())

    private fun markAuto(id: String, auto: Boolean) {
        // Under the set's own lock: its copy for the preferences iterates it.
        synchronized(autoIds) {
            val changed = if (auto) autoIds.add(id) else autoIds.remove(id)
            if (changed) prefs()?.edit()?.putStringSet(KEY_AUTO_IDS, autoIds.toSet())?.apply()
        }
    }

    // Set where the last download found another host than its manifest says (a file gone or not the one promised).
    @Volatile
    private var manifestDoubted = false

    // The wait for the next try of a failed download. Off screen the try itself waits (allowedNow); nothing wakes the phone for it.
    private var retryTimer: kotlinx.coroutines.Job? = null

    // The download manager: one region at a time, on the thread of [pump] (see RegionPackQueue).
    private val queue: RegionPackQueue = RegionPackQueue(
        install = { job, onProgress, isCancelled ->
            // The last try found no file of this manifest: the host may have newer packs by now.
            if (manifestDoubted) {
                manifestDoubted = false
                kotlinx.coroutines.runBlocking { fetchManifest() }
            }
            val pack = shared.value.manifest?.region(job.id)
            val packs = store
            val result = if (pack == null || packs == null) {
                RegionInstallResult.NetworkFailed(NOT_OFFERED)
            } else {
                packs.install(pack, baseUrl, fetcher, onProgress, isCancelled)
            }
            if (result is RegionInstallResult.NetworkFailed) DiagLog.i(LOG_TAG) { "pack ${job.id}: ${result.message}" }
            manifestDoubted = result is RegionInstallResult.IntegrityFailed ||
                (result is RegionInstallResult.NetworkFailed && (result.message == NOT_OFFERED || result.message.startsWith("HTTP 4")))
            result
        },
        conditions = ::conditions,
        onChange = { jobs ->
            shared.update { it.copy(jobs = jobs) }
            // The queue is kept for the next start of the app; written only when it is another queue, not for every block.
            val line = encodePackJobs(jobs)
            if (line != queueLine) {
                queueLine = line
                prefs()?.edit()?.putString(KEY_QUEUE, line)?.apply()
            }
            watchNetwork(jobs.isNotEmpty())
            planRetry()
            // A job that is gone (loaded, cancelled) is no longer one "Automatisch laden" queued. Read
            // from the queue as it is now, under the lock reconsider marks and queues with: [jobs] may
            // be older than a job "Automatisch laden" just queued, which must keep its mark.
            val (running, user) = synchronized(autoIds) {
                val now = queue.jobs
                val ids = now.map { it.id }.toSet()
                autoIds.filter { it !in ids }.forEach { markAuto(it, false) }
                val downloading = now.firstOrNull { it.state == PackJobState.Downloading }
                downloading to packTransferFor(downloading, autoIds.toSet())
            }
            app?.let { context ->
                PackNotifier.update(context, jobs, installed = null, name = ::displayName)
                // A download the user started that runs while the app is on screen may finish off it
                // (Android 14 and newer); one "Automatisch laden" started pauses there (packTransferFor).
                if (!user) {
                    transferAskedFor = null
                    // Nothing the user started runs: a job still kept is ended now, so "keeping" never outlives it.
                    if (PackTransferJob.keeping) PackTransferJob.stop(context)
                } else if (running != null && running.id != transferAskedFor && AppVisibility.visible.value) {
                    transferAskedFor = running.id
                    PackTransferJob.start(context, (running.total - running.loaded).coerceAtLeast(0))
                }
            }
        },
        onInstalled = { id ->
            DiagLog.i(LOG_TAG) { "pack $id installed" }
            app?.let { context -> PackNotifier.update(context, shared.value.jobs.filter { it.id != id }, installed = id, name = ::displayName) }
            OsmStations.regionsChanged()
            shared.update { it.copy(installed = store?.installed().orEmpty()) }
            scope.launch {
                // Berlin, where it is a pack: its data is the base of the loaders, read anew.
                if (id == BERLIN && !shared.value.berlinBuiltIn) app?.let { reloadBerlin(it) }
                // The places on screen are read again with the new pack.
                lastPoints.takeIf { it.isNotEmpty() }?.let { OsmStations.ensureRegions(it) }
                reconsider()
            }
        },
        clock = { android.os.SystemClock.elapsedRealtime() },
    )

    @Synchronized
    private fun planRetry() {
        retryTimer?.cancel()
        val wait = queue.millisToRetry()
        // Due already: the next kick (the app back on screen, the network back) takes it.
        retryTimer = if (wait == null || wait <= 0L) {
            null
        } else {
            scope.launch {
                delay(wait)
                kick()
            }
        }
    }

    // What the phone says now; asked of the system at most once a second (a download asks for every block).
    private fun conditions(): PackConditions {
        val time = android.os.SystemClock.elapsedRealtime()
        if (time - conditionsAt >= CONDITIONS_MILLIS || conditionsAt == 0L) {
            conditionsNow = PackConditions(allowedNow(), network(), finishInBackground = PackTransferJob.keeping)
            conditionsAt = time
        }
        return conditionsNow
    }

    /** True while a download the user started runs: what the transfer job keeps the app allowed to finish (packTransferFor). */
    fun transferWanted(): Boolean = synchronized(autoIds) { packTransferFor(queue.jobs.firstOrNull { it.state == PackJobState.Downloading }, autoIds.toSet()) }

    /**
     * rv83: whether the packs may use the network now: while a page of the app is on screen, or
     * while a trip runs (TripService in the foreground). Battery rule: never else.
     */
    private fun allowedNow(): Boolean = AppVisibility.visible.value || TripState.serviceRunning.value

    /** Where the phone is as the regions know it (rounded to 0.01°, latitude first); null: not known. For the dot of the coverage map. */
    fun positionNow(): Pair<Double, Double>? = position

    /** The region whose pack is downloading now; null where none is. */
    fun downloadingId(): String? = queue.jobs.firstOrNull { it.state == PackJobState.Downloading }?.id

    /** The name of region [id] in the language of the app (its id where the app knows no name). */
    fun displayName(id: String): String =
        shared.value.rows.firstOrNull { it.id == id }?.name(AppLanguage.code) ?: id

    /** The transfer job stopped: the download that runs is checked against the rules at once. */
    fun conditionsChangedNow() = kick()

    // Something changed (the screen, the network, the queue): the jobs are sorted anew and the queue is worked on.
    private fun kick() {
        conditionsAt = 0L
        scope.launch {
            queue.conditionsChanged()
            if (allowedNow()) queue.pump()
        }
    }

    // While there are jobs, a change of the network wakes the queue (the network came back: what waited for it goes on).
    private var networkWatch: ConnectivityManager.NetworkCallback? = null

    @Synchronized
    private fun watchNetwork(on: Boolean) {
        if (on == (networkWatch != null)) return
        val manager = app?.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val watching = networkWatch
        try {
            if (on && watching == null) {
                val callback = object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: android.net.Network) = kick()

                    override fun onLost(network: android.net.Network) = kick()

                    override fun onCapabilitiesChanged(network: android.net.Network, capabilities: NetworkCapabilities) {
                        // Told often (signal strength): only a change of what the queue goes by wakes it.
                        val now = if (capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) PackNetwork.Connected else PackNetwork.None
                        if (now != conditionsNow.network) kick()
                    }
                }
                manager.registerDefaultNetworkCallback(callback)
                networkWatch = callback
            } else if (!on && watching != null) {
                networkWatch = null
                manager.unregisterNetworkCallback(watching)
            }
        } catch (e: Exception) {
            DiagLog.w(LOG_TAG, e) { "network not watched" }
        }
    }

    private val baseUrl: String
        get() = BuildConfig.REGION_PACKS_BASE_URL.trim().let { if (it.isEmpty() || it.endsWith("/")) it else "$it/" }

    /** Whether a region is on the phone, read from the note of the packs alone (no network; see RegionUpgradeState). */
    fun regionsOnPhone(context: Context): Boolean = RegionPackStore(File(context.filesDir, DIR)).hasRegions()

    /** Reads what is on the phone and listens to where the app looks; cheap to call again. */
    fun init(context: Context) {
        if (app != null) return
        val application = context.applicationContext ?: context
        app = application
        OsmStations.regionsAsked = ::touched
        val prefs = application.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        // rv77: "Nur im WLAN" is gone; its stored choice of an older version means nothing now.
        if (prefs.contains(KEY_OLD_WIFI_ONLY)) prefs.edit().remove(KEY_OLD_WIFI_ONLY).apply()
        shared.update {
            it.copy(
                preview = prefs.getBoolean(KEY_PREVIEW, false),
                hostSet = baseUrl.startsWith("https://"),
                settings = PackSettings(autoDownload = prefs.getBoolean(KEY_AUTO, false)),
                hereSeen = prefs.getStringSet(KEY_HERE_SEEN, null)?.toSet().orEmpty(),
            )
        }
        scope.launch {
            val dir = File(application.filesDir, DIR)
            val packs = RegionPackStore(dir)
            store = packs
            val assets = try {
                application.assets.list(DIR)?.toList().orEmpty()
            } catch (e: IOException) {
                emptyList()
            }
            val bundled = bundledRegions(assets)
            val berlinInApp = try {
                berlinBuiltIn(application.assets.list("")?.toList().orEmpty())
            } catch (e: IOException) {
                true
            }
            shared.update { it.copy(berlinBuiltIn = berlinInApp) }
            bundledCoverById = bundledCovers(application, bundled.map { it.id }.toSet())
            bundledWalkCovers = bundled.filter { it.contents.walks }.mapNotNull { bundledCoverById[it.id] }
            // A download that is not newer than the pack an update of the app brought would hide it: it goes.
            val both = packs.installed().filter { region -> bundled.any { it.id == region.id } }
            if (both.isNotEmpty()) {
                val gone = shadowedDownloads(both, both.associate { it.id to bundledDay(application, it.id) })
                gone.forEach { packs.delete(it) }
                if (gone.isNotEmpty()) {
                    DiagLog.i(LOG_TAG) { "downloads older than the bundled packs removed: $gone" }
                    OsmStations.regionsChanged()
                }
            }
            val coverage = try {
                parseRegionCoverage(application.assets.open(COVERAGE_ASSET).bufferedReader().use { it.readText() })
            } catch (e: IOException) {
                RegionCoverage.EMPTY
            }
            val cached = File(dir, MANIFEST_CACHE).takeIf { it.isFile }?.let { file ->
                (parseRegionManifest(file.readText()) as? RegionManifestResult.Ok)?.manifest
            }
            shared.update { it.copy(installed = packs.installed(), bundled = bundled, coverage = coverage, manifest = cached) }
            // Downloads an earlier run of the app did not finish wait in the queue and go on when the rules allow.
            if (shared.value.featureOn && shared.value.hostSet) {
                queueLine = prefs.getString(KEY_QUEUE, "").orEmpty()
                val restored = decodePackJobs(queueLine).filter { job -> cached?.region(job.id) != null }
                prefs.getStringSet(KEY_AUTO_IDS, null).orEmpty().filter { id -> restored.any { it.id == id } }.forEach { autoIds.add(it) }
                queue.restore(restored)
            }
            reconsider()
            kick()
        }
        // Coming to the screen or leaving it: the manifest may be due, and the queue stops or goes on.
        scope.launch {
            AppVisibility.visible.collect { visible ->
                kick()
                if (visible) reconsider()
            }
        }
        // rv83: a trip that starts or ends changes what may load too.
        scope.launch {
            TripState.serviceRunning.collect { running ->
                kick()
                if (running) reconsider()
            }
        }
    }

    // The day the bundled pack of [id] was built, from the head of its station file; "" where it says none.
    private fun bundledDay(context: Context, id: String): String = try {
        context.assets.open("$DIR/osm-$id.json").use { input ->
            val head = ByteArray(512)
            val read = input.read(head)
            if (read > 0) bundledPackDay(String(head, 0, read, Charsets.UTF_8)) else ""
        }
    } catch (e: IOException) {
        ""
    }

    // The covers of the bundled packs [ids] from the index of the assets ({"regions": {"bayern": [[row, column], ...]}}).
    private fun bundledCovers(context: Context, ids: Set<String>): Map<String, Set<Long>> = try {
        val regions = JSONObject(context.assets.open("$DIR/index.json").bufferedReader().use { it.readText() }).optJSONObject("regions")
        ids.mapNotNull { id -> regions?.optJSONArray(id)?.let { id to coverFromRuns(it) } }.toMap()
    } catch (e: Exception) {
        emptyMap()
    }

    private fun touched(points: List<Pair<Double, Double>>, searched: Boolean) {
        if (points.isEmpty() || (points == lastPoints && (!searched || points == searchedPoints))) return
        lastPoints = points
        if (searched) searchedPoints = points
        scope.launch { reconsider() }
    }

    /** A departure board at [place] (null: not known): "here" may be its region, and its card may come (see hereCard). */
    fun boardAt(place: Pair<Double, Double>?) {
        if (place != null) touched(listOf(place), searched = true)
    }

    /** The card "Hier" shows [id], a region only looked at: no other such card comes in this run of the app. */
    fun lookedCardShown(id: String) {
        if (shared.value.lookedCard == null) shared.update { if (it.lookedCard == null) it.copy(lookedCard = id) else it }
    }

    /**
     * How far region [id] is from where the phone is, in km (regionDistanceKm over the cover of
     * its pack: on the phone, in the app or offered); null where either is not known. For the
     * order of the step "Deine Region" ("NACH NÄHE").
     */
    fun distanceKm(id: String): Double? {
        val point = position ?: return null
        val now = shared.value
        val cover = now.installed.firstOrNull { it.id == id }?.cover ?: now.manifest?.region(id)?.cover ?: bundledCoverById[id] ?: return null
        return regionDistanceKm(cover, point.first, point.second)
    }

    /** Where the phone is (null: not known), as the start page has it; "here" goes by it before anything looked at. */
    fun setPosition(point: Pair<Double, Double>?) {
        val rounded = point?.let { Math.round(it.first * 100) / 100.0 to Math.round(it.second * 100) / 100.0 }
        if (rounded == position) return
        position = rounded
        scope.launch { reconsider() }
    }

    fun setPreview(context: Context, value: Boolean) {
        init(context)
        prefs()?.edit()?.putBoolean(KEY_PREVIEW, value)?.apply()
        shared.update { it.copy(preview = value) }
        if (!shared.value.featureOn) queue.cancelAll()
        scope.launch { reconsider() }
    }

    /**
     * The box "Automatisch nachladen" of the step "Deine Region", applied when the user goes on:
     * [on] switches on "Automatisch laden" (the pack of the region where the phone is starts at
     * once where it is known, else as soon as it is), off switches it off.
     */
    fun chooseAutomatic(on: Boolean = true) {
        if (shared.value.settings.autoDownload != on) setSettings(shared.value.settings.copy(autoDownload = on))
    }

    fun setSettings(settings: PackSettings) {
        prefs()?.edit()?.putBoolean(KEY_AUTO, settings.autoDownload)?.apply()
        shared.update { it.copy(settings = settings) }
        scope.launch { reconsider() }
    }

    /** The card "Hier" of [id] was closed ("Nicht jetzt", "OK"): it does not come again; the page "Regionen" has everything. */
    fun hereSeen(id: String) {
        val seen = shared.value.hereSeen + id
        prefs()?.edit()?.putStringSet(KEY_HERE_SEEN, seen)?.apply()
        shared.update { it.copy(hereSeen = seen) }
    }

    /**
     * Debug builds only (the UI walkthrough, see docs/ui-walkthrough.md): stands in [country]
     * (ISO code, "LU") as if the phone were there, with its card not seen yet; null ends it.
     */
    fun debugHere(country: String?) {
        if (!BuildConfig.DEBUG) return
        debugCountry = country?.uppercase()
        scope.launch { reconsider() }
    }

    /** Asks the host for the manifest now (the page "Regionen" was opened or pulled). */
    fun refreshManifest() {
        scope.launch {
            fetchManifest()
            reconsider()
        }
    }

    /**
     * Puts the pack of [id] into the download manager (also: update it, try it again), over any
     * network. Where the rules do not allow it now (off screen, no network) it waits there and says why.
     */
    fun download(id: String) {
        val now = shared.value
        val pack = now.manifest?.region(id) ?: return
        if (!now.featureOn || !now.hostSet) return
        markAuto(id, false)
        queue.enqueue(id, pack.downloadBytes)
        kick()
    }

    /** Holds the download of [id] until [resume]. */
    fun pause(id: String) {
        queue.pause(id)
        kick()
    }

    /** A held, waiting or failed download goes on. */
    fun resume(id: String) {
        markAuto(id, false)
        queue.resume(id)
        kick()
    }

    /** Drops the download of [id] with what was loaded of it. */
    fun cancel(id: String) {
        if (!queue.cancel(id)) return
        scope.launch {
            // A download that is running stops at its next block; then its part files go.
            var waited = 0
            while (queue.job(id) != null && waited++ < 50) delay(100)
            if (queue.job(id) == null) store?.discardPending(id)
        }
    }

    /** Loads every newer pack of the regions on the phone. */
    fun updateAll() {
        shared.value.rows.filter { it.pack == RegionPackState.UpdateAvailable }.forEach { download(it.id) }
    }

    /** Removes the pack of [id] from the phone. What is in memory stays until the app is closed. */
    fun delete(id: String) {
        queue.cancel(id)
        scope.launch {
            store?.delete(id)
            OsmStations.regionsChanged()
            shared.update { it.copy(installed = store?.installed().orEmpty()) }
            reconsider()
        }
    }

    /** Removes every downloaded pack and everything half loaded (Berlin's too where it is one). Bundled packs stay: they are the app. */
    fun deleteAll() {
        queue.cancelAll()
        scope.launch {
            var waited = 0
            while (queue.jobs.isNotEmpty() && waited++ < 50) delay(100)
            val packs = store ?: return@launch
            packs.installed().forEach { packs.delete(it.id) }
            packs.clearPending()
            OsmStations.regionsChanged()
            shared.update { it.copy(installed = packs.installed()) }
            reconsider()
        }
    }

    private fun prefs() = app?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun network(): PackNetwork {
        val manager = app?.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return PackNetwork.None
        val capabilities = manager.getNetworkCapabilities(manager.activeNetwork ?: return PackNetwork.None) ?: return PackNetwork.None
        return if (capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) PackNetwork.Connected else PackNetwork.None
    }

    // After anything changed: the note of the rating sheet, the manifest when due, "here", a download by itself.
    private suspend fun reconsider() {
        val points = lastPoints
        val before = shared.value
        val walkCovers = bundledWalkCovers + before.installed.filter { "transfer-walks-${it.id}.json" in it.files }.map { it.cover }
        shared.update { it.copy(ruleOfThumb = ratedByRuleOfThumb(points, ::inBuiltInWalks, walkCovers)) }
        if (!before.featureOn) {
            shared.update { it.copy(hereId = null) }
            return
        }
        val visible = AppVisibility.visible.value
        // rv83: "Automatisch" loads while the app is open and while a trip runs (the battery rule allows both).
        val allowed = allowedNow()
        val net = network()
        if (before.hostSet) {
            val fetchedAt = prefs()?.getLong(KEY_MANIFEST_AT, 0L) ?: 0L
            val asking = System.currentTimeMillis()
            // Every place the app looks at comes by here: a host that fails is left alone for a while.
            if (manifestDue(visible, net, fetchedAt, asking) && asking - manifestAskedAt >= MANIFEST_RETRY_MILLIS) {
                manifestAskedAt = asking
                fetchManifest()
            }
        }
        val now = shared.value
        val manifest = now.manifest
        // Where "here" is: by the packs on the phone first, then those in the app, then those of the host.
        val covers = now.installed.map { it.id to it.cover } + bundledCoverById.toList() + manifest?.regions.orEmpty().map { it.id to it.cover }
        val stoodIn = debugCountry?.let { code -> now.rows.firstOrNull { it.country == code } }
        // A position no pack covers (no manifest yet, the host away): its country, from the time zones the app knows.
        val own = position
        val fallback = if (own == null || inBerlin(own.first, own.second)) {
            null
        } else {
            // rv89: the outlines of the coverage map name the country (and state) first; the time zones after.
            val place = app?.let { mapPlaceAt(CoverageMapAsset.load(it), own.first, own.second) }
            regionOfPlace(
                place?.second,
                place?.first,
                listOf(StopZones.zoneAt(own.first, own.second)?.id?.let(::zoneCountry), zoneCountry(java.util.TimeZone.getDefault().id)),
                now.rows,
                // rv105world: between the covers of a country of several packs, its nearest region.
                nearestInCountry = { code -> nearestRegionOfCountry(code, now.rows, ::distanceKm) },
            )
        }
        val here = regionHere(position, points, ::inBerlin, covers, fallback, searchedPoints, builtInId = if (now.berlinBuiltIn) BERLIN else null)
        shared.update {
            when {
                stoodIn != null -> it.copy(hereId = stoodIn.id, hereByPosition = true, hereSeen = it.hereSeen - stoodIn.id)
                else -> it.copy(hereId = here?.id, hereByPosition = here?.byPosition == true, hereSearched = here?.searched == true)
            }
        }
        if (manifest == null || !now.hostSet) return
        // "Automatisch laden": the packs of the region where the phone is and of the places of the
        // last journey search or departure board, over any network, without asking (packAutoPlaces).
        val bundledIds = now.bundled.map { it.id }.toSet()
        val installedIds = now.installed.map { it.id }.toSet()
        val places = packAutoPlaces(position, searchedPoints)
        val wanted = places.flatMap { manifest.regionsAt(it.first, it.second) }.distinctBy { it.id }
        // No storm of downloads from quick searches: what it queued for a place left behind and not started yet goes.
        val wantedIds = if (now.settings.autoDownload) wanted.map { it.id }.toSet() else emptySet()
        synchronized(autoIds) { packAutoStale(queue.jobs, autoIds.toSet(), wantedIds).forEach { queue.cancel(it) } }
        for (pack in wanted) {
            val auto = packAutoDownload(
                installed = pack.id in installedIds,
                bundled = pack.id in bundledIds || (pack.id == BERLIN && now.berlinBuiltIn),
                busy = now.job(pack.id) != null,
                foreground = allowed,
                network = net,
                settings = now.settings,
            )
            if (auto) {
                // Marked and queued as one step (onChange prunes the marks under the same lock).
                synchronized(autoIds) {
                    markAuto(pack.id, true)
                    queue.enqueue(pack.id, pack.downloadBytes)
                }
                kick()
            }
        }
    }

    // The country of a time zone ("Europe/Luxembourg" -> "LU"); null where it has none ("UTC").
    private fun zoneCountry(zone: String): String? = try {
        android.icu.util.TimeZone.getRegion(zone).takeIf { it.length == 2 }
    } catch (e: IllegalArgumentException) {
        null
    }

    private suspend fun fetchManifest() {
        val application = app ?: return
        val base = baseUrl
        if (!base.startsWith("https://")) return
        shared.update { it.copy(manifestLoading = true) }
        val text = try {
            val connection = open(base + MANIFEST_NAME, 0)
            try {
                if (connection.responseCode != 200) throw IOException("HTTP ${connection.responseCode}")
                connection.inputStream.use { input ->
                    val bytes = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        bytes.write(buffer, 0, read)
                        if (bytes.size() > MANIFEST_MAX_BYTES) throw IOException("manifest too large")
                    }
                    String(bytes.toByteArray(), Charsets.UTF_8)
                }
            } finally {
                connection.disconnect()
            }
        } catch (e: Exception) {
            DiagLog.w(LOG_TAG, e) { "manifest not reachable" }
            shared.update { it.copy(manifestLoading = false, manifestProblem = ManifestProblem.NotReachable) }
            return
        }
        when (val result = parseRegionManifest(text)) {
            is RegionManifestResult.Ok -> {
                try {
                    val dir = File(application.filesDir, DIR).also { it.mkdirs() }
                    File(dir, MANIFEST_CACHE).writeText(text)
                } catch (e: IOException) {
                    DiagLog.w(LOG_TAG, e) { "manifest not kept" }
                }
                prefs()?.edit()?.putLong(KEY_MANIFEST_AT, System.currentTimeMillis())?.apply()
                shared.update { it.copy(manifest = result.manifest, manifestProblem = null, manifestLoading = false) }
                DiagLog.i(LOG_TAG) { "manifest of ${result.manifest.generated}: ${result.manifest.regions.size} regions" }
            }
            is RegionManifestResult.TooNew ->
                shared.update { it.copy(manifestLoading = false, manifestProblem = ManifestProblem.TooNew) }
            is RegionManifestResult.Invalid -> {
                DiagLog.w(LOG_TAG) { "manifest not usable: ${result.reason}" }
                shared.update { it.copy(manifestLoading = false, manifestProblem = ManifestProblem.Invalid) }
            }
        }
    }

    private fun open(url: String, offset: Long): HttpURLConnection {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = TIMEOUT_MILLIS
        connection.readTimeout = TIMEOUT_MILLIS
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("User-Agent", AppUserAgent.value)
        // The files are packed already: no second packing on the way, so the bytes are the manifest's.
        connection.setRequestProperty("Accept-Encoding", "identity")
        if (offset > 0) connection.setRequestProperty("Range", "bytes=$offset-")
        return connection
    }

    private val fetcher = RegionPackFetcher { url, offset ->
        if (!url.startsWith("https://")) throw IOException("not https")
        val connection = open(url, offset)
        when (val code = connection.responseCode) {
            HttpURLConnection.HTTP_OK -> RegionPackResponse(partial = false, stream = connection.countedInput(NetKind.Region))
            HttpURLConnection.HTTP_PARTIAL -> RegionPackResponse(partial = true, stream = connection.countedInput(NetKind.Region))
            else -> {
                connection.disconnect()
                throw IOException("HTTP $code")
            }
        }
    }
}
