package io.github.jnbp.nextstop.ui

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.AppPrefs
import io.github.jnbp.nextstop.data.PteSource
import io.github.jnbp.nextstop.data.SettingDoc
import io.github.jnbp.nextstop.data.SettingsSearcher
import io.github.jnbp.nextstop.data.SourceChoice
import io.github.jnbp.nextstop.data.markMatches
import io.github.jnbp.nextstop.ui.theme.AppColors
import io.github.jnbp.nextstop.ui.theme.AppFont
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale

/*
 * The search of the settings page: a field under the title, the rows that match as a list while
 * something is typed, and the jump from a hit to its row. That opens the category of the row (or
 * the page "Advanced", or the sheet of the regions), scrolls to the row and lets its ground glow
 * softly once; the row also takes the focus and is announced, so the glow is not the only sign.
 *
 * What is searched is the index in SettingsIndex.kt, how is in data/SettingsSearch.kt. A row is
 * found on the page by the anchor it carries (Modifier.settingAnchor with its title): the
 * anchor does nothing at all until a jump looks for exactly this row.
 */

// The languages of the app: a query is compared with the rows in each of them.
private val SEARCH_LANGUAGES = listOf("de", "en")

// The longest query; nobody types more to find a setting.
private const val QUERY_LENGTH = 60

// A row that is not there (hidden behind a switch that is off) is waited for this long, in steps.
private const val ATTACH_STEP_MILLIS = 50L
private const val ATTACH_STEPS = 12

// The glow of the row a jump ends at: how strong at its peak, and how long it rises, stays and fades (ms).
private const val GLOW_ALPHA = 0.16f
private const val GLOW_RISE_MILLIS = 260
private const val GLOW_STAY_MILLIS = 500L
private const val GLOW_FADE_MILLIS = 1000
// Without animations the row is simply tinted for this long.
private const val GLOW_STILL_MILLIS = 1800L

// Format arguments in a string ("%1$s", "%d") are left out of what the search shows and compares.
private val FORMAT_ARGUMENT = Regex("%(\\d+\\$)?[sd]")
private val BLANKS = Regex("\\s+")

/** The row a jump looks for: its title as the page shows it, in the category titled [category] (null: outside the categories). */
internal class JumpTarget(val category: String?, val title: String)

/** A hit was tapped: jump to [entry] (a new request each time, so the same row can be asked for again). */
internal class JumpRequest(val entry: SettingEntry)

/**
 * The jump from a hit to its row. [request] is what was asked for; while the jump runs,
 * [target] names the row whose anchor reports its place ([main] or [advanced], whichever page
 * it is on), takes the [focus] and draws the [glow].
 */
@Stable
internal class SettingsJump {
    var request by mutableStateOf<JumpRequest?>(null)
    var target by mutableStateOf<JumpTarget?>(null)
        private set

    /** The sheet a jump wants open (the regions); read by the row that opens it. */
    var sheet by mutableStateOf<SettingPlace?>(null)
    val main = ScrollTarget()
    val advanced = ScrollTarget()
    var advancedScroll: ScrollState? = null
    val focus = FocusRequester()
    val glow = Animatable(0f)
    private var attached = false

    fun aim(at: JumpTarget?) {
        attached = false
        main.target = null
        advanced.target = null
        target = at
    }

    /** The anchor of the row [of] is laid out at [place]. */
    fun place(of: JumpTarget, place: LayoutCoordinates) {
        if (of !== target) return
        attached = true
        main.target = place
        advanced.target = place
    }

    /** True once the row aimed at is on the page; false when it did not show up in time. */
    suspend fun awaitAttached(): Boolean {
        repeat(ATTACH_STEPS) {
            if (attached) return true
            delay(ATTACH_STEP_MILLIS)
        }
        return attached
    }

    /** The ground of the row glows once: softly up and slowly down, or a still tint when [animate] is off. */
    suspend fun pulse(animate: Boolean) {
        if (!animate) {
            glow.snapTo(1f)
            delay(GLOW_STILL_MILLIS)
            glow.snapTo(0f)
            return
        }
        glow.snapTo(0f)
        glow.animateTo(1f, tween(GLOW_RISE_MILLIS))
        delay(GLOW_STAY_MILLIS)
        glow.animateTo(0f, tween(GLOW_FADE_MILLIS))
    }
}

