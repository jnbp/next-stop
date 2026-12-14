package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.OffsetDateTime

/** rv160: notices told at their rides, their names and keywords. Made-up texts and lines. */
class LegNoticesTest {
    private val t0 = OffsetDateTime.parse("2026-12-12T22:00:00+01:00")

    private fun notice(summary: String, text: String = "", sourceLabel: NoticeLabel? = null) =
        Warning(summary, text, sourceLabel = sourceLabel)

    private fun ride(line: String, warnings: List<Warning> = emptyList(), at: Long = 0) = Leg(
        line = line, product = "suburban", walking = false, from = "A", to = "B",
        departure = t0.plusMinutes(at), plannedDeparture = null, arrival = t0.plusMinutes(at + 10), plannedArrival = null,
        departurePlatform = null, arrivalPlatform = null, direction = null, cancelled = false, warnings = warnings,
    )

    private fun walk(warnings: List<Warning> = emptyList(), at: Long = 0) = ride("", warnings, at).copy(line = null, product = "walking", walking = true)

    private val police = notice("Störung.", "Nach einem Polizeieinsatz bitte mit Verspätungen und einzelnen Zugausfällen rechnen.")
    private val works = notice("Bauarbeiten", "Die Linie wird umgeleitet.")
    private val info = notice("Neue Fahrkarten", "Ab Januar gelten neue Tarife.")
    private val lift = notice("Aufzug außer Betrieb", "Der Aufzug am Ausgang Nord ist gestört.")

    @Test
    fun aNoticeIsToldAtTheFirstRideThatCarriesItAndFlaggedAtTheOthers() {
        val legs = listOf(walk(), ride("U9", listOf(works)), walk(), ride("S3", listOf(police, works)), ride("S7", listOf(police)))
        val plan = planLegNotices(legs, listOf(police, works))
        assertEquals(mapOf(1 to listOf(works), 3 to listOf(police)), plan.home)
        // S3 opens its own; S7 carries the police notice told at S3.
        assertEquals(mapOf(1 to 1, 3 to 3, 4 to 3), plan.flags)
        assertTrue(plan.general.isEmpty())
        assertEquals(1, plan.firstHome)
        assertEquals(listOf(works, police), plan.atRides)
    }

    @Test
    fun noticesOfNoRideAndAboutLiftsStayAtTheTop() {
        val legs = listOf(walk(listOf(info)), ride("S3", listOf(lift, police)))
        val plan = planLegNotices(legs, listOf(info, lift, police))
        assertEquals(listOf(info, lift), plan.general)
        assertEquals(mapOf(1 to listOf(police)), plan.home)
        assertEquals(mapOf(1 to 1), plan.flags)
        assertEquals(listOf(police, info, lift), plan.all)
    }

    @Test
    fun noneGivesAnEmptyPlan() {
        val plan = planLegNotices(listOf(ride("S3", listOf(police))), emptyList())
        assertEquals(LegNoticePlan.Empty, plan)
        assertNull(plan.firstHome)
        assertNull(plan.flagLabel(0))
    }

    @Test
    fun flagsAreNamedByWhatTheyOpen() {
        val legs = listOf(ride("U9", listOf(info)), ride("S3", listOf(police)), ride("S7", listOf(police)))
        val plan = planLegNotices(legs, listOf(info, police))
        assertEquals(NoticeLabel.Info, plan.flagLabel(0))
        assertEquals(NoticeLabel.Disruption, plan.flagLabel(1))
        assertEquals(NoticeLabel.Disruption, plan.flagLabel(2))
    }

    @Test
    fun disruptionsAndNoticesByTheirWords() {
        listOf(police, works, notice("Ersatzverkehr"), notice("Signalstörung", "Einzelne Fahrten entfallen."), notice("Strike", "No service tonight."))
            .forEach { assertEquals(it.summary, NoticeLabel.Disruption, noticeLabel(it)) }
        listOf(info, lift, notice("Fahrradmitnahme", "Bitte nutzen Sie die gekennzeichneten Bereiche."))
            .forEach { assertEquals(it.summary, NoticeLabel.Info, noticeLabel(it)) }
    }

