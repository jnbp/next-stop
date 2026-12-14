package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** The colour of a change follows its level; only a very long wait is sand. */
class WaitToneTest {
    private fun tone(minutes: Long, need: Long, tightness: Tightness = spareTightness(minutes - need)) =
        waitTone(tightness, minutes, need)

    @Test
    fun sprintAndKnappFollowTheTightness() {
        assertEquals(WaitTone.Sprint, tone(4, 6))
        assertEquals(WaitTone.Tight, tone(3, 3))
        // The journey's own rating wins over the minutes for these two, even with a long wait.
        assertEquals(WaitTone.Sprint, waitTone(Tightness.VeryRisky, 30, 3))
        assertEquals(WaitTone.Tight, waitTone(Tightness.Risky, 30, 3))
    }

    @Test
    fun relaxedIsGreenAndNormalIsNeutralWhateverTheMinutes() {
        // The owner saw one "normal" chip white and one green: a level has one colour.
        for (minutes in 0L..(3 + TONE_LONG_WAIT)) {
            assertEquals(WaitTone.Comfortable, waitTone(Tightness.Comfortable, minutes, 3))
            assertEquals(WaitTone.Neutral, waitTone(Tightness.Tight, minutes, 3))
        }
        // Formerly a long walk with room or a normal change with spare could turn green or grey.
        assertEquals(WaitTone.Comfortable, waitTone(Tightness.Comfortable, 14, 6))
        assertEquals(WaitTone.Neutral, waitTone(Tightness.Tight, 11, 3))
    }

    @Test
    fun aLongWaitIsSandNotGreen() {
        assertEquals(WaitTone.Neutral, waitTone(Tightness.Tight, 3 + TONE_LONG_WAIT, 3))
        assertEquals(WaitTone.LongWait, tone(3 + TONE_LONG_WAIT + 1, 3))
        assertEquals(WaitTone.LongWait, tone(40, 3))
        assertEquals(WaitTone.LongWait, tone(40, 1))
        assertEquals(WaitTone.LongWait, waitTone(Tightness.Tight, 40, 3))
    }

    @Test
    fun theToneMatchesTheLevelOfEveryTightness() {
        val expected = mapOf(
            Tightness.Comfortable to WaitTone.Comfortable,
            Tightness.Tight to WaitTone.Neutral,
            Tightness.Risky to WaitTone.Tight,
            Tightness.VeryRisky to WaitTone.Sprint,
        )
        for ((tightness, tone) in expected) assertEquals(tone, waitTone(tightness, 5, 3))
    }

    @Test
    fun theChangeTimeCarriesItsTone() {
        assertEquals(WaitTone.LongWait, ChangeTime(40, 3, Tightness.Comfortable).tone)
        assertEquals(WaitTone.Comfortable, ChangeTime(11, 3, Tightness.Comfortable).tone)
        assertEquals(WaitTone.Neutral, ChangeTime(11, 3, Tightness.Tight).tone)
        assertEquals(WaitTone.Sprint, ChangeTime(4, 6, Tightness.VeryRisky).tone)
    }
}
