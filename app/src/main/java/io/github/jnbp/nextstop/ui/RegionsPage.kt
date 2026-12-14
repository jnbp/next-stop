package io.github.jnbp.nextstop.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.AppLanguage
import io.github.jnbp.nextstop.data.AppPrefs
import io.github.jnbp.nextstop.data.Backend
import io.github.jnbp.nextstop.data.DataSource
import io.github.jnbp.nextstop.data.OperatorsView
import io.github.jnbp.nextstop.data.PackJob
import io.github.jnbp.nextstop.data.RegionCountry
import io.github.jnbp.nextstop.data.RegionOperator
import io.github.jnbp.nextstop.data.RegionPackState
import io.github.jnbp.nextstop.data.RegionRow
import io.github.jnbp.nextstop.data.RegionVerdict
import io.github.jnbp.nextstop.data.Support
import io.github.jnbp.nextstop.data.operatorsView
import io.github.jnbp.nextstop.data.packTotals
import io.github.jnbp.nextstop.data.countriesMatching
import io.github.jnbp.nextstop.data.regionCountries
import io.github.jnbp.nextstop.ui.theme.AppColors
import kotlinx.coroutines.delay
import java.text.Collator
import java.util.Locale

/*
 * The page "Regionen & Daten" (docs/regions.md), a sheet over whatever page is open. Since rv83
 * (the owner, 9 December 2026) laid out like the step "Deine Region" of the setup:
 *
 *  - the region detected now with its level in plain words and its state (RegionDetected.kt);
 *  - the coverage map: the level of every country and state, what is loaded, where the phone is
 *    (CoverageMapView.kt);
 *  - the switch "Automatisch laden";
 *  - the downloaded regions, one line each with size and date, "Aktualisieren" and "Löschen";
 *    "Alles löschen" as a quiet link at the end;
 *  - the countries, the user's first and then by name: each folds out to its regions (the
 *    states of Germany, the voivodeships of Poland; a country that is one pack has no level
 *    below it) with their marks and their packs, and to its operators and data sources as the
 *    feed list of Transitous names them. For Germany the sources the app itself asks in Berlin
 *    and Brandenburg are named first, with a link to Settings > Advanced > Datenquellen.
 *
 * It is opened from its own entry on the settings page ([RegionsEntryRow]), from the line on the
 * start page (RegionHereCard.kt) and from the note "Daten: ..." ([RegionsPage.open]).
 */
object RegionsPage {
    /** True while the page is asked for; [RegionsPageHost] shows it. */
    var open by mutableStateOf(false)

    /** Opens the settings from the start page, while that is on screen (set by RegionHereCard). */
    var openSettings: (() -> Unit)? = null

    /** The jump of the search of the settings while their entry "Regionen & Daten" is on screen, for the rows of the page (see RegionsEntryRow). */
    internal var jump: SettingsJump? = null

    /** True while the settings are on screen (set by [RegionsSettingsLink]). */
    var settingsShown by mutableStateOf(false)

    /** Asked by the link "Datenquellen unter Erweitert": the settings open their page "Advanced" once. */
    var advancedAsked by mutableStateOf(false)

    /** True where the link to the data sources leads somewhere now: the settings are open or can be opened. */
    val canShowSources: Boolean get() = settingsShown || openSettings != null

    /** The link of the page: closes it and shows Settings > Advanced, whose first group is "Datenquellen". */
    fun showSources() {
        if (!canShowSources) return
        open = false
        advancedAsked = true
        if (!settingsShown) openSettings?.invoke()
    }
}

/** The page over the app, when it is asked for and the feature is on; in MainActivity. */
@Composable
fun RegionsPageHost() {
    val context = LocalContext.current
    LaunchedEffect(Unit) { RegionPacks.init(context) }
    val state by RegionPacks.state.collectAsState()
    if (RegionsPage.open && state.featureOn) RegionsSheet(onDismiss = { RegionsPage.open = false })
}

