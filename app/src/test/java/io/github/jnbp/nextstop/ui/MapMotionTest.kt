package io.github.jnbp.nextstop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * rv150/rv163 (the owner: signs that give way vanished abruptly): the level of motion of the map,
 * the placement fade, that only slow pops in a row switch it off, and that no paint change is
 * left to the style's transition.
 */
class MapMotionTest {
    private val strong = MotionDevice(lowRam = false, performanceClass = 33, totalMemoryMb = 8000, cores = 8)

    @Test
    fun aPhoneWithAPerformanceClassAnimatesALowRamOneNever() {
        assertTrue(motionCapable(strong))
        assertTrue(motionCapable(MotionDevice(false, 30, 2000, 4)))
        assertFalse(motionCapable(MotionDevice(true, 33, 8000, 8)))
    }

    @Test
    fun withoutAClassMemoryAndCoresDecide() {
        assertTrue(motionCapable(MotionDevice(false, 0, 4000, 8)))
        assertTrue(motionCapable(MotionDevice(false, 0, MOTION_MIN_MEMORY_MB, MOTION_MIN_CORES)))
        assertFalse(motionCapable(MotionDevice(false, 0, 3000, 8)))
        assertFalse(motionCapable(MotionDevice(false, 0, 6000, 4)))
        // A class below Android 11's level says nothing: memory and cores again.
        assertFalse(motionCapable(MotionDevice(false, 29, 2000, 4)))
    }

    @Test
    fun theMapPopsOnlyWhenEverythingAllowsIt() {
        assertEquals(MapMotionLevel.Pop, mapMotionLevel(animationsOn = true, batterySaver = false, capable = true, slowSeen = false))
        assertEquals(MapMotionLevel.Instant, mapMotionLevel(false, false, true, false))
        assertEquals(MapMotionLevel.Instant, mapMotionLevel(true, true, true, false))
        assertEquals(MapMotionLevel.Instant, mapMotionLevel(true, false, false, false))
        assertEquals(MapMotionLevel.Instant, mapMotionLevel(true, false, true, true))
    }

    @Test
    fun thePlacementFadeHasMapLibresLengthAndOnlyWhereTheMapAnimates() {
        // rv163: 100 ms was too short to be seen on the owner's phone; MapLibre's own 300 ms.
        assertEquals(300L, PLACEMENT_FADE_MILLIS)
        assertEquals(Triple(300L, 0L, true), mapTransition(MapMotionLevel.Pop, 1f))
        assertEquals(Triple(600L, 0L, true), mapTransition(MapMotionLevel.Pop, 2f))
        // No animations (scale 0) or no pops: no fade at all, placement transitions off.
        assertEquals(Triple(0L, 0L, false), mapTransition(MapMotionLevel.Pop, 0f))
        assertEquals(Triple(0L, 0L, false), mapTransition(MapMotionLevel.Instant, 1f))
    }

    /** rv163: the style gets its transition (the placement fade) when the app's layers are installed, as the motion level says. */
    @Test
    fun theStyleGetsThePlacementFadeWhenItsLayersAreInstalled() {
        val text = listOf(
            File("app/src/main/java/io/github/jnbp/nextstop/ui/MapLayers.kt"),
            File("src/main/java/io/github/jnbp/nextstop/ui/MapLayers.kt"),
        ).first { it.isFile }.readText()
        val install = text.substringAfter("fun installAppLayers(").substringBefore("\n}\n")
        assertTrue(install.contains("applyMapTransition(style, MapMotion.transitionLevelNow())"))
        // Nothing else in the app sets a transition of its own that would undo it.
        val dir = listOf(File("app/src/main/java"), File("src/main/java")).first { it.isDirectory }
        val setters = dir.walkTopDown().filter { it.extension == "kt" }
            .filter { it.readText().contains("style.transition =") || it.readText().contains(".setTransition(") }
            .map { it.name }.toList()
        assertEquals(listOf("MapMotion.kt"), setters)
    }

    @Test
    fun aPopBelowThirtyFramesASecondIsSlow() {
        fun budget(vararg at: Long) = PopFrameBudget().also { b -> at.forEach { b.frame(it) } }
        assertFalse(budget(0, 16, 33, 50, 66, 83, 100, 116, 133, 150, 166, 183, 200).slow)
        assertTrue(budget(0, 50, 100, 150, 200).slow)
        // Too few frames say nothing.
        assertFalse(budget(0, 100, 200).slow)
        // One hitch in a smooth pop is not slow.
        assertFalse(budget(0, 16, 33, 90, 106, 122, 138, 154, 170, 186, 202).slow)
        // Time running backwards is ignored.
        assertFalse(budget(100, 50, 66, 82, 98, 114).slow)
    }

    @Test
    fun onlySlowPopsInARowMakeThePhoneSlow() {
        assertEquals(1, slowPopsInARow(0, slow = true))
        assertEquals(3, slowPopsInARow(2, slow = true))
        assertEquals(0, slowPopsInARow(2, slow = false))
        assertEquals(3, SLOW_POPS_IN_A_ROW)
        val slow = PopFrameBudget().also { b -> listOf(0L, 60L, 120L, 180L, 240L).forEach { b.frame(it) } }
        val smooth = PopFrameBudget().also { b -> (0..12).forEach { b.frame(it * 16L) } }
        MapMotion.resetSlowForTest()
        // rv163: one slow pop (or two) alone does not switch the map off any more; a smooth one starts over.
        assertFalse(MapMotion.popEnded(slow))
        assertFalse(MapMotion.popEnded(slow))
        assertFalse(MapMotion.popEnded(smooth))
        assertFalse(MapMotion.popEnded(slow))
        assertFalse(MapMotion.popEnded(slow))
        assertFalse(MapMotion.slowSeen)
        assertTrue(MapMotion.popEnded(slow))
        assertTrue(MapMotion.slowSeen)
        // Seen once per process.
        assertFalse(MapMotion.popEnded(slow))
        assertEquals(MapMotionLevel.Instant, MapMotion.level(animationsOn = true))
        MapMotion.resetSlowForTest()
    }

