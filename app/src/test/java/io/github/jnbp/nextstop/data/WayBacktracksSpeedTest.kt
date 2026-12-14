package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * withoutBacktracks on long ways: the same answer as the way it was worked out before (three new
 * lists per cut), in a bounded time. Made-up coordinates only.
 */
class WayBacktracksSpeedTest {
    private val origin = 50.0 to 10.0
    private fun at(east: Double, north: Double = 0.0) = BoardingGeometry.moved(origin, north, east)

    // The algorithm as it was, as the reference.
    private fun reference(path: List<Pair<Double, Double>>): List<Pair<Double, Double>> {
        if (path.size < 3) return path
        var p = PathJoin.deduped(path)
        var changed = false
        var i = 1
        while (i < p.size - 1) {
            if (PathJoin.turnDegrees(p[i - 1], p[i], p[i + 1]) < BACKTRACK_DEGREES) { i++; continue }
            var start = i - 1
            var behind = PathJoin.meters(p[start], p[i])
            while (start > 0 && behind < BACKTRACK_METERS) { behind += PathJoin.meters(p[start - 1], p[start]); start-- }
            var rejoin = -1
            var run = 0.0
            for (k in i + 1 until p.size) {
                run += PathJoin.meters(p[k - 1], p[k])
                if (run > BACKTRACK_METERS) break
                if (PathJoin.nearest(p, p[k], start, i).meters <= BACKTRACK_NEAR_METERS) rejoin = k
            }
            if (rejoin < 0) { i++; continue }
            val hit = PathJoin.nearest(p, p[rejoin], start, i)
            val after = p.getOrNull(rejoin + 1)
            val onward = after == null || PathJoin.nearest(p, after, start, i).let { next ->
                next.meters > BACKTRACK_NEAR_METERS || next.index > hit.index || (next.index == hit.index && next.share >= hit.share)
            }
            if (!onward) { i++; continue }
            p = PathJoin.deduped(p.subList(0, hit.index + 1) + hit.point + p.subList(rejoin + 1, p.size))
            changed = true
            i = maxOf(1, hit.index)
        }
        return if (changed) p else path
    }

    // A way stitched stop by stop: every [every] points it overshoots by [over] metres and comes back.
    private fun stitched(points: Int, every: Int, over: Double, back: Double): List<Pair<Double, Double>> {
        val way = ArrayList<Pair<Double, Double>>(points)
        var x = 0.0
        while (way.size < points) {
            repeat(every) { way.add(at(x)); x += 5.0 }
            way.add(at(x + over))
            way.add(at(x - back, 2.0))
        }
        return way.take(points)
    }

    @Test
    fun theSameAnswerAsBefore() {
        val ways = listOf(
            stitched(600, 18, 30.0, 20.0),
            stitched(600, 3, 12.0, 10.0),
            stitched(400, 7, 0.3, 0.2),
            // Jitter that runs back a little at every point.
            (0 until 500).map { i -> at(i * 2.0 - (i % 2) * 3.0) },
            // A hairpin longer than the limit: stays.
            (0..40).map { at(it * 20.0) } + (0..40).map { at(800.0 - it * 20.0, 30.0) },
        )
        for (way in ways) assertEquals(reference(way), withoutBacktracks(way))
    }

    @Test
    fun aLongWayIsQuick() {
        val way = stitched(5000, 18, 30.0, 20.0)
        withoutBacktracks(way)
        val started = System.nanoTime()
        val clean = withoutBacktracks(way)
        val millis = (System.nanoTime() - started) / 1_000_000
        assertTrue("took $millis ms", millis < 500)
        assertTrue(clean.size < way.size)
        // A long straight way with dense points: nothing to cut, the very same list.
        val straight = (0 until 5000).map { at(it * 1.0) }
        val t = System.nanoTime()
        assertTrue(withoutBacktracks(straight) === straight)
        assertTrue((System.nanoTime() - t) / 1_000_000 < 200)
    }
}