/** In the settings: tells the page that they are on screen, and opens "Advanced" ([onAdvanced]) when its link asked for it. */
@Composable
internal fun RegionsSettingsLink(onAdvanced: () -> Unit) {
    DisposableEffect(Unit) {
        RegionsPage.settingsShown = true
        onDispose { RegionsPage.settingsShown = false }
    }
    val asked = RegionsPage.advancedAsked
    LaunchedEffect(asked) {
        if (asked) {
            RegionsPage.advancedAsked = false
            onAdvanced()
        }
    }
}

// The index of the item "manager" (the switch "Automatisch laden", the downloaded regions) in the list of the sheet.
private const val REGIONS_MANAGER_ITEM = 3

/** The page as a sheet. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RegionsSheet(onDismiss: () -> Unit) {
    val state by RegionPacks.state.collectAsState()
    LaunchedEffect(Unit) { RegionPacks.refreshManifest() }
    val rows = state.rows
    val german = AppLanguage.code == "de"
    // The user's country first: where they are, else the country of the phone.
    val first = state.here?.country?.takeIf { it.isNotEmpty() } ?: Locale.getDefault().country
    val countries = remember(rows, state.coverage, german, first) {
        val collator = Collator.getInstance(if (german) Locale.GERMAN else Locale.ENGLISH).apply { strength = Collator.PRIMARY }
        regionCountries(rows, state.coverage, RegionPacks::countryDisplayName, german, first, collator)
    }
    // rv118map: the search of the countries; the list shows those it finds.
    var query by rememberSaveable { mutableStateOf("") }
    val shownCountries = remember(countries, query) { countriesMatching(countries, query) }
    // The countries and operator lists that are folded out, by the code of the country.
    var unfolded by rememberSaveable { mutableStateOf("") }
    fun isOpen(key: String) = unfolded.split(' ').contains(key)
    fun toggle(key: String) {
        val keys = unfolded.split(' ').filter { it.isNotEmpty() }
        unfolded = (if (key in keys) keys - key else keys + key).joinToString(" ")
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = AppColors.PlainGround,
        contentColor = AppColors.Ink,
    ) {
        // A sheet is a window of its own: the picture of the map does not line up behind it.
        CompositionLocalProvider(LocalBackdrop provides null, LocalFlatSettingsGroups provides true, LocalSettingsJump provides RegionsPage.jump) {
            val list = rememberLazyListState()
            // rv105world review: a hit of the search of the settings aims at "Automatisch laden" in the
            // manager: the lazy list composes it only in view, so the list goes there first (the jump
            // waits some 0.6 s for the row to show up).
            val aimed = RegionsPage.jump?.target
            LaunchedEffect(aimed) { if (aimed != null) list.scrollToItem(REGIONS_MANAGER_ITEM) }
            // rv105world: a lazy list: some 100 countries (and, unfolded, the 51 regions of the United
            // States) are composed only as they come into view, not all when the sheet opens.
            LazyColumn(
                state = list,
                modifier = Modifier
                    .fillMaxWidth()
                    // A sheet is a window of its own: its tags are told to UI tests here.
                    .uiTagsAsIds()
                    .testTag(UiTags.REGIONS_SHEET)
                    .padding(start = 16.dp, end = 16.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                item(key = "title") {
                    Column(modifier = Modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(text = stringResource(R.string.rv83_regions_entry), fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, modifier = Modifier.padding(start = 8.dp))
                        Text(text = stringResource(R.string.rv83_regions_intro), color = AppColors.Muted, fontSize = 13.sp, lineHeight = 17.sp, modifier = Modifier.padding(horizontal = 8.dp))
                        RegionsNote(state)
                    }
                }
                item(key = "here") {
                    // rv83: like the step of the setup: the region detected now with its level, the map, the switch.
                    Column(
                        modifier = Modifier.padding(bottom = 12.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(AppColors.Card).testTag(UiTags.REGIONS_HERE).padding(14.dp),
                    ) {
                        DetectedRegion(state, tag = UiTags.REGIONS_DETECTED, offerLoad = !state.settings.autoDownload)
                    }
                }
                item(key = "map") { CoverageMapCard(state = state, compact = false, modifier = Modifier.padding(bottom = 12.dp)) }
                item(key = "manager") {
                    val totals = remember(rows) { packTotals(rows) }
                    // Nothing to manage where nothing can be loaded and nothing is.
                    if (state.hostSet || totals.regions > 0 || state.jobs.isNotEmpty()) {
                        Column(modifier = Modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            SettingsGroup(label = stringResource(R.string.r53_regions_loading_group)) {
                                SwitchRow(
                                    shape = groupShape(0, 0),
                                    title = stringResource(R.string.r53_auto),
                                    text = stringResource(R.string.r53_auto_text),
                                    checked = state.settings.autoDownload,
                                    onChange = { RegionPacks.setSettings(state.settings.copy(autoDownload = it)) },
                                )
                            }
                            PackManager(state, rows)
                        }
                    }
                }
                item(key = "countries") {
                    // The head of the group of the countries (as SettingsGroup draws it); the countries follow as items of their own.
                    Column(modifier = Modifier.padding(bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SectionLabel(stringResource(R.string.r61_countries))
                        // rv104: what the marks mean, under the header, where the list is read (it stood
                        // after the last of all countries, out of sight while reading).
                        MarkLegend(Modifier.testTag(UiTags.REGIONS_LEGEND).padding(bottom = 2.dp))
                        // rv118map: the search, right above the list it searches (header and legend stay where they were).
                        RegionSearchField(value = query, onChange = { query = it })
                    }
                }
                if (shownCountries.isEmpty() && query.isNotBlank()) {
                    item(key = "nothing") { RegionSearchNothing(query, Modifier.padding(bottom = 12.dp)) }
                }
                itemsIndexed(shownCountries, key = { _, country -> "c-" + country.code.ifEmpty { country.regions.first().id } }) { index, country ->
                    val key = country.code.ifEmpty { country.regions.first().id }
                    CountryCard(
                        shape = groupShape(index, shownCountries.lastIndex),
                        country = country,
                        tagKey = key,
                        open = isOpen(key),
                        onToggle = { toggle(key) },
                        operatorsOpen = isOpen("$key+"),
                        onOperators = { toggle("$key+") },
                        state = state,
                        modifier = Modifier.padding(bottom = if (index == shownCountries.lastIndex) 12.dp else 3.dp),
                    )
                }
                item(key = "credit") {
                    val coverageDate = state.coverage.generated
                    Text(
                        text = stringResource(R.string.r53_regions_credit) + " " +
                            (if (coverageDate.isEmpty()) stringResource(R.string.r53_regions_coverage_none) else stringResource(R.string.r53_regions_coverage_from, shownDay(coverageDate))),
                        color = AppColors.Muted,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }
            }
        }
    }
}

// What stands in the way of loading, if anything. A build without a server is no fault of the user's: said plainly, without a warning colour.
@Composable
private fun RegionsNote(state: RegionPacks.State) {
    val calm = !state.hostSet
    val text = when {
        !state.hostSet -> R.string.r61_no_host
        state.manifestProblem == RegionPacks.ManifestProblem.TooNew -> R.string.r53_regions_too_new
        state.manifestProblem != null && state.manifest == null -> R.string.r53_regions_not_reachable
        else -> return
    }
    Text(
        text = stringResource(text),
        color = if (calm) AppColors.Muted else AppColors.AmberInk,
        fontSize = 13.sp,
        lineHeight = 17.sp,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (calm) AppColors.Chip else AppColors.AmberContainer).padding(horizontal = 14.dp, vertical = 10.dp),
    )
}

/**
 * rv83: the downloaded regions (and those loading), one line each: its name, size and date,
 * "Aktualisieren" where a newer pack is there, "Löschen"; a download with its bar and controls.
 * "Alles löschen" is a quiet link at the end, asked once more in a dialog.
 */
