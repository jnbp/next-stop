package io.github.jnbp.nextstop.ui

import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import org.junit.Assert.assertEquals
import org.junit.Test

/** rv139: the long press of the Plan B head ticks through the app's haptics, which follow "Haptik bei Bedienung". */
class PlanBReloadHapticTest {
    @Test
    fun planBReloadTicksThroughTheAppsHaptics() {
        // rv139: the long press of the Plan B head goes through the app's haptics (gated by the setting).
        val felt = mutableListOf<HapticFeedbackType>()
        val ticks = Ticks(object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                felt += hapticFeedbackType
            }
        })
        var reloads = 0
        ticks.longPressed { reloads++ }()
        assertEquals(listOf(HapticFeedbackType.LongPress), felt)
        assertEquals(1, reloads)
    }

    @Test
    fun planBReloadIsSilentWhileTheSettingIsOff() {
        // rv139 review: through the app's gate (as ProvideGatedHaptics gives it): nothing is felt
        // with "Haptik bei Bedienung" off, and the reload still happens.
        var on = false
        val played = mutableListOf<Int>()
        val ticks = Ticks(GatedHaptics(on = { on }, perform = { played += it }))
        var reloads = 0
        val longPress = ticks.longPressed { reloads++ }
        longPress()
        assertEquals(emptyList<Int>(), played)
        assertEquals(1, reloads)
        on = true
        longPress()
        assertEquals(listOf(hapticConstant(HapticStrength.Heavy)), played)
        assertEquals(2, reloads)
    }
}
