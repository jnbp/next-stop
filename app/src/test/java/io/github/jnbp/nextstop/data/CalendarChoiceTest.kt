package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CalendarChoiceTest {
    private fun cal(
        id: Long,
        name: String,
        account: String = "owner@example.org",
        owner: String = account,
        access: Int = 700,
        visible: Boolean = true,
        sync: Boolean = true,
    ) = DeviceCalendar(id, name, account, owner, access, 0, visible, sync)

    private val work = cal(1, "Work")
    private val second = cal(2, "Sport")
    private val shared = cal(3, "Shared calendar", owner = "someone.else@example.org", access = 700)
    private val holidays = cal(4, "Holidays", owner = "en.german#holiday@group.v.calendar.google.com", access = 200)
    private val birthdays = cal(5, "Birthdays", owner = "#contacts@group.v.calendar.google.com", access = 200)
    private val readOnly = cal(6, "Read only", access = 200)
    private val hidden = cal(7, "Hidden", visible = false)
    private val notSynced = cal(8, "Not synced", sync = false)
    private val all = listOf(work, second, shared, holidays, birthdays, readOnly, hidden, notSynced)

    @Test
    fun ownCalendarsByDefault() {
        assertEquals(setOf(1L, 2L), CalendarChoice.chosen(all, custom = false, stored = emptySet()))
    }

    @Test
    fun sharedHolidaysBirthdaysReadOnlyAreNotOwn() {
        assertFalse(CalendarChoice.isOwn(shared))
        assertFalse(CalendarChoice.isOwn(holidays))
        assertFalse(CalendarChoice.isOwn(birthdays))
        assertFalse(CalendarChoice.isOwn(readOnly))
        assertFalse(CalendarChoice.isOwn(hidden))
        assertFalse(CalendarChoice.isOwn(notSynced))
        assertTrue(CalendarChoice.isOwn(work))
    }

    @Test
    fun ownerMatchIgnoresCase() {
        assertTrue(CalendarChoice.isOwn(cal(9, "Mixed", account = "Owner@Example.org", owner = "owner@example.org")))
    }

    @Test
    fun customPickKeepsOnlyExistingIds() {
        assertEquals(setOf(3L), CalendarChoice.chosen(all, custom = true, stored = setOf(3L, 99L)))
    }

    @Test
    fun newOwnCalendarJoinsUntilCustomised() {
        val withNew = all + cal(10, "New own")
        assertTrue(10L in CalendarChoice.chosen(withNew, custom = false, stored = emptySet()))
        assertFalse(10L in CalendarChoice.chosen(withNew, custom = true, stored = setOf(1L)))
    }

    @Test
    fun toggling() {
        assertEquals(setOf(1L, 3L), CalendarChoice.toggled(setOf(1L), 3L, true))
        assertEquals(emptySet<Long>(), CalendarChoice.toggled(setOf(1L), 1L, false))
    }
}