/** The jump of the settings page around here; null outside the settings (the setup, sheets of the search). */
internal val LocalSettingsJump = staticCompositionLocalOf<SettingsJump?> { null }

/** What the search field holds, and the jump of its hits. */
@Stable
internal class SettingsSearchState(query: String = "") {
    var query by mutableStateOf(query)
    val active: Boolean get() = query.isNotBlank()
    val jump = SettingsJump()
}

/** The search of one settings page; what was typed is kept across a rotation. */
@Composable
internal fun rememberSettingsSearch(): SettingsSearchState =
    rememberSaveable(saver = Saver(save = { it.query }, restore = { SettingsSearchState(it) })) { SettingsSearchState() }

/** Lets the rows in [content] hear of the jumps of [search]. */
@Composable
internal fun ProvideSettingsJump(search: SettingsSearchState, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalSettingsJump provides search.jump, content = content)
}

/**
 * Marks a row of the settings so the search can jump to it: [title] is the title the row shows
 * (the one its entry in SettingsIndex.kt names). Costs one look at the jump while nothing is
 * searched; only the row a jump aims at reports its place, takes the focus and draws the glow
 * (in [shape], [tint]ed; [over] the content where the row has a ground of its own under it).
 * Put it right after the row's background.
 */
@Composable
internal fun Modifier.settingAnchor(
    title: String,
    shape: Shape = RectangleShape,
    tint: Color = AppColors.Blue,
    over: Boolean = false,
): Modifier {
    val jump = LocalSettingsJump.current ?: return this
    val category = LocalSettingsCategory.current
    // Each row follows only whether it is the one aimed at: aiming recomposes that row, not every row of the page.
    val aimed by remember(jump, title, category) {
        derivedStateOf { jump.target?.takeIf { it.title == title && it.category == category } }
    }
    val target = aimed ?: return this
    return this
        .onGloballyPositioned { jump.place(target, it) }
        .focusRequester(jump.focus)
        .focusable()
        .drawWithContent {
            if (over) drawContent()
            // Read in the draw step only: the glow redraws the row, it does not recompose it.
            val glow = jump.glow.value
            if (glow > 0f) drawOutline(shape.createOutline(size, layoutDirection, this), tint.copy(alpha = GLOW_ALPHA * glow))
            if (!over) drawContent()
        }
}

/**
 * Tells the jump where the page "Advanced" scrolls: its [scroll] and, by the returned modifier
 * on the scrolled column, where that column is.
 */
@Composable
internal fun Modifier.advancedJumpArea(scroll: ScrollState): Modifier {
    val jump = LocalSettingsJump.current ?: return this
    SideEffect { jump.advancedScroll = scroll }
    return this.onGloballyPositioned { jump.advanced.content = it }
}

/** True while a jump wants the sheet [place] open. */
@Composable
internal fun jumpWantsSheet(place: SettingPlace): Boolean = LocalSettingsJump.current?.sheet == place

/** What decides which rows exist right now (see [SettingsShown]). */
@Composable
internal fun settingsShownNow(sources: SourceChoice): SettingsShown {
    val context = LocalContext.current
    LaunchedEffect(Unit) { RegionPacks.init(context) }
    val regions = RegionPacks.state.collectAsState().value.featureOn
    val vbbTest = sources.vbbTestSystem && sources.vbbKey.isNotBlank()
    return remember(regions, vbbTest) {
        SettingsShown(
            developer = AppPrefs(context).developerOptions,
            regions = regions,
            pte = PteSource.INCLUDED,
            vbbTest = vbbTest,
            notificationLook = Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA,
            updateCheck = io.github.jnbp.nextstop.update.StoreBuild.UPDATE_SETTING,
            playOnWatch = io.github.jnbp.nextstop.wear.watchPlayOffered(io.github.jnbp.nextstop.update.StoreBuild.NAME),
        )
    }
}

/** A row as a hit shows it: its [title], its explaining [text] in one line and the [path] to it. */
internal class SettingItem(val entry: SettingEntry, val title: String, val text: String, val path: String)

/** The rows that exist right now, as the hits show them and as the search compares them. */
internal class SettingsCorpus(val items: List<SettingItem>, val searcher: SettingsSearcher)

