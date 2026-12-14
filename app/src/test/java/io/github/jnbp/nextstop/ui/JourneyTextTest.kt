package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.ThroughRun
import io.github.jnbp.nextstop.data.WalkTarget
import io.github.jnbp.nextstop.data.WalkTargetKind
import java.time.OffsetDateTime
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The connection as a text to share (see journeyPlainText), with the German and English words of the app. */
class JourneyTextTest {
    private val start: OffsetDateTime = OffsetDateTime.parse("2026-11-20T14:03:00+01:00")
    private fun at(minutes: Long) = start.plusMinutes(minutes)

    private val de = JourneyTextWords(
        title = "%1\$s → %2\$s", datePattern = "EEEE, dd.MM.", timeRange = "%1\$s bis %2\$s",
        minutes = "%1\$d Min.", hours = "%1\$d Std.", hoursMinutes = "%1\$d Std. %2\$d Min.",
        noChange = "ohne Umstieg", oneChange = "1 Umstieg", changes = "%1\$d Umstiege",
        direction = "Richtung %1\$s", departs = "%1\$s ab %2\$s", arrives = "%1\$s an %2\$s",
        platform = "Gleis %1\$s", bay = "Steig %1\$s", position = "Pos. %1\$s",
        walkToStop = "%1\$s zu Fuß zu %2\$s", walkToLine = "%1\$s zu Fuß zur %2\$s", walkToEnd = "%1\$s zu Fuß zum Ziel",
        cycleToStop = "%1\$s mit dem Rad zu %2\$s", cycleToLine = "%1\$s mit dem Rad zur %2\$s", cycleToEnd = "%1\$s mit dem Rad zum Ziel",
        staySeated = "Sitzen bleiben, weiter als %1\$s", cancelled = "fällt aus",
        railReplacement = "Ersatzverkehr", railReplacementFor = "Ersatzverkehr statt %1\$s",
    )
    private val en = de.copy(
        datePattern = "EEEE, d MMM", timeRange = "%1\$s to %2\$s",
        minutes = "%1\$d min", hours = "%1\$d h", hoursMinutes = "%1\$d h %2\$d min",
        noChange = "no changes", oneChange = "1 change", changes = "%1\$d changes",
        direction = "towards %1\$s", departs = "%1\$s from %2\$s", arrives = "%1\$s at %2\$s",
        platform = "Platform %1\$s", bay = "Bay %1\$s",
        walkToStop = "%1\$s walk to %2\$s", walkToLine = "%1\$s walk to the %2\$s", walkToEnd = "%1\$s walk to the destination",
        staySeated = "Stay seated, continues as %1\$s", cancelled = "cancelled",
        railReplacement = "rail replacement", railReplacementFor = "rail replacement for %1\$s",
    )

    private fun ride(line: String, product: String, from: String, to: String, leaves: Long, arrives: Long, direction: String?, platform: String?) = Leg(
        line, product, false, from, to, at(leaves), at(leaves), at(arrives), at(arrives), platform, null, direction, false,
    )

    private fun walk(from: String, to: String, leaves: Long, arrives: Long) = Leg(
        null, "walking", true, from, to, at(leaves), at(leaves), at(arrives), at(arrives), null, null, null, false,
    )

    private val u5 = ride("U5", "subway", "Hauptbahnhof", "Alexanderplatz", 0, 8, "Hönow", "1")
    private val s5 = ride("S5", "suburban", "Alexanderplatz", "Ostkreuz", 14, 23, "Strausberg", "3")

    private fun text(vararg legs: Leg, words: JourneyTextWords = de) =
        journeyPlainText(Journey(legs.toList()), "Hauptbahnhof", "Ostkreuz", words, Locale.GERMAN.takeIf { words === de } ?: Locale.ENGLISH)

    @Test
    fun aSimpleConnectionReadsAsApproved() {
        assertEquals(
            """
            Hauptbahnhof → Ostkreuz
            Freitag, 20.11. · 14:03 bis 14:26
            23 Min. · 1 Umstieg

            ▸ U5 Richtung Hönow
               14:03 ab Hauptbahnhof, Gleis 1
               14:11 an Alexanderplatz

            ▸ 4 Min. zu Fuß zur S5

            ▸ S5 Richtung Strausberg
               14:17 ab Alexanderplatz, Gleis 3
               14:26 an Ostkreuz
            """.trimIndent(),
            text(u5, walk("Alexanderplatz", "Alexanderplatz", 8, 12), s5),
        )
    }

    @Test
    fun theEnglishTwin() {
        val lines = text(u5, walk("Alexanderplatz", "Alexanderplatz", 8, 12), s5, words = en).lines()
        assertEquals("Friday, 20 Nov · 14:03 to 14:26", lines[1])
        assertEquals("23 min · 1 change", lines[2])
        assertEquals("▸ U5 towards Hönow", lines[4])
        assertEquals("   14:03 from Hauptbahnhof, Platform 1", lines[5])
        assertEquals("   14:11 at Alexanderplatz", lines[6])
        assertEquals("▸ 4 min walk to the S5", lines[8])
    }

