package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.Stop
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class StopChipsRowTest {
    private fun stop(id: String, meters: Int?) = Stop(id = id, name = "Stop $id", latitude = null, longitude = null, distanceMeters = meters)

    @Test
    fun firstSetShowsAtOnce() {
        assertEquals(0L, stopChipsWait(0L, 5_000L))
    }

    @Test
    fun changesComeAtMostEveryInterval() {
        assertEquals(300L, stopChipsWait(1_000L, 1_100L))
        assertEquals(0L, stopChipsWait(1_000L, 1_400L))
        assertEquals(0L, stopChipsWait(1_000L, 9_000L))
    }

    @Test
    fun keysAreUniqueAndOrderKept() {
        val chips = steadyStopChips(emptyList(), listOf(stop("a", 100), stop("b", 200), stop("a", 50)))
        assertEquals(listOf("a", "b"), chips.map { it.id })
        assertEquals(100, chips[0].distanceMeters)
    }

    @Test
    fun smallMovesKeepTheShownDistance() {
        val shown = listOf(stop("a", 260), stop("b", 1_200))
        val next = steadyStopChips(shown, listOf(stop("a", 270), stop("b", 1_150)))
        assertEquals(listOf(260, 1_200), next.map { it.distanceMeters })
    }

    @Test
    fun clearMovesShowTheNewDistance() {
        val shown = listOf(stop("a", 260), stop("b", 1_200))
        val next = steadyStopChips(shown, listOf(stop("a", 300), stop("b", 1_400)))
        assertEquals(listOf(300, 1_400), next.map { it.distanceMeters })
    }

    @Test
    fun newAndLeavingStopsFollowTheInput() {
        val shown = listOf(stop("a", 100), stop("b", 200))
        val next = steadyStopChips(shown, listOf(stop("c", 80), stop("a", 105)))
        assertEquals(listOf("c", "a"), next.map { it.id })
        assertEquals(listOf(80, 100), next.map { it.distanceMeters })
    }

    @Test
    fun theRowIsKeyedAndAnimatedByItem() {
        val source = listOf(File("src/main/java/io/github/jnbp/nextstop/ui/StopChipsRow.kt"), File("app/src/main/java/io/github/jnbp/nextstop/ui/StopChipsRow.kt"))
            .first { it.exists() }.readText()
        assert(source.contains("key = { it.id }"))
        assert(source.contains("animateItem("))
        assert(source.contains("stopChipsWait("))
    }
}
