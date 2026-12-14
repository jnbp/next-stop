package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** The opening of a chart lasts until its journeys rest a moment, or a page loaded up front came, at most a few seconds. */
class ChartSettleTest {
    @Test
    fun aQuietMomentEndsTheOpening() {
        assertEquals(CHART_SETTLE_QUIET_MILLIS, chartSettleWait(0, pageOnWay = false))
        assertEquals(CHART_SETTLE_QUIET_MILLIS, chartSettleWait(1_200, pageOnWay = false))
    }

    @Test
    fun aPageOnItsWayIsWaitedForButNeverPastTheEnd() {
        assertEquals(CHART_SETTLE_MAX_MILLIS - 300, chartSettleWait(300, pageOnWay = true))
        assertEquals(200L, chartSettleWait(CHART_SETTLE_MAX_MILLIS - 200, pageOnWay = false))
        assertEquals(0L, chartSettleWait(CHART_SETTLE_MAX_MILLIS + 50, pageOnWay = true))
        assertEquals(0L, chartSettleWait(CHART_SETTLE_MAX_MILLIS, pageOnWay = false))
    }
}
