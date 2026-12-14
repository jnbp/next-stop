package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.HideRule
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.MissInputs
import io.github.jnbp.nextstop.data.R44Real
import io.github.jnbp.nextstop.data.RideFeature
import io.github.jnbp.nextstop.data.SharedSelection
import io.github.jnbp.nextstop.data.TransferComfort
import io.github.jnbp.nextstop.data.changeTime
import io.github.jnbp.nextstop.data.fallbackRescueChoice
import io.github.jnbp.nextstop.data.isMissJourney
import io.github.jnbp.nextstop.data.isSaferStart
import io.github.jnbp.nextstop.data.journeyComfort
import io.github.jnbp.nextstop.data.journeyReachable
import io.github.jnbp.nextstop.data.missChanges
import io.github.jnbp.nextstop.data.missFallbacks
import io.github.jnbp.nextstop.data.missSameStop
import io.github.jnbp.nextstop.data.missSameWay
import io.github.jnbp.nextstop.data.runServes
import io.github.jnbp.nextstop.data.sharedSelectionFor
import io.github.jnbp.nextstop.data.watchJourneys
import io.github.jnbp.nextstop.data.watchShownFrom
import io.github.jnbp.nextstop.data.withoutClearlyWorse
import java.time.OffsetDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import io.github.jnbp.nextstop.data.tightChangeLegs
import org.junit.Test

/**
 * r44: the test cases 1 to 19 of the chart selection (docs/journey-selection.md), on journeys of
 * real charts (see R44Real: recorded searches of 21 Nov 2026).
 */
class JourneySelectionR44Test {
    private val zone = ZoneId.of("Europe/Berlin")
    private fun hm(time: OffsetDateTime) = time.atZoneSameInstant(zone).toLocalTime().toString()
    private fun lines(journey: Journey) = journey.rides.joinToString(">") { it.line ?: "?" }

    /** The journey of [list] leaving and arriving at [times] ("19:13→19:40") on [via] ("S2>U2"), of [level] where two match. */
    private fun j(list: List<Journey>, times: String, via: String, level: TransferComfort? = null): Journey {
        val (from, to) = times.split("→")
        return list.single { hm(it.departure) == from && hm(it.arrival) == to && lines(it) == via && (level == null || journeyComfort(it) == level) }
    }

    private val buch = R44Real.buchAlex
    private val buchNow = R44Real.buchAlexNow
    private val buchIn = MissInputs(R44Real.buchAlexBoards, R44Real.buchAlexPages)
    private fun buchAt(level: TransferComfort, list: List<Journey> = buch, now: OffsetDateTime = buchNow, before: Set<String> = emptySet(), inputs: MissInputs = buchIn, fold: Boolean = true) =
        journeySelection(list, level, now = now, hiddenBefore = before, missInputs = inputs, foldSameWays = fold)
    private val b1913 get() = j(buch, "19:13→19:40", "S2>U2")
    private val a1913 get() = j(buch, "19:13→19:45", "S2>U2")

