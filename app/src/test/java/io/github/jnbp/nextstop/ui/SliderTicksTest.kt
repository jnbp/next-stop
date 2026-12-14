package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class SliderTicksTest {
    @Test fun noChangeIsSilent() = assertEquals(SliderTick.None, sliderTick(3, 3, 10, 1000, null))

    @Test fun aStepGivesALightTick() = assertEquals(SliderTick.Step, sliderTick(3, 4, 10, 1000, null))

    @Test fun fastStepsAreRateLimited() {
        assertEquals(SliderTick.None, sliderTick(3, 4, 10, 1010, 1000))
        assertEquals(SliderTick.Step, sliderTick(3, 4, 10, 1030, 1000))
    }

    @Test fun theEndsGiveAStrongTickEvenWhenFast() {
        assertEquals(SliderTick.Strong, sliderTick(1, 0, 10, 1005, 1000))
        assertEquals(SliderTick.Strong, sliderTick(9, 10, 10, 1005, 1000))
    }

    @Test fun namedLevelsAreAlwaysStrong() {
        assertEquals(SliderTick.Strong, sliderTick(0, 1, 3, 1005, 1000, everyStepStrong = true))
        assertEquals(SliderTick.None, sliderTick(2, 2, 3, 1005, 1000, everyStepStrong = true))
    }

    @Test fun aJumpOverSeveralStepsIsOneTick() = assertEquals(SliderTick.Step, sliderTick(2, 6, 10, 1000, null))
}
