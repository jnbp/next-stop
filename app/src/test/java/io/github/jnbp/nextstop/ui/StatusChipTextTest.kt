package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The chip of the status bar: the number of the step card, short enough to be shown. */
class StatusChipTextTest {
    private fun chip(
        minutes: Long,
        arrived: Boolean = false,
        now: String = "jetzt",
        clock: String = "12:07",
        showsClock: (Long) -> Boolean = { heroShowsClock(it, false) },
    ) = statusChipText(arrived, minutes, now, { "$it′" }, showsClock) { clock }

    @Test
    fun minutesWhileTheStepIsNear() {
        assertEquals("5′", chip(5))
        assertEquals("1′", chip(1))
        assertEquals("59′", chip(59))
    }

    @Test
    fun nowUnderAMinute() {
        assertEquals("jetzt", chip(0))
        assertEquals("now", chip(0, now = "now"))
    }

    @Test
    fun clockTimeFromTheHourOn() {
        assertEquals("12:07", chip(60))
        assertEquals("12:07", chip(59, showsClock = { heroShowsClock(it, true) }))
    }

    @Test
    fun nothingOnceArrived() {
        assertNull(chip(5, arrived = true))
        assertNull(chip(0, arrived = true))
    }

    @Test
    fun textThatWouldNotFitIsLeftOut() {
        assertNull(chip(0, now = "right now!"))
        assertNull(chip(0, now = "  "))
        assertEquals("sofort", chip(0, now = " sofort "))
    }

    @Test
    fun neverLongerThanTheChipAllows() {
        for (minutes in 0L..600L) {
            val text = chip(minutes) ?: continue
            assertTrue(text, text.length <= STATUS_CHIP_MAX_CHARS)
        }
    }

    @Test
    fun theStepTimeStaysTheFallbackWhenTheTextIsLeftOut() {
        // "12:07 PM" does not fit the chip: no text, but the time of the step is still given.
        assertNull(chip(60, clock = "12:07 PM"))
        assertTrue(statusChipShowsWhen(arrived = false))
        assertFalse(statusChipShowsWhen(arrived = true))
    }
}
