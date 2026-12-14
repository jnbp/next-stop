package io.github.jnbp.nextstop.ui

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned

/*
 * rv99: the middle stage of the start page's sheet ends where a card ends. Before, the sheet
 * took about half of the screen whatever lay there, so a card could be cut through its title
 * ("Termine anzeigen?" half under the row "Jetzt / A → B"). Now a card the middle stage would
 * cut shows only a thin slice of its top edge, which says that there is more below.
 */

/** rv135: the places in [CardSpans] of the planned trips and of the import tip, apart from the cards (0, 1, …). */
internal const val PLANNED_CARDS_SPAN = 1000
internal const val IMPORT_TIP_SPAN = 1001

/** Where the cards of the sheet lie in its scrolling content, in pixels from its top: by their place in the sheet. */
internal class CardSpans {
    // The scrolling content itself (inside the scroll, so its offset does not count).
    private var content: LayoutCoordinates? = null
    val spans = mutableStateMapOf<Int, Pair<Float, Float>>()

    fun content(coordinates: LayoutCoordinates) {
        content = coordinates
    }

    fun record(index: Int, coordinates: LayoutCoordinates) {
        val root = content?.takeIf { it.isAttached } ?: return
        if (!coordinates.isAttached) return
        val top = root.localPositionOf(coordinates, Offset.Zero).y
        val span = top to top + coordinates.size.height
        if (spans[index] != span) spans[index] = span
    }

    /** Card [index] has left the sheet (hidden, or the page swapped for a place): it cuts nothing any more. */
    fun forget(index: Int) {
        spans.remove(index)
    }
}

/** Marks the scrolling content the cards are measured in (after the scroll modifier). */
internal fun Modifier.cardSpanContent(spans: CardSpans): Modifier = onGloballyPositioned { spans.content(it) }

/**
 * Records where card [index] lies (before any drawn-only movement of it, such as its intro), and
 * forgets it when the card leaves: review of rv99, a card that was gone (the departures switched
 * off, the appointment removed, the page swapped for a place) kept its old place and still set
 * the middle stage.
 */
internal fun Modifier.cardSpan(spans: CardSpans, index: Int): Modifier = composed {
    DisposableEffect(spans, index) { onDispose { spans.forget(index) } }
    onGloballyPositioned { spans.record(index, it) }
}

/**
 * The content height of the middle stage for a proposed [height]: unchanged where no card of
 * [spans] (top to bottom) is cut by it; else down to [slice] below the top of the card it cuts,
 * so only that card's top edge shows. A card starting less than [least] below the top is not
 * pulled up to (the stage would be almost empty); never more than [height].
 */
internal fun halfStageFit(height: Float, spans: Collection<Pair<Float, Float>>, slice: Float, least: Float): Float {
    val cut = spans.filter { (top, bottom) -> top < height && bottom > height }.minByOrNull { it.first } ?: return height
    val top = cut.first
    if (top < least) return height
    return minOf(height, top + slice)
}