    // 1. Rule 3 hides the miss journey (Berlin local), every 10 minutes.
    @Test
    fun test01MissJourneyHidden() {
        val sel = buchAt(TransferComfort.Risky)
        val shown = sel.shown!!
        assertTrue(b1913 in shown)
        assertFalse(a1913 in shown)
        assertEquals(HideRule.MissJourney, sel.hideRules[a1913.id])
        assertEquals(b1913.id, sel.hiders[a1913.id])
        val fallback = sel.fallbacks[b1913.id]!!.single()
        assertEquals("S+U Pankow (Berlin)", fallback.station)
        assertEquals("U2", fallback.run!!.line)
        assertEquals("19:34", hm(fallback.run!!.departure))
        assertEquals("19:45", hm(fallback.tail!!))
        // r51: B's change is rated Normal by itself (a minute to spare), but the miss journey
        // 19:45 is folded into B's column at it: B says "sonst 19:45" and the details say so at
        // that change. Nothing folded is lost (see JourneySelectionR50Test for the rule).
        assertEquals(TransferComfort.Normal, journeyComfort(b1913))
        assertTrue(tightChangeLegs(b1913).isEmpty())
        assertEquals(setOf(fallback.keepLegs), sel.foldLegs[b1913.id])
        assertEquals("19:45", hm(sel.tails[b1913.id]!!))
        assertEquals(a1913.arrival, sel.missView.fallbackArrival(b1913, fallback.keepLegs))
        // Without the miss journey in the list nothing is folded: the Normal change says nothing.
        val alone = buchAt(TransferComfort.Risky, list = buch.filter { it.id != a1913.id })
        if (alone.hiders.values.none { it == b1913.id }) {
            assertNull(alone.tails[b1913.id])
            assertNull(alone.missView.fallbackArrival(b1913, fallback.keepLegs))
        }
        // The same pattern at 18:53 and 19:03.
        for ((b, a) in listOf("18:53→19:20" to "18:53→19:25", "19:03→19:30" to "19:03→19:35")) {
            assertEquals(j(buch, b, "S2>U2").id, sel.hiders[j(buch, a, "S2>U2").id])
        }
    }

    // 2. The next run, not an earlier first ride: a safer start stays and is no fallback.
    @Test
    fun test02SaferStartIsNeverHidden() {
        val list = R44Real.ostbfFfo
        val a = j(list, "18:57→21:19", "S3>RE1>RE1")
        val b = j(list, "19:17→21:19", "S3>RE1>RE1")
        assertTrue(isSaferStart(a, b))
        val sel = journeySelection(list, TransferComfort.Risky, now = R44Real.ostbfFfoNow, missInputs = MissInputs(R44Real.ostbfFfoBoards, R44Real.ostbfFfoPages))
        assertTrue(a in sel.shown!!)
        assertTrue(b in sel.shown!!)
        val atErkner = sel.fallbacks[b.id]!!.first()
        assertEquals("21:31", hm(atErkner.run!!.departure))
        assertNotEquals("21:19", hm(atErkner.arrival!!))
    }

    // 3. The same stop is the same name or at most 200 m: Erkner Bhf and Erkner Bhf/ZOB are not.
    @Test
    fun test03ErknerPartsAreTwoStops() {
        val stops = R44Real.ostbfFfo.flatMap { it.legs }.flatMap { listOfNotNull(it.fromPlace, it.toPlace) } +
            R44Real.ostbfFfoBoards.values.flatten().mapNotNull { it.leg.fromPlace }
        val bhf = stops.first { it.name == "S Erkner Bhf" }
        val zob = stops.first { it.name.startsWith("S Erkner Bhf/ZOB") }
        assertFalse(missSameStop(bhf, bhf.name, zob, zob.name))
        assertTrue(missSameStop(bhf, bhf.name, bhf.copy(id = "other"), bhf.name))
    }

    // 4. Stop level, not station complex: changing at Schloßplatz Köpenick or at Krankenhaus Köpenick are two ways.
    @Test
    fun test04StopLevelNotComplex() {
        val list = R44Real.mueggelheim
        val inputs = MissInputs(R44Real.mueggelheimBoards, R44Real.mueggelheimPages)
        val viaHospital = j(list, "00:43→01:54", "N69>N65")
        val sel = journeySelection(list, TransferComfort.Risky, now = R44Real.mueggelheimNow, missInputs = inputs)
        assertTrue(viaHospital in sel.shown!!)
        // B changes at Schloßplatz Köpenick: the N65 at the hospital is no next run of its N65.
        val viaSquare = list.single { hm(it.arrival) == "01:24" && it.rides.first().to.startsWith("Schloßplatz") }
        assertFalse(missFallbacks(viaSquare, inputs, list).any { isMissJourney(viaHospital, viaSquare, it) })
        // (The sprint variant changing at the hospital itself has A as its real miss journey.)
        val sprintAtHospital = list.single { hm(it.arrival) == "01:24" && it.rides.first().to.startsWith("Krankenhaus") }
        assertTrue(missFallbacks(sprintAtHospital, inputs, list).any { isMissJourney(viaHospital, sprintAtHospital, it) })
        val square = list.flatMap { it.legs }.mapNotNull { it.toPlace }.first { it.name.startsWith("Schloßplatz Köpenick") }
        val hospital = list.flatMap { it.legs }.mapNotNull { it.toPlace }.first { it.name.startsWith("Krankenhaus Köpenick") }
        assertFalse(missSameStop(square, square.name, hospital, hospital.name))
    }

