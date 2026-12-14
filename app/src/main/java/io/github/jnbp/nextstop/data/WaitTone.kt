package io.github.jnbp.nextstop.data

/**
 * How a change is coloured where it is shown (choice tiles, change rows, the chart, the Live-Fahrt):
 * by its level, the same colour as the level chip of its journey (relaxed green, normal neutral,
 * knapp red, sprint purple; the owner 20.11.), so a "normal" change is never green in one place and
 * grey in another. Only a very long wait on the platform has its own calm sand with a clock.
 *
 * - [Sprint]: Tightness.VeryRisky, purple.
 * - [Tight]: knapp (Tightness.Risky), red.
 * - [Comfortable]: relaxed (Tightness.Comfortable), green.
 * - [Neutral]: normal (Tightness.Tight), grey.
 * - [LongWait]: a relaxed or normal change with a very long wait on the platform, sand.
 */
enum class WaitTone { Sprint, Tight, Comfortable, Neutral, LongWait }

/** Beyond this many minutes standing around (beyond what the change needs) the wait is long. */
const val TONE_LONG_WAIT = 15L

/**
 * The [WaitTone] of a change of [tightness] with [minutes] from the live arrival to the live
 * departure and [need] minutes needed for it (walk included; see [changeNeed]): the colour of
 * its level, except a relaxed or normal change with more than [TONE_LONG_WAIT] minutes left
 * beyond the need, which is a long wait.
 */
fun waitTone(tightness: Tightness, minutes: Long, need: Long): WaitTone = when (tightness) {
    Tightness.VeryRisky -> WaitTone.Sprint
    Tightness.Risky -> WaitTone.Tight
    else -> when {
        minutes - need > TONE_LONG_WAIT -> WaitTone.LongWait
        tightness == Tightness.Comfortable -> WaitTone.Comfortable
        else -> WaitTone.Neutral
    }
}

/** The [WaitTone] of this change time. */
val ChangeTime.tone: WaitTone get() = waitTone(tightness, minutes, need)
