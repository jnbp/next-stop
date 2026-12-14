package io.github.jnbp.nextstop.data

/*
 * The step "Deine Region" of the setup (docs/regions.md, "The setup"): which regions it offers,
 * which one it suggests, and what "Laden" starts. The page itself is ui/SetupRegionPage.kt; the
 * loading is the download manager's (RegionPacks, RegionPackQueue), as on the page "Regionen".
 * No Android: tested on the JVM (RegionSetupTest).
 */

/** The regions the setup offers to pick: those with a pack to load or on the phone, not the countries without one nor the packs in the app. */
fun setupPickable(rows: List<RegionRow>): List<RegionRow> = rows.filter {
    it.pack == RegionPackState.Available || it.pack == RegionPackState.UpdateAvailable || it.pack == RegionPackState.Installed
}

/** What "Laden" starts: the regions in that order and the bytes to download. */
data class SetupDownload(val ids: List<String>, val bytes: Long)

/**
 * What "Laden" starts for the regions [picked]: those whose pack can be loaded ([canLoad]) and
 * is not on the phone as it is nor in the download manager already ([busy]), in the order of
 * [rows], with the bytes to download.
 */
fun setupDownload(picked: Set<String>, rows: List<RegionRow>, canLoad: (String) -> Boolean, busy: (String) -> Boolean): SetupDownload {
    val start = rows.filter { row ->
        row.id in picked && (row.pack == RegionPackState.Available || row.pack == RegionPackState.UpdateAvailable) &&
            canLoad(row.id) && !busy(row.id)
    }
    return SetupDownload(start.map { it.id }, start.sumOf { it.bytes })
}

/** rv97: the box of the row "Alle Regionen" at the top of a country's sheet. */
enum class AllBox { Off, Some, On }

/**
 * rv97: the row "Alle Regionen" of a country's sheet: its box ([box]: none, some or all of the
 * regions ticked), what a tap loads ([load], with its [bytes]) or cancels ([cancel]). Nothing
 * to do where both are empty (every region is on the phone already).
 */
data class AllRegions(val box: AllBox, val load: List<String>, val cancel: List<String>, val bytes: Long) {
    val enabled: Boolean get() = load.isNotEmpty() || cancel.isNotEmpty()
}

/**
 * rv97: the row "Alle Regionen" for the regions of a country ([rows]). A region is ticked as in
 * its own row: its pack is on the phone (an update too) or in the download manager ([busy], not
 * failed). Regions that are neither and cannot be loaded ([canLoad]) do not count, so "all" can
 * be reached. A tap on a box not ticked through loads the regions still missing, in the order of
 * [rows]; a tap on a box ticked through clears it: the downloads running are cancelled, while
 * what is on the phone stays (removing a pack is asked in its own row).
 */
fun allRegions(rows: List<RegionRow>, canLoad: (String) -> Boolean, busy: (String) -> Boolean): AllRegions {
    val onPhone = { row: RegionRow -> row.pack == RegionPackState.Installed || row.pack == RegionPackState.UpdateAvailable }
    val ticked = rows.filter { onPhone(it) || busy(it.id) }
    val missing = rows.filter { !onPhone(it) && !busy(it.id) && it.pack == RegionPackState.Available && canLoad(it.id) }
    val box = when {
        ticked.isEmpty() -> AllBox.Off
        missing.isEmpty() -> AllBox.On
        else -> AllBox.Some
    }
    return if (box == AllBox.On) {
        AllRegions(box, emptyList(), ticked.filter { !onPhone(it) }.map { it.id }, 0)
    } else {
        AllRegions(box, missing.map { it.id }, emptyList(), missing.sumOf { it.bytes })
    }
}

/** A kind of thing a station pack holds, as the card "Automatisch" names it ("Darin: ..."). */
enum class PackPart { Platforms, Entrances, Lifts, Walks }

/** What the card "Automatisch" says a pack holds; [asMapped]: the kinds it may hold, not counted ("soweit erfasst"). */
data class PackParts(val parts: List<PackPart>, val asMapped: Boolean)

/**
 * What the pack of the region where the phone is holds ([contents]: its files; null where no
 * region is known), for the line "Darin: ..." of the card "Automatisch". Where the build tool
 * counted the station file ([counts]) only what is there; else the kinds of a station file,
 * said as "where mapped". Measured change walks only where the pack has their file.
 */