    // 5. Short-turn: U2 to Ruhleben and to Theodor-Heuss-Platz from the same stop are one way; a
    // run whose terminus differs counts only with its course known, else nothing is hidden.
    @Test
    fun test05ShortTurn() {
        val b = b1913
        val a = a1913
        assertEquals("Ruhleben", b.rides[1].direction)
        assertEquals("Theodor-Heuss-Platz", a.rides[1].direction)
        assertTrue(missSameWay(a.rides.drop(1), b.rides.drop(1)))
        val key = missChanges(b).single().key
        val run = buchIn.boards[key]!!.first { it.leg.departure == a.rides[1].departure }
        assertTrue(runServes(run, b.rides[1]))
        assertFalse(runServes(run.copy(stopsAfter = null), b.rides[1]))
        // r50: without the courses on the board, A itself (a journey of the search that rides the
        // short-turn from the stop to where B gets off) shows where that run goes: folded as before.
        val noCourses = MissInputs(buchIn.boards.mapValues { (_, runs) -> runs.map { it.copy(stopsAfter = null) } }, buchIn.pages)
        val sel = buchAt(TransferComfort.Risky, inputs = noCourses)
        assertFalse(a in sel.shown!!)
        assertEquals(a.arrival, sel.tails[b.id])
        // Neither the course nor a journey that rides the run: nothing is known of it (see JourneySelectionR50Test).
    }

    // 6. Second change: the miss journey at the second change goes at Knapp; at Normal the pair stays.
    @Test
    fun test06SecondChange() {
        val list = R44Real.antonMon
        val inputs = MissInputs(R44Real.antonMonBoards, R44Real.antonMonPages)
        val b = j(list, "18:00→18:25", "M4>S42>U9")
        val a = j(list, "18:00→18:29", "M4>S42>U9", TransferComfort.Normal)
        assertEquals("18:23", hm(b.rides[2].departure))
        assertEquals("18:27", hm(a.rides[2].departure))
        val knapp = journeySelection(list, TransferComfort.Risky, now = R44Real.antonMonNow, missInputs = inputs)
        assertEquals(HideRule.MissJourney, knapp.hideRules[a.id])
        assertEquals(b.id, knapp.hiders[a.id])
        assertEquals(1, knapp.fallbacks[b.id]!!.first { isMissJourney(a, b, it) }.change)
        // At Normal rule 3 does not apply: B' (U9 18:27) and its miss journey (S42 18:14 > U9 18:35) both stay.
        val later = j(list, "18:00→18:37", "M4>S42>U9")
        val normal = journeySelection(list, TransferComfort.Normal, now = R44Real.antonMonNow, missInputs = inputs)
        assertTrue(a in normal.shown!!)
        assertTrue(later in normal.shown!!)
        assertTrue(normal.tails.isEmpty())
    }

