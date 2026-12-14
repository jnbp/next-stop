package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * rv147: the sheet of an imported trip showed its trains as numbers alone in grey ("1009",
 * "2068") while their kind was looked up, and never took the names in that came meanwhile;
 * opened, the same trains were "ICE 1009" in red. Made-up trains and times.
 */
class ImportShownJourneyTest {
    private val start: OffsetDateTime = OffsetDateTime.parse("2026-01-01T12:00:00+01:00")

    // A long-distance train whose kind is being looked up: its number alone, the timetable's name kept.
    private fun pending(number: String, timetable: String, trip: String, leaves: Long) = Leg(
        number, "nationalExpress", false, "A", "B",
        start.plusMinutes(leaves), start.plusMinutes(leaves), start.plusMinutes(leaves + 60), start.plusMinutes(leaves + 60),
        null, null, null, false,
        tripId = trip, timetableLine = timetable,
    )

    private val journey = Journey(listOf(pending("1009", "ICE 1009", "t1", 0), pending("2068", "IC 2068", "t2", 90)))

    @Test
    fun trainsTheSharedTextNamesSoShowTheirName() {
        val shown = importShownJourney(journey, listOf("ICE 1009", "IC 2068")) { it }
        assertEquals(listOf("ICE 1009", "IC 2068"), shown.legs.map { it.line })
    }

    @Test
    fun aKindTheTextDoesNotConfirmStaysTheNumberUntilItIsKnown() {
        // The ticket says IC, the timetable ICE: the lookup decides, nothing jumps meanwhile.
        val shown = importShownJourney(journey, listOf("IC 1009")) { it }
        assertEquals(listOf("1009", "2068"), shown.legs.map { it.line })
    }

    @Test
    fun spellingsOfOneNameAgree() {
        val shown = importShownJourney(journey, listOf("ice1009", "IC  02068")) { it }
        assertEquals(listOf("ICE 1009", "IC 2068"), shown.legs.map { it.line })
    }

    @Test
    fun theNamesKnownByNowComeFirst() {
        // A fix came in meanwhile: the sheet takes it in (withKnownKinds in the app).
        val fixed = Journey(listOf(journey.legs[0].copy(line = "ICE 1009", timetableLine = null), journey.legs[1]))
        val shown = importShownJourney(journey, emptyList()) { fixed }
        assertSame(fixed, shown)
    }
}
