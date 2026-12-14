package io.github.jnbp.nextstop.wear

import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.Leg
import io.github.jnbp.nextstop.data.PlanBOption
import io.github.jnbp.nextstop.data.PlanBSource
import io.github.jnbp.nextstop.data.Stop
import io.github.jnbp.nextstop.data.TransferComfort
import io.github.jnbp.nextstop.data.planBTaken
import java.time.OffsetDateTime
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** rv144watchplanb: the phone's Plan B for the watch: what goes into the trip state, and a way taken on the watch. Made-up stops only. */
class WatchPlanBTest {
    private val start: OffsetDateTime = OffsetDateTime.parse("2026-01-01T21:00:00+01:00")
    private fun at(minutes: Long) = start.plusMinutes(minutes)
    private fun stop(name: String) = Stop("id$name", "Stop $name", 52.0, 13.0, null)

    private fun ride(line: String, from: String, to: String, leaves: Long, arrives: Long, platform: String? = null) =
        Leg(
            line, "suburban", false, "Stop $from", "Stop $to", at(leaves), at(leaves), at(arrives), at(arrives),
            platform, null, null, false, fromPlace = stop(from), toPlace = stop(to), tripId = "t$line", realtime = true,
        )

    private fun walk(from: String, to: String, leaves: Long, arrives: Long) =
        Leg(null, "walking", true, "Stop $from", "Stop $to", at(leaves), null, at(arrives), null, null, null, null, false, fromPlace = stop(from), toPlace = stop(to))

    // S1 from A to the change C (arrives 21:10), 2 minutes on foot, S2 from C to Z at 21:15, there at 21:30.
    private val followed = Journey(listOf(ride("S1", "A", "C", 0, 10), walk("C", "C2", 10, 12), ride("S2", "C2", "Z", 15, 30, "3")))

    private fun option(key: String, line: String, leaves: Long, arrives: Long, delta: Long, level: TransferComfort = TransferComfort.Normal, walk: Boolean = true): PlanBOption {
        val rest = Journey(listOfNotNull(if (walk) walk("C", "C3", 10, 12) else null, ride(line, "C3", "Z", leaves, arrives, "4")))
        val whole = Journey(followed.legs.take(1) + rest.legs)
        return PlanBOption(key, whole, rest, 1, null, PlanBSource.OtherWay, delta, level)
    }

    private val later = option("w1", "S8", 18, 36, 6, TransferComfort.Risky)
    private val sooner = option("w2", "S9", 13, 27, -3, walk = false)

    private fun share(vararg options: PlanBOption, at: Long = 1_000L, open: Boolean = false) =
        WatchPlanBShare(followed.id, followed.legs.size, 1, options.toList(), at, open)

    private fun json(share: WatchPlanBShare, now: OffsetDateTime = at(5)) =
        watchPlanBJson(followed, share, now, color = { 0xFF00FF00.toInt() }, stopName = { it.from })

    @Test
    fun thePlanBOfTheChangeAheadGoesToTheWatchCompactly() {
        val planB = json(share(sooner, later, at = 42_000L, open = true))!!
        // The change before the second ride of the plan.
        assertEquals(1, planB.getInt("ride"))
        assertEquals(42_000L, planB.getLong("at"))
        assertTrue(planB.getBoolean("open"))
        val own = planB.getJSONObject("own")
        assertEquals("S2", own.getString("line"))
        assertEquals(at(15).toInstant().toEpochMilli(), own.getLong("dep"))
        assertEquals(at(30).toInstant().toEpochMilli(), own.getLong("arr"))
        val ways = planB.getJSONArray("ways")
        assertEquals(2, ways.length())
        val first = ways.getJSONObject(0)
        assertEquals("w2", first.getString("key"))
        assertEquals("S9", first.getString("line"))
        assertEquals(-3, first.getInt("delta"))
        assertEquals("Stop C3", first.getString("stop"))
        assertEquals("4", first.getString("platform"))
        assertFalse(first.has("walk"))
        assertEquals(0xFF00FF00L, first.getLong("color"))
        val second = ways.getJSONObject(1)
        assertEquals(6, second.getInt("delta"))
        assertEquals(2, second.getInt("walk"))
        assertEquals("Risky", second.getString("level"))
        assertEquals(at(36).toInstant().toEpochMilli(), second.getLong("arr"))
        // Folded by default: no "open" at all.
        assertFalse(json(share(later))!!.has("open"))
    }