    // 7. Rule 4: the same arrival keeps both; an earlier arrival of the tighter one hides the more relaxed one.
    @Test
    fun test07RuleFourNeedsAnEarlierArrival() {
        val list = R44Real.gesundKoeln
        val relaxed = list.single { it.rides.first().line == "RE3" }
        val knapp = list.single { it.rides.first().line == "S15" }
        assertTrue(journeyComfort(relaxed).ordinal < journeyComfort(knapp).ordinal)
        val same = journeySelection(list, TransferComfort.Risky, now = R44Real.gesundKoelnNow)
        assertTrue(relaxed in same.shown!! && knapp in same.shown!!)
        // The knapp one two minutes earlier there: the relaxed one (as many changes, no less walking) goes.
        val earlier = knapp.copy(legs = knapp.legs.map { if (it === knapp.legs.last()) it.copy(arrival = it.arrival.minusMinutes(2)) else it })
        val sel = journeySelection(listOf(relaxed, earlier), TransferComfort.Risky, now = R44Real.gesundKoelnNow)
        assertEquals(listOf(earlier), sel.shown)
        assertEquals(HideRule.Comfort, sel.hideRules[relaxed.id])
    }

    // 8. Journeys the app made are dominated like any other; the user's swap is not.
    @Test
    fun test08AppMadeJourneysCompete() {
        val list = R44Real.hbfPotsdam
        val made = j(list, "18:37→19:29", "S15>S42>S7>RE1")
        val better = j(list, "18:37→19:22", "S15>S42>S7")
        assertNotNull(made.split)
        val sel = journeySelection(list, TransferComfort.Risky, now = R44Real.hbfPotsdamNow, missInputs = MissInputs.EMPTY)
        assertFalse(made in sel.shown!!)
        assertTrue(better in sel.shown!!)
        assertFalse(made in withoutClearlyWorse(listOf(made, better)))
        val swapped = made.copy(userSwap = true)
        assertTrue(swapped in journeySelection(list.map { if (it === made) swapped else it }, TransferComfort.Risky, now = R44Real.hbfPotsdamNow).shown!!)
    }

    // 9. Never empty: no relaxed journey, Relaxed shows the next level that has one.
    @Test
    fun test09NeverEmpty() {
        val tight = buch.filter { journeyComfort(it) != TransferComfort.Relaxed }
        val sel = buchAt(TransferComfort.Relaxed, list = tight)
        assertTrue(sel.shown!!.isNotEmpty())
        assertNotNull(sel.tighterShown)
    }

    // 10. The continuation keeps B's later changes at B's level or looser: 19:59, not 19:54.
    @Test
    fun test10OptimisticContinuation() {
        val list = R44Real.antonNow
        val b = j(list, "19:25→19:54", "M4>S42>U9", TransferComfort.Normal)
        val sel = journeySelection(list, TransferComfort.Risky, now = R44Real.antonNowNow, missInputs = MissInputs(R44Real.antonNowBoards, R44Real.antonNowPages))
        val atGreifswalder = sel.fallbacks[b.id]!!.first()
        assertEquals("19:39", hm(atGreifswalder.run!!.departure))
        assertEquals("19:59", hm(atGreifswalder.tail!!))
    }

    // 11. Rule 3 only at Knapp and Sprint.
    @Test
    fun test11OnlyAtKnappAndSprint() {
        val normal = buchAt(TransferComfort.Normal)
        assertTrue(a1913 in normal.shown!!)
        assertTrue(normal.tails.isEmpty())
        assertFalse(a1913 in buchAt(TransferComfort.Risky).shown!!)
        // The setting off ("Gleiche Wege zusammenfassen"): each variant its own column, no tail.
        val off = buchAt(TransferComfort.Risky, fold = false)
        assertTrue(a1913 in off.shown!!)
        assertTrue(off.tails.isEmpty())
    }

    // 12. No departure condition on B: a B that has just left still hides its miss journey.
    @Test
    fun test12NoDepartureCondition() {
        val sel = buchAt(TransferComfort.Risky, now = b1913.departure.plusSeconds(5))
        assertEquals(b1913.id, sel.hiders[a1913.id])
    }

