package io.github.jnbp.nextstop.wear.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import io.github.jnbp.nextstop.wear.data.letterRows
import io.github.jnbp.nextstop.wear.data.letterItemIndices
import io.github.jnbp.nextstop.wear.data.letterAt
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.ui.semantics.Role
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.wear.data.letterWindow
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.ScrollIndicator
import androidx.wear.compose.material3.Text
import java.text.Normalizer
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import io.github.jnbp.nextstop.wear.R
import io.github.jnbp.nextstop.wear.data.ContactUsage
import io.github.jnbp.nextstop.wear.data.Place
import io.github.jnbp.nextstop.wear.data.SyncedContact
import io.github.jnbp.nextstop.wear.data.TransitRouter
import io.github.jnbp.nextstop.wear.data.WatchStore
import io.github.jnbp.nextstop.wear.data.indexLetter

/** All recent destinations of the phone, the last one first ("Show all" of the section "Recent"). */
@Composable
fun AllRecentScreen(onDestination: (Place) -> Unit) {
    val places by WatchStore.places.collectAsState()
    val listState = rememberScalingLazyListState(initialCenterItemIndex = 0)
    ScreenScaffold(scrollInfoProvider = rememberTimeStays(listState), scrollIndicator = { ScrollIndicator(listState) }) { contentPadding ->
        ScalingLazyColumn(state = listState, contentPadding = contentPadding, modifier = Modifier.fillMaxSize().fadeUnderTimeText(contentPadding.calculateTopPadding()).crownFocus()) {
            item { ListHeader { Text(stringResource(R.string.recent)) } }
            if (places.recent.isEmpty()) item { Note(stringResource(R.string.no_results)) }
            items(places.recent) { place -> PlaceButton(place, onClick = { onDestination(place.place) }) }
        }
    }
}

/**
 * All contacts of the phone with an address, by name and filed under their first letter.
 * At the top a search (typed or spoken, as the destination) narrows the list by name or
 * address, below it the letters as an index (a tap jumps to the letter, a tap on a letter's
 * header back to the index). Touch and crown scroll the list as any other (r31wear), the rail
 * of letters beside the crown shows where it is. A tap looks the address up and opens the journeys there ([onDestination]); the
 * contact counts as used ([ContactUsage]).
 */
