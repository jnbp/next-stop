package io.github.jnbp.nextstop.wear

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * rv142: the watch's dark map style (WATCH_DARK_MAP_STYLE_ASSET) is readable in a dim room: a
 * contrast in the manner of WCAG of every street and transit line against the black ground of
 * at least 3:1, of every label of at least 4.5:1 (against the ground and its halo), the main
 * roads brighter and wider than the side streets.
 */
class WatchMapStyleTest {
    private val style: JSONObject = JSONObject(
        listOf("src/main/assets", "app/src/main/assets").map(::File).first { it.isDirectory }
            .resolve(WATCH_DARK_MAP_STYLE_ASSET).readText(),
    )
    private val layers: List<JSONObject> = style.getJSONArray("layers").let { all -> (0 until all.length()).map { all.getJSONObject(it) } }

    private fun layer(id: String): JSONObject = layers.first { it.getString("id") == id }

    private fun paint(layer: JSONObject, key: String): String = layer.getJSONObject("paint").getString(key)

    private val ground: String = paint(layer("background"), "background-color")

    @Test
    fun theGroundIsBlackForOled() {
        assertEquals("#000000", ground)
        assertEquals(WATCH_DARK_MAP_STYLE_URL, "asset://watch-map-dark.json")
    }

    @Test
    fun everyStreetAndTransitLineStandsOutFromTheGround() {
        val lines = layers.filter { it.getString("type") == "line" && (it.getString("id").startsWith("road-") || it.getString("id").startsWith("rail-")) }
        assertTrue(lines.size >= 8)
        lines.forEach {
            val ratio = contrast(paint(it, "line-color"), ground)
            assertTrue("${it.getString("id")}: $ratio", ratio >= 3.0)
            // No opacity that would make the line darker than its colour says.
            assertTrue(it.getJSONObject("paint").optDouble("line-opacity", 1.0) == 1.0)
        }
    }

    @Test
    fun everyLabelReadsOnTheGroundAndOnItsHalo() {
        val labels = layers.filter { it.getString("type") == "symbol" }
        assertTrue(labels.isNotEmpty())
        labels.forEach {
            val text = paint(it, "text-color")
            val id = it.getString("id")
            assertTrue("$id on the ground", contrast(text, ground) >= 4.5)
            assertTrue("$id on its halo", contrast(text, paint(it, "text-halo-color")) >= 4.5)
            assertTrue("$id has a halo", it.getJSONObject("paint").getDouble("text-halo-width") >= 1.0)
        }
        assertTrue(layers.any { it.getString("id") == "label-road" && it.getString("source-layer") == "transportation_name" })
    }

    @Test
    fun mainRoadsAreBrighterAndWiderThanSideStreets() {
        val minor = layer("road-minor")
        val service = layer("road-service")
        listOf("road-tertiary", "road-primary", "road-motorway").map(::layer).forEach { main ->
            assertTrue(luminance(paint(main, "line-color")) > luminance(paint(minor, "line-color")))
            assertTrue(widestStop(main) > widestStop(minor))
        }
        assertTrue(luminance(paint(minor, "line-color")) > luminance(paint(service, "line-color")))
        // The casing under the main roads: darker than their line, still clear of the ground.
        assertTrue(luminance(paint(layer("road-main-casing"), "line-color")) < luminance(paint(layer("road-tertiary"), "line-color")))
    }

    @Test
    fun transitHasItsOwnColours() {
        val colours = listOf("rail-main", "rail-light", "rail-subway", "rail-tram").map { paint(layer(it), "line-color") }
        assertEquals(colours.size, colours.toSet().size)
        // Not one of the greys of the streets.
        colours.forEach { assertTrue(it, saturation(it) > 0.1) }
    }

    @Test
    fun tilesAndFontsComeFromOpenFreeMap() {
        assertEquals("https://tiles.openfreemap.org/planet", style.getJSONObject("sources").getJSONObject("openmaptiles").getString("url"))
        assertTrue(style.getString("glyphs").startsWith("https://tiles.openfreemap.org/fonts/"))
    }

