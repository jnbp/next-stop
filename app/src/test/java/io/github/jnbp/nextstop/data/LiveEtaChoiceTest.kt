package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Variant A of the live trip's arrival: when the own estimate is the main time, the extra line, the offer to replan. */
class LiveEtaChoiceTest {
    private fun at(clock: String): OffsetDateTime = OffsetDateTime.parse("2026-01-01T$clock+01:00")

    private val now = at("16:50:00")

    private fun reason(
        own: String,
        provider: String,
        realtime: Boolean = true,
        ahead: Boolean = false,
        discarded: Boolean = false,
        diverted: Boolean = false,
        implausible: Boolean = false,
    ) = ownEtaReason(at(own), at(provider), now, realtime, ahead, discarded, diverted, implausible)

    private fun onBoard(own: String, provider: String, reason: OwnEtaReason? = null, estimated: Boolean = reason != null) = RideState(
        "j", RideStage.OnBoard, 1, 1, at(own), byPosition = true, estimated = estimated,
        providerTime = at(provider), ownReason = reason,
    )

    @Test
    fun goodLiveTimesStayTheMainTimeWithoutApprox() {
        // 3 min apart, 16 min ahead: the provider's time, no "ca.".
        assertNull(reason("17:06:00", "17:03:00"))
        assertNull(reason("17:03:50", "17:03:00"))
    }

    @Test
    fun theOwnEstimateLeadsOnlyWithAReason() {
        assertEquals(OwnEtaReason.NoRealtime, reason("17:06:00", "17:02:00", realtime = false))
        assertEquals(OwnEtaReason.AheadOfLive, reason("17:06:00", "17:12:00", ahead = true))
        assertEquals(OwnEtaReason.Discarded, reason("17:06:00", "17:12:00", discarded = true))
        assertEquals(OwnEtaReason.Diverted, reason("17:06:00", "17:06:00", diverted = true))
        assertEquals(OwnEtaReason.Implausible, reason("17:06:00", "17:06:00", implausible = true))
        // Live time already past, or "now", while the position has minutes left: it does not match.
        assertEquals(OwnEtaReason.Discarded, reason("16:58:00", "16:49:00"))
        assertEquals(OwnEtaReason.Discarded, reason("16:55:00", "16:50:40"))
        assertNull(reason("17:05:00", "17:04:00"))
        // The last ~4 minutes.
        assertEquals(OwnEtaReason.Final, reason("16:54:00", "16:52:30"))
        assertNull(reason("16:54:30", "16:52:30"))
        // A reason, both within the same minute: the own time leads, "ca." is up to RideState.estimated.
        assertEquals(OwnEtaReason.NoRealtime, reason("17:02:40", "17:02:00", realtime = false))
        assertEquals(OwnEtaReason.Final, reason("16:53:20", "16:53:00"))
    }

    @Test
    fun theShownStateHasTheProviderTimeWithoutReason() {
        val state = onBoard("17:06:00", "17:03:00", estimated = true)
        val shown = state.shown()
        assertEquals(at("17:03:00"), shown.time)
        assertFalse(shown.estimated)
        // The own estimate itself stays for reminders and the wake-up alarm.
        assertEquals(at("17:06:00"), state.time)
        val own = onBoard("17:06:00", "17:02:00", OwnEtaReason.NoRealtime)
        assertSame(own, own.shown())
        assertTrue(own.shown().estimated)
        // Within the minute: the own time, without "ca." (as rel030 did).
        val same = onBoard("16:53:20", "16:53:00", OwnEtaReason.Final, estimated = false)
        assertSame(same, same.shown())
        assertFalse(same.shown().estimated)
        // Off board nothing changes.
        val walking = RideState("j", RideStage.Walking, 2, 2, at("17:10:00"), byPosition = true, providerTime = at("17:08:00"))
        assertSame(walking, walking.shown())
    }

    @Test
    fun theExtraLine() {
        assertEquals(EtaExtra(EtaExtraKind.ByGps, at("17:06:00")), etaExtra(onBoard("17:06:00", "17:04:00", estimated = true)))
        // Less than 2 min apart: no extra line.
        assertNull(etaExtra(onBoard("17:05:30", "17:04:00", estimated = true)))
        assertEquals(EtaExtra(EtaExtraKind.Timetable, at("17:02:00")), etaExtra(onBoard("17:06:00", "17:02:00", OwnEtaReason.NoRealtime)))
        assertEquals(EtaExtra(EtaExtraKind.LiveLags, at("17:12:00")), etaExtra(onBoard("17:06:00", "17:12:00", OwnEtaReason.AheadOfLive)))
        assertEquals(EtaExtra(EtaExtraKind.LiveOff, at("17:12:00")), etaExtra(onBoard("17:06:00", "17:12:00", OwnEtaReason.Discarded)))
        assertEquals(EtaExtra(EtaExtraKind.Diversion, null), etaExtra(onBoard("17:06:00", "17:06:00", OwnEtaReason.Diverted)))
        assertNull(etaExtra(onBoard("17:06:00", "17:06:00", OwnEtaReason.Implausible)))
        assertEquals(EtaExtra(EtaExtraKind.Live, at("16:56:00")), etaExtra(onBoard("16:53:00", "16:56:00", OwnEtaReason.Final)))
        assertNull(etaExtra(onBoard("16:53:00", "16:54:00", OwnEtaReason.Final)))
        // Not by position: nothing.
        assertNull(etaExtra(onBoard("17:06:00", "17:02:00").copy(byPosition = false)))
    }