    @Test
    fun nothingGoesWithoutAWayForAnotherJourneyOrOnceTheChangeIsBehind() {
        assertNull(json(share()))
        assertNull(json(WatchPlanBShare("other", followed.legs.size, 1, listOf(later), 1L, false)))
        assertNull(json(WatchPlanBShare(followed.id, followed.legs.size + 1, 1, listOf(later), 1L, false)))
        // The ride after the change has left.
        assertNull(json(share(later), now = at(16)))
        // At most WATCH_PLAN_B_MAX ways.
        val many = (1..6).map { option("k$it", "S$it", 16L + it, 32L + it, it.toLong()) }
        assertEquals(WATCH_PLAN_B_MAX, json(share(*many.toTypedArray()))!!.getJSONArray("ways").length())
    }

    @Test
    fun onlyAChangeOfTheWaysOrAMuchNewerFindIsWrittenAgain() {
        val first = share(later, at = 0L)
        assertTrue(watchPlanBChanged(null, first))
        assertFalse(watchPlanBChanged(first, share(later, at = WATCH_PLAN_B_AGE_STEP_MILLIS - 1)))
        assertTrue(watchPlanBChanged(first, share(later, at = WATCH_PLAN_B_AGE_STEP_MILLIS)))
        assertTrue(watchPlanBChanged(first, share(later, sooner, at = 1L)))
        assertTrue(watchPlanBChanged(first, share(later, at = 1L, open = true)))
        assertTrue(watchPlanBChanged(first, null))
        assertFalse(watchPlanBChanged(null, null))
    }

    @Test
    fun aWayTakenOnTheWatchIsTheOneSentForTheSameJourney() {
        // The payload as the watch builds it (PlanBWays.takePayload there).
        val payload = JSONObject().put("key", "w1").put("trip", "tok").toString().toByteArray(Charsets.UTF_8)
        val key = watchPlanBTakeKey(payload)
        assertEquals("w1", key)
        assertNull(watchPlanBTakeKey("{}".toByteArray()))
        assertNull(watchPlanBTakeKey("not json".toByteArray()))
        val kept = share(sooner, later)
        assertSame(later, watchPlanBChoice(kept, followed, key))
        assertNull(watchPlanBChoice(kept, followed, "gone"))
        assertNull(watchPlanBChoice(null, followed, key))
        // The trip moved on to another journey (or its legs changed) meanwhile: nothing is taken.
        assertNull(watchPlanBChoice(kept, Journey(followed.legs.dropLast(1)), key))
        // Taken as the phone's own Plan B takes it: the plan up to the change, then the way.
        val taken = planBTaken(followed, watchPlanBChoice(kept, followed, key)!!)
        assertEquals(listOf("S1", null, "S8"), taken.legs.map { it.line })
        assertTrue(taken.userSwap)
        assertNotNull(taken)
    }

    @Test
    fun theFeedKeepsWhatTheBlockShowsForItsJourneyOnly() {
        WatchPlanBFeed.clear()
        WatchPlanBFeed.offer(followed, 1, listOf(later), 5L, false)
        assertEquals(listOf(later), WatchPlanBFeed.current(followed)?.options)
        assertNull(WatchPlanBFeed.current(Journey(followed.legs.dropLast(1))))
        assertNull(WatchPlanBFeed.current(null))
        WatchPlanBFeed.clear()
        assertNull(WatchPlanBFeed.current(followed))
    }
}
