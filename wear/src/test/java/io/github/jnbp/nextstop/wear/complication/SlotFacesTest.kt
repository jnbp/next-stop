package io.github.jnbp.nextstop.wear.complication

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** r48tile: what a short slot or a ring shows in every state, and that none is a bare clock time. */
class SlotFacesTest {
    private val app = 1
    private val own = 2

    /** The countdowns a slot can show: minutes, now, an hour or more ahead. */
    private val countdowns = listOf(4L to 0L, 0L to 0L, null to 1L, null to 13L)
        .map { (minutes, hours) -> slotCountdownLabel(minutes, hours, "%d′", "%dh") }

    /** Every state of the complications with its slot and the icon its slide has (null: none). */
    private val states: List<Triple<String, SlotText, Boolean>> = listOf(
        Triple("departure", departureSlot("204"), false),
        Triple("departure without a line", departureSlot(" "), false),
        Triple("way home (automatic)", waySlot("Heim"), false),
        Triple("way to work", waySlot("Arbeit"), false),
        Triple("usual way", waySlot("Alexanderplatz"), false),
        Triple("connection home", waySlot("U2›S41"), true),
        Triple("connection home on foot", waySlot("Zu Fuß"), true),
        Triple("trip (automatic)", tripSlot(auto = true, line = "U2"), true),
        Triple("trip (automatic) on foot", tripSlot(auto = true, line = null), true),
        Triple("trip (companion)", tripSlot(auto = false, line = "U2"), true),
        Triple("leave for an appointment", leaveSlot("los"), false),
        Triple("appointment without a way", appointmentSlot("Termin", "17:59"), true),
        Triple("no departures", messageSlot("Hbf", hasIcon = true), true),
        Triple("no departures, no compact name", messageSlot("", hasIcon = true), true),
        Triple("no position, nothing chosen, no trip", messageSlot(null, hasIcon = true), true),
        Triple("times run out", SlotText(null, "Hbf"), true),
        Triple("disruptions", SlotText("Hbf", "1"), true),
        Triple("quick start", SlotText(null, "Route"), true),
    )

    /** [check] for every state, countdown and icon the face may get (none, the app's, the state's own). */
    private fun everyFace(check: (String, SlotShown<Int>) -> Unit) {
        states.forEach { (name, slot, hasIcon) ->
            val icons = if (hasIcon) listOf(app, own) else listOf<Int?>(null)
            countdowns.forEach { countdown -> icons.forEach { icon -> check(name, slotShown(slot, countdown, icon, app)) } }
        }
    }

    @Test
    fun noStateShowsAClockTimeWithoutItsWord() {
        everyFace { name, shown ->
            if (isClockText(shown.text)) assertNotNull("$name: ${shown.text} without a title", shown.title)
        }
    }

    @Test
    fun everyStateSaysWhatItsValueIs() {
        // A title or an icon beside every text; a departure always has its line where it is known.
        everyFace { name, shown ->
            if (name != "departure without a line") assertTrue("$name: nothing beside ${shown.text}", shown.title != null || shown.icon != null)
            assertFalse("$name: a placeholder is left", shown.text.contains(COUNTDOWN))
            assertFalse("$name: an icon and a title", shown.title != null && shown.icon != null)
        }
    }

    @Test
    fun aDepartureIsItsLineAboveTheMinutes() {
        assertEquals(SlotShown<Int>("204", "4′", null), slotShown(departureSlot("204"), "4′", null, app))
        assertEquals(SlotShown<Int>("204", "0′", null), slotShown(departureSlot("204"), "0′", null, app))
        assertEquals(SlotShown<Int>("204", "2h", null), slotShown(departureSlot("204"), "2h", null, app))
        // The app's own icon gives way to the line.
        assertEquals(SlotShown<Int>("M10", "4′", null), slotShown(departureSlot("M10"), "4′", app, app))
    }

    @Test
    fun theWaysNameTheirDestinationOrLines() {
        assertEquals(SlotShown<Int>("Heim", "6′", null), slotShown(waySlot("Heim"), "6′", null, app))
        assertEquals(SlotShown<Int>("Arbeit", "6′", null), slotShown(waySlot("Arbeit"), "6′", null, app))
        // The connection home: the lines by default, the house where the icons of the states are chosen.
        assertEquals(SlotShown("U2›S41", "7′", null), slotShown(waySlot("U2›S41"), "7′", app, app))
        assertEquals(SlotShown(null, "7′", own), slotShown(waySlot("U2›S41"), "7′", own, app))
    }

    @Test
    fun theTripShowsItsMinutesBesideTheLineOrTheIcon() {
        assertEquals(SlotShown("U2", "3′", null), slotShown(tripSlot(true, "U2"), "3′", app, app))
        assertEquals(SlotShown(null, "3′", own), slotShown(tripSlot(true, "U2"), "3′", own, app))
        assertEquals(SlotShown(null, "3′", app), slotShown(tripSlot(false, "U2"), "3′", app, app))
        assertEquals(SlotShown(null, "3′", app), slotShown(tripSlot(true, null), "3′", app, app))
    }

    @Test
    fun anAppointmentCountsDownToLeavingAndItsStartKeepsItsWord() {
        assertEquals(SlotShown<Int>("los", "12′", null), slotShown(leaveSlot("los"), "12′", null, app))
        assertEquals(SlotShown<Int>("los", "0′", null), slotShown(leaveSlot("los"), "0′", null, app))
        // The start is a clock time: "Termin" stays above it even where an icon would win.
        assertEquals(SlotShown<Int>("Termin", "17:59", null), slotShown(appointmentSlot("Termin", "17:59"), "", own, app))
        assertEquals(SlotShown<Int>("Termin", "17:59", null), slotShown(appointmentSlot("Termin", "17:59"), "", app, app))
    }

    @Test
    fun aStateWithoutATimeShowsANameOrADashBesideItsIcon() {
        assertEquals("Hbf", messageSlot("Hbf", hasIcon = true).text)
        assertEquals("", messageSlot("", hasIcon = true).text)
        assertEquals(SLOT_DASH, messageSlot("", hasIcon = false).text)
        assertEquals(SLOT_DASH, messageSlot(null, hasIcon = true).text)
    }

    @Test
    fun clockTimesAreToldFromCountdowns() {
        listOf("17:59", "7:05", " 0:00 ", "17.59").forEach { assertTrue(it, isClockText(it)) }
        listOf("4′", "0′", "jetzt", "2h", "204", "U2›S41", "–", "", "1").forEach { assertFalse(it, isClockText(it)) }
    }
}
