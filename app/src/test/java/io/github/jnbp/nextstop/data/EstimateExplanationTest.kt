package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** rv111: the words of the sheet "Why ~09:20?" (estimateExplanation), keys and numbers. */
class EstimateExplanationTest {
    private val nine: OffsetDateTime = OffsetDateTime.parse("2026-11-13T09:12:00+01:00")

    @Test
    fun theNumbersAreFormattedAsTheAppShowsThem() {
        assertEquals("+3′", whyDelay(180))
        assertEquals("+3′", whyDelay(170))
        assertEquals("-1′", whyDelay(-60))
        assertEquals("+0′", whyDelay(20))
        assertEquals("09:12", whyClock(nine))
        assertEquals("350 m", whyDistance(340, Locale.ENGLISH))
        assertEquals("50 m", whyDistance(3, Locale.ENGLISH))
        assertEquals("1.2 km", whyDistance(1_234, Locale.ENGLISH))
        assertEquals("1,2 km", whyDistance(1_234, Locale.GERMAN))
        assertNull(whyAge(10_000, 12_000))
        assertEquals("20 s", whyAge(0, 21_000))
        assertEquals("3 min", whyAge(0, 200_000))
        assertEquals(1L, whyMinutes(20))
        assertEquals(2L, whyMinutes(120))
    }

    private val at1250 = OffsetDateTime.parse("2026-11-13T12:50:00+01:00").toInstant().toEpochMilli()
    private val t1230 = OffsetDateTime.parse("2026-11-13T12:30:00+01:00")
    private val t1240 = OffsetDateTime.parse("2026-11-13T12:40:00+01:00")

    @Test
    fun anImplausibleForecastSaysWhereFromAndWhatIsKept() {
        val basis = EstimateBasis.Implausible("Delta", 1_440, 1_320, 1_404, 120, nine)
        val words = estimateExplanation(basis, live = false, nowMillis = 0)
        assertEquals(listOf(WhyPart(WhyLine.Implausible, listOf("Delta", "+24′", "+22′", "2", "+23′"))), words.body)
        // Plan, what the operator reports, what the app keeps.
        assertEquals(
            listOf(
                WhyPart(WhyLine.FactPlanned, listOf("09:12")),
                WhyPart(WhyLine.FactReported, listOf("09:34")),
                WhyPart(WhyLine.FactKeptDelay, listOf("+23′")),
            ),
            words.facts,
        )
        assertEquals(WhyPart(WhyLine.UntilLive), words.until)
        val soon = estimateExplanation(basis.copy(tooSoon = true), live = false, nowMillis = 0)
        assertEquals(listOf(WhyPart(WhyLine.ImplausibleTooSoon, listOf("Delta", "+23′"))), soon.body)
        // Without a timetable time only the delays.
        assertEquals(WhyLine.FactProviderDelay, estimateExplanation(basis.copy(planned = null), false, 0).facts[0].line)
    }

    @Test
    fun theReportedTimeStandsAgainstTheClock() {
        // The owner's example: plan 12:30, the operator reports 12:40, it is 12:50.
        assertEquals(
            listOf(
                WhyPart(WhyLine.FactPlanned, listOf("12:30")),
                WhyPart(WhyLine.FactReported, listOf("12:40")),
                WhyPart(WhyLine.FactNow, listOf("12:50")),
            ),
            reportedFacts(t1230, t1240, realtime = true, nowMillis = at1250),
        )
        // Not passed yet: no "now".
        assertEquals(2, reportedFacts(t1230, t1240, true, at1250 - 20 * 60_000).size)
        // Without a live time: said so, the timetable time as the plan.
        assertEquals(
            listOf(WhyPart(WhyLine.FactPlanned, listOf("12:30")), WhyPart(WhyLine.FactNoLive)),
            reportedFacts(null, t1230, realtime = false, nowMillis = at1250),
        )
        assertEquals(listOf(WhyPart(WhyLine.FactNoLive)), reportedFacts(null, null, true, at1250))
        // Passed by seconds only: no "now 12:40" beside "reports 12:40".
        assertEquals(2, reportedFacts(t1230, t1240, true, t1240.plusSeconds(40).toInstant().toEpochMilli()).size)
        assertEquals(3, reportedFacts(t1230, t1240, true, t1240.plusSeconds(61).toInstant().toEpochMilli()).size)
    }

