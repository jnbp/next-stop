package io.github.jnbp.nextstop.ui

import io.github.jnbp.nextstop.data.TransferComfort
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** rv100: the level bar of design B4 ("gefüllte Kammer"): stops, snapping, "+N" and what it says aloud. */
class LevelChamberTest {
    private val levels = TransferComfort.entries

    @Test
    fun eachStopSitsAtTheCentreOfItsNamesColumn() {
        assertEquals(50f, levelStopX(0f, 400f, 4), 0.001f)
        assertEquals(150f, levelStopX(1f, 400f, 4), 0.001f)
        assertEquals(250f, levelStopX(2f, 400f, 4), 0.001f)
        assertEquals(350f, levelStopX(3f, 400f, 4), 0.001f)
        // Between two stops while it springs; held to the ends (an overshoot never leaves the track).
        assertEquals(200f, levelStopX(1.5f, 400f, 4), 0.001f)
        assertEquals(350f, levelStopX(3.08f, 400f, 4), 0.001f)
        assertEquals(50f, levelStopX(-0.1f, 400f, 4), 0.001f)
        assertEquals(0f, levelStopX(Float.NaN, 400f, 4), 0.001f)
        assertEquals(0f, levelStopX(1f, 0f, 4), 0.001f)
        assertEquals(0f, levelStopX(1f, 400f, 0), 0.001f)
    }

    @Test
    fun theTrackPositionIsTheInverseOfTheStops() {
        for (stop in 0..3) assertEquals(stop.toFloat(), levelTrackPosition(levelStopX(stop.toFloat(), 360f, 4), 360f, 4), 0.001f)
        assertEquals(0f, levelTrackPosition(0f, 400f, 4), 0.001f)
        assertEquals(3f, levelTrackPosition(400f, 400f, 4), 0.001f)
        assertEquals(0f, levelTrackPosition(-30f, 400f, 4), 0.001f)
        assertEquals(0f, levelTrackPosition(10f, 0f, 4), 0.001f)
    }

    @Test
    fun aTapOrADragSnapsToTheStopOfTheColumnUnderIt() {
        // Each column of a name picks its own level, edges included.
        assertEquals(0, levelStopAt(0f, 400f, 4))
        assertEquals(0, levelStopAt(99f, 400f, 4))
        assertEquals(1, levelStopAt(101f, 400f, 4))
        assertEquals(1, levelStopAt(199f, 400f, 4))
        assertEquals(2, levelStopAt(201f, 400f, 4))
        assertEquals(3, levelStopAt(301f, 400f, 4))
        assertEquals(3, levelStopAt(400f, 400f, 4))
        assertEquals(3, levelStopAt(900f, 400f, 4))
        assertEquals(0, levelStopAt(-50f, 400f, 4))
        // The same as the column the old bar of four segments picked (x / width * count).
        for (x in 0 until 400 step 7) {
            assertEquals((x / 400f * 4).toInt().coerceIn(0, 3), levelStopAt(x.toFloat(), 400f, 4))
        }
    }

    @Test
    fun separatorsLieBetweenTheColumnsAndColoursAtTheStops() {
        assertEquals(listOf(0.25f, 0.5f, 0.75f), levelSeparators(4))
        assertEquals(listOf(0.125f, 0.375f, 0.625f, 0.875f), levelGradientStops(4))
        assertTrue(levelSeparators(1).isEmpty())
        assertTrue(levelSeparators(0).isEmpty())
    }

    @Test
    fun theOfferFollowsTheNextTighterLevelOnly() {
        // By default the next tighter level carries "+N".
        assertEquals(3, levelOfferCount(TransferComfort.Normal, TransferComfort.Relaxed, null, 3))
        assertEquals(0, levelOfferCount(TransferComfort.Risky, TransferComfort.Relaxed, null, 3))
        assertEquals(0, levelOfferCount(TransferComfort.Relaxed, TransferComfort.Relaxed, null, 3))
        // A named tighter level (one with hidden journeys further out).
        assertEquals(2, levelOfferCount(TransferComfort.VeryRisky, TransferComfort.Normal, TransferComfort.VeryRisky, 2))
        assertEquals(0, levelOfferCount(TransferComfort.Risky, TransferComfort.Normal, TransferComfort.VeryRisky, 2))
        // Never "+0", never beside a level that is shown already, nothing after Sprint.
        assertEquals(0, levelOfferCount(TransferComfort.Normal, TransferComfort.Relaxed, null, 0))
        assertEquals(0, levelOfferCount(TransferComfort.Relaxed, TransferComfort.Normal, TransferComfort.Relaxed, 4))
        for (entry in levels) assertEquals(0, levelOfferCount(entry, TransferComfort.VeryRisky, null, 5))
    }

