package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.Leg
import java.time.OffsetDateTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What runs again and again on a followed trip rests where nothing can come of it. */
class DataPaceTest {
    private val base = OffsetDateTime.of(2026, 12, 20, 6, 0, 0, 0, ZoneOffset.ofHours(1))
    private val now = base.toInstant().toEpochMilli()
    private val minute = 60_000L

    private fun leg(from: Long, to: Long) = Leg(
        line = "ICE 1", product = "express", walking = false, from = "A", to = "B",
        departure = base.plusMinutes(from), plannedDeparture = null, arrival = base.plusMinutes(to), plannedArrival = null,
        departurePlatform = null, arrivalPlatform = null, direction = null, cancelled = false,
    )

    @Test
    fun theWatchForAFasterWayRestsInTheMiddleOfALongRide() {
        val long = Journey(legs = listOf(leg(-60, 240), leg(260, 400)))
        assertTrue(changeFar(long, now))
        assertFalse(changeFar(long, now + 200 * minute))
        // Not begun yet, or nearly there: the usual pace.
        assertFalse(changeFar(Journey(legs = listOf(leg(70, 400))), now))
        assertFalse(changeFar(Journey(legs = listOf(leg(-60, 30))), now))
        assertEquals(FASTER_FAR_ROUND_MILLIS, fasterRoundMillis(false, foreground = false, far = true))
        assertEquals(FASTER_CALM_ROUND_MILLIS, fasterRoundMillis(false, foreground = true, far = true))
        assertEquals(FASTER_CALM_ROUND_MILLIS, fasterRoundMillis(false, foreground = false))
    }

    @Test
    fun theConnectionsOfAFarChangeComeLessOften() {
        assertEquals(45_000L, offerRefreshMillis(45_000L, now + 10 * minute, now))
        assertEquals(45_000L, offerRefreshMillis(45_000L, now - minute, now))
        assertEquals(2 * minute, offerRefreshMillis(45_000L, now + 40 * minute, now))
        assertEquals(5 * minute, offerRefreshMillis(45_000L, now + 180 * minute, now))
        assertEquals(6 * minute, offerRefreshMillis(6 * minute, now + 180 * minute, now))
    }

    @Test
    fun smallStepsOfAFollowingMapWaitForTheRoundOnMobileData() {
        assertEquals(600L, vehicleWaitMillis(0.1, 3_000L, metered = false))
        assertEquals(600L, vehicleWaitMillis(null, 3_000L, metered = true))
        assertEquals(600L, vehicleWaitMillis(0.5, 3_000L, metered = true))
        assertEquals(27_000L, vehicleWaitMillis(0.1, 3_000L, metered = true))
        assertEquals(600L, vehicleWaitMillis(0.1, 60_000L, metered = true))
        assertEquals(30_000L, vehicleRoundMillis(15_000L, metered = true))
        assertEquals(15_000L, vehicleRoundMillis(15_000L, metered = false))
    }

    @Test
    fun aViewZoomedOutAsksAtOnceAndOnlyAnAnswerCounts() {
        val loaded = VehicleView(52.5, 13.4, 0.1, 0.1)
        assertEquals(0.1, vehicleSteps(loaded, loaded.copy(latitude = 52.51))!!, 1e-6)
        assertEquals(null, vehicleSteps(loaded, loaded.copy(high = 0.15, wide = 0.15)))
        val loads = VehicleLoads()
        assertEquals(600L, loads.wait(MapTier.District, loaded, metered = true, nowMillis = 3_000L))
        loads.note(MapTier.District, loaded, 0L)
        assertEquals(27_000L, loads.wait(MapTier.District, loaded, metered = true, nowMillis = 3_000L))
        assertEquals(600L, loads.wait(MapTier.City, loaded, metered = true, nowMillis = 3_000L))
    }
}
