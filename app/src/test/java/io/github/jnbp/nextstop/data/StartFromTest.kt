package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** The setting "Start „Von“ beim App-Start". */
class StartFromTest {
    @Test
    fun defaultIsTheNearestStopAsBefore() {
        assertEquals(StartFrom.NearestStop, startFromOf(null))
        assertEquals(StartFrom.NearestStop, startFromOf("something else"))
        assertEquals(StartFromNow.NearestStop, startFromNow(StartFrom.NearestStop, chosen = false, positionKnown = true))
        assertEquals(StartFromNow.NearestStop, startFromNow(StartFrom.NearestStop, chosen = false, positionKnown = false))
    }

    @Test
    fun storedNamesComeBack() {
        StartFrom.entries.forEach { assertEquals(it, startFromOf(it.name)) }
    }

    @Test
    fun emptyStaysEmptyUntilChosen() {
        assertEquals(StartFromNow.Empty, startFromNow(StartFrom.Empty, chosen = false, positionKnown = true))
        assertEquals(StartFromNow.Empty, startFromNow(StartFrom.Empty, chosen = false, positionKnown = false))
        assertEquals(StartFromNow.Chosen, startFromNow(StartFrom.Empty, chosen = true, positionKnown = false))
    }

    @Test
    fun currentLocationNeedsARealPosition() {
        assertEquals(StartFromNow.CurrentLocation, startFromNow(StartFrom.CurrentLocation, chosen = false, positionKnown = true))
        assertEquals(StartFromNow.NearestStop, startFromNow(StartFrom.CurrentLocation, chosen = false, positionKnown = false))
    }

    @Test
    fun aChosenStartAlwaysWins() {
        StartFrom.entries.forEach { setting ->
            assertEquals(StartFromNow.Chosen, startFromNow(setting, chosen = true, positionKnown = true))
        }
    }
}
