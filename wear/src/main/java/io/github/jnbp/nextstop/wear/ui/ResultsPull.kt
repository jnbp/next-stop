package io.github.jnbp.nextstop.wear.ui

/*
 * The journey results under a pulled search (r42wear, r42rev): the results shown stay while the
 * pull searches again, but only those of this very search (start, destination and level): a new
 * level chosen meanwhile shows its skeletons, never the journeys of the old level under the new
 * chip. A pulled search that fails keeps the results it stayed over, with the problem above them.
 */

/**
 * True when the results shown ([shownCount] journeys, found for [shownFor]) stay over a search
 * for [searchFor]: it was [pulled], something is shown and it was found for the same search.
 */
fun resultsStayOverPull(pulled: Boolean, shownFor: Any?, searchFor: Any?, shownCount: Int): Boolean =
    pulled && shownCount > 0 && shownFor != null && shownFor == searchFor