    @Test
    fun anArrivalCappedAtTheNextRideSaysWhetherItsTimeWasLive() {
        val live = estimateExplanation(EstimateBasis.BeforeNextRide("X9", t1230, reported = t1240), live = false, nowMillis = 0)
        assertEquals(WhyPart(WhyLine.FactReported, listOf("12:40")), live.facts[0])
        val plan = estimateExplanation(EstimateBasis.BeforeNextRide("X9", t1230, reported = t1240, realtime = false), live = false, nowMillis = 0)
        assertEquals(listOf(WhyPart(WhyLine.FactPlanned, listOf("12:40")), WhyPart(WhyLine.FactNoLive)), plan.facts.take(2))
    }

    @Test
    fun withoutABasisTheWordsAreGeneral() {
        val page = estimateExplanation(null, live = false, nowMillis = 0)
        assertEquals(listOf(WhyPart(WhyLine.Generic)), page.body)
        assertEquals(emptyList<WhyPart>(), page.facts)
        assertEquals(WhyPart(WhyLine.UntilLive), page.until)
        val live = estimateExplanation(null, live = true, nowMillis = 0)
        assertEquals(listOf(WhyPart(WhyLine.GenericLive)), live.body)
        assertEquals(WhyPart(WhyLine.UntilPosition), live.until)
    }

    @Test
    fun aPositionSaysWhyWhereAndHowOld() {
        val fixAt = at1250 - 20_000
        val basis = EstimateBasis.Position(fixAt, "Beta", "Gamma", 1_234, t1240, realtime = true, reason = OwnEtaReason.Discarded, planned = t1230)
        // The reported 12:40 has passed at 12:50 while the traveller is on board: said so.
        val words = estimateExplanation(basis, live = true, nowMillis = at1250, locale = Locale.GERMAN)
        assertEquals(
            listOf(WhyPart(WhyLine.PositionPassed, listOf("12:40")), WhyPart(WhyLine.PositionBetween, listOf("Beta", "Gamma", "1,2 km"))),
            words.body,
        )
        assertEquals(
            listOf(
                WhyPart(WhyLine.FactFix, listOf("20 s")),
                WhyPart(WhyLine.FactPlanned, listOf("12:30")),
                WhyPart(WhyLine.FactReported, listOf("12:40")),
                WhyPart(WhyLine.FactNow, listOf("12:50")),
            ),
            words.facts,
        )
        assertEquals(WhyPart(WhyLine.UntilPosition), words.until)
        // Not passed: the reason itself.
        val early = estimateExplanation(basis, live = true, nowMillis = fixAt - 30 * 60_000, locale = Locale.GERMAN)
        assertEquals(WhyPart(WhyLine.PositionLiveOff, listOf("12:40")), early.body[0])
        // A fresh fix, no live data, only the stop ahead known.
        val plain = estimateExplanation(
            basis.copy(behindStop = null, realtime = false, reason = OwnEtaReason.NoRealtime, planned = null),
            live = true, nowMillis = fixAt + 2_000, locale = Locale.ENGLISH,
        )
        assertEquals(WhyLine.PositionNoRealtime, plain.body[0].line)
        assertEquals(WhyPart(WhyLine.PositionAhead, listOf("Gamma", "1.2 km")), plain.body[1])
        assertEquals(
            listOf(WhyPart(WhyLine.FactFixNow), WhyPart(WhyLine.FactPlanned, listOf("12:40")), WhyPart(WhyLine.FactNoLive)),
            plain.facts,
        )
        // A diversion wins over every other reason.
        val diverted = estimateExplanation(basis.copy(diverted = true), live = true, nowMillis = at1250)
        assertEquals(WhyLine.PositionDiverted, diverted.body[0].line)
    }