    // 13. Features: a step-free A is not hidden by a B with a ride that is not; nor across the bike flag.
    @Test
    fun test13Features() {
        val stepFree = a1913.copy(legs = a1913.legs.map { if (it.walking) it else it.copy(features = it.features + RideFeature.StepFree) })
        val list = buch.map { if (it.id == a1913.id) stepFree else it }
        assertTrue(stepFree in buchAt(TransferComfort.Risky, list = list).shown!!)
        val bike = a1913.copy(legs = a1913.legs.mapIndexed { i, leg -> if (i == 0) leg.copy(cycling = true) else leg })
        val withBike = buch.map { if (it.id == a1913.id) bike else it }
        assertNotEquals(b1913.id, buchAt(TransferComfort.Risky, list = withBike).hiders[bike.id])
    }

    // 14. Chained hides: a B hidden itself hides nothing.
    @Test
    fun test14ChainedHides() {
        val sel = buchAt(TransferComfort.VeryRisky)
        assertFalse(b1913 in sel.shown!!)
        assertNotEquals(b1913.id, sel.hiders[a1913.id])
        // Every hider is shown.
        val shown = sel.shown!!.map { it.id }.toSet()
        sel.hiders.values.forEach { assertTrue(it in shown) }
    }

    // 15. The slot: B missed, A in its place with the note; B back only after two refreshes with room.
    @Test
    fun test15Slot() {
        val s2 = b1913.rides.first()
        fun late(minutes: Long) = buch.map { journey ->
            journey.copy(legs = journey.legs.map { leg -> if (leg.tripId == s2.tripId) leg.copy(arrival = leg.arrival.plusMinutes(minutes)) else leg })
        }
        val first = buchAt(TransferComfort.Risky)
        assertFalse("slot 1", a1913 in first.shown!!)
        val missedList = late(6)
        val bLate = missedList.first { it.id == b1913.id }
        assertFalse("slot 2", journeyReachable(bLate))
        val missed = buchAt(TransferComfort.Risky, list = missedList, now = buchNow.plusMinutes(1), before = first.remembered)
        val aNow = missed.shown!!.first { it.id == a1913.id }
        assertFalse("slot 3", missed.shown!!.any { it.id == b1913.id })
        val note = missed.missNotes[aNow.id]!!
        assertEquals("S+U Pankow (Berlin)", note.station)
        assertEquals("U2", note.line)
        assertEquals("19:34", hm(note.departure))
        // On time again: the first refresh (another minute) keeps A; a second call in the same
        // minute is no refresh; the second refresh brings B back.
        val back1 = buchAt(TransferComfort.Risky, now = buchNow.plusMinutes(2), before = missed.remembered)
        assertTrue(a1913 in back1.shown!!)
        assertFalse(b1913 in back1.shown!!)
        assertEquals(HideRule.Slot, back1.hideRules[b1913.id])
        assertNull(back1.missNotes[a1913.id])
        val again = buchAt(TransferComfort.Risky, now = buchNow.plusMinutes(2), before = back1.remembered)
        assertFalse(b1913 in again.shown!!)
        val back2 = buchAt(TransferComfort.Risky, now = buchNow.plusMinutes(3), before = again.remembered)
        assertTrue(b1913 in back2.shown!!)
        assertFalse(a1913 in back2.shown!!)
        // Missed again while held: the count starts anew.
        val missedAgain = buchAt(TransferComfort.Risky, list = missedList, now = buchNow.plusMinutes(5), before = back1.remembered)
        assertTrue(missedAgain.shown!!.any { it.id == a1913.id })
    }

