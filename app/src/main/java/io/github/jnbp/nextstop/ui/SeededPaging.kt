package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.mergeSearchPages
import java.time.OffsetDateTime

/**
 * rv157: connections that no search found. A trip opened from its plan, from an import or from a
 * page kept across the end of the process shows its one journey at once, without the references
 * to the pages before and after it. An edge without a reference is the end only when a search
 * said so ([searched]); otherwise a search around that departure is asked first, so the chart
 * never says "no earlier" or "no later connections" on a guess.
 */
internal enum class RefLessEdge { End, Search }

internal fun refLessEdge(searched: Boolean): RefLessEdge = if (searched) RefLessEdge.End else RefLessEdge.Search

/**
 * The [answer] of a search with the journey the view was opened with ([seeded]) kept in it: the
 * same rides found again stay the seeded copy (its id stays the picked one, see
 * mergeSearchPages), and a journey the search did not find again is not dropped.
 */
internal fun withSeeded(answer: List<Journey>, seeded: Journey?, now: OffsetDateTime? = null): List<Journey> =
    if (seeded == null) answer else mergeSearchPages(listOf(seeded), answer, now)

/**
 * Whether the badges at the two edges of the chart show at once: then they are drawn one above
 * the other (see EDGE_BADGE_SHIFT) instead of side by side, where on a narrow chart they meet.
 */
internal fun edgeBadgesStacked(earlierShown: Boolean, laterShown: Boolean): Boolean = earlierShown && laterShown
