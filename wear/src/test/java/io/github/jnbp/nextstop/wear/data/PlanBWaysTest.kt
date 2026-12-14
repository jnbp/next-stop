package io.github.jnbp.nextstop.wear.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** rv144watchplanb: the phone's Plan B on the watch: the trip state's "planB", the fold, the cards' words and "Diesen nehmen". Made-up stops only. */
class PlanBWaysTest {
    private val minute = 60_000L
    private val later = PlanBWay("w1", "S8", "suburban", 21 * minute, 40 * minute, 6, "Stop C", "4", walkMinutes = 2, level = TransferComfort.Risky, color = 0xFF55AA00L)
    private val sooner = PlanBWay("w2", "S9", "suburban", 19 * minute, 31 * minute, -3, "Stop C", null)
    private val own = PlanBOwn("S2", "suburban", 20 * minute, 34 * minute, TransferComfort.Risky)
    private val ways = PlanBWays(ride = 1, ways = listOf(sooner, later), own = own, at = 5_000L)

    // As the phone writes it (PhoneBridge: watchPlanBJson), colours as signed ints.
    private val phoneJson = """
        {"active":true,"kind":"GetOff","fromPhone":true,"tripKey":"tok","planIndex":0,
         "plan":[{"line":"S1","product":"suburban","from":"Stop A","to":"Stop C","dep":1,"arr":2},
                 {"line":"S2","product":"suburban","from":"Stop C","to":"Stop Z","dep":3,"arr":4,"walkBefore":2}],
         "planB":{"ride":1,"at":42000,"open":true,
           "own":{"line":"S2","product":"suburban","dep":3,"arr":4,"level":"Normal","color":-16711936},
           "ways":[{"key":"w1","line":"S8","product":"suburban","dep":5,"arr":6,"delta":6,"stop":"Stop C","platform":"4","walk":2,"level":"Risky","color":-16711936},
                   {"key":"","dep":5},{"key":"w3","line":null,"product":"bus","dep":7,"arr":8,"delta":-2,"stop":"Stop D","level":"Unknown","exit":"Stop B"}]}}
    """.trimIndent()

    @Test
    fun thePhonesPlanBIsReadWithTheTripState() {
        val trip = TripSnapshot.parse(phoneJson)
        assertNotNull(trip.planB)
        val planB = trip.planB!!
        assertEquals(1, planB.ride)
        assertEquals(42_000L, planB.at)
        assertTrue(planB.open)
        assertEquals(TransferComfort.Normal, planB.own?.level)
        assertEquals(0xFF00FF00L, planB.own?.color)
        // A way without a key is left out; an unknown level is none.
        assertEquals(listOf("w1", "w3"), planB.ways.map { it.key })
        val first = planB.ways[0]
        assertEquals(2, first.walkMinutes)
        assertEquals("4", first.platform)
        assertEquals(TransferComfort.Risky, first.level)
        assertEquals(0xFF00FF00L, first.color)
        val third = planB.ways[1]
        assertNull(third.line)
        assertNull(third.level)
        assertEquals("Stop B", third.exit)
        // Kept by the watch (its stored state) and read again the same.
        assertEquals(trip.planB, TripSnapshot.parse(trip.toJson()).planB)
        assertEquals(ways, PlanBWays.parse(ways.toJson()))
    }

    @Test
    fun withoutPlanBOrWithoutAWayNothingIsShown() {
        assertNull(TripSnapshot.parse("""{"active":true}""").planB)
        assertNull(PlanBWays.parse(JSONObject("""{"ride":1,"ways":[]}""")))
        assertNull(PlanBWays.parse(JSONObject("""{"ride":0,"ways":[{"key":"a","dep":1}]}""")))
        assertNull(PlanBWays.parse(JSONObject("""{"ride":1}""")))
    }

    @Test
    fun planBIsShownUnderAChangeStillAheadOfATripOfThePhone() {
        val plan = listOf(
            PlanRide("S1", "suburban", null, "Stop A", "Stop C", 1, 2),
            PlanRide("S2", "suburban", null, "Stop C", "Stop Z", 3, 4),
        )
        val onBoard = TripSnapshot(active = true, kind = StepKind.GetOff, plan = plan, planIndex = 0, planB = ways)
        assertEquals(ways, planBShownOf(onBoard))
        // Boarding the ride after the change: still ahead.
        assertEquals(ways, planBShownOf(onBoard.copy(kind = StepKind.Board, planIndex = 1)))
        // On the ride after the change: behind.
        assertNull(planBShownOf(onBoard.copy(kind = StepKind.GetOff, planIndex = 1)))
        assertNull(planBShownOf(onBoard.copy(kind = StepKind.Arrived)))
        assertNull(planBShownOf(onBoard.copy(kind = StepKind.WalkToEnd)))
        // The watch's own trip, or a change the plan does not have.
        assertNull(planBShownOf(onBoard.copy(fromPhone = false)))
        assertNull(planBShownOf(onBoard.copy(planB = ways.copy(ride = 2))))
        assertNull(planBShownOf(onBoard.copy(planB = null)))
    }

