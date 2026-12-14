package io.github.jnbp.nextstop.ui

import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.Layer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.SymbolLayer

/** One layer of a map style as far as the place of the app's overlay goes. */
internal data class StyleLayerInfo(val id: String, val symbol: Boolean, val sourceLayer: String?)

/** The source layers of the OpenMapTiles schema that draw roads, paths and railways (with their bridges). */
internal val WAY_SOURCE_LAYERS = setOf("transportation")

/**
 * rv166: the layer the app's lines (network, trams, long-distance, overview) go below.
 *
 * Until rv165 it was the style's first symbol layer. In Positron, Dark and Liberty that is a
 * water name that comes before the roads, so the lines lay under every road and its casing:
 * at street zoom a tram looked like a thin broken line inside the road. Now the lines go below
 * the first label after the last road or railway of the style, so they sit on top of all ways
 * and still under the names. Without roads it is the first label, without labels the top.
 */
internal fun overlayAnchorId(layers: List<StyleLayerInfo>): String? {
    val lastWay = layers.indexOfLast { !it.symbol && it.sourceLayer in WAY_SOURCE_LAYERS }
    return layers.drop(lastWay + 1).firstOrNull { it.symbol }?.id
        ?: layers.firstOrNull { it.symbol }?.id?.takeIf { lastWay < 0 }
}

internal fun overlayAnchorId(style: Style): String? = overlayAnchorId(style.layers.map(::layerInfo))

private fun layerInfo(layer: Layer): StyleLayerInfo {
    val source = try {
        when (layer) {
            is LineLayer -> layer.sourceLayer
            is FillLayer -> layer.sourceLayer
            is SymbolLayer -> layer.sourceLayer
            else -> null
        }
    } catch (e: Exception) {
        null
    }
    return StyleLayerInfo(layer.id, layer is SymbolLayer, source)
}
