package io.github.jnbp.nextstop.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** rv166: the app's lines go above the style's roads and railways and below their names. */
class OverlayAnchorTest {
    private fun fill(id: String, source: String?) = StyleLayerInfo(id, symbol = false, sourceLayer = source)
    private fun label(id: String, source: String?) = StyleLayerInfo(id, symbol = true, sourceLayer = source)

    /** The order of Positron and Dark: a water name early, roads, bridges, then the road names. */
    private val positronLike = listOf(
        fill("background", null),
        fill("water", "water"),
        label("water_name", "water_name"),
        fill("building", "building"),
        fill("tunnel_motorway_casing", "transportation"),
        fill("highway_minor", "transportation"),
        fill("highway_major_casing", "transportation"),
        fill("railway_transit", "transportation"),
        fill("bridge_major", "transportation"),
        label("highway_name_other", "transportation_name"),
        label("place_city", "place"),
    )

    @Test
    fun linesGoAboveTheLastRoadAndBelowTheNextLabel() {
        // Until rv165 it was the first label, "water_name": below every road.
        assertEquals("highway_name_other", overlayAnchorId(positronLike))
    }

    @Test
    fun aStyleWithoutRoadsUsesItsFirstLabel() {
        assertEquals("water_name", overlayAnchorId(listOf(fill("water", "water"), label("water_name", "water_name"))))
    }

    @Test
    fun noLabelAboveTheRoadsMeansTheTop() {
        assertNull(overlayAnchorId(listOf(label("water_name", "water_name"), fill("road", "transportation"))))
    }

    @Test
    fun theOverlayNoLongerAnchorsAtTheFirstLabel() {
        val src = File(listOf("src/main/java", "app/src/main/java").first { File(it).exists() }, "io/github/jnbp/nextstop/ui/MapLayers.kt").readText()
        assertFalse(src.contains("style.layers.firstOrNull { it is SymbolLayer }"))
    }
}
