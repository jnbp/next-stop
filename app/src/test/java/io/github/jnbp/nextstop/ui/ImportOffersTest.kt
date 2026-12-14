package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.ImportTakeState
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.PlannedTrip
import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** rv155: the import sheet's buttons for each state; never a dead end, one filled button at most. */
class ImportOffersTest {
    private val trip = PlannedTrip("p1", Journey(emptyList()), "A", "B", OffsetDateTime.parse("2026-01-05T12:00:00+01:00"), 15)

    private fun actions(take: ImportTakeState, before: Boolean) = importOffers(take, before).map { it.action }

    @Test
    fun anArrivedTripOffersALaterConnection() {
        // 12.12.: only "Andere Verbindung wählen" was left.
        assertEquals(listOf(ImportAction.Later), actions(ImportTakeState.Over, before = false))
    }

    @Test
    fun aFreeTripIsTakenOrStartedLive() {
        assertEquals(listOf(ImportAction.Take), actions(ImportTakeState.Free(live = false), before = true))
        assertEquals(listOf(ImportAction.Live, ImportAction.Take), actions(ImportTakeState.Free(live = true), before = true))
        assertEquals(listOf(ImportAction.Live), actions(ImportTakeState.Free(live = true), before = false))
    }

    @Test
    fun aPlannedTripOpens() {
        assertEquals(listOf(ImportAction.OpenPlanned), actions(ImportTakeState.Planned(trip, live = false), before = true))
        assertEquals(listOf(ImportAction.Live, ImportAction.OpenPlanned), actions(ImportTakeState.Planned(trip, live = true), before = true))
    }

    @Test
    fun anOverlapReplacesOrPlansBoth() {
        assertEquals(listOf(ImportAction.Replace, ImportAction.Take), actions(ImportTakeState.Overlaps(trip, live = false), before = true))
        assertEquals(listOf(ImportAction.Live), actions(ImportTakeState.Overlaps(trip, live = true), before = false))
    }

    @Test
    fun alwaysAWayOnAndOneFilledButton() {
        val states = listOf(
            ImportTakeState.Over to false,
            ImportTakeState.Free(false) to true, ImportTakeState.Free(true) to true, ImportTakeState.Free(true) to false,
            ImportTakeState.Planned(trip, false) to true, ImportTakeState.Planned(trip, true) to false,
            ImportTakeState.Overlaps(trip, false) to true, ImportTakeState.Overlaps(trip, true) to true, ImportTakeState.Overlaps(trip, true) to false,
        )
        for ((take, before) in states) {
            val offers = importOffers(take, before)
            assertTrue("$take $before", offers.isNotEmpty())
            assertEquals("$take $before", 1, offers.count { it.primary })
            assertTrue(offers.first().primary)
        }
    }

    @Test
    fun theSheetAnimatesBetweenStepsOnly() {
        assertEquals(0, importStageStep(ImportStage.Reading))
        assertTrue(importStageStep(ImportStage.Reading) != importStageStep(ImportStage.Missing(null, ImportProblem.NothingFound)))
    }
}