    @Test
    fun theReplanOfferAppearsWhenTheGpsArrivalIsLaterOrTheChangeBreaks() {
        val late = onBoard("17:06:00", "17:04:00", estimated = true)
        assertEquals(at("17:06:00"), gpsReplanFrom(late, changeAfter = true, changeWorksByOwn = true, changeWorksByProvider = true))
        // No change after the ride: nothing to recalculate.
        assertNull(gpsReplanFrom(late, changeAfter = false, changeWorksByOwn = true, changeWorksByProvider = true))
        // Earlier by GPS: no offer.
        assertNull(gpsReplanFrom(onBoard("17:02:00", "17:04:00", estimated = true), true, true, true))
        // 1 min later, but the change breaks by the GPS arrival only.
        val tight = onBoard("17:05:00", "17:04:00")
        assertNull(gpsReplanFrom(tight, true, changeWorksByOwn = true, changeWorksByProvider = true))
        assertEquals(at("17:05:00"), gpsReplanFrom(tight, true, changeWorksByOwn = false, changeWorksByProvider = true))
        // Broken by both: that is the rescue's matter (#98), not this offer.
        assertNull(gpsReplanFrom(tight, true, changeWorksByOwn = false, changeWorksByProvider = false))
        // 3 min later, but broken by the shown time already: the rescue's matter (#98), no second offer.
        assertNull(gpsReplanFrom(late, true, changeWorksByOwn = false, changeWorksByProvider = false))
        // Where the own estimate is the main time already (no live times), the card, the rescue and
        // the ways offered go by it: nothing is later than shown, nothing to recalculate.
        assertNull(gpsReplanFrom(onBoard("17:06:00", "17:02:00", OwnEtaReason.NoRealtime), true, true, true))
    }

    @Test
    fun theVehicleOffItsLiveTimesAtItsPositionIsAReason() {
        fun lagged(own: String, provider: String, lag: Long?) =
            ownEtaReason(at(own), at(provider), now, realtime = true, aheadOfLive = false, realtimeDiscarded = false, diverted = false, providerEstimated = false, liveLagSeconds = lag)
        // Frozen live times: the vehicle 4 min behind them where it is, the own arrival 3 min later.
        assertEquals(OwnEtaReason.Discarded, lagged("17:06:00", "17:03:00", 240))
        // Ahead of them on a long ride (#216 without the boarding sign): 8 min ahead, 7 min earlier.
        assertEquals(OwnEtaReason.AheadOfLive, lagged("17:05:00", "17:12:00", -480))
        // Less than 2 min off at the position, or the own arrival not off the same way: the live time holds.
        assertNull(lagged("17:06:00", "17:03:00", 90))
        assertNull(lagged("17:03:40", "17:03:00", 240))
        assertNull(lagged("17:06:00", "17:03:00", -240))
        assertNull(lagged("17:06:00", "17:03:00", null))
        assertEquals(1, livePositionLag(at("17:06:00"), at("17:03:00"), 120))
        assertEquals(0, livePositionLag(at("17:06:00"), at("17:03:00"), 119))
        assertEquals(-1, livePositionLag(at("17:01:00"), at("17:03:00"), -150))
    }

    @Test
    fun theAutomaticCheckRunsOncePerChangeAndNeverLoops() {
        val gate = GpsReplanGate()
        val t0 = 1_000_000L
        assertTrue(gate.take("j|2", at("17:06:00"), t0))
        // The next rounds of the refresh: nothing again.
        assertFalse(gate.take("j|2", at("17:06:00"), t0 + 30_000))
        assertFalse(gate.take("j|2", at("17:07:00"), t0 + 150_000))
        // Another change of the same trip is its own.
        assertTrue(gate.take("j|4", at("17:30:00"), t0 + 30_000))
        // The GPS arrival moved on by 2 more minutes, 2 minutes later: once more.
        assertFalse(gate.take("j|2", at("17:08:00"), t0 + 60_000))
        assertTrue(gate.take("j|2", at("17:08:00"), t0 + 121_000))
        assertFalse(gate.take("j|2", at("17:08:30"), t0 + 300_000))
    }
}
