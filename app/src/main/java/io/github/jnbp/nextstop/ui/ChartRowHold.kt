package io.github.jnbp.nextstop.ui

/**
 * Whether the row takes a new list of journeys ([incoming], by id) at once, or keeps the one it
 * shows ([shown]) until it has come to rest. While it does not [scroll], at once. While it does,
 * only when the columns in view ([first] to [last] of [shown]) stay side by side in the same
 * order: journeys added in front or behind them are fine (the row keeps its place by key), but
 * one put among them, or one of them taken out, made the columns jump under the finger.
 */
fun rowTakesNow(shown: List<String>, incoming: List<String>, scrolling: Boolean, first: Int, last: Int): Boolean {
    if (!scrolling) return true
    if (first < 0 || last < first || last >= shown.size) return true
    val start = incoming.indexOf(shown[first])
    if (start < 0) return false
    for (i in first..last) {
        if (incoming.getOrNull(start + i - first) != shown[i]) return false
    }
    return true
}
