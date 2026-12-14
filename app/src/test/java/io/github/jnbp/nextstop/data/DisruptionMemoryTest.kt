package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The disruption watch tells a disruption once: what it remembers and when it speaks again. Made-up notices. */
class DisruptionMemoryTest {
    private val hour = 60L * 60 * 1000
    private val day = 24 * hour

    private fun notice(
        text: String,
        summary: String = "Bauarbeiten",
        id: String = disruptionId(Warning(summary, text)),
        providerIds: Set<String> = emptySet(),
        until: String? = null,
        lines: Set<String> = setOf("U6"),
    ) = Disruption(
        id = id, summary = summary, text = text, lines = lines, products = setOf("subway"),
        validUntil = until?.let { OffsetDateTime.parse(it) }, providerIds = providerIds,
        carriers = lines.map { NoticeLine(it, "subway") },
    )

    private val monday = notice(
        "U6: Kein Zugverkehr zwischen Example Nord und Example Mitte bis Mi, 03.12.2026, 04:00 Uhr. Stand: 01.12. 06:15 Uhr",
        providerIds = setOf("him-1001"), until = "2026-12-03T04:00:00+01:00",
    )

    // The next day: another id of the provider, the validity a day on, the stamp new.
    private val tuesday = notice(
        "U6: Kein Zugverkehr zwischen Example Nord und Example Mitte bis Do, 04.12.2026, 04:30 Uhr. Stand: 02.12. 05:58 Uhr",
        providerIds = setOf("him-2417"), until = "2026-12-04T04:30:00+01:00",
    )

    @Test
    fun datesTimesAndStampsAreNotPartOfWhatANoticeSays() {
        assertEquals(noticeTextKey(monday.text), noticeTextKey(tuesday.text))
        assertEquals(noticeTextKey("Umleitung bis 3. Dezember 2026, ca. 16 Uhr"), noticeTextKey("Umleitung bis 14. Januar, 9:30 Uhr"))
        assertEquals(noticeTextKey("Aufzug außer Betrieb (seit heute)"), noticeTextKey("Aufzug außer Betrieb (seit gestern)"))
        assertEquals(noticeTextKey("Closed until 2026-12-03T04:00"), noticeTextKey("Closed until December 5th, 2026"))
        // Lines and stops stay in: another line or stop is another text.
        assertNotEquals(noticeTextKey("Bus 245: Umleitung"), noticeTextKey("Bus 246: Umleitung"))
        assertNotEquals(noticeTextKey("Halt Example Nord entfällt"), noticeTextKey("Halt Example Mitte entfällt"))
        assertTrue("u6" in noticeTextKey(monday.text) && "example nord" in noticeTextKey(monday.text))
    }

    @Test
    fun theOldIdWasAnotherOneEveryDay() {
        // Why it was reported again: the id is the hash of the whole text, date and stamp included.
        assertNotEquals(monday.id, tuesday.id)
    }

    @Test
    fun theSameDisruptionOnTheNextDayWithAnotherIdAndValidityIsNotToldAgain() {
        val first = rememberNotices(emptyList(), listOf(monday), 0)
        assertEquals(listOf(monday), first.report)
        // Checked through the day, gone over night (no rides, no notices), back in the morning.
        var memory = first.remembered
        memory = rememberNotices(memory, listOf(monday), 6 * hour).also { assertTrue(it.report.isEmpty()) }.remembered
        memory = rememberNotices(memory, emptyList(), 16 * hour).also { assertTrue(it.report.isEmpty()) }.remembered
        val next = rememberNotices(memory, listOf(tuesday), 24 * hour)
        assertTrue(next.report.isEmpty())
        assertEquals(1, next.remembered.size)
        // And on every day after that, with a new id each time.
        var later = next.remembered
        for (dayNumber in 2..9) {
            val again = tuesday.copy(id = "id-$dayNumber", providerIds = setOf("him-$dayNumber"), text = tuesday.text.replace("04.12.", "${dayNumber + 3}.12."))
            val step = rememberNotices(later, listOf(again), dayNumber * day)
            assertTrue("day $dayNumber", step.report.isEmpty())
            later = step.remembered
        }
        assertEquals(1, later.size)
        assertEquals(0L, later[0].firstSeen)
    }

    @Test
    fun aCopyWithAnotherTextUnderTheSameProviderIdIsToldOnlyForWhatIsNew() {
        val memory = rememberNotices(emptyList(), listOf(monday), 0).remembered
        // The provider's id stays, only the date in the text moved: nothing new.
        val moved = monday.copy(id = "x", text = monday.text.replace("03.12.2026", "05.12.2026"))
        assertTrue(rememberNotices(memory, listOf(moved), hour).report.isEmpty())
        // The same id, but now another stretch is closed: news.
        val wider = monday.copy(id = "y", text = "U6: Kein Zugverkehr zwischen Example Nord und Example Sued bis Mi, 03.12.2026.")
        assertEquals(listOf(wider), rememberNotices(memory, listOf(wider), hour).report)
    }