fun packParts(contents: PackContents?, counts: StationCounts?): PackParts {
    if (contents == null) return PackParts(PackPart.entries.toList(), asMapped = true)
    val parts = ArrayList<PackPart>()
    var asMapped = false
    if (contents.stations) {
        if (counts == null) {
            parts += listOf(PackPart.Platforms, PackPart.Entrances, PackPart.Lifts)
            asMapped = true
        } else {
            if (counts.platforms > 0) parts += PackPart.Platforms
            if (counts.entrances > 0) parts += PackPart.Entrances
            if (counts.lifts > 0) parts += PackPart.Lifts
        }
    }
    if (contents.walks) parts += PackPart.Walks
    return PackParts(parts, asMapped && parts.isNotEmpty())
}

/** What the app does at its start about the step "Deine Region" for those who finished the setup before it existed. */
enum class RegionUpgrade {
    /** The step as a screen of its own, once. */
    Show,

    /** Nothing to show (a region is on the phone already): only marked as seen, so it never comes. */
    Settle,

    /** Nothing at all. */
    None,
}

/**
 * Whether a user who finished the setup ([setupDone]) in a version where Berlin and the German
 * states were built in gets the step "Deine Region" once on its own: only where this build
 * names a pack server ([packServer]), the step was not seen yet ([regionStepSeen]: closed once,
 * or part of the setup they went through) and no region is on the phone ([regionOnPhone]); with
 * a region there it is only marked as seen. A build without a server marks nothing, so one with
 * a server still asks. A new install has the step in its setup and never gets it twice.
 */
fun regionUpgrade(setupDone: Boolean, regionStepSeen: Boolean, packServer: Boolean, regionOnPhone: Boolean): RegionUpgrade = when {
    !setupDone || regionStepSeen || !packServer -> RegionUpgrade.None
    regionOnPhone -> RegionUpgrade.Settle
    else -> RegionUpgrade.Show
}

/** What going on from the step "Deine Region" of the setup does with its box "Automatisch nachladen". */
enum class RegionStepLeave {
    /** The box is ticked (as it comes): "Automatisch laden" is switched on. */
    Automatic,

    /** The box was unticked: "Automatisch laden" stays (or is switched) off; what was tapped in the grid loads already. */
    Manual,

    /** Nothing to apply: the page never came. */
    Nothing,
}

/**
 * What the setup's own "Weiter" (or a swipe on) applies when it leaves the step "Deine Region"
 * (docs/regions.md, "The setup"): the box [automatic] switches "Automatisch laden" on or off.
 * Nothing where the page was never on screen ([seen]: no choice was shown). "Überspringen"
 * applies nothing either (it does not call this).
 */
fun regionStepLeave(seen: Boolean, automatic: Boolean): RegionStepLeave = when {
    !seen -> RegionStepLeave.Nothing
    automatic -> RegionStepLeave.Automatic
    else -> RegionStepLeave.Manual
}

/** How the region where the phone is stands, as the status row of the step says it. */
enum class SetupHereState {
    /** Its pack is on the phone (or in the app): a full ring with a tick, "geladen". */
    Loaded,

    /** Its pack is in the download manager: the ring fills, "wird geladen". */
    Loading,

    /** Its pack can be loaded and is not here: an arrow, "noch nicht geladen". */
    NotLoaded,

    /** A place no pack covers (only the country is known): nothing to load there. */
    NoPack,

    /** Where the phone is, is not known: "Die App lädt deine Region, sobald sie weiß, wo du bist." */
    Unknown,
}

/** The status row: the state, the region ([id]), its size ([bytes]: on the phone or to load) and how far its download is ([fraction], 0 to 1). */
data class SetupHere(val state: SetupHereState, val id: String?, val bytes: Long, val fraction: Float)

/**
 * The status row of the step "Deine Region" for the region where the phone is ([here] with
 * [byPosition]; a place only looked at is never "Du bist in"), with its download ([job]). A
 * download that failed counts as not loaded; an update counts as loaded (the old pack is there).
 */