@Composable
private fun PackManager(state: RegionPacks.State, rows: List<RegionRow>) {
    val totals = remember(rows) { packTotals(rows) }
    val listed = rows.filter { it.pack == RegionPackState.Installed || it.pack == RegionPackState.UpdateAvailable || state.job(it.id) != null }
        .sortedBy { row -> state.jobs.indexOfFirst { it.id == row.id }.let { if (it < 0) Int.MAX_VALUE else it } }
    var askAll by remember { mutableStateOf(false) }
    var remove by remember { mutableStateOf<String?>(null) }
    SettingsGroup(label = stringResource(R.string.rv83_downloaded)) {
        Column(
            modifier = Modifier.fillMaxWidth().clip(groupShape(0, 0)).background(AppColors.Card).testTag(UiTags.REGIONS_MANAGER).padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = when (totals.regions) {
                    0 -> stringResource(R.string.r61_manager_none)
                    1 -> stringResource(R.string.r61_manager_one, packMb(totals.bytes))
                    else -> stringResource(R.string.r61_manager_many, totals.regions, packMb(totals.bytes))
                },
                color = AppColors.Muted,
                fontSize = 13.sp,
                modifier = Modifier.padding(bottom = 4.dp),
            )
            listed.forEachIndexed { index, row ->
                if (index > 0) Box(modifier = Modifier.fillMaxWidth().padding(end = 8.dp).height(1.dp).background(AppColors.Chip))
                val job = state.job(row.id)
                if (job != null) {
                    Column(modifier = Modifier.padding(end = 8.dp, top = 6.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(text = row.name(AppLanguage.code), color = AppColors.Ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        PackControls(row = row, job = job, canLoad = state.canLoad(row.id))
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth().testTag(UiTags.regionDownloaded(row.id)).defaultMinSize(minHeight = 52.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(vertical = 6.dp)) {
                            Text(text = row.name(AppLanguage.code), color = AppColors.Ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(text = packStatus(row, null).first, color = AppColors.Muted, fontSize = 12.sp, lineHeight = 16.sp)
                        }
                        if (row.pack == RegionPackState.UpdateAvailable && state.canLoad(row.id)) {
                            QuietLink(stringResource(R.string.r53_pack_update), AppColors.Blue) { RegionPacks.download(row.id) }
                        }
                        QuietLink(stringResource(R.string.r53_pack_delete), AppColors.Muted, Modifier.testTag(UiTags.regionDelete(row.id))) { remove = row.id }
                    }
                }
            }
            if (totals.regions > 0) {
                Row(modifier = Modifier.fillMaxWidth().padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (totals.updates > 1 && state.hostSet) QuietLink(stringResource(R.string.r61_update_all), AppColors.Blue) { RegionPacks.updateAll() }
                    Box(modifier = Modifier.weight(1f))
                    QuietLink(stringResource(R.string.r61_delete_all), AppColors.Muted, Modifier.testTag(UiTags.REGIONS_DELETE_ALL)) { askAll = true }
                }
            }
        }
    }
    if (askAll) {
        AlertDialog(
            onDismissRequest = { askAll = false },
            title = { Text(text = stringResource(R.string.rv83_delete_all_title)) },
            text = { Text(text = stringResource(R.string.r61_delete_all_ask)) },
            confirmButton = {
                TextButton(onClick = {
                    askAll = false
                    RegionPacks.deleteAll()
                }) { Text(text = stringResource(R.string.r61_delete_all)) }
            },
            dismissButton = { TextButton(onClick = { askAll = false }) { Text(text = stringResource(R.string.r53_pack_keep)) } },
        )
    }
    remove?.let { id ->
        RemoveDialog(name = RegionPacks.displayName(id), onRemove = {
            RegionPacks.delete(id)
            remove = null
        }, onKeep = { remove = null })
    }
}

/** A small action as a coloured word, not a button: a row of them stays calm. */
@Composable
private fun QuietLink(text: String, color: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Text(
        text = text,
        color = color,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .defaultMinSize(minHeight = 44.dp)
            .padding(horizontal = 8.dp, vertical = 13.dp),
    )
}

/** A small arrow that points down when folded and up when [open]. */
@Composable
internal fun FoldArrow(open: Boolean) {
    val turn by animateFloatAsState(targetValue = if (open) 180f else 0f, animationSpec = if (rememberAnimationsOn()) spring() else snap(), label = "fold")
    val color = AppColors.Muted
    Canvas(modifier = Modifier.size(14.dp).rotate(turn)) {
        val stroke = 2.dp.toPx()
        val middle = Offset(size.width / 2, size.height * 0.68f)
        drawLine(color, Offset(size.width * 0.14f, size.height * 0.34f), middle, stroke, StrokeCap.Round)
        drawLine(color, middle, Offset(size.width * 0.86f, size.height * 0.34f), stroke, StrokeCap.Round)
    }
}

// What is loaded of a country, in one line under its name.
@Composable
private fun countryLine(country: RegionCountry): String {
    val packs = when {
        country.totalBytes > 0 && country.installedBytes > 0 -> stringResource(R.string.r61_country_loaded, packMb(country.installedBytes), packMb(country.totalBytes))
        // rv135: the download, as the setup and the rows of its regions say it (not the size unpacked).
        country.totalBytes > 0 -> stringResource(R.string.r61_country_available, packMb(country.toLoadBytes.takeIf { it > 0 } ?: country.totalBytes))
        country.regions.all { it.pack == RegionPackState.BuiltIn } -> stringResource(R.string.r53_state_built_in)
        country.allInApp -> stringResource(R.string.r53_state_bundled)
        else -> stringResource(R.string.r53_state_none)
    }
    return if (country.single) packs else stringResource(R.string.r61_country_regions, country.regions.size) + " · " + packs
}

/** A country: its name, what is loaded of it and its verdict; folded out, its regions and its operators. */
@Composable
private fun CountryCard(
    shape: Shape,
    country: RegionCountry,
    tagKey: String,
    open: Boolean,
    onToggle: () -> Unit,
    operatorsOpen: Boolean,
    onOperators: () -> Unit,
    state: RegionPacks.State,
    modifier: Modifier = Modifier,
) {
    val folded = stringResource(if (open) R.string.r61_unfolded else R.string.r61_folded)
    Column(modifier = modifier.fillMaxWidth().clip(shape).background(AppColors.Card)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .testTag(UiTags.regionCountry(tagKey))
                .clickable(role = Role.Button, onClick = onToggle)
                .semantics { stateDescription = folded }
                .defaultMinSize(minHeight = 56.dp)
                .padding(start = 16.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = country.name(AppLanguage.code), color = AppColors.Ink, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text(text = countryLine(country), color = AppColors.Muted, fontSize = 12.sp, lineHeight = 16.sp)
                // rv104: what is live there, short and positive, next to the level word.
                RealtimeOfferLine(remember(country) { io.github.jnbp.nextstop.data.realtimeOffer(country) }, short = true)
            }
            Text(text = countryVerdictText(country), color = verdictColor(country.verdict), fontWeight = FontWeight.Bold, fontSize = 13.sp)
            FoldArrow(open)
        }
        SettingReveal(visible = open) {
            Column(modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                country.regions.forEach { row ->
                    RegionBody(row = row, named = !country.single, job = state.job(row.id), canLoad = state.canLoad(row.id))
                }
                OperatorsFold(country = country, tagKey = tagKey, open = operatorsOpen, onToggle = onOperators)
            }
        }
    }
}

/**
 * rv99regions: whether the pack line of a region would only repeat the line under its country's
 * name: a country of one region ([named] false) whose region has no pack and nothing loading.
 */
internal fun regionBodyRepeatsCountryLine(named: Boolean, pack: RegionPackState, loading: Boolean): Boolean =
    !named && pack == RegionPackState.None && !loading

/** A region inside its country: its name and verdict where the country has several, its marks, and its pack. */
@Composable
private fun RegionBody(row: RegionRow, named: Boolean, job: PackJob?, canLoad: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (named) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text = row.name(AppLanguage.code), color = AppColors.Ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Text(text = verdictText(row.quality.verdict), color = verdictColor(row.quality.verdict), fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
            }
        }
        // rv104: a region of several says what is live there (the country's row says it for one alone).
        if (named) RealtimeOfferLine(io.github.jnbp.nextstop.data.realtimeOffer(row, null, wholeCountry = false), short = true)
        // rv77: what it lacks, in the words of the step "Deine Region".
        // rv99regions: the level stands beside the name (or the country's, where it is one region): never twice.
        // rv104: only what its stations lack: the live times are said positively (see RealtimeOffer).
        gapText(io.github.jnbp.nextstop.data.regionStationGap(row, canLoad))?.let { gap ->
            Text(
                text = gap.replaceFirstChar { it.uppercase() },
                color = AppColors.Muted,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                modifier = Modifier.testTag(UiTags.regionGap(row.id)),
            )
        }
        QualityMarks(row.quality)
        // rv99regions: a country of one region without a pack says "Kein Stationspaket" under its name already.
        if (!regionBodyRepeatsCountryLine(named, row.pack, job != null)) PackControls(row = row, job = job, canLoad = canLoad, quiet = true)
    }
}

