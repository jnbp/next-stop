package io.github.jnbp.nextstop.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** rv154: the connections list loads later ones at its end, as the chart does. */
class ListLaterTest {
    private val first = listOf("a", "b", "c")

    @Test
    fun nearTheEndWithinHalfAScreen() {
        assertTrue(listNearEnd(value = 900, max = 1000, viewport = 400))
        assertFalse(listNearEnd(value = 500, max = 1000, viewport = 400))
        // A list that cannot scroll is at its end.
        assertTrue(listNearEnd(value = 0, max = 0, viewport = 400))
    }

    @Test
    fun onlyTheUsersScrollAsksAndOncePerEnd() {
        val pager = ListLaterPager()
        // Laid out at its end without a scroll: nothing is asked (battery).
        assertFalse(pager.scrolled(nearEnd = true, userScrolling = false, shown = first))
        assertTrue(pager.scrolled(nearEnd = false, userScrolling = true, shown = first).not())
        assertTrue(pager.scrolled(nearEnd = true, userScrolling = true, shown = first))
        // On its way: frames spent at the end ask nothing more.
        assertFalse(pager.scrolled(nearEnd = true, userScrolling = true, shown = first))
        assertEquals(ListEnd.Loading, pager.end(loading = false))
    }

    @Test
    fun aListThatStartsNearItsEndAsksWithTheFirstScroll() {
        val pager = ListLaterPager()
        assertFalse(pager.scrolled(nearEnd = true, userScrolling = false, shown = first))
        assertTrue(pager.scrolled(nearEnd = true, userScrolling = true, shown = first))
    }

    @Test
    fun aPageWithNewOnesEndsTheAskAndTheNextEndAsksAgain() {
        val pager = ListLaterPager()
        assertTrue(pager.scrolled(true, true, first))
        val after = first + listOf("d", "e")
        assertFalse(pager.pageEnded(PageOutcome.Added, after))
        assertEquals(ListEnd.More, pager.end(false))
        assertFalse(pager.scrolled(false, true, after))
        assertTrue(pager.scrolled(true, true, after))
    }

    @Test
    fun hiddenOnlyPagesAreFollowedAtOnceThenTheRowAsksForATap() {
        val pager = ListLaterPager()
        assertTrue(pager.scrolled(true, true, first))
        // The page brought only connections the transfer level hides: the next comes at once.
        repeat(EDGE_CHAIN_PAGES) { assertTrue(pager.pageEnded(PageOutcome.Added, first)) }
        assertFalse(pager.pageEnded(PageOutcome.Added, first))
        assertEquals(ListEnd.More, pager.end(false))
        assertTrue(pager.tapped(first))
    }

    @Test
    fun aFailureIsSaidAndATapRetries() {
        val pager = ListLaterPager()
        assertTrue(pager.scrolled(true, true, first))
        assertFalse(pager.pageEnded(PageOutcome.Failed, first))
        assertEquals(ListEnd.Failed, pager.end(false))
        assertTrue(pager.tapped(first))
        assertEquals(ListEnd.Loading, pager.end(false))
    }

    @Test
    fun theEndOfTheSourceStopsAskingUntilTheEndChanges() {
        val pager = ListLaterPager()
        assertTrue(pager.scrolled(true, true, first))
        assertFalse(pager.pageEnded(PageOutcome.End, first))
        assertEquals(ListEnd.End, pager.end(false))
        assertFalse(pager.scrolled(false, true, first))
        assertFalse(pager.scrolled(true, true, first))
        // A new search ends elsewhere: the list asks again.
        val other = listOf("x", "y")
        assertTrue(pager.scrolled(true, true, other))
    }

    @Test
    fun nothingAskedIsForgotten() {
        val pager = ListLaterPager()
        assertTrue(pager.scrolled(true, true, first))
        pager.notAsked()
        assertEquals(ListEnd.More, pager.end(false))
    }

    @Test
    fun theOverviewListIsGivenTheLaterPages() {
        val dir = listOf(File("app/src/main/java/io/github/jnbp/nextstop/ui"), File("src/main/java/io/github/jnbp/nextstop/ui")).first { it.isDirectory }
        val connections = File(dir, "Connections.kt").readText()
        val overviewList = connections.substringAfter("val upcoming = listedJourneys(").substringBefore("modifier = Modifier.fillMaxSize().onSizeChanged")
        assertTrue(overviewList.contains("later = ListLater(loading = edges.loadingLater, result = edges.later, load = onLoadLater)"))
    }
}