    @Test
    fun theReasonSaysWhatDecided() {
        assertEquals("capable: media performance class 31", motionReason(MotionDevice(false, 31, 12000, 8), true))
        assertTrue(motionReason(MotionDevice(true, 33, 8000, 8), false).startsWith("not capable: low RAM"))
        assertTrue(motionReason(MotionDevice(false, 0, 3000, 8), false).contains("3000 MB, 8 cores"))
    }

    @Test
    fun theFadeIsOffWhileAnyTierPopRuns() {
        val hold = PlacementHold()
        assertTrue(hold.start())
        // Two pops of the vehicles overlap on a fast zoom: the fade stays off until both ended.
        assertFalse(hold.start())
        assertFalse(hold.end())
        assertEquals(1, hold.running)
        assertTrue(hold.end())
        assertEquals(0, hold.running)
        // An end without a start changes nothing.
        assertFalse(hold.end())
        assertEquals(0, hold.running)
    }

    /** The vehicles' tier pop holds the fade off while it runs and gives it back in its finally; the signs no longer pop (rv163). */
    @Test
    fun theVehiclePopHoldsTheFadeAndTheSignsNoLongerPop() {
        fun read(name: String) = listOf(
            File("app/src/main/java/io/github/jnbp/nextstop/ui/$name"),
            File("src/main/java/io/github/jnbp/nextstop/ui/$name"),
        ).first { it.isFile }.readText()
        assertFalse(read("StartIntro.kt").contains("TierPop("))
        for ((file, start) in listOf("MapLayers.kt" to "private suspend fun popVehicles(")) {
            val body = read(file).substringAfter(start).substringBefore("\n}\n")
            val started = body.indexOf("MapMotion.popStarted(")
            val finally = body.indexOf("finally {")
            val finished = body.indexOf("MapMotion.popFinished(")
            assertTrue("$file: started", started > 0)
            assertTrue("$file: finished in the finally", finally in started until finished)
            assertTrue("$file: pops only where the map does", body.contains("MapMotion.popEnded(budget)"))
        }
    }

    /** Every paint transition MapLibre has is set to none in freezePaintTransitions: none can lag behind the app's own animation. */
    @Test
    fun everyPaintTransitionOfEveryLayerTypeIsFrozen() {
        val source = listOf(
            File("app/src/main/java/io/github/jnbp/nextstop/ui/MapMotion.kt"),
            File("src/main/java/io/github/jnbp/nextstop/ui/MapMotion.kt"),
        ).first { it.isFile }.readText()
        val body = source.substringAfter("private fun freezeLayer(")
        val types = listOf("Symbol", "Line", "Circle", "Fill", "FillExtrusion", "Background", "Raster", "Heatmap", "Hillshade")
        var seen = 0
        for (type in types) {
            // Not initialised: the layer classes load MapLibre's native library when they are.
            val cls = Class.forName("org.maplibre.android.style.layers.${type}Layer", false, javaClass.classLoader)
            assertTrue("$type handled", body.contains("is ${type}Layer ->"))
            val setters = cls.declaredMethods.map { it.name }.filter { it.startsWith("set") && it.endsWith("Transition") }.toSet()
            assertTrue("$type has transitions", setters.isNotEmpty())
            for (setter in setters) {
                assertTrue("$type: $setter frozen", body.contains("layer.$setter(none)"))
                seen++
            }
        }
        assertTrue(seen > 50)
    }

    /** The app's layers are all added in installAppLayers, and it freezes their paint transitions last and sets the placement fade. */
    @Test
    fun installAppLayersFreezesAfterEveryLayerIsThere() {
        fun read(name: String) = listOf(
            File("app/src/main/java/io/github/jnbp/nextstop/ui/$name"),
            File("src/main/java/io/github/jnbp/nextstop/ui/$name"),
        ).first { it.isFile }.readText()
        val layers = read("MapLayers.kt")
        val install = layers.substringAfter("fun installAppLayers(").substringBefore("\n}\n")
        assertTrue(install.contains("applyMapTransition(style, MapMotion.transitionLevelNow())"))
        assertFalse(layers.contains("TransitionOptions("))
        val freezeAt = install.indexOf("freezePaintTransitions(style)")
        assertTrue(freezeAt > 0)
        for (call in listOf("installLongDistanceLayer(", "installStationDetailLayers(", "installSelectedPositionLayer(", "installNoticeLayer(")) {
            val at = install.lastIndexOf(call)
            assertTrue("$call in installAppLayers", at > 0)
            assertTrue("$call before the freeze", at < freezeAt)
        }
        // No file of the map adds a layer outside those (each adds only from its install function).
        val dir = listOf(File("app/src/main/java/io/github/jnbp/nextstop/ui"), File("src/main/java/io/github/jnbp/nextstop/ui")).first { it.isDirectory }
        val adding = dir.listFiles()!!.filter { it.name.endsWith(".kt") && Regex("""\.addLayer(Below|Above|At)?\(""").containsMatchIn(it.readText()) }
            .map { it.name }.toSet()
        assertEquals(setOf("MapLayers.kt", "LongDistanceLayer.kt", "StationDetailLayer.kt", "MapNoticeLayer.kt"), adding)
    }
}