    // 16. "+N": what the next level would no longer show (the relaxed S2 > U2 columns among them) is
    // still counted for the capture, but the level bar offers only what it adds (r51).
    @Test
    fun test16NetPlusN() {
        val normal = buchAt(TransferComfort.Normal)
        val next = normal.nextLevel!!
        val atNext = buchAt(next).shown!!.map { it.id }.toSet()
        val removed = normal.shown!!.count { it.id !in atNext && journeyReachable(it) && !it.departure.isBefore(buchNow) }
        assertEquals(removed, normal.nextRemoved)
        assertTrue(normal.nextRemoved >= 3)
        // The bar: "+4" for four added and two removed, never a minus; nothing where none is added.
        assertEquals(4, levelOffer(4, 2))
        assertEquals(3, levelOffer(3, 0))
        assertNull(levelOffer(0, 2))
        assertNull(levelOffer(0, 0))
        // What it adds lies in the future, can be done, shows at the next level and does not show now.
        val shownNow = normal.shown!!.map { it.id }.toSet()
        val added = buchAt(next).shown!!.count { it.id !in shownNow && journeyReachable(it) && !it.departure.isBefore(buchNow) }
        assertEquals(added, normal.nextCount)
    }

    // 17. levelAnchor follows the hider: the relaxed 18:53→19:25 picked at Normal, then Knapp: 18:53→19:20.
    @Test
    fun test17LevelAnchor() {
        val picked = j(buch, "18:53→19:25", "S2>U2")
        val knapp = buchAt(TransferComfort.Risky)
        assertEquals(j(buch, "18:53→19:20", "S2>U2"), levelAnchor(picked, knapp.shown!!, knapp.hiders))
    }

    // 18. A followed B whose change is missed continues with its fallback: U2 19:14 → 19:25.
    @Test
    fun test18FollowedHandsOver() {
        val b = j(buch, "18:53→19:20", "S2>U2")
        val change = missChanges(b).single()
        val fallback = buchAt(TransferComfort.Risky).fallbacks[b.id]!!.single()
        assertEquals("19:14", hm(fallback.run!!.departure))
        assertEquals("19:25", hm(fallback.tail!!))
        // The S2 late: its change to the U2 of 19:09 is missed.
        val arriving = change.arriving.copy(arrival = change.next.departure.plusMinutes(1))
        val options = buchIn.pages[change.key]!!.sortedBy { it.departure }
        val times = options.map { changeTime(arriving, it.rides.first()) }
        val chosen = options.indexOfFirst { it.rides.first().tripId == b.rides[1].tripId && it.rides.first().departure == b.rides[1].departure }
        val rescue = fallbackRescueChoice(chosen, times, options, fallback.run)
        assertNotNull(rescue)
        assertEquals("19:14", hm(options[rescue!!].rides.first().departure))
        assertEquals("U2", options[rescue].rides.first().line)
    }

    // 19. The watch: the phone's set (with its tails) when it shows the same search; else the same pass without rule 3.
    @Test
    fun test19Watch() {
        val sel = buchAt(TransferComfort.Risky)
        val shared = SharedSelection("from", "to", TransferComfort.Risky, 1_000L, sel.shown!!, sel.tails)
        assertNotNull(sharedSelectionFor(shared, "from", "to", TransferComfort.Risky, 2_000L))
        assertNull(sharedSelectionFor(shared, "from", "to", TransferComfort.Normal, 2_000L))
        assertNull(sharedSelectionFor(shared, "from", "other", TransferComfort.Risky, 2_000L))
        assertNull(sharedSelectionFor(shared, "from", "to", TransferComfort.Risky, 1_000L + 10 * 60_000L))
        val watch = watchShownFrom(shared, 20, buchNow)
        assertEquals(sel.shown!!.filter { journeyReachable(it) && !it.departure.isBefore(buchNow) }, watch)
        assertTrue(watch.all { it.id !in sel.tails || shared.tails[it.id] == sel.tails[it.id] })
        // The watch's own search (no follow-ups): rule 4 still applies.
        val own = watchJourneys(buch, TransferComfort.Risky, 20, buchNow)
        assertFalse(j(buch, "19:13→19:48", "S2>U8") in own)
    }

}