/**
 * "Verkehrsunternehmen und Datenquellen" of a country, folded: for Germany first that the whole
 * country comes through DELFI (rv118map), the app's own sources where it has any, then what the
 * feed list names.
 *
 * rv118map (the owner: under Germany a tap "does nothing", for a country of one row it works): the
 * fold sits below all the regions of a country of many (Germany: 16), so it is reached at the
 * foot of the screen, and it opened downwards, out of sight: only its small arrow turned. Opened,
 * it now scrolls itself into view.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun OperatorsFold(country: RegionCountry, tagKey: String, open: Boolean, onToggle: () -> Unit) {
    val coverage = country.coverage
    val own = country.code == "DE"
    val folded = stringResource(if (open) R.string.r61_unfolded else R.string.r61_folded)
    val inView = remember { BringIntoViewRequester() }
    val animate = rememberAnimationsOn()
    // Only when it is opened here, not when the page comes back with it open.
    var wasOpen by remember { mutableStateOf(open) }
    LaunchedEffect(open) {
        val opened = open && !wasOpen
        wasOpen = open
        if (!opened) return@LaunchedEffect
        // After its reveal has (nearly) run, so the whole of it is measured.
        delay(if (animate) OPERATORS_IN_VIEW_DELAY_MILLIS else 50L)
        inView.bringIntoView()
        // Once more when the spring has settled (a no-op where it is in view already).
        if (animate) {
            delay(OPERATORS_IN_VIEW_DELAY_MILLIS)
            inView.bringIntoView()
        }
    }
    Column(modifier = Modifier.fillMaxWidth().bringIntoViewRequester(inView).clip(RoundedCornerShape(14.dp)).background(AppColors.Chip)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .testTag(UiTags.regionOperators(tagKey))
                .clickable(role = Role.Button, onClick = onToggle)
                .semantics { stateDescription = folded }
                .defaultMinSize(minHeight = 44.dp)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(text = stringResource(R.string.r61_operators), color = AppColors.Ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.weight(1f))
            FoldArrow(open)
        }
        SettingReveal(visible = open) {
            Column(modifier = Modifier.fillMaxWidth().testTag(UiTags.regionOperatorsList(tagKey)).padding(start = 12.dp, end = 12.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                GermanyWideLine(country)
                if (own) OwnSources()
                val operators = coverage?.operators.orEmpty()
                val view = operatorsView(coverage)
                if (view == OperatorsView.Counts && coverage != null) {
                    // The feed list names mostly titles of data sets here: their number, not a list of them.
                    Text(text = datasetsLine(coverage.feeds, coverage.realtimeFeeds), color = AppColors.Ink, fontSize = 13.sp, lineHeight = 17.sp, modifier = Modifier.testTag(UiTags.regionDatasets(tagKey)))
                    Text(text = stringResource(R.string.rv61_datasets_note), color = AppColors.Muted, fontSize = 11.sp, lineHeight = 15.sp)
                } else if (view == OperatorsView.None) {
                    Text(text = stringResource(R.string.r61_operators_none), color = AppColors.Muted, fontSize = 12.sp, lineHeight = 16.sp)
                } else {
                    operators.forEach { OperatorLine(it) }
                    val more = coverage?.operatorsMore ?: 0
                    if (more > 0) Text(text = stringResource(R.string.r61_operators_more, more), color = AppColors.Muted, fontSize = 12.sp)
                    coverage?.takeIf { it.feeds > 0 }?.let {
                        Text(text = stringResource(R.string.r53_coverage_detail, it.realtimeFeeds, it.feeds, it.alertFeeds), color = AppColors.Muted, fontSize = 11.sp, lineHeight = 15.sp)
                    }
                    Text(text = stringResource(R.string.r61_operators_note), color = AppColors.Muted, fontSize = 11.sp, lineHeight = 15.sp)
                }
            }
        }
    }
}

// How long after the operators open they are scrolled into view: about the time of their reveal (see SettingReveal).
private const val OPERATORS_IN_VIEW_DELAY_MILLIS = 360L

/** "459 Datensätze bei Transitous, davon 205 mit Echtzeit"; for one data set, whether it has live times. */
@Composable
private fun datasetsLine(feeds: Int, realtimeFeeds: Int): String {
    val count = pluralStringResource(R.plurals.rv61_datasets, feeds, feeds)
    return when {
        feeds > 1 -> stringResource(R.string.rv61_datasets_live, count, realtimeFeeds)
        realtimeFeeds > 0 -> stringResource(R.string.rv61_dataset_live, count)
        else -> stringResource(R.string.rv61_dataset_no_live, count)
    }
}