    @Test
    fun aWalkFirstLeadsToTheStopAndAWalkLastToTheDestination() {
        val lines = text(walk("Start", "Hauptbahnhof", -5, 0), u5, walk("Alexanderplatz", "Ziel", 8, 15)).split("\n\n")
        assertEquals("▸ 5 Min. zu Fuß zu Hauptbahnhof", lines[1])
        assertEquals("▸ 7 Min. zu Fuß zum Ziel", lines[3])
        assertTrue(lines[0].endsWith("20 Min. · ohne Umstieg"))
    }

    @Test
    fun walksInARowAreOneAndAWalkOfNoMinuteIsLeftOut() {
        val blocks = text(u5, walk("Alexanderplatz", "Alexanderplatz", 8, 8), s5).split("\n\n")
        assertEquals(3, blocks.size)
        val two = text(u5, walk("Alexanderplatz", "A", 8, 10), walk("A", "Alexanderplatz", 10, 13), s5).split("\n\n")
        assertEquals("▸ 5 Min. zu Fuß zur S5", two[2])
    }

    @Test
    fun aRideThatGoesOnInTheSameVehicleIsNoChange() {
        val on = ride("S5", "suburban", "Alexanderplatz", "Ostkreuz", 9, 23, "Strausberg", null).copy(stayOnBoard = true)
        val blocks = text(u5, on).split("\n\n")
        assertTrue(blocks[0].endsWith("23 Min. · ohne Umstieg"))
        assertEquals("▸ Sitzen bleiben, weiter als S5\n   14:12 ab Alexanderplatz\n   14:26 an Ostkreuz", blocks[2])
    }

    @Test
    fun aJoinedThroughRunThatChangesItsLineGetsItsOwnBlock() {
        val run = ThroughRun(null, "RE2", "Alexanderplatz", null, at(10), lineChanges = true)
        val joined = ride("RE1", "regional", "Hauptbahnhof", "Ostkreuz", 0, 23, "Frankfurt", "14").copy(throughRuns = listOf(run))
        val blocks = text(joined).split("\n\n")
        assertEquals("▸ RE1 Richtung Frankfurt\n   14:03 ab Hauptbahnhof, Gleis 14", blocks[1])
        assertEquals("▸ Sitzen bleiben, weiter als RE2\n   14:13 ab Alexanderplatz\n   14:26 an Ostkreuz", blocks[2])
    }

    @Test
    fun liveTimesShowTheExpectedTimeWithTheDelay() {
        val late = u5.copy(departure = at(2), arrival = at(10))
        val blocks = text(late, s5).split("\n\n")
        assertEquals("▸ U5 Richtung Hönow\n   14:05 (+2) ab Hauptbahnhof, Gleis 1\n   14:13 (+2) an Alexanderplatz", blocks[1])
        assertTrue(blocks[0].contains("14:05 bis 14:26"))
    }

    @Test
    fun withoutAPlatformThereIsNoPlatformAndABusShowsItsPosition() {
        val noPlatform = u5.copy(departurePlatform = null)
        assertTrue(text(noPlatform).contains("   14:03 ab Hauptbahnhof\n"))
        val bus = ride("100", "bus", "Hauptbahnhof", "Ostkreuz", 0, 23, "Ostkreuz", null)
            .copy(boardingSpot = WalkTarget(WalkTargetKind.StopPosition, "3", 52.5, 13.4))
        assertTrue(text(bus).contains("   14:03 ab Hauptbahnhof, Pos. 3\n"))
    }

    @Test
    fun noChangesAndMoreThanOne() {
        assertTrue(text(u5).lines()[2] == "8 Min. · ohne Umstieg")
        val third = ride("M10", "tram", "Ostkreuz", "Ostkreuz", 25, 30, null, null)
        assertTrue(text(u5, s5, third).lines()[2] == "30 Min. · 2 Umstiege")
    }

    @Test
    fun anHourAndMoreReadsInHoursAndMinutes() {
        val long = ride("RE1", "regional", "Hauptbahnhof", "Ostkreuz", 0, 65, null, null)
        assertEquals("1 Std. 5 Min. · ohne Umstieg", text(long).lines()[2])
        assertEquals("2 Std. · ohne Umstieg", text(long.copy(arrival = at(120))).lines()[2])
        assertEquals("▸ RE1", text(long).split("\n\n")[1].lines()[0])
    }

    @Test
    fun cancelledAndRailReplacementAreMarkedOnTheLineRow() {
        assertEquals("▸ U5 Richtung Hönow · fällt aus", text(u5.copy(cancelled = true)).split("\n\n")[1].lines()[0])
        val sev = ride("SEV S5", "bus", "Hauptbahnhof", "Ostkreuz", 0, 23, "Strausberg", null)
        assertEquals("▸ SEV S5 Richtung Strausberg · Ersatzverkehr statt S5", text(sev).split("\n\n")[1].lines()[0])
        assertEquals("▸ SEV S5 towards Strausberg · rail replacement for S5", text(sev, words = en).split("\n\n")[1].lines()[0])
        assertEquals("▸ U5 towards Hönow · cancelled", text(u5.copy(cancelled = true), words = en).split("\n\n")[1].lines()[0])
    }

    @Test
    fun noEmojiAndNoAsterisks() {
        val all = text(walk("Start", "Hauptbahnhof", -5, 0), u5, walk("Alexanderplatz", "Alexanderplatz", 8, 12), s5)
        assertFalse(all.contains("*"))
        assertFalse(all.codePoints().anyMatch { it >= 0x1F000 })
    }
}