private fun plain(resources: Resources, id: Int): String =
    if (id == 0) "" else BLANKS.replace(FORMAT_ARGUMENT.replace(resources.getString(id), ""), " ").trim()

/**
 * rv99: the explaining line of a hit as the row on the page reads it: a format argument of [raw]
 * filled with [value] ("The watch searches with the change time of the phone: Normal."), else
 * left out together with what only led up to it, so no ": ." stays behind.
 */
internal fun shownSettingText(raw: String, value: String?): String {
    val filled = if (value != null) FORMAT_ARGUMENT.replace(raw, Regex.escapeReplacement(value)) else FORMAT_ARGUMENT.replace(raw, "")
    return BLANKS.replace(filled, " ").replace(DANGLING_LEAD, "$1").trim()
}

// What is left of "…: %1$s." once its argument is gone: the colon before the full stop.
private val DANGLING_LEAD = Regex("\\s*[:\u2013\u2014]\\s*([.,;])")

/**
 * rv99: the values the rows of the settings put into their explaining lines (by the string of
 * the line), read where the search builds its list, so a hit shows the same line as the row.
 */
internal fun settingTextValues(context: Context): Map<Int, String> = mapOf(
    R.string.watch_comfort_text to context.getString(watchComfortName(io.github.jnbp.nextstop.data.AppPrefs(context).searchOptionsInUse.comfort)),
)

private fun resourcesIn(context: Context, language: String): Resources {
    val configuration = Configuration(context.resources.configuration)
    configuration.setLocale(Locale.forLanguageTag(language))
    return context.createConfigurationContext(configuration).resources
}

/** The title of [entry] as the page shows it in [resources]. */
internal fun entryTitle(entry: SettingEntry, resources: Resources): String = entry.literal ?: resources.getString(entry.title)

/** "Appearance › Handling": where [entry] lives, in the words of the page. */
internal fun entryPath(entry: SettingEntry, resources: Resources): String {
    val place = entry.place
    val parts = ArrayList<String>()
    when {
        entry.isCategory -> parts += resources.getString(R.string.settings)
        else -> parts += resources.getString(place.title)
    }
    val group = if (entry.group == 0 || place == SettingPlace.REGIONS) "" else resources.getString(entry.group)
    if (group.isNotEmpty() && group !in parts) parts += group
    val path = parts.joinToString(" › ")
    return if (entry.under == 0) path else path + " · " + resources.getString(R.string.r60_under, resources.getString(entry.under))
}

/** What a built corpus depends on: the language of the app and the rows that exist. */
private fun corpusKey(context: Context, shown: SettingsShown): List<Any> = listOf(
    context.resources.configuration.locales.toLanguageTags(),
    shown.developer, shown.regions, shown.pte, shown.vbbTest, shown.notificationLook,
    // The values in the lines change with the settings; a changed one builds the list anew.
    settingTextValues(context),
)

/**
 * The corpus of the search, built off the main thread (about a thousand strings are read) and
 * kept for as long as the language and the rows that exist stay the same. Used on the main
 * thread only.
 */
private object SettingsCorpusCache {
    private var key: List<Any>? = null
    private var corpus: SettingsCorpus? = null

    fun peek(context: Context, shown: SettingsShown): SettingsCorpus? = corpus.takeIf { key == corpusKey(context, shown) }

    suspend fun get(context: Context, shown: SettingsShown): SettingsCorpus {
        peek(context, shown)?.let { return it }
        val now = corpusKey(context, shown)
        val built = withContext(Dispatchers.Default) { settingsCorpus(context, shown) }
        key = now
        corpus = built
        return built
    }
}

/** Reads the index for the rows [shown] now, in the language of the app and in every other one. */
internal fun settingsCorpus(context: Context, shown: SettingsShown): SettingsCorpus {
    val here = context.resources
    val languages = SEARCH_LANGUAGES.map { resourcesIn(context, it) }
    val entries = SETTINGS_INDEX.filter { it.shown(shown) }
    val values = settingTextValues(context)
    val items = entries.map { entry ->
        val text = if (entry.text == 0) "" else shownSettingText(here.getString(entry.text), values[entry.text])
        SettingItem(entry, title = entryTitle(entry, here), text = text, path = entryPath(entry, here))
    }
    val docs = entries.map { entry ->
        SettingDoc(
            titles = entry.literal?.let(::listOf) ?: languages.map { plain(it, entry.title) },
            texts = languages.map { plain(it, entry.text) }.filter { it.isNotEmpty() },
            keywords = entry.keywords,
        )
    }
    return SettingsCorpus(items, SettingsSearcher(docs))
}

