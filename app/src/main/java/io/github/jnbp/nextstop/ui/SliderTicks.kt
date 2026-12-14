package io.github.jnbp.nextstop.ui

/** Which haptic tick a slider gives for a change of its value; [None] stays silent. */
enum class SliderTick { None, Step, Strong }

/** The least time between two light ticks of a drag, so a fast drag does not buzz. */
const val SLIDER_TICK_GAP_MS = 30L

/**
 * The tick for a slider whose step index went from [from] to [to] (0..[lastIndex]) at [nowMs],
 * the last tick having been at [lastTickMs] (or null). A change of step gives a light [Step]
 * tick, at most one per [SLIDER_TICK_GAP_MS]; reaching either end, or any step when
 * [everyStepStrong] (named levels), gives a [Strong] tick that is never held back by the gap.
 * No change of step gives [None].
 */
fun sliderTick(
    from: Int,
    to: Int,
    lastIndex: Int,
    nowMs: Long,
    lastTickMs: Long?,
    everyStepStrong: Boolean = false,
): SliderTick {
    if (from == to) return SliderTick.None
    if (everyStepStrong || to == 0 || to == lastIndex) return SliderTick.Strong
    if (lastTickMs != null && nowMs - lastTickMs < SLIDER_TICK_GAP_MS) return SliderTick.None
    return SliderTick.Step
}