    @Test
    fun theOtherSourcesHaveTheirOwnWords() {
        val seated = estimateExplanation(EstimateBasis.StaySeated("66", "Beta", nine), live = false, nowMillis = 0)
        assertEquals(listOf(WhyPart(WhyLine.StaySeated, listOf("Beta", "66"))), seated.body)
        assertEquals(listOf(WhyPart(WhyLine.FactNoLive), WhyPart(WhyLine.FactBehind, listOf("Beta", "09:12"))), seated.facts)
        assertEquals(WhyPart(WhyLine.UntilOwnVehicle), seated.until)
        assertEquals(WhyLine.StaySeatedNoLine, estimateExplanation(EstimateBasis.StaySeated(null, "Beta", null), false, 0).body[0].line)
        val capped = estimateExplanation(EstimateBasis.BeforeNextRide("X9", nine, reported = t1240), false, 0)
        assertEquals(listOf(WhyPart(WhyLine.BeforeNextRide, listOf("X9", "09:12"))), capped.body)
        assertEquals(
            listOf(WhyPart(WhyLine.FactReported, listOf("12:40")), WhyPart(WhyLine.FactNextLeaves, listOf("X9", "09:12"))),
            capped.facts,
        )
        assertEquals(listOf(WhyPart(WhyLine.WalkAfterRide, listOf("M41"))), estimateExplanation(EstimateBasis.WalkAfterRide("M41"), false, 0).body)
        assertEquals(WhyLine.WalkAfterRideNoLine, estimateExplanation(EstimateBasis.WalkAfterRide(null), false, 0).body[0].line)
        val left = estimateExplanation(EstimateBasis.Left(t1240, t1230, realtime = true), true, at1250)
        assertNull(left.until)
        assertEquals(3, left.facts.size)
        // A walk left has no time of the operator to show.
        assertEquals(emptyList<WhyPart>(), estimateExplanation(EstimateBasis.Left(t1240, ride = false), true, at1250).facts)
        assertNull(estimateExplanation(EstimateBasis.EndedBeforeNext("U8"), true, 0).until)
        val overdue = estimateExplanation(EstimateBasis.Overdue("U8", t1240, t1230, realtime = true), true, at1250)
        assertEquals(listOf(WhyPart(WhyLine.Overdue, listOf("U8", "12:40"))), overdue.body)
        assertEquals(WhyLine.FactNow, overdue.facts.last().line)
        assertEquals(WhyPart(WhyLine.UntilDeparts), overdue.until)
        val after = estimateExplanation(EstimateBasis.AfterTimetableStop("Alpha", 300, -300, -30, nine), false, 0)
        assertEquals(listOf(WhyPart(WhyLine.AfterTimetableStop, listOf("Alpha", "5"))), after.body)
    }

    @Test
    fun everyLineHasAsManyArgumentsAsItsEnglishAndGermanString() {
        // The placeholders of each string (values and values-de), counted against the arguments the builder gives.
        val res = listOf(java.io.File("app/src/main/res"), java.io.File("src/main/res")).first { it.isDirectory }
        fun counts(dir: String): Map<String, Int> {
            val text = java.io.File(res, "$dir/strings_rv111why.xml").readText()
            return Regex("<string name=\"(rv111_\\w+)\">(.*?)</string>").findAll(text)
                .associate { it.groupValues[1] to Regex("%(\\d)\\$").findAll(it.groupValues[2]).map { m -> m.groupValues[1] }.toSet().size }
        }
        val en = counts("values")
        val de = counts("values-de")
        assertEquals(en, de)
    }
}