/** The search field of the settings: calm glass like the field of the stop search, a size smaller. */
@Composable
internal fun SettingsSearchField(search: SettingsSearchState, sources: SourceChoice, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.r60_search_hint)
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    // The rows are read for the search as soon as the field is entered, before the first letter.
    val context = LocalContext.current
    val shown = settingsShownNow(sources)
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(focused, shown) { if (focused) SettingsCorpusCache.get(context, shown) }
    GlassSurface(modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            GlyphIcon(Glyph.Search, modifier = Modifier.padding(start = 16.dp), color = AppColors.Muted, size = 18.dp)
            BasicTextField(
                value = search.query,
                onValueChange = { search.query = it.take(QUERY_LENGTH) },
                singleLine = true,
                textStyle = TextStyle(color = AppColors.Ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, fontFamily = AppFont),
                cursorBrush = SolidColor(AppColors.Blue),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                modifier = Modifier
                    .weight(1f)
                    .testTag(UiTags.SETTINGS_SEARCH)
                    .focusRequester(focus)
                    .onFocusChanged { focused = it.isFocused }
                    // The placeholder is no label: a screen reader is told what the field is for.
                    .semantics { contentDescription = label }
                    .padding(start = 10.dp, end = 8.dp, top = 13.dp, bottom = 13.dp),
                decorationBox = { innerTextField ->
                    Box {
                        if (search.query.isEmpty()) Text(text = label, color = AppColors.Muted, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        innerTextField()
                    }
                },
            )
            // Typed text goes with one tap; the field keeps the focus, so typing goes on.
            FieldClearButton(
                visible = search.query.isNotEmpty(),
                onClear = {
                    search.query = ""
                    try {
                        focus.requestFocus()
                    } catch (e: IllegalStateException) {
                        // Not attached: the field is just empty.
                    }
                },
                modifier = Modifier.padding(end = 6.dp),
            )
        }
    }
}

/**
 * The rows that match what is typed, in place of the page: how many (told to a screen reader
 * whenever it changes), then each with its title, its explaining line and the path to it. A tap
 * empties the field and jumps to the row. Nothing found: one quiet line and a hint.
 */
@Composable
internal fun SettingsSearchResults(search: SettingsSearchState, sources: SourceChoice, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val shown = settingsShownNow(sources)
    // Read again when the language or the rows that exist change, not on every letter; off the
    // main thread, and usually ready already (the field asked for it when it took the focus).
    val configuration = LocalConfiguration.current
    val corpus by produceState(SettingsCorpusCache.peek(context, shown), shown, configuration) {
        value = SettingsCorpusCache.get(context, shown)
    }
    val query = search.query
    val hits = remember(corpus, query) { corpus?.searcher?.search(query).orEmpty() }
    val focusManager = LocalFocusManager.current
    // Back empties the field first; the page is underneath. A layer of the one back handler of
    // AppRoot like "Advanced" (see PredictiveNestedBackHandler), not a handler of its own.
    PredictiveNestedBackHandler(enabled = search.active, label = "settingsSearch") { search.query = "" }
    val ready = corpus ?: run {
        // The rows are still being read (a few frames at most): nothing yet, not "nothing found".
        Spacer(modifier = modifier.fillMaxSize())
        return
    }
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag(UiTags.SETTINGS_RESULTS),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        item(key = "count") {
            Column(modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 2.dp, bottom = 5.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = if (hits.isEmpty()) stringResource(R.string.r60_none) else pluralStringResource(R.plurals.r60_results, hits.size, hits.size),
                    color = AppColors.Muted,
                    fontSize = if (hits.isEmpty()) 14.sp else 12.sp,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                if (hits.isEmpty()) Text(text = stringResource(R.string.r60_none_hint), color = AppColors.Muted, fontSize = 12.sp, lineHeight = 16.sp)
            }
        }
        itemsIndexed(hits, key = { _, hit -> hit.index }) { index, hit ->
            val item = ready.items[hit.index]
            SettingsHitRow(
                item = item,
                query = query,
                shape = groupShape(index, hits.lastIndex),
                onClick = {
                    focusManager.clearFocus()
                    search.query = ""
                    search.jump.request = JumpRequest(item.entry)
                },
            )
        }
        item(key = "end") { Spacer(modifier = Modifier.height(LocalNavInset.current)) }
    }
}