/** The verdict of a country: one word, or a range where its regions differ ("Gut bis sehr gut", see countryVerdictRange). */
@Composable
internal fun countryVerdictText(country: RegionCountry): String {
    val range = country.range ?: return verdictText(country.verdict)
    val id = when (range) {
        RegionVerdict.Good to RegionVerdict.VeryGood -> R.string.rv61_verdict_good_very_good
        RegionVerdict.TimetableOnly to RegionVerdict.Good -> R.string.rv61_verdict_timetable_good
        RegionVerdict.TimetableOnly to RegionVerdict.VeryGood -> R.string.rv61_verdict_timetable_very_good
        else -> return verdictText(country.verdict)
    }
    return stringResource(id)
}

/** An operator with what its feed carries: live times, notices. */
@Composable
private fun OperatorLine(operator: RegionOperator) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(text = operator.name, color = AppColors.Ink, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        QualityMark(stringResource(R.string.r53_mark_realtime), if (operator.realtime) Support.Yes else Support.No)
        QualityMark(stringResource(R.string.r61_op_alerts), if (operator.alerts) Support.Yes else Support.No)
    }
}

/**
 * The sources the app itself asks in Berlin and Brandenburg, as they are switched on now (the
 * same list as Settings > Advanced > Datenquellen), whether the official VBB API is among them,
 * that Transitous stands in, and the link to that list.
 */
@Composable
private fun OwnSources() {
    val context = LocalContext.current
    val choice = remember { AppPrefs(context).sourceChoice }
    val own = choice.inUse.filter { it.family == DataSource.Bvg }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (own.isNotEmpty()) {
            Text(text = stringResource(R.string.r61_sources_own, own.joinToString(", ") { backendName(context, it) }), color = AppColors.Ink, fontSize = 13.sp, lineHeight = 17.sp)
        }
        Text(
            text = stringResource(if (Backend.Vbb in own) R.string.r61_sources_vbb_on else R.string.r61_sources_vbb_off) + " " + stringResource(R.string.r61_sources_standin),
            color = AppColors.Muted,
            fontSize = 12.sp,
            lineHeight = 16.sp,
        )
        if (RegionsPage.canShowSources) {
            Text(
                text = stringResource(R.string.r61_sources_link),
                color = AppColors.Blue,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                modifier = Modifier
                    .testTag(UiTags.REGIONS_SOURCES_LINK)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(role = Role.Button) { RegionsPage.showSources() }
                    .defaultMinSize(minHeight = 40.dp)
                    .padding(vertical = 10.dp),
            )
        }
    }
}
