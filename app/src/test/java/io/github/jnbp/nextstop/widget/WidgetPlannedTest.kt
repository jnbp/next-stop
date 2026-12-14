package io.github.jnbp.nextstop.widget

import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.PlannedTrip
import io.github.jnbp.nextstop.data.Stop
import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** rv88plan: which planned trip the trip and automatic widgets count down to. Public stations only. */
class WidgetPlannedTest {
    private fun t(hm: String, day: Int = 9): OffsetDateTime = OffsetDateTime.parse("2026-12-%02dT$hm:00+01:00".format(day))
    private val berlinHbf = Stop("de-DELFI_de:11000:900003201", "Berlin Hbf", 52.5251, 13.3694, null)
    private val potsdam = Stop("de-DELFI_de:12054:900230999", "Potsdam Hbf", 52.3917, 13.0668, null)

    private fun trip(id: String, leaves: OffsetDateTime): PlannedTrip {
        val ride = Leg(
            "RE1", "regional", false, berlinHbf.name, potsdam.name, leaves, leaves, leaves.plusMinutes(30), leaves.plusMinutes(30),
            null, null, potsdam.name, false, fromPlace = berlinHbf, toPlace = potsdam, tripId = "re1-$id", realtime = true,
        )
        return PlannedTrip(id, Journey(listOf(ride)), berlinHbf.name, potsdam.name, leaves, 10)
    }

    @Test
    fun theTripWidgetLooksADayAheadTheAutomaticTwoHours() {
        val trips = listOf(trip("tomorrow", t("07:40", day = 10)))
        assertEquals("tomorrow", widgetPlannedTrip(WidgetKind.Trip, trips, t("21:00"))?.id)
        assertNull(widgetPlannedTrip(WidgetKind.Auto, trips, t("21:00")))
        assertEquals("tomorrow", widgetPlannedTrip(WidgetKind.Auto, trips, t("06:00", day = 10))?.id)
        assertNull(widgetPlannedTrip(WidgetKind.Departures, trips, t("06:00", day = 10)))
    }
}
