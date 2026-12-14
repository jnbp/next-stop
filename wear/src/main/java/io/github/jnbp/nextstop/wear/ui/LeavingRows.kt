package io.github.jnbp.nextstop.wear.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import io.github.jnbp.nextstop.wear.data.BoardRow
import io.github.jnbp.nextstop.wear.data.rowsWithLeaving

/*
 * Departures that leave a board fade and shrink away (r33wear) instead of vanishing: a row whose
 * departure is gone is kept at its place, marked leaving, until its way out has ended (see
 * rowsWithLeaving); the rows below glide up as it shrinks. With animations off, and in always-on
 * mode, a gone departure simply goes as before.
 */

/** The rows of a board and whether they changed only because rows that had shrunk away were dropped ([collapsed], see watchSlide). */
class LeavingRows<T>(val rows: List<BoardRow<T>>, val collapsed: Boolean, internal val onGone: (String) -> Unit)

private class LeavingBoard<T> {
    var rows: List<BoardRow<T>> = emptyList()
    var keys: List<String> = emptyList()

    // The leaving rows whose way out has ended, to be dropped.
    val ended = mutableStateMapOf<String, Boolean>()
}

/** The rows of a board of [items] with their [keys] now, the gone ones on their way out; a new board for each [scope] (another stop). */
@Composable
fun <T> rememberLeavingRows(scope: Any?, keys: List<String>, items: List<T>, animate: Boolean): LeavingRows<T> {
    val board = remember(scope) { LeavingBoard<T>() }
    val ended = board.ended.keys.toSet()
    val rows = remember(board, keys, items, ended, animate) {
        if (animate) rowsWithLeaving(board.rows, keys, items, ended) else keys.indices.map { BoardRow(keys[it], items[it]) }
    }
    // Only rows that had shrunk away went, nothing else changed: the rows below move by a gap only.
    val collapsed = keys == board.keys && rows.size < board.rows.size
    SideEffect {
        board.rows = rows
        board.keys = keys
        // Forget the ended rows that are no longer shown.
        val shown = rows.mapTo(HashSet()) { it.key }
        board.ended.keys.filter { it !in shown }.forEach { board.ended.remove(it) }
    }
    return LeavingRows(rows, collapsed) { key -> board.ended[key] = true }
}

/**
 * One row of a board that may be [leaving]: it fades and shrinks towards its top, then tells
 * [LeavingRows] it is gone; a row that comes back opens again.
 */
@Composable
fun <T> LeavingRow(row: BoardRow<T>, board: LeavingRows<T>, content: @Composable () -> Unit) {
    val visible = remember { MutableTransitionState(true) }
    visible.targetState = !row.leaving
    AnimatedVisibility(
        visibleState = visible,
        enter = expandVertically(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow), expandFrom = Alignment.Top) + fadeIn(tween(200)),
        exit = shrinkVertically(tween(LEAVE_MILLIS), shrinkTowards = Alignment.Top) + fadeOut(tween(LEAVE_FADE_MILLIS)),
        label = "leaving departure",
    ) { content() }
    val gone = rememberUpdatedState(board.onGone)
    if (row.leaving && visible.isIdle && !visible.currentState) {
        LaunchedEffect(row.key) { gone.value(row.key) }
    }
}

// How long a leaving departure shrinks, and how fast it fades (before it has shrunk).
private const val LEAVE_MILLIS = 320
private const val LEAVE_FADE_MILLIS = 200
