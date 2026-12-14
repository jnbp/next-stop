package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** rv89: the card that asks for the calendar offers a calm way out before asking at all. */
class AppointmentAskTest {
    @Test
    fun beforeAskingAllowOrNoThanksAfterARefusalRemoveOrLater() {
        assertEquals(listOf(AppointmentAsk.Allow, AppointmentAsk.NoThanks), appointmentAskActions(denied = false))
        assertEquals(listOf(AppointmentAsk.Remove, AppointmentAsk.Later), appointmentAskActions(denied = true))
    }
}