fun setupHere(here: RegionRow?, byPosition: Boolean, job: PackJob?): SetupHere {
    val row = here?.takeIf { byPosition } ?: return SetupHere(SetupHereState.Unknown, null, 0, 0f)
    return when {
        row.pack == RegionPackState.Installed || row.pack == RegionPackState.UpdateAvailable ||
            row.pack == RegionPackState.BuiltIn || row.pack == RegionPackState.Bundled ->
            SetupHere(SetupHereState.Loaded, row.id, if (row.fullBytes > 0) row.fullBytes else row.bytes, 1f)
        job != null && job.state != PackJobState.Failed -> {
            val total = if (job.total > 0) job.total else row.bytes
            SetupHere(SetupHereState.Loading, row.id, total, if (total > 0) (job.loaded.toFloat() / total).coerceIn(0f, 1f) else 0f)
        }
        row.pack == RegionPackState.Available -> SetupHere(SetupHereState.NotLoaded, row.id, row.bytes, 0f)
        else -> SetupHere(SetupHereState.NoPack, row.id, 0, 0f)
    }
}

/** What a region lacks, said after its verdict ("Nur Fahrplan, keine Echtzeit"). */
enum class RegionGap {
    /** No live times there. */
    NoRealtime,

    /** Live times only for a part of it. */
    SomeRealtime,

    /** Live times throughout; the ways in the stations come with its pack ("nach dem Laden"). */
    AfterLoading,

    /** Live times throughout; no pack to be had for it. */
    NoStationData,

    /** Its pack is here but has no measured change walks. */
    NoWalks,
}

/**
 * What [row] lacks for "Sehr gut", the most telling first: live times (which no download can
 * bring), then the ways in its stations: to load ([canLoad] and a pack to load), not to be had,
 * or a pack without measured walks. Null where nothing is missing, or where the verdict is
 * "Unbekannt" (the word says it all).
 */
fun regionGap(row: RegionRow, canLoad: Boolean): RegionGap? {
    val quality = row.quality
    if (quality.verdict == RegionVerdict.Unknown) return null
    return when {
        quality.realtime == Support.No -> RegionGap.NoRealtime
        quality.realtime == Support.Partly -> RegionGap.SomeRealtime
        quality.stationPaths == Support.Yes -> null
        quality.stationPaths == Support.Partly -> RegionGap.NoWalks
        canLoad && (row.pack == RegionPackState.Available || row.pack == RegionPackState.UpdateAvailable) -> RegionGap.AfterLoading
        else -> RegionGap.NoStationData
    }
}

/** The tile "Echtzeit" of the status card: the sources by name, or only how much of it has live times. */
sealed class RealtimeTile {
    /** [names] of the sources with live times; [more]: there are others ("u. a."). */
    data class Names(val names: List<String>, val more: Boolean) : RealtimeTile()

    object All : RealtimeTile()

    object Some : RealtimeTile()

    object None : RealtimeTile()

    object Unknown : RealtimeTile()
}

private const val REALTIME_NAMES = 3

/**
 * The tile "Echtzeit" of a region: the app's own sources by name where they answer there
 * ([ownSource], [ownNames] as switched on now); else the operators with live times that the feed
 * list of Transitous names for its country ([coverage]), at most three, but only where the
 * region is the whole country ([wholeCountry]): the operators of a country may all lie in another
 * of its regions. Otherwise, and where the list names data sets rather than operators, only how
 * much has live times.
 */
fun realtimeTile(ownSource: Boolean, ownNames: List<String>, coverage: CountryCoverage?, wholeCountry: Boolean): RealtimeTile {
    if (ownSource) return if (ownNames.isEmpty()) RealtimeTile.All else RealtimeTile.Names(ownNames, more = false)
    val level = coverage?.realtime ?: return RealtimeTile.Unknown
    if (level == Support.No) return RealtimeTile.None
    val live = coverage.operators.filter { it.realtime }
    if (wholeCountry && !coverage.datasetsOnly && live.isNotEmpty()) {
        val more = live.size > REALTIME_NAMES || (live.size == coverage.operators.size && coverage.operatorsMore > 0)
        return RealtimeTile.Names(live.take(REALTIME_NAMES).map { it.name }, more)
    }
    return if (level == Support.Yes) RealtimeTile.All else RealtimeTile.Some
}

/** A country tile of "Selbst auswählen": how many regions it has, how many are loaded, whether one is loading. */
data class CountryTile(val regions: Int, val loaded: Int, val loading: Boolean)

/** The tile of [country]; [busy]: a region in the download manager. A region in the app counts as loaded. */
fun countryTile(country: RegionCountry, busy: (String) -> Boolean): CountryTile = CountryTile(
    regions = country.regions.size,
    loaded = country.regions.count {
        it.pack == RegionPackState.Installed || it.pack == RegionPackState.UpdateAvailable || it.pack == RegionPackState.BuiltIn || it.pack == RegionPackState.Bundled
    },
    loading = country.regions.any { busy(it.id) },
)