@Composable
fun AllContactsScreen(onDestination: (Place) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val places by WatchStore.places.collectAsState()
    var filter by rememberSaveable { mutableStateOf("") }
    // The contact whose address is being looked up, and those whose address was not found.
    var looking by remember { mutableStateOf<String?>(null) }
    var notFound by remember { mutableStateOf(setOf<String>()) }
    val openInput = rememberTextInput(
        label = stringResource(R.string.search_contacts),
        onText = { filter = it.trim() },
        onUnavailable = {},
    )
    val shown = remember(places.contacts, filter) { ContactUsage.byName(places.contacts.filter { matches(it, filter) }) }
    // By letter in the order of the names; names without a letter at the end.
    val groups = remember(shown) { shown.groupBy { indexLetter(it.name) }.toList().sortedBy { it.first == '#' } }
    // The items before the index: title, search, and the button that clears it or the note.
    val lead = 2 + (if (filter.isNotEmpty()) 1 else 0) + (if (shown.isEmpty()) 1 else 0)
    // The letters as an index at the top (r31wear), in rows; then the letters with their contacts.
    val indexRows = remember(groups) { letterRows(groups.size, INDEX_PER_ROW) }
    val headers = remember(groups, lead, indexRows) { letterItemIndices(lead + indexRows.size, groups.map { it.second.size }) }
    val listState = rememberScalingLazyListState(initialCenterItemIndex = 0)
    val animate = rememberWatchAnimationsOn()
    fun jumpTo(item: Int) {
        scope.launch { if (animate) listState.animateScrollToItem(item) else listState.scrollToItem(item) }
    }
    // The rail of letters beside the crown while the list scrolls (by touch or crown) and a moment after.
    val letterNow by remember(headers, listState) { derivedStateOf { letterAt(headers, listState.centerItemIndex) } }
    var railShown by remember { mutableStateOf(false) }
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.collectLatest { scrolling ->
            if (scrolling) {
                railShown = true
            } else {
                delay(RAIL_HIDE_MILLIS)
                railShown = false
            }
        }
    }
    fun open(contact: SyncedContact) {
        if (looking != null) return
        val key = ContactUsage.keyOf(contact)
        ContactUsage.record(context, contact)
        looking = key
        notFound = notFound - key
        scope.launch {
            val found = try {
                TransitRouter.searchPlaces(context, contact.address, results = 1).firstOrNull()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            looking = null
            if (found != null) onDestination(found) else notFound = notFound + key
        }
    }
    val toIndex = stringResource(R.string.r31wear_to_letter_index)
    ScreenScaffold(scrollInfoProvider = rememberTimeStays(listState), scrollIndicator = { ScrollIndicator(listState) }) { contentPadding ->
        Box(modifier = Modifier.fillMaxSize()) {
            // An ordinary list (r31wear): touch and crown both scroll it to its end.
            ScalingLazyColumn(
                state = listState,
                contentPadding = contentPadding,
                modifier = Modifier
                    .fillMaxSize()
                    .fadeUnderTimeText(contentPadding.calculateTopPadding())
                    .crownFocus(),
            ) {
                item { ListHeader { Text(stringResource(R.string.contacts)) } }
                item {
                    val press = rememberWatchPress()
                    Button(
                        onClick = openInput,
                        modifier = Modifier.fillMaxWidth().then(press.modifier),
                        interactionSource = press.source,
                        icon = { Icon(painterResource(R.drawable.ic_mic), contentDescription = null) },
                        label = { Text(stringResource(R.string.search_contacts), maxLines = 1) },
                        secondaryLabel = if (filter.isNotEmpty()) {
                            { Text("„$filter“", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        } else {
                            null
                        },
                    )
                }
                if (filter.isNotEmpty()) {
                    item { SmallAction(stringResource(R.string.clear_search), onClick = { filter = "" }, icon = R.drawable.ic_close) }
                }
                if (shown.isEmpty()) item { Note(stringResource(R.string.no_contact_found)) }
                indexRows.forEach { row ->
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(INDEX_GAP, Alignment.CenterHorizontally),
                        ) {
                            for (letter in row) {
                                val shownLetter = groups[letter].first.toString()
                                Box(
                                    modifier = Modifier
                                        .size(INDEX_KEY)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surfaceContainer)
                                        .clickable(role = Role.Button) { jumpTo(headers[letter]) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(shownLetter, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
                                }
                            }
                        }
                    }
                }
                groups.forEach { (letter, members) ->
                    item {
                        // A tap on the letter goes back to the index (where there is one).
                        ListHeader(
                            modifier = if (indexRows.isNotEmpty()) {
                                Modifier.clickable(onClickLabel = toIndex, role = Role.Button) { jumpTo(lead) }
                            } else {
                                Modifier
                            },
                        ) { Text(letter.toString()) }
                    }
                    items(members) { contact ->
                        val key = ContactUsage.keyOf(contact)
                        ContactButton(
                            contact,
                            onSearch = { open(contact) },
                            status = when {
                                looking == key -> stringResource(R.string.looking_up_address)
                                key in notFound -> stringResource(R.string.no_results)
                                else -> null
                            },
                        )
                    }
                }
            }
            // The rail of letters at the edge beside the crown (r30wear): the current one in lime; shown only, not touched.
            val current = letterNow
            AnimatedVisibility(
                visible = railShown && current in headers.indices && headers.size > 1,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 6.dp),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    for (index in letterWindow(headers.size, current, RAIL_LETTERS)) {
                        Text(
                            groups[index].first.toString(),
                            fontSize = if (index == current) 15.sp else 11.sp,
                            fontWeight = if (index == current) FontWeight.ExtraBold else FontWeight.Medium,
                            color = if (index == current) Brand.Lime else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

/** True when every word of [filter] is in the name or the address of [contact], ignoring case and accents. */
private fun matches(contact: SyncedContact, filter: String): Boolean {
    if (filter.isBlank()) return true
    val text = folded(contact.name + " " + contact.address)
    return folded(filter).split(' ').filter { it.isNotEmpty() }.all { it in text }
}

private fun folded(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFD).replace(MARKS, "").lowercase(Locale.ROOT)

private val MARKS = Regex("\\p{M}+")

// How long the rail of letters stays after the list stopped.
private const val RAIL_HIDE_MILLIS = 900L

// The keys of the letter index: their size, the room between them and how many in a row.
private val INDEX_KEY = 36.dp
private val INDEX_GAP = 6.dp
private const val INDEX_PER_ROW = 4

// How many letters the rail beside the crown shows at once.
private const val RAIL_LETTERS = 7
