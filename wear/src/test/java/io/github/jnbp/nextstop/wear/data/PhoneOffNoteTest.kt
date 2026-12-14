package io.github.jnbp.nextstop.wear.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** rv189: the crossed-out phone of the start page, on by default, hidden with "Don't show again". */
class PhoneOffNoteTest {
    @Test
    fun onByDefault() {
        assertTrue(settingFlag(emptyMap(), WatchSettingKeys.PHONE_OFF_NOTE, default = true))
    }

    @Test
    fun hiddenStaysHiddenAfterStoring() {
        val off = withSetting(emptyMap(), WatchSettingKeys.PHONE_OFF_NOTE, "false", 1L)
        assertFalse(settingFlag(parseSettings(settingsJson(off)), WatchSettingKeys.PHONE_OFF_NOTE, default = true))
    }

    @Test
    fun theLaterChangeOnThePhoneBringsItBack() {
        val watch = withSetting(emptyMap(), WatchSettingKeys.PHONE_OFF_NOTE, "false", 1L)
        val phone = withSetting(emptyMap(), WatchSettingKeys.PHONE_OFF_NOTE, "true", 2L)
        assertTrue(settingFlag(mergeSettings(watch, phone), WatchSettingKeys.PHONE_OFF_NOTE, default = true))
    }

    @Test
    fun theKeyIsTheOneThePhoneUses() {
        assertEquals("phoneOffNote", WatchSettingKeys.PHONE_OFF_NOTE)
    }
}