/**
 * How far a place is from a region, in km: from the middle of the nearest cell of its [cover]
 * (cells of [cell] degrees, regionCoverCell), 0 where the cover holds the place; null for an
 * empty cover. Flat-earth distance, which is enough to sort.
 */
fun regionDistanceKm(cover: Set<Long>, latitude: Double, longitude: Double, cell: Double = REGION_COVER_CELL): Double? {
    if (cover.isEmpty()) return null
    if (coverHolds(cover, latitude, longitude, cell)) return 0.0
    val across = Math.cos(Math.toRadians(latitude))
    var best = Double.MAX_VALUE
    for (key in cover) {
        val row = key shr 32
        val column = (key and 0xFFFFFFFFL).toInt().toLong()
        val dy = (row + 0.5) * cell - latitude
        val dx = ((column + 0.5) * cell - longitude) * across
        val d = dx * dx + dy * dy
        if (d < best) best = d
    }
    return Math.sqrt(best) * 111.2
}

/**
 * The regions of a country as the sheet lists them ("NACH NÄHE"): the one where the phone is
 * ([hereId]) first, then by [distance] (km; null: not known), those without one last in the order
 * given. Without a position nothing is measured and the order stays.
 */
fun regionsByNearness(rows: List<RegionRow>, hereId: String?, distance: (String) -> Double?): List<RegionRow> {
    // rv105world: each distance once (it walks the cells of a cover), not once per comparison.
    val km = rows.map { distance(it.id) ?: Double.MAX_VALUE }
    return rows.indices.sortedWith(
        compareBy<Int> { if (rows[it].id == hereId) 0 else 1 }
            .thenBy { km[it] }
            .thenBy { it },
    ).map { rows[it] }
}

/**
 * The country tiles of "Selbst auswählen": the country where the phone is ([own], ISO code)
 * first, then by the distance of their nearest region, those without one last in the order given.
 */
fun countriesByNearness(countries: List<RegionCountry>, own: String?, distance: (String) -> Double?): List<RegionCountry> {
    val top = own?.uppercase()
    // rv105world: each country's distance once: with the regions of the whole world (the United
    // States alone are 51) a distance per comparison walked millions of cells on the main thread.
    val km = countries.map { country -> country.regions.mapNotNull { distance(it.id) }.minOrNull() ?: Double.MAX_VALUE }
    return countries.indices.sortedWith(
        compareBy<Int> { if (!top.isNullOrEmpty() && countries[it].code == top) 0 else 1 }
            .thenBy { km[it] }
            .thenBy { it },
    ).map { countries[it] }
}

/** What the data of a region brings, as the detected-region card lists it after its level word. */
enum class ExpectPart { Realtime, SomeRealtime, Platforms, Walks }

/** The level of a region once its pack is there ([verdict]) and the parts that make it ([parts], most telling first). */
data class RegionExpect(val verdict: RegionVerdict, val parts: List<ExpectPart>)

/**
 * What the user may expect of [row] once its station data is there (rv83, the card "Erkannt"
 * of the step "Deine Region" and of the page "Regionen & Daten"): its level and, in plain
 * words, what it has: "Sehr gut: Echtzeit, Gleise, Umstiegswege", or only "Nur Fahrplan".
 * [after]: the parts of its pack to load (the host's list) where it is not on the phone yet;
 * what is on the phone counts too. A level without live times names nothing more: the word
 * says it ("Nur Fahrplan", "Unbekannt").
 */
fun regionExpect(row: RegionRow, after: PackContents?): RegionExpect {
    val loadable = after?.let {
        when {
            it.walks -> Support.Yes
            it.stations -> Support.Partly
            else -> Support.No
        }
    } ?: Support.No
    val paths = listOf(row.quality.stationPaths, loadable).minBy { it.ordinal }
    val quality = row.quality.copy(stationPaths = paths)
    val verdict = regionVerdict(quality)
    if (verdict == RegionVerdict.TimetableOnly || verdict == RegionVerdict.Unknown) return RegionExpect(verdict, emptyList())
    val parts = ArrayList<ExpectPart>()
    parts += if (quality.realtime == Support.Yes) ExpectPart.Realtime else ExpectPart.SomeRealtime
    if (paths != Support.No) parts += ExpectPart.Platforms
    if (paths == Support.Yes) parts += ExpectPart.Walks
    return RegionExpect(verdict, parts)
}