    @Test
    fun aLineMoreOrAGraverNoticeIsNews() {
        val mild = notice("U6: Unregelmäßiger Zugverkehr wegen einer Signalstörung", summary = "Störung")
        val memory = rememberNotices(emptyList(), listOf(mild), 0).remembered
        assertEquals(1, memory[0].severity)
        val grave = notice("U6: Kein Zugverkehr wegen einer Signalstörung", summary = "Störung")
        val step = rememberNotices(memory, listOf(grave), hour)
        assertEquals(listOf(grave), step.report)
        assertEquals(2, step.remembered[0].severity)
        assertEquals(1, step.remembered.size)
        // Told once; the same again is nothing.
        assertTrue(rememberNotices(step.remembered, listOf(grave), 2 * hour).report.isEmpty())
        val more = notice("U6, U7: Kein Zugverkehr wegen einer Signalstörung", summary = "Störung", lines = setOf("U6", "U7"))
        assertEquals(listOf(more), rememberNotices(step.remembered, listOf(more), 3 * hour).report)
        assertTrue(changedMaterially(rememberedOf(grave, 0), rememberedOf(more, 0)))
        assertEquals(false, changedMaterially(rememberedOf(monday, 0), rememberedOf(tuesday, 0)))
    }

    @Test
    fun goneForADayAndBackItIsToldAgainButNotAfterANight() {
        var memory = rememberNotices(emptyList(), listOf(monday), 0).remembered
        // Gone from 20:00 on, back at 06:00: ten hours, no news.
        memory = rememberNotices(memory, emptyList(), 20 * hour).remembered
        assertEquals(20 * hour, memory[0].missingSince)
        memory = rememberNotices(memory, emptyList(), 23 * hour).remembered
        assertEquals(20 * hour, memory[0].missingSince)
        val morning = rememberNotices(memory, listOf(tuesday), 30 * hour)
        assertTrue(morning.report.isEmpty())
        assertNull(morning.remembered[0].missingSince)
        // Gone again, this time for a day and a half: back, it is news.
        memory = rememberNotices(morning.remembered, emptyList(), 31 * hour).remembered
        val back = rememberNotices(memory, listOf(tuesday), 31 * hour + 36 * hour)
        assertEquals(listOf(tuesday), back.report)
        assertEquals(31 * hour + 36 * hour, back.remembered[0].firstSeen)
        // Not looked at for a day (the phone was off) is not "gone": nothing was missed.
        val unseen = rememberNotices(rememberNotices(emptyList(), listOf(monday), 0).remembered, listOf(tuesday), 3 * day)
        assertTrue(unseen.report.isEmpty())
    }

    @Test
    fun forgottenFourteenDaysAfterItWasLastSeen() {
        var memory = rememberNotices(emptyList(), listOf(monday), 0).remembered
        memory = rememberNotices(memory, emptyList(), day).remembered
        assertEquals(1, rememberNotices(memory, emptyList(), 13 * day).remembered.size)
        assertTrue(rememberNotices(memory, emptyList(), 14 * day).remembered.isEmpty())
        assertTrue(trimmedMemory(mapOf("way" to memory), 14 * day).isEmpty())
        assertEquals(1, trimmedMemory(mapOf("way" to memory), 13 * day).size)
    }

    @Test
    fun theMemoryIsBounded() {
        val many = (1..300).map { notice("Bus $it: Umleitung über die Beispielstraße $it", lines = setOf("$it")) }
        val step = rememberNotices(emptyList(), many, 0)
        assertEquals(300, step.report.size)
        assertEquals(MEMORY_PER_SCOPE, step.remembered.size)
        val scopes = (1..100).associate { "way$it" to listOf(rememberedOf(monday, it.toLong())) }
        val trimmed = trimmedMemory(scopes, 200)
        assertEquals(MEMORY_SCOPES, trimmed.size)
        assertTrue("way100" in trimmed && "way1" !in trimmed)
    }

    @Test
    fun twoNoticesOfOneHeadlineStayTwoAndEachIsToldOnce() {
        val lift = notice("Example Nord: Aufzug zum Bahnsteig außer Betrieb", summary = "Aufzug", lines = setOf("U6"))
        val other = notice("Example Mitte: Aufzug zur Straße außer Betrieb", summary = "Aufzug", lines = setOf("U6"))
        val first = rememberNotices(emptyList(), listOf(lift, other), 0)
        assertEquals(2, first.report.size)
        assertEquals(2, first.remembered.size)
        assertTrue(rememberNotices(first.remembered, listOf(other, lift), day).report.isEmpty())
    }

    @Test
    fun itComesBackFromItsJsonAsItWas() {
        val memory = mapOf(
            "way|1" to rememberNotices(rememberNotices(emptyList(), listOf(monday), 5).remembered, emptyList(), 9).remembered,
            "place:x" to rememberNotices(emptyList(), listOf(tuesday), 7).remembered,
        )
        assertEquals(memory, memoryOf(memoryJson(memory)))
        assertTrue(memoryOf(null).isEmpty())
        assertTrue(memoryOf("not json").isEmpty())
    }
}
