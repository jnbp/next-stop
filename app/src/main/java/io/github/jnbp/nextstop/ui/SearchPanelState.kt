package io.github.jnbp.nextstop.ui

/** rv161: what the search's panel shows (the map's results and the connections page alike). */
enum class SearchPanel { Loading, Error, Filtered, None, Results }

/**
 * rv161: what a search shows now. [found] is how many journeys the search has answered with,
 * [shown] how many of them its selection (worked out off the main thread, see SelectionHolder)
 * shows: null while that is not worked out yet for these journeys. Before rv161 a selection not
 * yet worked out read as "nothing shown", and the panel said "Keine Verbindungen gefunden" for
 * half a second before the map showed the journeys (Pixel 6 Pro, 12.12.). Now only a search that
 * finished with nothing to show says so: while it runs, while its levels still come in
 * ([searching]) or while its journeys are still being selected, it shows that it searches.
 */
fun searchPanel(loading: Boolean, searching: Boolean, error: String?, found: Int, shown: Int?, filtered: Int): SearchPanel = when {
    loading -> SearchPanel.Loading
    error != null -> SearchPanel.Error
    shown == null && found > 0 -> SearchPanel.Loading
    (shown ?: 0) > 0 -> SearchPanel.Results
    filtered > 0 -> SearchPanel.Filtered
    searching -> SearchPanel.Loading
    else -> SearchPanel.None
}
