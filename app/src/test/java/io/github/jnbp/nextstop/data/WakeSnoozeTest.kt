package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** "Schlummern" of the wake-up alarm: two minutes, never later than a minute before getting off. */
class WakeSnoozeTest {
    private fun at(clock: String): OffsetDateTime = OffsetDateTime.parse("2026-01-01T$clock+01:00")

    private val target = WakeTarget("wake|nj1|Example B|x", 0, at("03:01:00"), at("03:11:00"), "Example B")

    @Test
    fun itRingsAgainTwoMinutesLaterButNeverTooLate() {
        assertEquals(at("03:03:00"), wakeSnoozeUntil(at("03:01:00"), at("03:11:00")))
        assertEquals(at("03:10:00"), wakeSnoozeUntil(at("03:08:00"), at("03:11:00")))
        // Two minutes would be past the last moment: then at that moment.
        assertEquals(at("03:10:00"), wakeSnoozeUntil(at("03:09:00"), at("03:11:00")))
        assertEquals(at("03:10:00"), wakeSnoozeUntil(at("03:09:45"), at("03:11:00")))
        // No time left: nothing to snooze.
        assertNull(wakeSnoozeUntil(at("03:09:46"), at("03:11:00")))
        assertNull(wakeSnoozeUntil(at("03:12:00"), at("03:11:00")))
        assertEquals(at("03:09:45"), wakeSnoozeBy(at("03:11:00")))
    }

    @Test
    fun theSnoozedRingWaitsAndComesAgain() {
        val snooze = WakeSnooze(target, at("03:03:00"))
        assertSame(WakeAction.None, wakeAction(listOf(target), emptySet(), null, at("03:01:00"), at("03:02:30"), snooze))
        assertEquals(at("03:03:00"), nextWakeLook(listOf(target), emptySet(), null, null, at("03:02:30"), snooze))
        val again = wakeAction(listOf(target), emptySet(), null, at("03:01:00"), at("03:03:00"), snooze)
        assertTrue(again is WakeAction.Ring && again.first)
        // "Ich bin wach" ends it, snoozed or not.
        assertSame(WakeAction.None, wakeAction(listOf(target), setOf(target.key), null, null, at("03:04:00"), snooze))
        assertNull(nextWakeLook(listOf(target), setOf(target.key), null, null, at("03:02:00"), snooze))
        // The snooze of one ride holds no other one back.
        val other = target.copy(key = "wake|other")
        assertTrue(wakeAction(listOf(other), emptySet(), null, null, at("03:02:00"), snooze) is WakeAction.Ring)
    }

    @Test
    fun anArrivalThatComesSoonerEndsTheSnoozeSooner() {
        val snooze = WakeSnooze(target, at("03:09:30"))
        val sooner = target.copy(arrival = at("03:10:00"))
        assertEquals(at("03:09:00"), wakeSnoozeEnd(snooze, sooner))
        assertTrue(wakeAction(listOf(sooner), emptySet(), null, null, at("03:09:00"), snooze) is WakeAction.Ring)
        // A later one keeps the two minutes chosen.
        assertEquals(at("03:09:30"), wakeSnoozeEnd(snooze, target.copy(arrival = at("03:20:00"))))
    }

    @Test
    fun theSnoozeOutlastsTheProcess() {
        val snooze = WakeSnooze(target, at("03:03:00"))
        assertEquals(snooze, wakeSnoozeOf(wakeSnoozeJson(snooze), at("03:02:00")))
        // Long over, none, or nothing to read.
        assertNull(wakeSnoozeOf(wakeSnoozeJson(snooze), at("03:14:00")))
        assertNull(wakeSnoozeOf(null, at("03:02:00")))
        assertNull(wakeSnoozeOf("{", at("03:02:00")))
        assertFalse(wakeSnoozeJson(snooze).isEmpty())
    }
}