    @Test
    fun whatTheSourceSaysComesFirst() {
        // A GTFS-RT effect overrides the words either way.
        assertEquals(NoticeLabel.Info, noticeLabel(police.copy(sourceLabel = NoticeLabel.Info)))
        assertEquals(NoticeLabel.Disruption, noticeLabel(info.copy(sourceLabel = NoticeLabel.Disruption)))
        assertEquals(NoticeLabel.Disruption, alertEffectLabel("SIGNIFICANT_DELAYS"))
        assertEquals(NoticeLabel.Disruption, alertEffectLabel("no_service"))
        assertEquals(NoticeLabel.Info, alertEffectLabel("ACCESSIBILITY_ISSUE"))
        assertEquals(NoticeLabel.Info, alertEffectLabel("NO_EFFECT"))
        assertNull(alertEffectLabel("UNKNOWN_EFFECT"))
        assertNull(alertEffectLabel(null as String?))
        // Where the effect says nothing, MOTIS's severity.
        assertEquals(NoticeLabel.Disruption, alertEffectLabel("OTHER_EFFECT", "SEVERE"))
        assertEquals(NoticeLabel.Info, alertEffectLabel(null, "INFO"))
        assertNull(alertEffectLabel(null, "WARNING"))
        // gtfs.de sends the number of the effect.
        assertEquals(NoticeLabel.Disruption, gtfsEffectLabel(3))
        assertEquals(NoticeLabel.Info, gtfsEffectLabel(10))
        assertNull(gtfsEffectLabel(8))
        assertNull(gtfsEffectLabel(null))
    }

    @Test
    fun groupLabels() {
        assertEquals(NoticeGroupLabel.Disruptions, noticeGroupLabel(listOf(police, works)))
        assertEquals(NoticeGroupLabel.Infos, noticeGroupLabel(listOf(info, lift)))
        assertEquals(NoticeGroupLabel.Mixed, noticeGroupLabel(listOf(police, info)))
        assertEquals(NoticeGroupLabel.Infos, noticeGroupLabel(emptyList()))
    }

    @Test
    fun keywordsSayWhatHappensBeforeWhy() {
        assertEquals(Keyword.Known(NoticeKeyword.Cancellations), noticeKeyword(police))
        assertEquals(Keyword.Known(NoticeKeyword.Detour), noticeKeyword(works))
        assertEquals(Keyword.Known(NoticeKeyword.Delays), noticeKeyword(notice("Störung", "Wegen eines Polizeieinsatzes kommt es zu Verspätungen.")))
        assertEquals(Keyword.Known(NoticeKeyword.Emergency), noticeKeyword(notice("Polizeieinsatz am Bahnhof")))
        assertEquals(Keyword.Known(NoticeKeyword.Lift), noticeKeyword(lift))
        assertEquals(Keyword.Known(NoticeKeyword.Replacement), noticeKeyword(notice("SEV zwischen zwei Stationen")))
        // No known word: the first words of the summary, without "Hinweis:" and the like.
        assertEquals(Keyword.Words("Neue Fahrkarten"), noticeKeyword(info))
        assertEquals(Keyword.Words("Tarifwechsel im Januar"), noticeKeyword(notice("Hinweis: Tarifwechsel im Januar und Februar")))
        val long = noticeKeyword(notice("Fahrgastinformationsanzeigenumstellungsmaßnahme")) as Keyword.Words
        assertTrue(long.words.length <= 28)
    }

    @Test
    fun countStringsInBothLanguages() {
        val en = resource("values")
        val de = resource("values-de")
        listOf(en, de).forEach { xml ->
            listOf("rv160_disruptions", "rv160_notices").forEach { assertTrue(it, Regex("<plurals name=\"$it\">").containsMatchIn(xml)) }
            listOf("rv160_flag_disruption", "rv160_flag_notice", "rv160_kw_delays", "rv160_kw_cancellations").forEach { assertTrue(it, "name=\"$it\"" in xml) }
        }
        assertTrue("%d Störung<" in de && "%d Störungen<" in de && "%d Hinweis<" in de && "%d Hinweise<" in de)
        assertTrue("%d disruption<" in en && "%d disruptions<" in en && "%d notice<" in en && "%d notices<" in en)
        assertTrue(">Störung<" in de && ">Hinweis<" in de && ">Disruption<" in en && ">Notice<" in en)
    }

    private fun resource(dir: String): String {
        val path = "src/main/res/$dir/strings_rv160notices.xml"
        val file = listOf(File(path), File("app/$path")).first { it.exists() }
        return file.readText()
    }
}