/** The line of the card: "Berlin · Sehr gut: Echtzeit, Gleise, Umstiegswege" from the words in the app's language. */
fun expectLine(name: String, verdict: String, parts: List<String>): String =
    if (parts.isEmpty()) "$name · $verdict" else "$name · $verdict: " + parts.joinToString(", ")

/**
 * Whether the step "Deine Region" loads the region it detected now (rv83): with "Automatisch"
 * ticked, while the page is on screen ([active]), a region found by position whose pack is not
 * there and can be loaded ([canLoad]), once per region in a visit ([started]): a download the
 * user cancelled is not started again by the page.
 */
fun setupLoadsHere(here: SetupHere, auto: Boolean, active: Boolean, canLoad: Boolean, started: Set<String>): Boolean =
    auto && active && canLoad && here.state == SetupHereState.NotLoaded && here.id != null && here.id !in started

/**
 * What "Später" (or Back) on the screen after an update stops (rv83 review): that screen's box
 * comes ticked and its region starts loading at once, but "Später" applies nothing, so the
 * downloads the page started by itself ([started]) that are still in the download manager
 * ([jobs]) are cancelled. A pack already on the phone stays; so does what is not the page's.
 */
fun laterCancels(started: Set<String>, jobs: List<PackJob>): List<String> =
    jobs.map { it.id }.filter { it in started }.distinct()

/** The one quiet line of the start page about the station data (rv83); none in most cases. */
sealed class StartHint {
    object None : StartHint()

    /** A region is loading (by itself or by the user): its [id] and how far, 0 to 1. */
    data class Loading(val id: String, val fraction: Float) : StartHint()

    /** The user stands in region [id], whose data is not on the phone, and "Automatisch" is off. */
    data class NoData(val id: String) : StartHint()
}

/**
 * The line of the start page: while a download runs (the first in the download manager that has
 * not failed), how far it is; else, where the phone stands ([byPosition]) in a region whose
 * pack can be loaded and is not there, with "Automatisch" off and the line not put away for that
 * region ([dismissed]), that the data is missing. Nothing otherwise: no map, no card.
 */
fun startHint(here: RegionRow?, byPosition: Boolean, jobs: List<PackJob>, auto: Boolean, canLoad: Boolean, dismissed: Boolean): StartHint {
    val job = jobs.firstOrNull { it.state == PackJobState.Downloading } ?: jobs.firstOrNull { it.state != PackJobState.Failed }
    if (job != null) return StartHint.Loading(job.id, if (job.total > 0) (job.loaded.toFloat() / job.total).coerceIn(0f, 1f) else 0f)
    if (here == null || !byPosition || auto || dismissed || !canLoad) return StartHint.None
    return if (here.pack == RegionPackState.Available) StartHint.NoData(here.id) else StartHint.None
}

/** rv89: how far a region with station data may be to be offered from a country without any. */
const val NEAREST_PACK_MAX_KM = 400.0

/**
 * rv89: where the phone stands in a region without station data to load (Switzerland: "Du bist in
 * der Schweiz", no pack), the nearest regions that have some ([distanceKm] from the phone, null
 * where not known), nearest first, at most [max], none further than [withinKm]. [hereId] is the
 * region itself.
 */
fun nearestPacks(
    rows: List<RegionRow>,
    hereId: String,
    distanceKm: (String) -> Double?,
    max: Int = 2,
    withinKm: Double = NEAREST_PACK_MAX_KM,
): List<Pair<RegionRow, Double>> =
    rows.asSequence()
        .filter { it.id != hereId && it.pack != RegionPackState.None }
        .mapNotNull { row -> distanceKm(row.id)?.takeIf { it <= withinKm }?.let { row to it } }
        .sortedBy { it.second }
        .take(max)
        .toList()

/** rv89: what the card says a region without station data means for the user. */
enum class NoPackNote { None, TimetableHere, OutsideArea }

/**
 * rv89: in a region without station data, what the card adds: outside the area the app answers
 * in ([inArea] false: the phone outside Europe, inWideArea) that it shows no stops or journeys
 * there yet, whatever the timetable data of the country (the emulator in California); else,
 * where the data has a level, that journeys and departures work with the timetable data and the
 * station details are missing; nothing where the level is unknown.
 */
fun noPackNote(inArea: Boolean, verdict: RegionVerdict): NoPackNote = when {
    !inArea -> NoPackNote.OutsideArea
    verdict == RegionVerdict.Unknown -> NoPackNote.None
    else -> NoPackNote.TimetableHere
}