    @Test
    fun theOfferIsTheOldSegmentsOffer() {
        // Before rv100: offer = if (entry == offerLevel && entry.ordinal > level.ordinal) levelOffer(count, 0) else null.
        for (level in levels) for (tighter in listOf(null) + levels) for (count in 0..3) for (entry in levels) {
            val offerLevel = tighter ?: levels.getOrNull(level.ordinal + 1)
            val old = if (entry == offerLevel && entry.ordinal > level.ordinal) levelOffer(count, 0) else null
            assertEquals("$entry at $level, $tighter +$count", old ?: 0, levelOfferCount(entry, level, tighter, count))
        }
    }

    @Test
    fun whatIsReadOutIsUnchanged() {
        // Before rv100: picked -> none; included (more relaxed) -> "included"; "+N" -> the plural; else none.
        for (level in levels) for (offer in 0..2) for (entry in levels) {
            val old = when {
                entry == level -> LevelSpoken.None
                entry.ordinal < level.ordinal -> LevelSpoken.Included
                offer > 0 -> LevelSpoken.Offer
                else -> LevelSpoken.None
            }
            assertEquals(old, levelSpoken(entry, level, offer))
        }
    }

    @Test
    fun theSpokenOfferCarriesItsNumberForTheWalkthrough() {
        // UiWalkthroughTest reads "+N" as the first number of the stateDescription; SelectionCheck compares it.
        for (dir in listOf("values", "values-de")) {
            val xml = listOf(File("app/src/main/res/$dir/strings.xml"), File("src/main/res/$dir/strings.xml")).first { it.isFile }.readText()
            val plural = Regex("<plurals name=\"level_tighter_more\">(.*?)</plurals>", RegexOption.DOT_MATCHES_ALL).find(xml)?.groupValues?.get(1)
            assertTrue("$dir has level_tighter_more", plural != null)
            Regex("<item quantity=\"\\w+\">(.*?)</item>").findAll(plural!!).forEach { item ->
                assertTrue("$dir: ${item.groupValues[1]}", item.groupValues[1].contains("%1\$d") || item.groupValues[1].contains("%d"))
            }
        }
    }

    @Test
    fun namesOfShownLevelsAreBold() {
        assertTrue(levelNameIncluded(TransferComfort.Relaxed, TransferComfort.Risky))
        assertTrue(levelNameIncluded(TransferComfort.Risky, TransferComfort.Risky))
        assertFalse(levelNameIncluded(TransferComfort.VeryRisky, TransferComfort.Risky))
        assertFalse(levelNameIncluded(TransferComfort.Normal, TransferComfort.Relaxed))
    }

    @Test
    fun theThumbCarriesTheFiguresOfTheBarBefore() {
        // rv102: the figures of the bar before rv100: a stroll with a coffee, a walk, a jog, a run with wind lines.
        assertTrue(levelGait(TransferComfort.Relaxed).cup)
        assertTrue(levelGait(TransferComfort.VeryRisky).windLines)
        val pace = levels.map { levelGait(it).hz }
        assertEquals(pace.sorted(), pace)
        assertEquals(levels.size, pace.toSet().size)
        // The thumb draws that figure, in the old ink, with no icon of its own.
        val source = sequenceOf("src/main/java/io/github/jnbp/nextstop/ui/LevelChamber.kt", "app/src/main/java/io/github/jnbp/nextstop/ui/LevelChamber.kt")
            .map { File(it) }.first { it.exists() }.readText()
        assertTrue(source.contains("LevelGaitFigure(level = level"))
        assertTrue(source.contains("levelPaceInkDark("))
        assertFalse(source.contains("GlyphIcon("))
    }

    @Test
    fun rightToLeftTheStopsRunFromTheRightAsTheNamesDo() {
        // The names' columns are mirrored in a right-to-left layout: Relaxed is the rightmost.
        assertEquals(3, levelStopAt(0f, 400f, 4, rtl = true))
        assertEquals(3, levelStopAt(99f, 400f, 4, rtl = true))
        assertEquals(2, levelStopAt(101f, 400f, 4, rtl = true))
        assertEquals(1, levelStopAt(299f, 400f, 4, rtl = true))
        assertEquals(0, levelStopAt(301f, 400f, 4, rtl = true))
        assertEquals(0, levelStopAt(400f, 400f, 4, rtl = true))
        // Mirror of the left-to-right position at the same distance from the start.
        for (x in listOf(0f, 37f, 150f, 260f, 400f)) {
            assertEquals(levelTrackPosition(x, 400f, 4), levelTrackPosition(400f - x, 400f, 4, rtl = true), 0.001f)
        }
    }
}