private fun marked(text: String, query: String, style: SpanStyle): AnnotatedString = buildAnnotatedString {
    markMatches(text, query).forEach { (piece, found) ->
        if (found) withStyle(style) { append(piece) } else append(piece)
    }
}

/** One hit: the title, one line of the explaining text and the path, what was typed set bolder. */
@Composable
private fun SettingsHitRow(item: SettingItem, query: String, shape: Shape, onClick: () -> Unit) {
    val jumpTo = stringResource(R.string.r60_jump_action)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(UiTags.SETTINGS_HIT)
            .clip(shape)
            .background(AppColors.Card)
            .clickable(onClickLabel = jumpTo, role = Role.Button, onClick = onClick)
            .defaultMinSize(minHeight = 56.dp)
            .padding(start = 16.dp, end = 14.dp, top = 9.dp, bottom = 9.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = remember(item, query) { marked(item.title, query, SpanStyle(fontWeight = FontWeight.ExtraBold)) },
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
        )
        if (item.text.isNotEmpty()) {
            val ink = AppColors.Ink
            Text(
                text = remember(item, query, ink) { marked(item.text, query, SpanStyle(fontWeight = FontWeight.SemiBold, color = ink)) },
                color = AppColors.Muted,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(text = item.path, color = AppColors.Muted, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Runs the jumps of [search] on the settings page: [open] shows the place of the row (its
 * category unfolded, or "Advanced"), then the row is waited for, scrolled to in [scroll] (or in
 * the scroll of "Advanced") with [clearance] pixels left free above it for the pinned header of
 * its category, announced, focused and lit. A row that is not there (its switch is off) gives way to the
 * row it shows under, and that to the header of the category.
 */
@Composable
internal fun SettingsJumpEffect(
    search: SettingsSearchState,
    scroll: ScrollState,
    clearance: (String) -> Int,
    open: (SettingPlace) -> Unit,
) {
    val jump = search.jump
    val context = LocalContext.current
    val view = LocalView.current
    val animate = rememberAnimationsOn()
    val request = jump.request
    LaunchedEffect(request) {
        val entry = request?.entry ?: return@LaunchedEffect
        try {
            val resources = context.resources
            val place = entry.place
            open(place)
            jump.sheet = place.takeIf { it == SettingPlace.REGIONS }
            val category = place.category?.let { resources.getString(place.title) }
            val candidates = listOfNotNull(
                JumpTarget(if (entry.isCategory) null else category, entryTitle(entry, resources)),
                entry.under.takeIf { it != 0 }?.let { JumpTarget(category, resources.getString(it)) },
                category?.let { JumpTarget(null, it) },
            )
            var found: JumpTarget? = null
            for (candidate in candidates) {
                jump.aim(candidate)
                if (jump.awaitAttached()) {
                    found = candidate
                    break
                }
            }
            if (found == null) return@LaunchedEffect
            val area = when {
                place == SettingPlace.REGIONS -> null
                place.advanced -> jump.advancedScroll?.let { jump.advanced to it }
                else -> jump.main to scroll
            }
            if (area != null) scrollWhenSettled(area.first, area.second) { place.category?.let(clearance) ?: 0 }
            view.announceForAccessibility(context.getString(R.string.r60_jumped, found.title))
            try {
                jump.focus.requestFocus()
            } catch (e: IllegalStateException) {
                // The row left the page meanwhile: nothing to focus.
            }
            jump.pulse(animate)
        } finally {
            // A newer jump may have begun already (this one was cancelled for it): its aim stays.
            if (jump.request === request) {
                jump.aim(null)
                jump.sheet = null
                jump.request = null
            }
        }
    }
}
