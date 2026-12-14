package io.github.jnbp.nextstop.wear.data

import java.time.OffsetDateTime
import java.time.ZoneId
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** rv88plan: the next planned trip on the watch: what the phone sends, the countdown by the watch's clock. */
class PlannedGlanceTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private fun ms(hm: String): Long = OffsetDateTime.parse("2026-12-09T$hm:00+01:00").toInstant().toEpochMilli()
    private val words = PlannedGlanceWords("jetzt los", "los in %1\$d min", "los in %1\$d h %2\$d min", "los in %1\$d h", "los um %1\$s", "los morgen um %1\$s", "pünktlich", "+%1\$d", "Plan B", "fällt aus")

    @Test
    fun readsWhatThePhoneSends() {
        val json = JSONObject().put("to", "Potsdam Hbf").put("leave", ms("09:00")).put("state", "Late").put("delay", 3).put("lines", JSONArray(listOf("RE1")))
        assertEquals(SyncedPlanned("Potsdam Hbf", ms("09:00"), "Late", 3, listOf("RE1")), parsePlanned(json))
        assertNull(parsePlanned(JSONObject().put("to", "Potsdam Hbf")))
        assertNull(parsePlanned(null))
    }

    @Test
    fun countdownAndState() {
        val planned = SyncedPlanned("Potsdam Hbf", ms("09:00"), "Late", 3, emptyList())
        assertEquals("los in 1 h 20 min · +3", plannedGlanceText(planned, ms("07:40"), zone, words))
        assertEquals("los in 25 min · +3", plannedGlanceText(planned, ms("08:35"), zone, words))
        assertEquals("los in 2 h · +3", plannedGlanceText(planned, ms("07:00"), zone, words))
        assertEquals("los um 09:00", plannedGlanceText(planned.copy(state = null), ms("05:00"), zone, words))
        assertEquals("jetzt los · Plan B", plannedGlanceText(planned.copy(state = "PlanB"), ms("08:59") + 30_000, zone, words))
    }

    // rv88plan review: within a day can be tomorrow; "los um 07:40" at 20:00 would read as today.
    @Test
    fun tomorrowSaysSo() {
        val planned = SyncedPlanned("Potsdam Hbf", OffsetDateTime.parse("2026-12-10T07:40:00+01:00").toInstant().toEpochMilli(), null, 0, emptyList())
        assertEquals("los morgen um 07:40", plannedGlanceText(planned, ms("20:00"), zone, words))
    }

    @Test
    fun goneOnceItsTimeHasCome() {
        val planned = SyncedPlanned("Potsdam Hbf", ms("09:00"), null, 0, emptyList())
        assertEquals(planned, plannedShown(planned, ms("08:59")))
        assertNull(plannedShown(planned, ms("09:00")))
    }
}