    @Test
    fun foldedByDefaultUnfoldedByTheUserForThatChangeOnly() {
        val folded = planBFoldFor(null, ways, "tok")
        assertFalse(folded.open)
        val opened = folded.toggled()
        assertTrue(opened.open)
        // A newer state of the same change keeps what the user did.
        assertTrue(planBFoldFor(opened, ways.copy(at = 9_000L, ways = listOf(later)), "tok").open)
        // The next change, or another trip, starts as the phone's setting says.
        assertFalse(planBFoldFor(opened, ways.copy(ride = 2), "tok").open)
        assertFalse(planBFoldFor(opened, ways, "other").open)
        // The phone's "Anschluss unterwegs wählen" unfolding the next change by itself.
        assertTrue(planBFoldFor(null, ways.copy(open = true), "tok").open)
        assertFalse(planBFoldFor(null, ways.copy(open = true), "tok").toggled().open)
    }

    @Test
    fun theCardsSayTheDeltaTheWalkAndATightLevel() {
        assertEquals("+6′", planBDeltaText(6))
        assertEquals("−3′", planBDeltaText(-3))
        assertEquals("±0′", planBDeltaText(0))
        assertEquals(-3, planBBest(listOf(later, sooner)))
        assertNull(planBBest(emptyList()))
        val walk = { m: Int -> "$m′ zu Fuß" }
        val level = { l: TransferComfort -> when (l) { TransferComfort.Risky -> "Knapp"; TransferComfort.VeryRisky -> "Sprint"; else -> l.name } }
        val pieces = planBSubline(later, walk, level)
        assertEquals(listOf("+6′", "2′ zu Fuß", "Knapp"), pieces.map { it.text })
        assertEquals(listOf(PlanBPieceTone.Later, PlanBPieceTone.Plain, PlanBPieceTone.Level), pieces.map { it.tone })
        assertEquals(TransferComfort.Risky, pieces[2].level)
        // Sooner, no walk, a relaxed or normal level unsaid.
        val quick = planBSubline(sooner.copy(level = TransferComfort.Normal), walk, level)
        assertEquals(listOf("−3′"), quick.map { it.text })
        assertEquals(PlanBPieceTone.Sooner, quick.single().tone)
        assertEquals(PlanBPieceTone.Plain, planBSubline(sooner.copy(deltaMinutes = 0), walk, level).single().tone)
        assertEquals("Sprint", planBSubline(sooner.copy(level = TransferComfort.VeryRisky), walk, level).last().text)
        // Narrow: the walk goes first, then all but the delta.
        val wordings = planBSublineWordings(pieces).map { list -> list.joinToString(" · ") { it.text } }
        assertEquals(listOf("+6′ · 2′ zu Fuß · Knapp", "+6′ · Knapp", "+6′"), wordings)
        assertEquals(1, planBSublineWordings(quick).size)
        assertTrue(planBSublineWordings(emptyList()).isEmpty())
    }

    @Test
    fun takingAWaySendsItsKeyToThePhone() {
        val payload = PlanBWays.takePayload(later, "tok")
        val json = JSONObject(String(payload, Charsets.UTF_8))
        assertEquals("w1", json.getString("key"))
        assertEquals("tok", json.getString("trip"))
        assertEquals("w1", PlanBWays.takenKey(payload))
        assertNull(PlanBWays.takenKey("{}".toByteArray()))
        assertNull(PlanBWays.takenKey("broken".toByteArray()))
        assertTrue(JSONObject(String(PlanBWays.takePayload(later, null), Charsets.UTF_8)).isNull("trip"))
        assertEquals(later, ways.way("w1"))
        assertNull(ways.way("gone"))
        assertNull(ways.way(null))
        assertEquals("/nextstop/plan-b-take", Protocol.MSG_PLAN_B_TAKE)
    }
}