    /**
     * rr142: what the style asks of the tiles exists in them: the layers and class values of the
     * OpenMapTiles schema that OpenFreeMap serves (its TileJSON and styles, Dec 2026), the fonts
     * OpenFreeMap's own styles use, no sprite (the style draws no icons).
     */
    @Test
    fun layersClassesAndFontsMatchTheOpenFreeMapTiles() {
        val sourceLayers = setOf("transportation", "transportation_name", "water", "waterway", "water_name", "landcover", "landuse", "park", "building", "place")
        val classes = mapOf(
            "transportation" to setOf("motorway", "trunk", "primary", "secondary", "tertiary", "minor", "service", "track", "path", "busway", "rail", "transit", "ferry"),
            "transportation_name" to setOf("motorway", "trunk", "primary", "secondary", "tertiary", "minor", "service", "track", "path", "rail", "transit"),
            "place" to setOf("continent", "country", "state", "province", "city", "town", "village", "hamlet", "suburb", "quarter", "neighbourhood", "isolated_dwelling", "island"),
            "landcover" to setOf("farmland", "ice", "wood", "rock", "grass", "wetland", "sand"),
        )
        val subclasses = setOf("rail", "narrow_gauge", "preserved", "funicular", "subway", "light_rail", "monorail", "tram")
        val fonts = setOf("Noto Sans Regular", "Noto Sans Italic", "Noto Sans Bold")
        assertTrue(!style.has("sprite"))
        layers.filter { it.has("source-layer") }.forEach { layer ->
            val id = layer.getString("id")
            val source = layer.getString("source-layer")
            assertTrue("$id: $source", source in sourceLayers)
            assertEquals("$id: source", "openmaptiles", layer.getString("source"))
            values(layer.optJSONArray("filter"), "class").forEach { assertTrue("$id: class $it", it in classes.getValue(source)) }
            values(layer.optJSONArray("filter"), "subclass").forEach { assertTrue("$id: subclass $it", it in subclasses) }
            layer.optJSONObject("layout")?.optJSONArray("text-font")?.let { stack ->
                (0 until stack.length()).forEach { assertTrue("$id: font ${stack.getString(it)}", stack.getString(it) in fonts) }
            }
            assertTrue("$id: icons", layer.optJSONObject("layout")?.has("icon-image") != true)
        }
    }

    // The values a legacy filter ("in"/"==" [key] ...) compares [key] with, anywhere in [filter].
    private fun values(filter: JSONArray?, key: String): List<String> {
        if (filter == null || filter.length() == 0) return emptyList()
        val head = filter.opt(0)
        if (head == "all" || head == "any" || head == "none") return (1 until filter.length()).flatMap { values(filter.optJSONArray(it), key) }
        if (filter.length() >= 3 && filter.opt(1) == key && head in setOf("in", "==", "!in", "!=")) return (2 until filter.length()).map { filter.getString(it) }
        return emptyList()
    }

    private fun widestStop(layer: JSONObject): Double {
        val stops: JSONArray = layer.getJSONObject("paint").getJSONObject("line-width").getJSONArray("stops")
        return (0 until stops.length()).maxOf { stops.getJSONArray(it).getDouble(1) }
    }

    private fun channels(hex: String): List<Double> {
        val value = hex.removePrefix("#")
        require(value.length == 6) { hex }
        return (0 until 3).map { value.substring(it * 2, it * 2 + 2).toInt(16) / 255.0 }
    }

    // The relative luminance of WCAG 2.
    private fun luminance(hex: String): Double {
        val (r, g, b) = channels(hex).map { if (it <= 0.03928) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    private fun contrast(a: String, b: String): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    private fun saturation(hex: String): Double {
        val c = channels(hex)
        val high = c.max()
        return if (high == 0.0) 0.0 else (high - c.min()) / high
    }
}
