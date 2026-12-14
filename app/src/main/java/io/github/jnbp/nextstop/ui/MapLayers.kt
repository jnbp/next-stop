package io.github.jnbp.nextstop.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.CornerPathEffect
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import io.github.jnbp.nextstop.data.mapPlaceLabel
import io.github.jnbp.nextstop.data.AppPrefs
import io.github.jnbp.nextstop.data.NetworkLine
import io.github.jnbp.nextstop.data.PlaceKind
import io.github.jnbp.nextstop.data.Stop
import io.github.jnbp.nextstop.data.Vehicle
import io.github.jnbp.nextstop.data.ridePlace
import io.github.jnbp.nextstop.data.replacedProductOrGuess
import io.github.jnbp.nextstop.data.replacedProduct
import io.github.jnbp.nextstop.data.railReplacement
import io.github.jnbp.nextstop.data.shortStopName
import org.maplibre.android.maps.ImageContent
import org.maplibre.android.maps.ImageStretches
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.Layer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import org.maplibre.geojson.Polygon
import io.github.jnbp.nextstop.ui.theme.MapVehiclesChoice

/*
 * The app's own layers on the map, drawn by MapLibre itself instead of by Compose: the rapid
 * transit network when zoomed out to the whole city, and the live vehicles. MapLibre places
 * them with collision detection and keeps the map smooth with many of them.
 *
 * Zoom tiers on the start page and the map tab:
 * - city (below [CITY_ZOOM]): only the S- and U-Bahn network as coloured lines;
 * - district (up to [NEIGHBOURHOOD_ZOOM]): S-, U-Bahn and regional vehicles as small dots
 *   without labels, and only the stations they serve;
 * - neighbourhood (from [NEIGHBOURHOOD_ZOOM]): every vehicle as a line badge with its
 *   direction, and every stop.
 *
 * The stops are signs in a layer of their own (see [setStopSigns]): bigger stations are placed
 * first, smaller stops give way where they would cover them. Bus and tram stops keep their "H"
 * at every zoom. All stops lie below the live vehicles, which are always drawn on top.
 */

/** Below this zoom the map shows the whole city: the network, no vehicles and no stops. */
const val CITY_ZOOM = 12.0

/**
 * From this zoom on the vehicles show as small dots (below CITY_ZOOM those the app still knows
 * and the trains of a wider box, see AppRoot); further out, a whole state or the country, none.
 */
const val VEHICLE_DOT_MIN_ZOOM = 9.0

/** With the vehicles set to "Dynamic": from this zoom on they are asked for and shown, further out none. */
const val DYNAMIC_VEHICLE_MIN_ZOOM = 13.5

/** Whether the map is zoomed in close enough at [zoom] for the vehicles with the setting "Dynamic". */
fun closeForVehicles(zoom: Double): Boolean = zoom >= DYNAMIC_VEHICLE_MIN_ZOOM

/**
 * Whether the map asks for and shows live vehicles with the setting [choice] (see
 * MapVehiclesChoice), [close] when zoomed in close enough (see closeForVehicles).
 */
fun mapVehiclesWanted(choice: MapVehiclesChoice, close: Boolean): Boolean = when (choice) {
    MapVehiclesChoice.All -> true
    MapVehiclesChoice.Dynamic -> close
    MapVehiclesChoice.Off -> false
}

/** From this zoom on everything is shown: every vehicle with its line, every stop. */
const val NEIGHBOURHOOD_ZOOM = 14.0

/** How much the map shows around the start page and the map tab, by zoom (see the tiers above). */
enum class MapTier { City, District, Neighbourhood }

fun mapTier(zoom: Double): MapTier = when {
    zoom < CITY_ZOOM -> MapTier.City
    zoom < NEIGHBOURHOOD_ZOOM -> MapTier.District
    else -> MapTier.Neighbourhood
}

// Products of the rapid network: shown from the district tier on, and placed first.
private val MAJOR_PRODUCTS = setOf("suburban", "subway", "regional", "express")

/** True for S-Bahn, U-Bahn and regional or long-distance trains. */
fun isMajorProduct(product: String): Boolean = product in MAJOR_PRODUCTS

private const val VEHICLE_SOURCE = "ns-vehicles"
private const val NETWORK_TRAM_LAYER = "ns-network-tram"

// The margin below NEIGHBOURHOOD_ZOOM from which the dots move smoothly (until rv146 also the
// range of every tier fade).
private const val TIER_FADE = 0.8

// rv163: the lines and the station signs fade in and out over this many zoom levels again (see
// ZoomTiers.kt); the vehicles keep switching and popping.
private const val SOFT_FADE = 0.6

// rv163: the S- and U-Bahn overview fades out over this much on either side of CITY_ZOOM.
private const val NETWORK_OUT_HALF = 0.35

// rv146: the rows of vehicle dots beside the stations switch with the signs at CITY_ZOOM (on the
// line below it, beside the signs from it on) instead of drifting over a range of zoom.
private const val DOT_ROW_SWITCH = 0.0

// The vehicles are dots below VEHICLE_BADGE_ZOOM and badges from it on, never both (see
// VehicleTierPop.kt); the side that comes in pops (see popVehicles).

// Tram lines of the app's own network show as long as the S- and U-Bahn network does: they come
// at NETWORK_MIN_ZOOM and fade in over NETWORK_FADE as it does, thin and quiet (since 0.3;
// until 0.3 they waited for TRAM_LINES_MIN_ZOOM 12.4, #73, and left the S- and U-Bahn alone
// far out, which looked as if the trams were missing). Zooming in they go
// the way the S- and U-Bahn overview does, only a little later (#268): they start to fade at
// TRAM_BAND_OUT, a zoom level after the overview lines have left at CITY_ZOOM, and are gone at
// TRAM_BAND_GONE, where a tram line shows when its course is picked. (Until 0.2 they stayed
// up to street level, zoom 17, and crowded the map.) TRAM_BAND_IN is where their width starts
// to grow; further out they thin to TRAM_FAR_WIDTH.
private const val TRAM_FAR_WIDTH = 0.4f

private const val TRAM_BAND_IN = 13.0
private const val TRAM_BAND_OUT = 13.6
private const val TRAM_BAND_GONE = 14.4

// The tram and Stadtbahn tracks of the tiles (outside the app's own tram network) keep their
// own band: the tiles carry trams only from TILE_TRAM_ZOOM on, so they stay to street level.
private const val TILE_TRAM_BAND_OUT = 16.5
private const val TILE_TRAM_BAND_GONE = 17.0

// The tiles (OpenMapTiles) carry tram tracks only from this zoom on.
private const val TILE_TRAM_ZOOM = 14.0

// How strong the tram network is: quiet beside the S- and U-Bahn.
private const val TRAM_OPACITY = 0.45f

// The app's own tram network (see setTramNetwork).
private const val TRAM_SOURCE = "ns-trams"
private const val TRAM_LAYER = "ns-tram-lines"

// Below this zoom the railway network is not drawn at all (see installAppLayers).
private const val NETWORK_MIN_ZOOM = 8f

// Tram and Stadtbahn tracks of the tiles show from this zoom on: thin and quiet. The tiles
// (OpenMapTiles) carry light rail from zoom 11 on, trams only from zoom 14 on.
private const val TRAM_ZOOM = 11.0

// The quiet red of tram tracks.
private val TRAM_NETWORK = Color(0xFFBE1414)

// The quiet blue of Stadtbahn tracks (light rail outside Berlin: Stuttgart, Hannover, the Ruhr).
private val STADTBAHN_NETWORK = Color(0xFF115D91)

// The area of the app's own S- and U-Bahn network (see RapidNetwork.kt): its light rail is the
// S-Bahn, drawn there in the colours of its lines; elsewhere light rail is a Stadtbahn.
private val OWN_NETWORK_AREA = Polygon.fromLngLats(
    listOf(
        listOf(
            Point.fromLngLat(12.95, 52.25), Point.fromLngLat(13.95, 52.25), Point.fromLngLat(13.95, 52.80),
            Point.fromLngLat(12.95, 52.80), Point.fromLngLat(12.95, 52.25),
        ),
    ),
)

/** An opacity of 0 below [from] and [full] from it on: a layer that comes in at a tier (rv146: no fade over the zoom). */
private fun fadeIn(from: Double, full: Float = 1f): Expression = zoomSwitch(0f, from to full)

/**
 * [fadeIn] for the vehicle layers: the full strength is also scaled by how far each vehicle
 * has come in (its "op", see appearShare), so a vehicle that appears fades in.
 */
private fun appearFadeIn(from: Double, full: Float = 1f): Expression = zoomSwitch(0f, from to appearScaled(full))

/**
 * The opacity of the vehicle dots: they fade in further out from [VEHICLE_DOT_MIN_ZOOM] on and
 * are cut off at [VEHICLE_BADGE_ZOOM] by their layer. [pop] scales them while they pop in.
 */
private fun vehicleDotOpacity(pop: Float = 1f): Expression = appearFadeIn(VEHICLE_DOT_MIN_ZOOM, full = pop)

/**
 * The radius of the vehicle dots: trains larger, all smaller further out; [scale] while they
 * pop in or out at the switch to the badges, and each by its own "op" as it comes or goes
 * (see appearPopScale).
 */
private fun vehicleDotRadius(scale: Float = 1f): Expression {
    val major = Expression.eq(Expression.get("major"), true)
    return Expression.interpolate(
        Expression.linear(),
        Expression.zoom(),
        Expression.stop(VEHICLE_DOT_MIN_ZOOM, Expression.product(Expression.switchCase(major, Expression.literal(2.4f), Expression.literal(1.6f)), appearPopScale(scale))),
        Expression.stop(CITY_ZOOM, Expression.product(Expression.switchCase(major, Expression.literal(4.5f), Expression.literal(3.0f)), appearPopScale(scale))),
    )
}

// How large a vehicle starts as it comes in by its "op" (and ends as it goes), and how far it
// swells past its size on the way (at APPEAR_SWELL_AT of its "op"): a soft pop.
private const val APPEAR_FROM_SCALE = 0.45f
private const val APPEAR_SWELL = 1.12f
private const val APPEAR_SWELL_AT = 0.75f

/**
 * [scale] times the size of a vehicle by how far it has come in (its "op", 1 where it has
 * none): from APPEAR_FROM_SCALE a little past its size and back, so a vehicle that comes pops
 * in and one that goes (its "op" falling, see VehicleLeave) swells a touch and shrinks away.
 */
private fun appearPopScale(scale: Float): Expression = Expression.switchCase(
    // rv118map: a vehicle that comes into the fetched set or leaves it pops with the curves of
    // the zoom threshold (see VehicleArrivals.kt): its size of its own is given as "pz".
    Expression.has("pz"),
    Expression.product(Expression.literal(scale), Expression.get("pz")),
    Expression.interpolate(
        Expression.linear(),
        Expression.coalesce(Expression.get("op"), Expression.literal(1f)),
        Expression.stop(0f, APPEAR_FROM_SCALE * scale),
        Expression.stop(APPEAR_SWELL_AT, APPEAR_SWELL * scale),
        Expression.stop(1f, scale),
    ),
)

/** The text size of the badges, which they are fitted around: [scale] while they pop, each by its "op" too. */
private fun badgeTextSize(scale: Float = 1f): Expression = appearPopScale(BADGE_TEXT_SP * scale)

/** [full] times the share a feature has come in by: its "op", 1 where it has none. */
private fun appearScaled(full: Float): Expression =
    Expression.product(Expression.literal(full), Expression.coalesce(Expression.get("op"), Expression.literal(1f)))

private const val NETWORK_CASING_LAYER = "ns-network-casing"
private const val NETWORK_LAYER = "ns-network"
private const val VEHICLE_DOT_LAYER = "ns-vehicle-dots"
// The small dot at the middle of vehicles lined up on their way (see VehicleClusters.kt).
private const val VEHICLE_CLUSTER_DOT_LAYER = "ns-vehicle-cluster-dots"
private const val VEHICLE_ARROW_LAYER = "ns-vehicle-arrows"
private const val VEHICLE_NOSE_LAYER = "ns-vehicle-noses"
private const val RAPID_SOURCE = "ns-rapid"
private const val RAPID_CASING_LAYER = "ns-rapid-casing"

// The properties of a line of the network with its casing on a light and on a dark map, where it needs one.
private const val CASING_LIGHT_KEY = "casingLight"
private const val CASING_DARK_KEY = "casingDark"
private const val RAPID_LAYER = "ns-rapid-lines"
private const val VEHICLE_MINOR_LAYER = "ns-vehicle-minor"
private const val VEHICLE_MAJOR_LAYER = "ns-vehicle-major"
// The pulse around the live dot of a train. The dot itself is part of the badge image (see
// badgeImageId), so badge and dot always show and hide together.
private const val VEHICLE_PULSE_LAYER = "ns-vehicle-live-pulse"
private const val LIVE_PULSE_IMAGE = "ns-live-pulse"
private const val NOSE_IMAGE = "ns-nose-"
private const val STOP_SOURCE = "ns-stops"
// Every stop as its sign, the classic "H" of a bus or tram stop included, at every zoom from the
// district tier on. Below the vehicles, so a live vehicle is never covered by a stop.
private const val STOP_LAYER = "ns-stop-signs"
private const val STOP_IMAGE = "ns-stop-"
// The selected stop: its sign with a green ring and its name in green below it, at every tier,
// still below the vehicles. Its stop positions with their lines lie between it and the other
// stops (see StationDetailLayer).
private const val SELECTED_STOP_SOURCE = "ns-selected-stop"
private const val SELECTED_STOP_LAYER = "ns-selected-stop"
private const val SELECTED_STOP_IMAGE = "ns-stop-selected-"
// With the setting "Haltestellen als Namen", bus and tram stops ("H") are drawn from these two
// layers instead of the stop layer: their "H" until STOP_NAME_ZOOM, their name in green from it.
private const val STOP_NAMED_SIGN_LAYER = "ns-stop-named-signs"
private const val STOP_NAME_LAYER = "ns-stop-names"
/** From this zoom on, with the setting on, bus and tram stops show their name instead of the "H". */
const val STOP_NAME_ZOOM = 16.0
// The green of the "H" and of a stop's name on the map, as the names of the stops looked before.
private val STOP_NAME_GREEN = 0xFF007A3D.toInt()

// The noses come in these distances from the middle of the badge to its edge, in dp: one
// image each, so the nose always starts at the edge of a badge of any width and heading.
private const val NOSE_REACH_MIN = 7
private const val NOSE_REACH_MAX = 22

// The ids of the nose images as feature values, made once (see NoseDrawing.annotate).
private val NOSE_IDS = Array(NOSE_REACH_MAX - NOSE_REACH_MIN + 1) { JsonPrimitive(NOSE_IMAGE + (NOSE_REACH_MIN + it)) }

// The vector source of the OpenFreeMap styles, in the OpenMapTiles schema.
private const val TILE_SOURCE = "openmaptiles"

/** The layers a tap on the map can hit, most important first. */
private val VEHICLE_LAYERS = arrayOf(VEHICLE_MAJOR_LAYER, VEHICLE_MINOR_LAYER, VEHICLE_DOT_LAYER)

/** Every layer of the app's own, so they can be shown and hidden together. */
private val OWN_LAYERS = listOf(
    LONG_DISTANCE_LAYER, NETWORK_CASING_LAYER, NETWORK_LAYER, NETWORK_TRAM_LAYER, TRAM_LAYER, RAPID_CASING_LAYER, RAPID_LAYER, VEHICLE_DOT_LAYER, VEHICLE_CLUSTER_DOT_LAYER, VEHICLE_ARROW_LAYER,
    VEHICLE_MINOR_LAYER, VEHICLE_MAJOR_LAYER, VEHICLE_NOSE_LAYER, VEHICLE_PULSE_LAYER, STOP_LAYER, STOP_NAMED_SIGN_LAYER, STOP_NAME_LAYER,
    SELECTED_STOP_LAYER,
)

// Colours of the network drawn from the tiles while the app's own one is not loaded yet:
// U-Bahn blue, S-Bahn green, other railways grey.
private val SUBURBAN_NETWORK = Color(0xFF2D8B3C)
private val SUBWAY_NETWORK = Color(0xFF115D91)
private val RAIL_NETWORK = Color(0xFF9AA0A8)

// The tile network: shown while this is true, that is until the app's own network has lines.
private var tileNetworkShown = true

// Vehicles are moved on about this often while they glide: about 30 frames per second.
private const val VEHICLE_LAYER_FRAME_MILLIS = 33L

// Below the badges, where vehicles are dots, about 10 times per second is smooth enough.
private const val VEHICLE_DOT_FRAME_MILLIS = 100L

// While nothing glides, the vehicles are looked at again this often.
private const val VEHICLE_LAYER_REST_MILLIS = 400L

// The pulse of the live dots is drawn about this often: about 15 frames per second, enough
// for a soft beat, and the map is only drawn again for it while live vehicles are in view.
private const val LIVE_PULSE_FRAME_MILLIS = 66L

/**
 * Adds the app's sources, images and layers to a [style] that has just loaded; a style that
 * already has them is left as it is. Called after every change of the map style, which drops
 * them. [density] is that of the screen, for the size of the images; [signColors] are the
 * colours of the stop signs that follow the look of the app.
 */
fun installAppLayers(style: Style, density: Float, signColors: StopSignColors) {
    // rv146/rv150: no cross-fade of the map's own. Symbols that give way to each other (station
    // signs, names) fade in and out in PLACEMENT_FADE_MILLIS where the map animates, at once
    // elsewhere; paint changes take effect at once (freezePaintTransitions below; the app animates
    // what it wants to, frame by frame). See MapMotion.kt and ZoomTiers.kt.
    applyMapTransition(style, MapMotion.transitionLevelNow())
    // The badge images come per line colour as vehicles appear (see BadgeImages).
    if (style.getImage(LIVE_PULSE_IMAGE) == null) addPulseImage(style, density)
    // The images of every style of direction, so switching between them needs no new style.
    DirectionStyle.entries.forEach { it.drawing.installImages(style, density) }
    if (style.getImage(STOP_IMAGE + BUS_SIGN) == null) setStopSignColors(style, density, signColors)
    if (style.getSource(STOP_SOURCE) == null) {
        style.addSource(GeoJsonSource(STOP_SOURCE, FeatureCollection.fromFeatures(emptyList<Feature>())))
    }
    if (style.getSource(SELECTED_STOP_SOURCE) == null) {
        style.addSource(GeoJsonSource(SELECTED_STOP_SOURCE, FeatureCollection.fromFeatures(emptyList<Feature>())))
    }
    if (style.getSource(RAPID_SOURCE) == null) {
        style.addSource(GeoJsonSource(RAPID_SOURCE, mapSafe(rapidNetworkData ?: FeatureCollection.fromFeatures(emptyList<Feature>()))))
    }
    if (style.getSource(VEHICLE_SOURCE) == null) {
        style.addSource(GeoJsonSource(VEHICLE_SOURCE, FeatureCollection.fromFeatures(emptyList<Feature>())))
    }
    val font = boldFont(style)
    // rv166: the first label above the style's roads and railways: the lines go below it, so
    // they lie on the ways and names stay readable (see overlayAnchorId).
    val firstLabels = overlayAnchorId(style)
    // The long-distance railways far out, where the tiles have none (see LongDistanceLayer.kt).
    installLongDistanceLayer(style, firstLabels)

    if (style.getSource(TILE_SOURCE) != null && style.getLayer(NETWORK_LAYER) == null) {
        // Only the railways: U-Bahn, S-Bahn (light rail in the tiles) and the main lines; trams and the rest stay out.
        val rapid = tileNetworkFilter()
        // The network shows up to the city tier and switches off at it, where the map has its own rails.
        val fade = networkOpacity()
        val width = Expression.interpolate(
            Expression.linear(),
            Expression.zoom(),
            Expression.stop(9, 1.2f),
            Expression.stop(CITY_ZOOM, 3f),
        )
        // A casing only for the colours that melt into the map (see LineCasing.kt); the others
        // are drawn bare (a casing of no colour).
        val ground = currentMapGround()
        val casing = LineLayer(NETWORK_CASING_LAYER, TILE_SOURCE).apply {
            // Far out (a whole state, the country) the network is no help and only costs: none.
            minZoom = NETWORK_MIN_ZOOM
            sourceLayer = "transportation"
            setFilter(rapid)
            maxZoom = (CITY_ZOOM + 0.5).toFloat()
            setProperties(
                PropertyFactory.lineColor(
                    Expression.switchCase(
                        Expression.eq(Expression.get("subclass"), "subway"),
                        Expression.color(LineCasings.of(SUBWAY_NETWORK.toArgb(), ground)),
                        Expression.eq(Expression.get("subclass"), "light_rail"),
                        Expression.color(LineCasings.of(SUBURBAN_NETWORK.toArgb(), ground)),
                        Expression.color(LineCasings.of(RAIL_NETWORK.toArgb(), ground)),
                    ),
                ),
                PropertyFactory.lineWidth(
                    Expression.interpolate(
                        Expression.linear(),
                        Expression.zoom(),
                        Expression.stop(9, 2f),
                        Expression.stop(CITY_ZOOM, 4f),
                    ),
                ),
                PropertyFactory.lineOpacity(fade),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            )
        }
        val network = LineLayer(NETWORK_LAYER, TILE_SOURCE).apply {
            minZoom = NETWORK_MIN_ZOOM
            sourceLayer = "transportation"
            setFilter(rapid)
            maxZoom = (CITY_ZOOM + 0.5).toFloat()
            setProperties(
                PropertyFactory.lineColor(
                    Expression.switchCase(
                        Expression.eq(Expression.get("subclass"), "subway"),
                        Expression.color(SUBWAY_NETWORK.toArgb()),
                        Expression.eq(Expression.get("subclass"), "light_rail"),
                        Expression.color(SUBURBAN_NETWORK.toArgb()),
                        Expression.color(RAIL_NETWORK.toArgb()),
                    ),
                ),
                PropertyFactory.lineWidth(width),
                PropertyFactory.lineOpacity(fade),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            )
        }
        addBelow(style, casing, firstLabels)
        addBelow(style, network, firstLabels)
    }
    if (style.getSource(TILE_SOURCE) != null && style.getLayer(NETWORK_TRAM_LAYER) == null) {
        // Tram and Stadtbahn tracks from a closer zoom on, thin and quiet, fading in. In the
        // tiles they are of the class "transit" (not "rail"), by their subclass. Bus routes have
        // no geometry in the tiles (only roads), so buses show by their vehicles alone.
        // They show in the band of the overview only (see TILE_TRAM_BAND_*): close up, at street level,
        // the tracks would crowd the map, and a tram line shows there only when it is picked.
        val trams = LineLayer(NETWORK_TRAM_LAYER, TILE_SOURCE).apply {
            sourceLayer = "transportation"
            setFilter(tileTramFilter())
            minZoom = TRAM_ZOOM.toFloat()
            maxZoom = TILE_TRAM_BAND_GONE.toFloat()
            setProperties(
                PropertyFactory.lineColor(
                    Expression.switchCase(
                        Expression.eq(Expression.get("subclass"), "light_rail"),
                        Expression.color(STADTBAHN_NETWORK.toArgb()),
                        Expression.color(TRAM_NETWORK.toArgb()),
                    ),
                ),
                PropertyFactory.lineWidth(
                    Expression.interpolate(
                        Expression.linear(),
                        Expression.zoom(),
                        Expression.stop(TRAM_ZOOM, 0.8f),
                        Expression.stop(16, 2.4f),
                    ),
                ),
                // Light rail is in the tiles from TRAM_ZOOM on, trams only from TILE_TRAM_ZOOM:
                // each fades in where its tracks come, instead of popping in at full strength,
                // and both fade out above the band as the S- and U-Bahn network does above its own.
                PropertyFactory.lineOpacity(tileTramLineOpacity()),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            )
        }
        addBelow(style, trams, firstLabels)
    }
    if (style.getSource(TRAM_SOURCE) == null) {
        style.addSource(GeoJsonSource(TRAM_SOURCE, mapSafe(tramNetworkData ?: FeatureCollection.fromFeatures(emptyList<Feature>()))))
    }
    if (style.getLayer(TRAM_LAYER) == null) {
        // The app's own tram network (see setTramNetwork): the trams of Berlin in the overview,
        // from the district view on, where the tiles have no tram tracks yet. It fades in and
        // out by the zoom as the S- and U-Bahn network does, and lies below it.
        // Zoomed out it stays as long as the S- and U-Bahn network, thin below it (from
        // NETWORK_MIN_ZOOM, fading in as that does); zooming in it leaves a little after the
        // S- and U-Bahn overview (TRAM_BAND_GONE, #268), where a tram line shows when it is picked.
        val trams = LineLayer(TRAM_LAYER, TRAM_SOURCE).apply {
            minZoom = NETWORK_MIN_ZOOM
            maxZoom = TRAM_BAND_GONE.toFloat()
            setProperties(
                PropertyFactory.lineColor(TRAM_NETWORK.toArgb()),
                PropertyFactory.lineWidth(
                    Expression.interpolate(
                        Expression.linear(),
                        Expression.zoom(),
                        Expression.stop(NETWORK_MIN_ZOOM, TRAM_FAR_WIDTH),
                        Expression.stop(CITY_ZOOM, 0.6f),
                        Expression.stop(TRAM_BAND_IN, 0.8f),
                        Expression.stop(TRAM_BAND_GONE, 1.4f),
                    ),
                ),
                PropertyFactory.lineOpacity(tramLineOpacity()),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            )
        }
        addBelow(style, trams, firstLabels)
    }

    if (style.getLayer(RAPID_LAYER) == null) {
        // The app's own network: every S- and U-Bahn line in its colour, lines on the same
        // track a little apart, side by side (see setRapidNetwork).
        val fade = networkOpacity()
        val offset = Expression.interpolate(
            Expression.linear(),
            Expression.zoom(),
            Expression.stop(9, Expression.product(Expression.get("slot"), Expression.literal(1.1f))),
            Expression.stop(CITY_ZOOM, Expression.product(Expression.get("slot"), Expression.literal(2.6f))),
        )
        // Each line carries its casing for a light and for a dark map, where it needs one at all
        // (see rapidNetworkFeatures): only those lines are cased, in that colour.
        val casingKey = if (currentMapGround() == DARK_MAP_GROUND) CASING_DARK_KEY else CASING_LIGHT_KEY
        val casing = LineLayer(RAPID_CASING_LAYER, RAPID_SOURCE).apply {
            // Far out (a whole state, the country) the network is no help and only costs: none.
            minZoom = NETWORK_MIN_ZOOM
            maxZoom = (CITY_ZOOM + 0.5).toFloat()
            setFilter(Expression.has(casingKey))
            setProperties(
                PropertyFactory.lineColor(Expression.toColor(Expression.get(casingKey))),
                PropertyFactory.lineWidth(
                    Expression.interpolate(
                        Expression.linear(),
                        Expression.zoom(),
                        Expression.stop(9, 2f),
                        Expression.stop(CITY_ZOOM, 3.8f),
                    ),
                ),
                PropertyFactory.lineOffset(offset),
                PropertyFactory.lineOpacity(fade),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            )
        }
        val lines = LineLayer(RAPID_LAYER, RAPID_SOURCE).apply {
            minZoom = NETWORK_MIN_ZOOM
            maxZoom = (CITY_ZOOM + 0.5).toFloat()
            setProperties(
                PropertyFactory.lineColor(Expression.toColor(Expression.get("color"))),
                PropertyFactory.lineWidth(
                    Expression.interpolate(
                        Expression.linear(),
                        Expression.zoom(),
                        Expression.stop(9, 1.2f),
                        Expression.stop(CITY_ZOOM, 2.8f),
                    ),
                ),
                PropertyFactory.lineOffset(offset),
                PropertyFactory.lineOpacity(fade),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            )
        }
        addBelow(style, casing, firstLabels)
        addBelow(style, lines, firstLabels)
    }
    applyTileNetwork(style)

    if (style.getLayer(VEHICLE_DOT_LAYER) == null) {
        // Below the badges every known vehicle is a small dot in its line colour: trains a
        // little larger and on top, trams and buses smaller below them, all smaller still
        // further out (see VEHICLE_DOT_MIN_ZOOM).
        style.addLayer(
            CircleLayer(VEHICLE_DOT_LAYER, VEHICLE_SOURCE).apply {
                // The chips "+N" beside a stop and the dots of clusters are no vehicle of their own.
                // A vehicle in a row beside a stop ("anch") has its dot as a feature of its own,
                // right of the sign where its badge stands (see pushVehicles).
                setFilter(Expression.all(Expression.has("trip"), Expression.not(Expression.has("chip")), Expression.not(Expression.has("anch"))))
                minZoom = VEHICLE_DOT_MIN_ZOOM.toFloat()
                // Gone at once where the badges come (a layer is drawn below its maxZoom only).
                maxZoom = VEHICLE_BADGE_ZOOM.toFloat()
                // Fades in as the dots begin; no fade towards the badges, they pop instead.
                val opacity = vehicleDotOpacity()
                val major = Expression.eq(Expression.get("major"), true)
                setProperties(
                    PropertyFactory.circleColor(Expression.toColor(Expression.get("color"))),
                    PropertyFactory.circleRadius(vehicleDotRadius()),
                    PropertyFactory.circleStrokeColor(Color.White.toArgb()),
                    PropertyFactory.circleStrokeWidth(
                        Expression.interpolate(
                            Expression.linear(),
                            Expression.zoom(),
                            Expression.stop(VEHICLE_DOT_MIN_ZOOM, Expression.switchCase(major, Expression.literal(0.8f), Expression.literal(0.6f))),
                            Expression.stop(CITY_ZOOM, Expression.switchCase(major, Expression.literal(1.5f), Expression.literal(1.0f))),
                        ),
                    ),
                    // Trains drawn last, on top of trams and buses.
                    PropertyFactory.circleSortKey(Expression.product(Expression.literal(-1f), Expression.get("rank"))),
                    PropertyFactory.circleOpacity(opacity),
                    PropertyFactory.circleStrokeOpacity(opacity),
                )
            },
        )
    }
    if (style.getLayer(VEHICLE_CLUSTER_DOT_LAYER) == null) {
        // Neighbourhood tier: where vehicles on their way line up because their badges would
        // overlap, a small dot marks the place they are at, the column beside it.
        style.addLayer(
            CircleLayer(VEHICLE_CLUSTER_DOT_LAYER, VEHICLE_SOURCE).apply {
                setFilter(Expression.has("cdot"))
                minZoom = VEHICLE_BADGE_ZOOM.toFloat()
                val opacity = appearScaled(1f)
                setProperties(
                    PropertyFactory.circleColor(GROUP_CHIP_COLOR),
                    PropertyFactory.circleRadius(CLUSTER_DOT_RADIUS_DP),
                    PropertyFactory.circleStrokeColor(Color.White.toArgb()),
                    PropertyFactory.circleStrokeWidth(1.2f),
                    PropertyFactory.circleOpacity(opacity),
                    PropertyFactory.circleStrokeOpacity(opacity),
                )
            },
        )
    }
    // What shows the direction of the vehicles: parts below the badges and parts above them.
    DirectionStyle.entries.forEach { direction ->
        direction.drawing.layersBelow().forEach { layer -> if (style.getLayer(layer.id) == null) style.addLayer(layer) }
    }
    // Buses, trams and ferries below the trains.
    if (style.getLayer(VEHICLE_MINOR_LAYER) == null) style.addLayer(badgeLayer(VEHICLE_MINOR_LAYER, major = false, font = font))
    // The pulse around the live dot of a train, right below the train badges: it rings out
    // around the dot baked into the badge without veiling it.
    if (style.getLayer(VEHICLE_PULSE_LAYER) == null) {
        style.addLayer(pulseLayer())
        // A new style has its badges at full strength (a crossing cut off by it set nothing back).
        pulseTierShare = 1f
    }
    // Trains are always shown, placed first.
    if (style.getLayer(VEHICLE_MAJOR_LAYER) == null) style.addLayer(badgeLayer(VEHICLE_MAJOR_LAYER, major = true, font = font))
    DirectionStyle.entries.forEach { direction ->
        direction.drawing.layersAbove().forEach { layer -> if (style.getLayer(layer.id) == null) style.addLayer(layer) }
    }
    // Stop positions, entrances and lifts from OpenStreetMap close up, below the vehicles.
    installStationDetailLayers(style, density, font)
    // The stop signs on top of everything of the app, the vehicles included: a station is the
    // most important thing on the map and is never hidden by a bus or train passing it.
    // MapLibre places the layers from the top down, so the signs are placed first; a vehicle
    // that would cover one is still drawn, below it (badges allow overlap, see badgeLayer).
    if (style.getLayer(STOP_LAYER) == null) addBelow(style, stopLayer(), null)
    // Bus and tram stops shown by name: below the other signs, so stations are placed first.
    if (style.getLayer(STOP_NAMED_SIGN_LAYER) == null) addBelow(style, namedSignLayer(), STOP_LAYER)
    if (style.getLayer(STOP_NAME_LAYER) == null) addBelow(style, stopNameLayer(font), STOP_NAMED_SIGN_LAYER)
    // The selected stop above the other stops and the vehicles.
    if (style.getLayer(SELECTED_STOP_LAYER) == null) addBelow(style, selectedStopLayer(font), null)
    // Its position pills (and its entrances, lifts, escalators) right below the vehicles and
    // above the other details: a bus or tram standing at a position is never hidden or culled
    // by its pill. From the top: station signs, vehicles, notices, pills, entrances.
    installSelectedPositionLayer(style, VEHICLE_DOT_LAYER)
    // The signs of disruptions right above the stop signs and their names, the marked one's
    // included (see MapNoticeLayer): a sign of disruptions belongs to its stop's sign and is
    // never hidden by it.
    installNoticeLayer(style, SELECTED_STOP_LAYER)
    // Last, with every layer there: the style's transition is the placement fade alone.
    freezePaintTransitions(style)
}

/**
 * How a vehicle badge on the map shows the way it heads. Each style draws through its own
 * [DirectionDrawing], so another one plugs in by a new entry here and a drawing for it: for
 * example dots trailing behind the badge, a chevron inside the badge at its leading end, a
 * ring with a tip around a smaller badge, or the badge itself shaped as an arrow. No style
 * at all (null where a style is asked for) shows no direction.
 */
enum class DirectionStyle {
    /** A small rounded nose at the edge of the badge, on the side it heads to. */
    NOSE,
}

/** The style of direction the map uses where the direction is shown at all. */
val DEFAULT_DIRECTION_STYLE = DirectionStyle.NOSE

/** The drawing of this style of direction. */
private val DirectionStyle.drawing: DirectionDrawing
    get() = when (this) {
        DirectionStyle.NOSE -> NoseDrawing
    }

/**
 * What one style of direction adds to the vehicle layers: its images, its layers below and
 * above the badges, and the properties each vehicle needs for them. Its layers draw only the
 * vehicles that carry its properties, so a vehicle without them shows no direction.
 */
private interface DirectionDrawing {
    /** Adds the images of the style to [style], unless they are there already. */
    fun installImages(style: Style, density: Float)

    /** Layers that lie below the badges. */
    fun layersBelow(): List<Layer>

    /** Layers that lie above the badges. */
    fun layersAbove(): List<Layer>

    /**
     * Adds to [feature], a vehicle with the badge text [label], what the layers need to show
     * it heading [bearing] (degrees clockwise from north) on a map turned by [mapBearing].
     */
    fun annotate(feature: Feature, label: String, bearing: Double, mapBearing: Double)
}

/**
 * The nose sits at the edge of the badge on the side it heads to and turns with the map, as it
 * points along the ground. The layer below the badges draws the nose with its soft white
 * outline; the same nose without outline is drawn again above them, so the outline of the
 * badge does not cut it off and badge and nose read as one shape.
 */
private object NoseDrawing : DirectionDrawing {
    override fun installImages(style: Style, density: Float) {
        for (reach in NOSE_REACH_MIN..NOSE_REACH_MAX) {
            if (style.getImage(NOSE_IMAGE + reach) == null) style.addImage(NOSE_IMAGE + reach, noseBitmap(density, reach), true)
        }
    }

    override fun layersBelow(): List<Layer> = listOf(noseLayer(VEHICLE_ARROW_LAYER, outline = true))

    override fun layersAbove(): List<Layer> = listOf(noseLayer(VEHICLE_NOSE_LAYER, outline = false))

    override fun annotate(feature: Feature, label: String, bearing: Double, mapBearing: Double) {
        feature.addNumberProperty("bearing", bearing)
        feature.addProperty("nose", NOSE_IDS[noseReach(label, bearing - mapBearing) - NOSE_REACH_MIN])
    }
}

private fun noseLayer(id: String, outline: Boolean): SymbolLayer =
    SymbolLayer(id, VEHICLE_SOURCE).apply {
        setFilter(Expression.has("nose"))
        minZoom = VEHICLE_BADGE_ZOOM.toFloat()
        setProperties(
            PropertyFactory.iconOpacity(appearScaled(1f)),
            PropertyFactory.iconImage(Expression.get("nose")),
            PropertyFactory.iconRotate(Expression.get("bearing")),
            PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
            PropertyFactory.iconColor(Expression.toColor(Expression.get("color"))),
            PropertyFactory.iconHaloColor(Color.White.toArgb()),
            PropertyFactory.iconHaloWidth(if (outline) 1.2f else 0f),
            PropertyFactory.iconAllowOverlap(true),
            PropertyFactory.iconIgnorePlacement(true),
        )
    }

/** The railways of the tiles that stand for the network while the app's own one is missing. */
private fun tileNetworkFilter(): Expression = Expression.any(
    Expression.eq(Expression.get("subclass"), "subway"),
    // Light rail as S-Bahn in the area of the own network; elsewhere it is a Stadtbahn, drawn
    // with the trams (see NETWORK_TRAM_LAYER).
    Expression.all(Expression.eq(Expression.get("subclass"), "light_rail"), Expression.within(OWN_NETWORK_AREA)),
    Expression.all(Expression.eq(Expression.get("class"), "rail"), Expression.eq(Expression.get("subclass"), "rail")),
)

/**
 * The tile network where the app's own one has nothing: all of it until the own network has
 * lines; then still the main railways (the own one has no regional or long-distance lines),
 * and U-Bahn or S-Bahn tracks while the own network has no line of that kind (a network built
 * when one of them did not run), so neither is ever missing on the map.
 */
private fun applyTileNetwork(style: Style) {
    val filter = if (tileNetworkShown) {
        tileNetworkFilter()
    } else {
        Expression.any(
            Expression.all(Expression.eq(Expression.get("class"), "rail"), Expression.eq(Expression.get("subclass"), "rail")),
            Expression.all(Expression.literal(!ownHasSubway), Expression.eq(Expression.get("subclass"), "subway")),
            Expression.all(Expression.literal(!ownHasSuburban), Expression.eq(Expression.get("subclass"), "light_rail")),
        )
    }
    (style.getLayer(NETWORK_CASING_LAYER) as? LineLayer)?.setFilter(filter)
    (style.getLayer(NETWORK_LAYER) as? LineLayer)?.setFilter(filter)
}

// The app's own network as last set, so a new style gets it at once.
private var rapidNetworkData: FeatureCollection? = null

// The app's own tram network as last set (see setTramNetwork).
private var tramNetworkData: FeatureCollection? = null

/**
 * Which tram and Stadtbahn tracks the tiles draw: light rail outside the area of the own
 * S-Bahn network (inside it, it is the S-Bahn), and trams, but where the app's own tram network
 * has lines not those inside its area (drawn by it instead, see setTramNetwork).
 */
private fun tileTramFilter(): Expression {
    val trams = if (tramNetworkData != null) {
        Expression.all(Expression.eq(Expression.get("subclass"), "tram"), Expression.not(Expression.within(OWN_NETWORK_AREA)))
    } else {
        Expression.eq(Expression.get("subclass"), "tram")
    }
    return Expression.any(
        trams,
        Expression.all(
            Expression.eq(Expression.get("subclass"), "light_rail"),
            Expression.not(Expression.within(OWN_NETWORK_AREA)),
        ),
    )
}

/** The opacity of a tile track at a stop of the band: [tram] for trams, TRAM_OPACITY for light rail. */
private fun tileTramOpacity(tram: Float): Expression = Expression.switchCase(
    Expression.eq(Expression.get("subclass"), "tram"),
    Expression.literal(tram),
    Expression.literal(TRAM_OPACITY),
)

/**
 * rv163: the opacity of the S- and U-Bahn overview (the tiles' and the app's own): fades in over
 * SOFT_FADE from NETWORK_MIN_ZOOM and out around CITY_ZOOM, where the map has its own rails.
 */
internal fun networkOpacity(): Expression = zoomFade(
    NETWORK_MIN_ZOOM.toDouble() to 0f,
    NETWORK_MIN_ZOOM + SOFT_FADE to 1f,
    CITY_ZOOM - NETWORK_OUT_HALF to 1f,
    CITY_ZOOM + NETWORK_OUT_HALF to 0f,
)

/** rv163: the opacity of the app's own tram lines: in with the overview, out over their band. */
internal fun tramLineOpacity(): Expression = zoomFade(
    NETWORK_MIN_ZOOM.toDouble() to 0f,
    NETWORK_MIN_ZOOM + SOFT_FADE to TRAM_OPACITY,
    TRAM_BAND_OUT to TRAM_OPACITY,
    TRAM_BAND_GONE to 0f,
)

/**
 * rv163: the opacity of the tiles' tram and Stadtbahn tracks: light rail fades in from TRAM_ZOOM,
 * trams from TILE_TRAM_ZOOM (where the tiles have them), both fade out over their band.
 */
internal fun tileTramLineOpacity(): Expression = zoomFade(
    TRAM_ZOOM to 0f,
    TRAM_ZOOM + SOFT_FADE to tileTramOpacity(0f),
    TILE_TRAM_ZOOM to tileTramOpacity(0f),
    TILE_TRAM_ZOOM + SOFT_FADE to TRAM_OPACITY,
    TILE_TRAM_BAND_OUT to TRAM_OPACITY,
    TILE_TRAM_BAND_GONE to 0f,
)

/** rv163: the opacity of the stop signs at [share] of their strength (the intro): fades in over SOFT_FADE from CITY_ZOOM. */
internal fun stopSignOpacity(share: Float = 1f): Expression = zoomFade(CITY_ZOOM to 0f, CITY_ZOOM + SOFT_FADE to share)

/** rv163: the "H" of stops shown by name: fades in with the signs, out over SOFT_FADE below STOP_NAME_ZOOM, where their names come. */
internal fun namedSignOpacity(share: Float = 1f): Expression = zoomFade(
    CITY_ZOOM to 0f,
    CITY_ZOOM + SOFT_FADE to share,
    STOP_NAME_ZOOM - SOFT_FADE to share,
    STOP_NAME_ZOOM to 0f,
)

/** rv163: the names of those stops: fade in over SOFT_FADE from STOP_NAME_ZOOM, as the "H" goes. */
internal fun stopNameOpacity(share: Float = 1f): Expression = zoomFade(STOP_NAME_ZOOM to 0f, STOP_NAME_ZOOM + SOFT_FADE to share)

/** rv146: the opacity of the vehicle dots, for the test of the switches. */
internal fun vehicleDotOpacityForTest(): Expression = vehicleDotOpacity()

/**
 * Puts the app's own tram network ([features] from [tramNetworkFeatures]) into [style]; the
 * tiles then leave out the trams of its area. Call on the main thread.
 */
fun setTramNetwork(style: Style, features: FeatureCollection?) {
    if (features == null || features.features().isNullOrEmpty()) return
    tramNetworkData = features
    style.getSourceAs<GeoJsonSource>(TRAM_SOURCE)?.setGeoJsonSafely(features)
    (style.getLayer(NETWORK_TRAM_LAYER) as? LineLayer)?.setFilter(tileTramFilter())
}

/** The tram [lines] as map features. May run off the main thread. */
fun tramNetworkFeatures(lines: List<NetworkLine>): FeatureCollection = FeatureCollection.fromFeatures(
    lines.map { line ->
        Feature.fromGeometry(
            LineString.fromLngLats(line.points.map { (latitude, longitude) -> Point.fromLngLat(longitude, latitude) }),
        ).also { it.addStringProperty("line", line.line) }
    },
)

// Whether the app's own network has U-Bahn and S-Bahn lines (see applyTileNetwork).
private var ownHasSubway = false
private var ownHasSuburban = false

/**
 * Puts the app's own S- and U-Bahn network ([features] from [rapidNetworkFeatures]) into
 * [style]; the network of the tiles then steps back. Call on the main thread.
 */
fun setRapidNetwork(style: Style, features: FeatureCollection?) {
    if (features == null || features.features().isNullOrEmpty()) return
    rapidNetworkData = features
    style.getSourceAs<GeoJsonSource>(RAPID_SOURCE)?.setGeoJsonSafely(features)
    val names = features.features().orEmpty().mapNotNull { it.getStringProperty("line") }
    ownHasSubway = names.any { it.startsWith("U") }
    ownHasSuburban = names.any { it.startsWith("S") }
    tileNetworkShown = false
    applyTileNetwork(style)
}

/**
 * The [lines] of the network as map features with their colour (by [colorOf]) and a slot:
 * lines that share long stretches of track get different slots, which the map turns into a
 * small sideways offset, so they run side by side. May run off the main thread.
 */
fun rapidNetworkFeatures(lines: List<NetworkLine>, colorOf: (String) -> Color): FeatureCollection {
    val slots = networkSlots(lines)
    val features = lines.map { line ->
        val feature = Feature.fromGeometry(
            LineString.fromLngLats(line.points.map { (latitude, longitude) -> Point.fromLngLat(longitude, latitude) }),
        )
        val color = colorOf(line.line)
        feature.addStringProperty("line", line.line)
        feature.addStringProperty("color", hexColor(color))
        // Its casing on a light and on a dark map, only where it melts into that map (see LineCasing.kt).
        LineCasings.of(color.toArgb(), LIGHT_MAP_GROUND).takeIf { it != 0 }?.let { feature.addStringProperty(CASING_LIGHT_KEY, hexColor(Color(it))) }
        LineCasings.of(color.toArgb(), DARK_MAP_GROUND).takeIf { it != 0 }?.let { feature.addStringProperty(CASING_DARK_KEY, hexColor(Color(it))) }
        feature.addNumberProperty("slot", slots[line.line] ?: 0f)
        feature
    }
    return FeatureCollection.fromFeatures(features)
}

// Size of the cells, in degrees (about 110 by 70 metres), in which lines are found to share track.
private const val SLOT_CELL = 0.001

// Two lines that share at least this many cells run side by side.
private const val SHARED_CELLS = 6

/**
 * Slots 0, 1, -1, 2, -2 … per line: lines sharing track get different ones. The cells of each
 * line are a sorted array of plain longs and the shared cells of two lines are counted once by
 * walking both arrays: as boxed sets, counted again for every pair and every pass, this made
 * megabytes of garbage each time a network came in, in the first seconds of the map.
 */
private fun networkSlots(lines: List<NetworkLine>): Map<String, Float> {
    val names = lines.map { it.line }
    val cells = lines.map { line -> lineCells(line.points) }
    val count = lines.size
    // Which lines share track: at least SHARED_CELLS cells in common.
    val shares = Array(count) { BooleanArray(count) }
    for (a in 0 until count) {
        for (b in a + 1 until count) {
            val shared = sharedCount(cells[a], cells[b]) >= SHARED_CELLS
            shares[a][b] = shared
            shares[b][a] = shared
        }
    }
    val order = listOf(0f, 1f, -1f, 2f, -2f, 3f, -3f)
    val slots = arrayOfNulls<Float>(count)
    for (index in names.indices.sortedBy { names[it] }) {
        val taken = HashSet<Float>()
        for (other in 0 until count) {
            val slot = slots[other] ?: continue
            if (other != index && shares[other][index]) taken.add(slot)
        }
        slots[index] = order.firstOrNull { it !in taken } ?: 0f
    }
    // Centre the slots of each group a little: a line alone keeps 0, two side by side get ±0.5.
    val result = HashMap<String, Float>()
    for (index in 0 until count) {
        val slot = slots[index] ?: 0f
        var partners = 0
        var plain = true
        for (other in 0 until count) {
            if (other == index || !shares[index][other]) continue
            partners++
            val theirs = slots[other] ?: 0f
            if (theirs != 0f && theirs != 1f) plain = false
        }
        result[names[index]] = if (partners > 0 && plain && (slot == 0f || slot == 1f)) slot - 0.5f else slot
    }
    return result
}

/** The cells of SLOT_CELL a way of [points] passes, long straight stretches between them included: sorted, each once. */
private fun lineCells(points: List<Pair<Double, Double>>): LongArray {
    var cells = LongArray(maxOf(16, points.size * 2))
    var size = 0
    fun add(cell: Long) {
        if (size == cells.size) cells = cells.copyOf(size * 2)
        cells[size++] = cell
    }
    for (index in points.indices) {
        val (latitude, longitude) = points[index]
        add(cellOf(latitude, longitude))
        if (index > 0) {
            val (lastLatitude, lastLongitude) = points[index - 1]
            val steps = (maxOf(abs(latitude - lastLatitude), abs(longitude - lastLongitude)) / SLOT_CELL).toInt()
            for (step in 1 until steps) {
                val share = step.toDouble() / steps
                add(cellOf(lastLatitude + (latitude - lastLatitude) * share, lastLongitude + (longitude - lastLongitude) * share))
            }
        }
    }
    cells.sort(0, size)
    // Each cell once.
    var unique = 0
    for (index in 0 until size) {
        if (unique == 0 || cells[unique - 1] != cells[index]) cells[unique++] = cells[index]
    }
    return cells.copyOf(unique)
}

/** How many cells two sorted arrays of [lineCells] have in common. */
private fun sharedCount(a: LongArray, b: LongArray): Int {
    var i = 0
    var j = 0
    var shared = 0
    while (i < a.size && j < b.size) {
        when {
            a[i] < b[j] -> i++
            a[i] > b[j] -> j++
            else -> {
                shared++
                i++
                j++
            }
        }
    }
    return shared
}

private fun cellOf(latitude: Double, longitude: Double): Long =
    (floor(latitude / SLOT_CELL).toLong() shl 32) xor (floor(longitude / SLOT_CELL).toLong() and 0xFFFFFFFFL)


/** Shows or hides all of the app's own layers, for example while a journey is on the map. */
fun showAppLayers(style: Style, shown: Boolean) {
    val value = if (shown) Property.VISIBLE else Property.NONE
    OWN_LAYERS.forEach { id -> style.getLayer(id)?.setProperties(PropertyFactory.visibility(value)) }
    showStationDetails(style, shown)
    showNoticeLayer(style, shown)
}

/**
 * The trip id of the vehicle drawn at [point] on the screen, if any: a little room around
 * the finger counts, the badges of trains before the others.
 */
fun vehicleAt(map: MapLibreMap, point: PointF, slop: Float): String? {
    val area = RectF(point.x - slop, point.y - slop, point.x + slop, point.y + slop)
    for (layer in VEHICLE_LAYERS) {
        val hit = map.queryRenderedFeatures(area, layer).firstOrNull { it.hasProperty("trip") }
        if (hit != null) return hit.getStringProperty("trip")
    }
    return null
}

/** The id of the stop whose sign is drawn at [point] on the screen, if any, with a little room around the finger. */
fun stopAt(map: MapLibreMap, point: PointF, slop: Float): String? {
    val area = RectF(point.x - slop, point.y - slop, point.x + slop, point.y + slop)
    return map.queryRenderedFeatures(area, SELECTED_STOP_LAYER, STOP_LAYER, STOP_NAMED_SIGN_LAYER, STOP_NAME_LAYER).firstOrNull { it.hasProperty("stop") }?.getStringProperty("stop")
}

/**
 * A named place of the style's own map (a shop, a park, a station) at [point] on the screen:
 * its name and position, or null where the map shows no such place. Labels of streets and
 * towns do not count.
 */
fun placeAt(map: MapLibreMap, point: PointF, slop: Float): Pair<String, Pair<Double, Double>>? {
    val style = map.style ?: return null
    val layers = style.layers.filter { it is SymbolLayer && it.id.startsWith("poi") }.map { it.id }.toTypedArray()
    if (layers.isEmpty()) return null
    val area = RectF(point.x - slop, point.y - slop, point.x + slop, point.y + slop)
    // The name in the language of the device where the map has it.
    val language = io.github.jnbp.nextstop.data.AppLanguage.code
    for (feature in map.queryRenderedFeatures(area, *layers)) {
        val name = listOf("name:$language", "name_$language", "name").firstNotNullOfOrNull { key ->
            if (feature.hasProperty(key)) feature.getStringProperty(key)?.takeIf { it.isNotBlank() } else null
        } ?: continue
        val spot = feature.geometry() as? Point ?: continue
        return name to (spot.latitude() to spot.longitude())
    }
    return null
}

private fun badgeLayer(id: String, major: Boolean, font: Array<String>): SymbolLayer =
    SymbolLayer(id, VEHICLE_SOURCE).apply {
        // The dots beside a stop ("dot") are drawn by the dot layer alone.
        setFilter(Expression.all(Expression.eq(Expression.get("major"), major), Expression.not(Expression.has("dot"))))
        // From where the dots of the district tier are gone, at once (they pop in, see popVehicles).
        minZoom = VEHICLE_BADGE_ZOOM.toFloat()
        setProperties(
            PropertyFactory.iconOpacity(appearScaled(1f)),
            PropertyFactory.textOpacity(appearScaled(1f)),
            PropertyFactory.textField(Expression.get("label")),
            PropertyFactory.textFont(font),
            // Grows and shrinks with the pop of a vehicle that comes or goes (its "op"); the
            // badge, fitted around the text, and its offset in ems go along.
            PropertyFactory.textSize(badgeTextSize()),
            // Beside a stop the badge sits in its row (see VehicleGroups.kt): the text moves,
            // and the badge, fitted around it, goes along.
            PropertyFactory.textOffset(Expression.get("toff")),
            PropertyFactory.textColor(Expression.toColor(Expression.get("ink"))),
            // A badge image per line colour, with the live dot baked into its corner for a
            // vehicle placed by live data: one symbol, so the dot never stands alone.
            PropertyFactory.iconImage(Expression.get("badge")),
            PropertyFactory.iconTextFit(Property.ICON_TEXT_FIT_BOTH),
            PropertyFactory.iconTextFitPadding(BADGE_FIT_PADDING),
            PropertyFactory.symbolSortKey(Expression.get("rank")),
            // Every vehicle is always drawn, never culled by a stop sign, a name or another
            // vehicle placed before it (the signs lie above and are placed first), and takes
            // its room: the pills and details below give way to it (see BADGE_COLLISION).
            PropertyFactory.iconAllowOverlap(BADGE_COLLISION.allowOverlap),
            PropertyFactory.textAllowOverlap(BADGE_COLLISION.allowOverlap),
            PropertyFactory.iconIgnorePlacement(BADGE_COLLISION.ignorePlacement),
            PropertyFactory.textIgnorePlacement(BADGE_COLLISION.ignorePlacement),
            PropertyFactory.iconPadding(1f),
        )
    }

// The room around the text of a badge the badge image is fitted into: top, right, bottom, left (dp).
private val BADGE_FIT_PADDING = arrayOf(BADGE_FIT_TOP_DP, BADGE_FIT_RIGHT_DP, BADGE_FIT_BOTTOM_DP, BADGE_FIT_LEFT_DP)

/**
 * The soft ring that grows out of the live dot of a train and fades: a distance field, so its
 * halo widens it, and halo and opacity are animated as paint properties alone (see
 * VehicleLayer), which needs no new placement of the symbols. Only trains get it: their badges
 * are always drawn (see BADGE_COLLISION), so the ring never stands alone. The dot of buses,
 * trams and ferries, baked into the badge, does not pulse.
 *
 * rv137 (the owner's Pixel: on "ICE 697" a darker green disc sat right of the dot): the offset
 * of the ring came from an estimated text width (6.6 dp a character). rv137 then fitted the ring
 * around the badge text like the badge, which MapLibre cannot do for a distance field: it drew
 * the ring as a blob of over 100 dp (see PulseRing.kt). rv146: the ring is a plain square image
 * again, moved to the dot by an offset from the measured width of the text in the map's font,
 * grown with the badge's text as it pops (see pulseOffsetExpression).
 */
private fun pulseLayer(): SymbolLayer =
    SymbolLayer(VEHICLE_PULSE_LAYER, VEHICLE_SOURCE).apply {
        setFilter(Expression.all(Expression.has("live"), Expression.eq(Expression.get("major"), true), Expression.not(Expression.has("dot"))))
        minZoom = VEHICLE_BADGE_ZOOM.toFloat()
        setProperties(
            PropertyFactory.iconImage(LIVE_PULSE_IMAGE),
            PropertyFactory.iconOffset(pulseOffsetExpression()),
            PropertyFactory.iconColor(LIVE_GREEN.toArgb()),
            PropertyFactory.iconHaloColor(LIVE_GREEN.toArgb()),
            PropertyFactory.iconHaloWidth(0f),
            PropertyFactory.iconHaloBlur(0.6f),
            // Unseen until the beat starts.
            PropertyFactory.iconOpacity(0f),
            PropertyFactory.iconAllowOverlap(true),
            PropertyFactory.iconIgnorePlacement(true),
        )
    }

/**
 * rv146: the offset of the pulse at [scale] of the badges' text size (see setBadgePop): the live
 * dot's middle (liveDotCentreDp), whose part from the text grows with the badge's text as each
 * vehicle pops ("op", "pz", see appearPopScale) and the fit padding does not. "poff" holds the
 * offset at twice the text size, so the line through both stops covers the swell past 1 too.
 */
internal fun pulseOffsetExpression(scale: Float = 1f): Expression = Expression.interpolate(
    Expression.linear(),
    appearPopScale(scale),
    Expression.stop(0f, Expression.literal(PULSE_OFFSET_AT_NO_TEXT)),
    Expression.stop(PULSE_OFFSET_SCALE, Expression.get("poff")),
)

/**
 * rv146: the ring of the pulse as a distance field: a disc as large as the live dot with its
 * outline, full inside and 0.75 at its edge, falling off outside it over [LIVE_PULSE_REACH_DP],
 * so a halo of up to that width in dp grows it (the same field as the noses, see noseBitmap).
 * Square, its middle the dot's, and never stretched (see pulseLayer).
 */
private fun addPulseImage(style: Style, density: Float) {
    style.addImage(LIVE_PULSE_IMAGE, pulseBitmap(density), true)
}

/** rv146: the picture of the pulse at [density] (see addPulseImage); apart, so the walkthrough can check it on the device. */
internal fun pulseBitmap(density: Float): Bitmap {
    val size = pulseImageSizePx(density)
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bitmap)
    val middle = size / 2f
    val core = (LIVE_DOT_RADIUS_DP + LIVE_DOT_OUTLINE_DP) * density
    val bands = (LIVE_PULSE_REACH_DP / SDF_BAND_DP).roundToInt()
    val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC)
    }
    for (band in bands downTo 1) {
        val distance = band * SDF_BAND_DP
        paint.alpha = ((0.75f - distance / 8f) * 255).roundToInt().coerceIn(0, 255)
        canvas.drawCircle(middle, middle, core + distance * density, paint)
    }
    paint.alpha = 255
    canvas.drawCircle(middle, middle, core, paint)
    return bitmap
}

private fun addBelow(style: Style, layer: Layer, below: String?) {
    if (below != null) style.addLayerBelow(layer, below) else style.addLayer(layer)
}

/** A bold font the style's own labels use, so its glyphs are served; a common one otherwise. */
private fun boldFont(style: Style): Array<String> {
    val fonts = style.layers.filterIsInstance<SymbolLayer>().mapNotNull { layer ->
        try {
            @Suppress("UNCHECKED_CAST")
            (layer.textFont.value as? Array<String>)?.takeIf { it.isNotEmpty() }
        } catch (e: Exception) {
            null
        }
    }
    return fonts.firstOrNull { font -> font.any { it.contains("Bold") } } ?: fonts.firstOrNull() ?: arrayOf("Noto Sans Bold")
}

// The badge image before it is stretched around the text, in dp: a rounded box, nearly a
// pill so the round nose joins it softly, with a thin rim as an outline where its colour needs one.
private const val BADGE_BODY_WIDTH_DP = 20f
private const val BADGE_BODY_HEIGHT_DP = 14f
private const val BADGE_RADIUS_DP = 6.5f
private const val BADGE_RIM_DP = 0.4f

/**
 * The badge of a vehicle in the line colour [argb], stretched by the map around its text: only
 * the straight middle of the box stretches, so the round ends and the live dot keep their
 * shape. With [live] the live dot sits at its upper right corner, reaching a little beyond the
 * box; the image grows by that much above and to the right, and its content box (what the text
 * is fitted into) stays the box alone, so a badge with the dot is as large as one without.
 */
private fun addBadgeImage(style: Style, id: String, argb: Int, live: Boolean, density: Float) {
    val at = badgeImageLayout(density, live)
    val bitmap = badgeBitmap(argb, live, density, LineCasings.of(argb or 0xFF000000.toInt(), currentMapGround()))
    // Stretch only between the round ends, which hold the dot; the dot lies within the end.
    val stretchX = listOf(ImageStretches(at.stretchLeft, at.stretchRight))
    val stretchY = listOf(ImageStretches(at.stretchTop, at.stretchBottom))
    val content = ImageContent(at.bodyLeft, at.bodyTop, at.bodyRight, at.bodyBottom)
    style.addImage(id, bitmap, false, stretchX, stretchY, content)
}

/**
 * The picture of the badge of a vehicle in the line colour [argb] at [density] (see addBadgeImage),
 * with the live dot where [live]. The rim only where the badge's colour melts into the map ([casing],
 * see LineCasing.kt, 0 for none), in the darkened or lightened colour of the line; else the badge is
 * drawn bare. rv132: apart from the map, so the walkthrough can check its edges on the device.
 */
internal fun badgeBitmap(argb: Int, live: Boolean, density: Float, casing: Int): Bitmap {
    val at = badgeImageLayout(density, live)
    val bitmap = Bitmap.createBitmap(at.width, at.height, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bitmap)
    val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { color = if (casing != 0) casing else argb or 0xFF000000.toInt() }
    val body = RectF(at.bodyLeft, at.bodyTop, at.bodyRight, at.bodyBottom)
    val radius = at.radius
    canvas.drawRoundRect(body, radius, radius, paint)
    if (casing != 0) {
        val rim = (BADGE_RIM_DP * density).coerceAtLeast(1f)
        paint.color = argb or 0xFF000000.toInt()
        canvas.drawRoundRect(RectF(body.left + rim, body.top + rim, body.right - rim, body.bottom - rim), radius - rim, radius - rim, paint)
    }
    if (live) {
        paint.color = android.graphics.Color.WHITE
        canvas.drawCircle(at.dotX, at.dotY, at.dotOuter, paint)
        paint.color = LIVE_GREEN.toArgb()
        canvas.drawCircle(at.dotX, at.dotY, LIVE_DOT_RADIUS_DP * density, paint)
    }
    return bitmap
}

/**
 * rv132: where everything of the badge image of a vehicle lies, in pixels of the image at [density]
 * (see addBadgeImage), worked out apart from the drawing so a test can check it: the image ([width]
 * by [height]), the box ([bodyLeft] … [bodyBottom], also the content box the text is fitted into),
 * its corners ([radius]), the parts the map stretches ([stretchLeft] … [stretchBottom]: only the
 * straight middle), and with [live] the dot at the upper right corner (its middle [dotX], [dotY], its
 * reach with the white outline [dotOuter]), for which the image grows above and to the right.
 */
internal class BadgeImageLayout(
    val width: Int,
    val height: Int,
    val bodyLeft: Float,
    val bodyTop: Float,
    val bodyRight: Float,
    val bodyBottom: Float,
    val radius: Float,
    val stretchLeft: Float,
    val stretchRight: Float,
    val stretchTop: Float,
    val stretchBottom: Float,
    val dotX: Float,
    val dotY: Float,
    val dotOuter: Float,
)

/** rv132: the layout of the badge image at [density], with the live dot where [live] (see BadgeImageLayout). */
internal fun badgeImageLayout(density: Float, live: Boolean): BadgeImageLayout {
    val bodyWidth = (BADGE_BODY_WIDTH_DP * density).roundToInt().coerceAtLeast(8)
    val bodyHeight = (BADGE_BODY_HEIGHT_DP * density).roundToInt().coerceAtLeast(6)
    // A clear pixel all round, so nothing drawn touches the edge of the image (the map samples it
    // smoothly); above and to the right as much more as the live dot reaches beyond the box.
    val pad = BADGE_IMAGE_PAD
    val margin = if (live) maxOf(pad, kotlin.math.ceil(liveDotOverhangDp() * density + 1f).toInt()) else pad
    val radius = BADGE_RADIUS_DP * density
    val left = pad.toFloat()
    val top = margin.toFloat()
    val right = left + bodyWidth
    val bottom = top + bodyHeight
    val inset = LIVE_DOT_INSET_DP * density
    return BadgeImageLayout(
        width = pad + bodyWidth + margin,
        height = margin + bodyHeight + pad,
        bodyLeft = left,
        bodyTop = top,
        bodyRight = right,
        bodyBottom = bottom,
        radius = radius,
        stretchLeft = left + radius,
        stretchRight = right - radius,
        stretchTop = top + radius,
        stretchBottom = bottom - radius,
        dotX = if (live) right - inset else Float.NaN,
        dotY = if (live) top + inset else Float.NaN,
        dotOuter = if (live) (LIVE_DOT_RADIUS_DP + LIVE_DOT_OUTLINE_DP) * density else 0f,
    )
}

/** rv132: the clear pixels around the drawn badge in its image (see badgeImageLayout). */
private const val BADGE_IMAGE_PAD = 1

/**
 * The badge images a style has got so far, one per line colour and kind (with or without the
 * live dot), made the first time a vehicle needs them: the map drops them with its style, so
 * a new style starts afresh. At most twice the number of line colours on the map.
 */
private class BadgeImages {
    private var style: Style? = null
    private val made = HashSet<String>()

    /** The id of the badge image for [argb] and [live] in [style], made there if it is new. */
    fun ensure(style: Style, argb: Int, hex: String, live: Boolean, density: Float): String {
        if (this.style !== style) {
            this.style = style
            made.clear()
        }
        val id = badgeImageId(hex, live)
        if (made.add(id) && style.getImage(id) == null) addBadgeImage(style, id, argb, live, density)
        return id
    }
}

// The distance field of the nose reaches this many bands of this many dp beyond its edge.
private const val SDF_BANDS = 6
private const val SDF_BAND_DP = 0.5f

/**
 * A small rounded nose pointing up, white so the map tints it in the line colour, whose base
 * lies [reach] dp above the middle of the image: at the edge of the badge, and a little inside
 * it, so badge and nose join. The image is turned about its middle to the heading.
 */
private fun noseBitmap(density: Float, reach: Int): Bitmap {
    val length = 5.5f * density
    val half = 4.2f * density
    val inside = 2.5f * density
    // Room around the shape for its outline.
    val size = (2 * (reach * density + length + (SDF_BANDS * SDF_BAND_DP + 1) * density)).toInt().coerceAtLeast(8)
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val middle = size / 2f
    val base = middle - reach * density + inside
    val tip = middle - reach * density - length
    val path = AndroidPath().apply {
        moveTo(middle - half, base)
        lineTo(middle - half, base - inside)
        lineTo(middle, tip)
        lineTo(middle + half, base - inside)
        lineTo(middle + half, base)
        close()
    }
    // The map reads the image as a distance field: full inside, 0.75 at the edge and fading
    // outside it, so the white halo becomes a soft outline of the given width. The bands are
    // drawn from the outside in, each replacing what lies under it.
    val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        style = AndroidPaint.Style.FILL_AND_STROKE
        strokeJoin = AndroidPaint.Join.ROUND
        strokeCap = AndroidPaint.Cap.ROUND
        // Rounded tips: every corner of the shape is softened.
        pathEffect = CornerPathEffect(2.2f * density)
        xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC)
    }
    val canvas = AndroidCanvas(bitmap)
    for (band in SDF_BANDS downTo 1) {
        val distance = band * SDF_BAND_DP
        paint.strokeWidth = 2 * distance * density
        paint.alpha = ((0.75f - distance / 8f) * 255).roundToInt().coerceIn(0, 255)
        canvas.drawPath(path, paint)
    }
    paint.style = AndroidPaint.Style.FILL
    paint.strokeWidth = 0f
    paint.alpha = 255
    canvas.drawPath(path, paint)
    return bitmap
}

/** How one vehicle moves on the map between two updates. */
private class VehicleMotion(var path: List<Pair<Double, Double>>, var since: Long) {
    /** When the vehicle first appeared (uptime): it fades in from then (see appearShare). */
    // A var: vehicles that come back while they popped out pop in again (see VehicleLayer).
    var born: Long = since

    // rv118map: when its pop in started (it came into the fetched set) and when its pop out did
    // (it left the set), -1 for none; and its size of its own while it pops (see VehicleArrivals.kt).
    var arrivedAt = -1L
    var leftAt = -1L
    var popScale = 1f
    val glide = Glide(2)
    val spot = DoubleArray(2)

    // The vehicle of the last refresh and its look, worked out once per refresh (see VehicleLook).
    var vehicle: Vehicle? = null
    var look: VehicleLook? = null

    // Room for the direction of the way, so a frame of the glide makes no pairs (see groundDirectionInto).
    val ground = DoubleArray(2)
    val scratch = DoubleArray(4)

    // The last known direction on the ground (north and east share) and when the vehicle last moved in it.
    val way = doubleArrayOf(Double.NaN, Double.NaN, 0.0)

    // Beside a stop: the stop it stands at now (null on its way), the point it is drawn at
    // ([anchor]), how far it has moved there from its own place (0 to 1), and its offset in dp
    // from that point. All three ease, so a vehicle slides into its row and out of it.
    var anchorId: String? = null
    val anchor = DoubleArray(2)
    var snap = 0.0

    // Where its dot is drawn while it stands in a row: right of the sign, where its badge is.
    val dotAt = DoubleArray(2)
    val offset = FloatArray(2)
    private var easedAt = -1L

    // The features last given to the map (badge, and dot in a row) and what they were made from:
    // given again where nothing of them changed (see FeatureInputs).
    val badgeFeature = FeatureInputs()
    val dotFeature = FeatureInputs()

    /**
     * Eases towards [slot] beside [anchor] for the time up to [millis]; with [jump] (hidden
     * behind the chip) at once, so it comes out of the chip when its row frees. True while it
     * still moves.
     */
    fun settle(anchor: GroupAnchor, slot: GroupSlot, millis: Long, jump: Boolean = false): Boolean {
        val share = if (jump || easedAt < 0) 1.0 else 1.0 - exp(-(millis - easedAt).coerceAtLeast(0L) / GROUP_EASE_MILLIS)
        if (snap < 1e-3 || jump) {
            this.anchor[0] = anchor.latitude
            this.anchor[1] = anchor.longitude
        } else {
            this.anchor[0] += (anchor.latitude - this.anchor[0]) * share
            this.anchor[1] += (anchor.longitude - this.anchor[1]) * share
        }
        snap += (1.0 - snap) * share
        offset[0] += ((slot.dx - offset[0]) * share).toFloat()
        offset[1] += ((slot.dy - offset[1]) * share).toFloat()
        easedAt = millis
        return 1.0 - snap > 1e-3 || abs(slot.dx - offset[0]) > 0.1f || abs(slot.dy - offset[1]) > 0.1f
    }

    /** Eases back onto its own way for the time up to [millis]; true while it still moves. */
    fun release(millis: Long): Boolean {
        if (snap == 0.0 && offset[0] == 0f && offset[1] == 0f) {
            easedAt = millis
            return false
        }
        val share = if (easedAt < 0) 1.0 else 1.0 - exp(-(millis - easedAt).coerceAtLeast(0L) / GROUP_EASE_MILLIS)
        snap -= snap * share
        offset[0] -= (offset[0] * share).toFloat()
        offset[1] -= (offset[1] * share).toFloat()
        if (snap < 1e-3 && abs(offset[0]) < 0.1f && abs(offset[1]) < 0.1f) {
            snap = 0.0
            offset[0] = 0f
            offset[1] = 0f
        }
        easedAt = millis
        return snap > 0.0
    }

    // Where it is drawn now (latitude, longitude), whether it is hidden behind the chip "+N",
    // how far it has faded in, and the compass bearing of its nose (NaN for none).
    val at = DoubleArray(2)
    var hidden = false
    var share = 1f
    var nose = Double.NaN

    // Where it was when the layer was given data last, and its nose then (see VehicleGate).
    val pushed = doubleArrayOf(Double.NaN, Double.NaN)
    var pushedNose = Double.NaN

    // The direction as drawn: it turns towards [way] softly, so a bend of the way is no jump.
    val heading = doubleArrayOf(Double.NaN, Double.NaN)
    var headingAt = 0L

    /** Turns the drawn heading towards the way for the time up to [millis]. */
    fun turn(millis: Long) {
        if (heading[0].isNaN()) {
            heading[0] = way[0]
            heading[1] = way[1]
        } else {
            val share = 1.0 - exp(-(millis - headingAt).coerceAtLeast(0L) / HEADING_EASE_MILLIS)
            heading[0] += (way[0] - heading[0]) * share
            heading[1] += (way[1] - heading[1]) * share
        }
        headingAt = millis
    }
}

// How softly the drawn heading of a vehicle follows its way: the time constant, in milliseconds.
private const val HEADING_EASE_MILLIS = 600.0

/**
 * The live [vehicles] in the vehicle layers of the map: each glides along its way from one
 * update to the next, about 30 times per second while any of them moves and [moving] is true.
 * With [shown] false the layers are emptied. [styleTick] changes whenever a style has loaded,
 * so the vehicles are put into the new one at once. [direction] is how the badges show the way
 * the vehicles head; null shows none.
 */
@Composable
fun VehicleLayer(
    map: MapLibreMap?,
    styleTick: Int,
    vehicles: List<Vehicle>,
    moving: Boolean,
    shown: Boolean,
    direction: DirectionStyle?,
) {
    val motions = remember { HashMap<String, VehicleMotion>() }
    val badges = remember { BadgeImages() }
    val groups = remember { VehicleGroups() }
    val density = LocalDensity.current.density
    val current by rememberUpdatedState(vehicles)
    val currentDirection by rememberUpdatedState(direction)
    // From when vehicles may come in (see appearShare): at the start held until their step,
    // after it each new one fades in; with animations off all are there at once.
    val animate = rememberAnimationsOn()
    val appearFrom = remember { longArrayOf(if (!animate) APPEAR_AT_ONCE else if (Startup.vehiclesIn) 0L else APPEAR_HELD) }
    LaunchedEffect(Unit) {
        if (appearFrom[0] != APPEAR_HELD) return@LaunchedEffect
        try {
            awaitIntroStep(IntroStep.VEHICLES)
        } finally {
            appearFrom[0] = SystemClock.uptimeMillis()
            Startup.vehiclesIn = true
        }
    }
    // Whether the camera moves right now: updates of the layer are spaced out then (see vehiclesDue).
    val cameraMoving = remember { booleanArrayOf(false) }
    DisposableEffect(map) {
        val readyMap = map ?: return@DisposableEffect onDispose { }
        val started = MapLibreMap.OnCameraMoveStartedListener { cameraMoving[0] = true }
        val idle = MapLibreMap.OnCameraIdleListener { cameraMoving[0] = false }
        readyMap.addOnCameraMoveStartedListener(started)
        readyMap.addOnCameraIdleListener(idle)
        onDispose {
            readyMap.removeOnCameraMoveStartedListener(started)
            readyMap.removeOnCameraIdleListener(idle)
            cameraMoving[0] = false
        }
    }
    // Crossing VEHICLE_BADGE_ZOOM the vehicles switch between dot and badge at once (their layers'
    // zoom range); the side that comes in pops, unless animations are off or the battery saver is on.
    val tierWatch = remember { VehicleTierWatch() }
    val popScope = rememberCoroutineScope()
    val popJob = remember { arrayOfNulls<Job>(1) }
    val animateNow by rememberUpdatedState(animate)
    DisposableEffect(map, styleTick) {
        val readyMap = map ?: return@DisposableEffect onDispose { }
        tierWatch.reset()
        val move = MapLibreMap.OnCameraMoveListener {
            if (!tierWatch.crossed(readyMap.cameraPosition.zoom)) return@OnCameraMoveListener
            popJob[0]?.cancel()
            popJob[0] = null
            // rv150: not on a phone too weak for it either (MapMotion.kt).
            if (MapMotion.level(animateNow) != MapMotionLevel.Pop) return@OnCameraMoveListener
            val badges = vehicleBadgesShown(readyMap.cameraPosition.zoom)
            popJob[0] = popScope.launch {
                val own = coroutineContext[Job]
                popVehicles(readyMap, badges) { popJob[0].let { it != null && it !== own } }
            }
        }
        readyMap.addOnCameraMoveListener(move)
        onDispose {
            readyMap.removeOnCameraMoveListener(move)
            popJob[0]?.cancel()
            popJob[0] = null
        }
    }
    val gate = remember { VehicleGate() }
    // When all vehicles go at once they pop out instead of vanishing (see VehicleLeave).
    val leave = remember { VehicleLeave<Vehicle>() }
    // The beat of the live pulse: wanted while a live train is on the screen, and when it last beat.
    val pulse = remember { PulseBeat() }
    val updatesOn = PerfLab.vehicleUpdates
    LaunchedEffect(map, styleTick, shown, moving, updatesOn) {
        val readyMap = map ?: return@LaunchedEffect
        // Switched off in the performance lab: the layer is emptied and rests.
        if (!updatesOn) {
            readyMap.style?.takeIf { it.isFullyLoaded }?.getSourceAs<GeoJsonSource>(VEHICLE_SOURCE)
                ?.setGeoJsonSafely(FeatureCollection.fromFeatures(emptyList<Feature>()))
            leave.reset()
            return@LaunchedEffect
        }
        // The app is not on screen: nothing to draw, and nothing is worked out for it.
        if (!moving) return@LaunchedEffect
        // Not shown (vehicles off, or the app's layers hidden): the layer is emptied once and
        // no glide loop runs; it starts again when they are shown.
        if (!shown) {
            val style = readyMap.style?.takeIf { it.isFullyLoaded } ?: return@LaunchedEffect
            style.getSourceAs<GeoJsonSource>(VEHICLE_SOURCE)?.setGeoJsonSafely(FeatureCollection.fromFeatures(emptyList<Feature>()))
            if (setPillVehicleBoxes(emptyList())) {
                val camera = readyMap.cameraPosition
                declutterSelectedPositions(style, camera.zoom, camera.bearing)
            }
            leave.reset()
            return@LaunchedEffect
        }
        leave.reset()
        // The vehicles of the round before in this loop: only a list seen here pops out when it turns empty.
        var before: List<Vehicle>? = null
        var emptied = false
        // The first update after a start of this loop (a new style, the layer shown again, the
        // app back on screen) always goes to the map.
        var force = true
        while (true) {
            val style = readyMap.style?.takeIf { it.isFullyLoaded }
            val source = style?.getSourceAs<GeoJsonSource>(VEHICLE_SOURCE)
            var gliding = false
            // Further out the vehicles are small dots that move by a fraction of a dp per frame:
            // their glide is looked at less often (see VEHICLE_DOT_FRAME_MILLIS).
            var frameMillis = VEHICLE_LAYER_FRAME_MILLIS
            if (style != null && source != null) {
                // Zoomed out beyond the dots (a whole state, the country) nothing is drawn: the layers rest.
                val camera = readyMap.cameraPosition
                val visible = shown && camera.zoom >= VEHICLE_DOT_MIN_ZOOM
                // The battery saver lets the vehicles glide in coarser steps everywhere.
                if (camera.zoom < NEIGHBOURHOOD_ZOOM - TIER_FADE || BatterySaver.active) frameMillis = VEHICLE_DOT_FRAME_MILLIS
                if (visible) {
                    AllocProbe.begin(AllocProbe.VEHICLE_FRAME)
                    val pushedBefore = gate.pushedAt
                    // The list turned empty (with "Dynamic" zoomed out past its zoom, a course
                    // opened): the last vehicles pop out first; back while they go, they pop in again.
                    val now = current
                    val leaveMillis = if (animateNow && !BatterySaver.active) SystemAnimation.millis(VEHICLE_LEAVE_MILLIS) else 0L
                    val (drawn, leaveOp) = leave.step(now, before, SystemClock.uptimeMillis(), leaveMillis)
                    if (leave.cutAt < 1f) {
                        // They go on from where the leave was cut off, not from nothing (no blink).
                        val reborn = vehicleBornFor(SystemClock.uptimeMillis(), leave.cutAt, VEHICLE_APPEAR_MILLIS * SystemAnimation.now)
                        for (motion in motions.values) motion.born = reborn
                    }
                    before = now
                    if (leave.active) frameMillis = VEHICLE_LAYER_FRAME_MILLIS
                    gliding = try {
                        pushVehicles(
                            style, source, drawn, motions, badges, groups, density, camera.bearing, camera.zoom,
                            currentDirection, appearFrom[0], gate, force || leave.active, cameraMoving[0], leaveOp,
                        ) || leave.active
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        false
                    } finally {
                        AllocProbe.end(AllocProbe.VEHICLE_FRAME, current.size)
                    }
                    // rv118map: while vehicles pop in or out one by one, at the quick pace (dots too), and only then.
                    if (gate.popping) frameMillis = VEHICLE_LAYER_FRAME_MILLIS
                    // The map draws a frame for the vehicles anyway: the beat of the pulse goes with it.
                    if (pulse.wanted && gate.pushedAt != pushedBefore) {
                        style.getLayer(VEHICLE_PULSE_LAYER)?.let { beatPulse(it, pulse) }
                    }
                    force = false
                    emptied = false
                } else if (!emptied) {
                    force = true
                    leave.reset()
                    before = null
                    source.setGeoJsonSafely(FeatureCollection.fromFeatures(emptyList<Feature>()))
                    // No columns of vehicles any more: the pills take their own place again.
                    if (setPillVehicleBoxes(emptyList())) {
                        val camera = readyMap.cameraPosition
                        declutterSelectedPositions(style, camera.zoom, camera.bearing)
                    }
                    emptied = true
                }
            }
            delay(if (gliding) frameMillis else VEHICLE_LAYER_REST_MILLIS)
        }
    }
    // The beat of the live dots of trains: only while such trains are drawn close enough for badges.
    // Each frame waits for the app to draw, so the beat rests while the app is not shown.
    val pulseOn = PerfLab.livePulse && !BatterySaver.active
    LaunchedEffect(map, styleTick, shown, moving, pulseOn) {
        val readyMap = map ?: return@LaunchedEffect
        // The app is not on screen or no vehicles are shown: no beat, and no look at the map for it.
        if (!moving || !pulseOn || !shown) {
            pulse.wanted = false
            try {
                readyMap.style?.takeIf { it.isFullyLoaded }?.getLayer(VEHICLE_PULSE_LAYER)?.setProperties(PropertyFactory.iconOpacity(0f))
            } catch (e: Exception) {
                // A layer of a style that is gone needs no rest.
            }
            return@LaunchedEffect
        }
        var beating = false
        try {
            while (true) {
                // The loop ends with its map (#284): a released map is not looked at.
                if (!MapAlive.alive(readyMap)) break
                val layer = readyMap.style?.takeIf { it.isFullyLoaded }?.getLayer(VEHICLE_PULSE_LAYER)
                // Only while a live train is on the screen (#142): each beat has the map draw a whole frame.
                val wanted = layer != null && shown && vehicleBadgesShown(readyMap.cameraPosition.zoom) &&
                    liveTrainInView(readyMap, current, motions)
                pulse.wanted = wanted
                if (wanted && layer != null) {
                    // A frame drawn for the gliding vehicles took the beat along: wait for the next one.
                    val wait = pulseWait(SystemClock.uptimeMillis(), pulse.lastAt, LIVE_PULSE_FRAME_MILLIS)
                    if (wait > 0L) {
                        delay(wait)
                        continue
                    }
                    withFrameMillis { }
                    if (!MapAlive.alive(readyMap)) break
                    beatPulse(layer, pulse)
                    beating = true
                    delay(LIVE_PULSE_FRAME_MILLIS)
                } else {
                    if (beating) {
                        try {
                            layer?.setProperties(PropertyFactory.iconOpacity(0f))
                        } catch (e: Exception) {
                            // A layer of a style that is gone needs no rest.
                        }
                        beating = false
                    }
                    delay(VEHICLE_LAYER_REST_MILLIS)
                }
            }
        } finally {
            pulse.wanted = false
        }
    }
}

/**
 * The pop of the vehicles as the camera crosses VEHICLE_BADGE_ZOOM, over TIER_POP_MILLIS (rv146)
 * scaled by the animator duration scale (see VehicleTierPop.kt): the side that goes ([badges]
 * true: the dots, else the badges) is kept drawn a moment past its zoom range and shrinks and
 * fades out quickly; the side that comes fades in and grows a little past its size and
 * settles. Opacity and size of whole layers only, the data stays as it is. Ends with every
 * layer back in its zoom range at full strength and size, also when cut off.
 */
private suspend fun popVehicles(map: MapLibreMap, badges: Boolean, superseded: () -> Boolean = { false }) {
    val duration = SystemAnimation.millis(TIER_POP_MILLIS)
    val budget = PopFrameBudget()
    var completed = false
    var held = false
    try {
        if (!MapAlive.alive(map)) return
        // rv150: no placement fade while the pop runs: the side that comes is solid at once.
        MapMotion.popStarted(map.style?.takeIf { it.isFullyLoaded })
        held = true
        holdOutgoing(map, badges, held = true)
        val start = withFrameMillis { it }
        budget.frame(start)
        var share = 0f
        while (share < 1f) {
            if (!MapAlive.alive(map)) return
            setVehiclePop(map, badges, share)
            val now = withFrameMillis { it }
            budget.frame(now)
            share = vehiclePopShare(now - start, duration)
        }
        completed = true
    } finally {
        if (MapAlive.alive(map)) {
            holdOutgoing(map, badges, held = false)
            // Cut off by the pop of the next crossing, that one sets the layers; else both sides end at full strength.
            if (!superseded()) setVehiclePop(map, badges, 1f)
            // rv150: a pop that ran too slowly: the map switches at once from now on, the placement fade too.
            if (completed) MapMotion.popEnded(budget)
        }
        if (held) MapMotion.popFinished(map.takeIf { MapAlive.alive(it) }?.style?.takeIf { it.isFullyLoaded })
    }
}

// The layers of the badges with everything drawn around them, which come and go together.
private val BADGE_SIDE_LAYERS = arrayOf(VEHICLE_MINOR_LAYER, VEHICLE_MAJOR_LAYER, VEHICLE_ARROW_LAYER, VEHICLE_NOSE_LAYER, VEHICLE_CLUSTER_DOT_LAYER)

/**
 * Keeps the side that goes at a crossing of VEHICLE_BADGE_ZOOM drawn past its zoom range
 * while it pops out ([held] true), or puts it back into its range, unseen dots and badges no
 * longer drawn ([held] false).
 */
private fun holdOutgoing(map: MapLibreMap, badges: Boolean, held: Boolean) {
    try {
        val style = map.style?.takeIf { it.isFullyLoaded } ?: return
        if (badges) {
            // Zoomed in: the dots go, drawn a moment longer above their maxZoom.
            style.getLayer(VEHICLE_DOT_LAYER)?.maxZoom = if (held) MAX_MAP_ZOOM else VEHICLE_BADGE_ZOOM.toFloat()
        } else {
            // Zoomed out: the badges go, drawn a moment longer below their minZoom.
            for (id in BADGE_SIDE_LAYERS) style.getLayer(id)?.minZoom = if (held) VEHICLE_DOT_MIN_ZOOM.toFloat() else VEHICLE_BADGE_ZOOM.toFloat()
        }
    } catch (e: Exception) {
        // The style went away meanwhile: the new one has its layers in their ranges.
    }
}

// Above any zoom of the map: a layer with it as its maxZoom is drawn at every zoom.
private const val MAX_MAP_ZOOM = 24f

/** The vehicles at [share] of the pop at a crossing: the side [badges] (true: badges, false: dots) comes, the other goes. */
private fun setVehiclePop(map: MapLibreMap, badges: Boolean, share: Float) {
    try {
        val style = map.style?.takeIf { it.isFullyLoaded } ?: return
        // rv146: solid at once, never half seen: the side that comes grows in, the side that goes
        // shrinks and is gone (see TierPop.kt); at the end it is back at full strength, unseen out
        // of its zoom range.
        val inOpacity = 1f
        val inScale = tierPopInScale(share)
        val (outOpacity, outScale) = tierPopOutSide(share)
        setBadgePop(style, if (badges) inOpacity else outOpacity, if (badges) inScale else outScale)
        setDotPop(style, if (badges) outOpacity else inOpacity, if (badges) outScale else inScale)
        JankMeter.markMap(MAP_CAUSE_VEHICLES)
    } catch (e: Exception) {
        // The style went away meanwhile: the new one has its vehicles at full strength.
    }
}

/** The badges (and their noses, arrows and cluster dots) at [opacity] and [scale] of their strength and size. */
private fun setBadgePop(style: Style, opacity: Float, scale: Float) {
    val shown = appearScaled(opacity)
    for (id in arrayOf(VEHICLE_MINOR_LAYER, VEHICLE_MAJOR_LAYER)) {
        style.getLayer(id)?.setProperties(
            PropertyFactory.iconOpacity(shown),
            PropertyFactory.textOpacity(shown),
            PropertyFactory.textSize(badgeTextSize(scale)),
        )
    }
    // rv137 review: the ring of a live train goes with its badge as it pops in at the crossing
    // (rv146: its offset grows with the badge's text, see pulseOffsetExpression), and is as strong.
    style.getLayer(VEHICLE_PULSE_LAYER)?.setProperties(PropertyFactory.iconOffset(pulseOffsetExpression(scale)))
    pulseTierShare = opacity
    for (id in arrayOf(VEHICLE_ARROW_LAYER, VEHICLE_NOSE_LAYER)) style.getLayer(id)?.setProperties(PropertyFactory.iconOpacity(shown))
    style.getLayer(VEHICLE_CLUSTER_DOT_LAYER)?.setProperties(
        PropertyFactory.circleOpacity(shown),
        PropertyFactory.circleStrokeOpacity(shown),
        PropertyFactory.circleRadius(CLUSTER_DOT_RADIUS_DP * scale),
    )
}

/** The dots at [opacity] and [scale] of their strength and size. */
private fun setDotPop(style: Style, opacity: Float, scale: Float) {
    val shown = vehicleDotOpacity(opacity)
    style.getLayer(VEHICLE_DOT_LAYER)?.setProperties(
        PropertyFactory.circleOpacity(shown),
        PropertyFactory.circleStrokeOpacity(shown),
        PropertyFactory.circleRadius(vehicleDotRadius(scale)),
    )
}

// rv137 review: how strong the badges are at a crossing of VEHICLE_BADGE_ZOOM (see setBadgePop):
// the ring of the pulse beats at that share, so it comes in with its badge. Main thread only.
private var pulseTierShare = 1f

/** The beat of the live pulse, shared by its own loop and the glide of the vehicles. Main thread only. */
private class PulseBeat {
    /** True while a live train is on the screen and the pulse beats. */
    var wanted = false

    /** When it last beat (uptime ms). */
    var lastAt = 0L
}

/** One beat of the live pulse on [layer], at the app's animation clock (slower with a larger animator duration scale). */
private fun beatPulse(layer: Layer, beat: PulseBeat) {
    val phase = livePulsePhase(SystemAnimation.clockMillis())
    AllocProbe.begin(AllocProbe.LIVE_PULSE)
    try {
        layer.setProperties(
            PropertyFactory.iconHaloWidth(livePulseReach(phase)),
            PropertyFactory.iconOpacity(appearScaled(livePulseTierOpacity(livePulseOpacity(phase), pulseTierShare))),
        )
        JankMeter.markMap(MAP_CAUSE_PULSE)
    } catch (e: Exception) {
        // The style went away while waiting for the frame: the next round finds the new one.
    } finally {
        AllocProbe.end(AllocProbe.LIVE_PULSE)
    }
    beat.lastAt = SystemClock.uptimeMillis()
}

/** True when one of the live trains of [vehicles] is drawn within the screen of [map] (or just beyond its edge). */
private fun liveTrainInView(map: MapLibreMap, vehicles: List<Vehicle>, motions: HashMap<String, VehicleMotion>): Boolean {
    if (vehicles.none { it.realtime && isMajorProduct(it.product) }) return false
    // Before the map has a size nothing is known: then it beats as before.
    val box = visibleBox(map) ?: return true
    for (vehicle in vehicles) {
        if (!vehicle.realtime || !isMajorProduct(vehicle.product)) continue
        val at = motions[vehicle.tripId]?.pushed ?: continue
        if (inViewBox(at[0], at[1], box[0], box[1], box[2], box[3])) return true
    }
    return false
}

/**
 * The stops the vehicles line up beside (see VehicleGroups.kt): the signs on the map and the
 * selected stop. [version] changes with them, so the candidates of the vehicles are found anew.
 */
private object VehicleAnchors {
    var signs: List<GroupAnchor> = emptyList()
    var selected: GroupAnchor? = null
    var version = 0

    fun index(): AnchorIndex = AnchorIndex(selected?.let { chosen -> signs.filter { it.id != chosen.id } + chosen } ?: signs)
}

/** The stops the vehicles of the last refresh may stand at, found once per refresh and per change of the stops. */
private class VehicleGroups {
    private var vehicles: List<Vehicle>? = null
    private var version = -1
    private val candidates = HashMap<String, GroupAnchor>()

    /** The cluster each vehicle on its way was in during the last frame (see findClusters), so pairs hold together. */
    val clusterOf = HashMap<String, String>()

    // The rows beside the stations below CITY_ZOOM as last laid out (see FAR_ROWS_MILLIS): for
    // which vehicles, when, the stops and the layouts of their rows.
    var farVehicles: List<Vehicle>? = null
    var farRowsAt = 0L
    var farVersion = -1
    var farAnchors: HashMap<String, GroupAnchor> = HashMap()
    var farLayouts: Map<String, GroupLayout>? = null

    /** The stop each trip of [vehicles] may stand at during this refresh. */
    fun candidates(vehicles: List<Vehicle>): Map<String, GroupAnchor> {
        if (vehicles !== this.vehicles || version != VehicleAnchors.version) {
            this.vehicles = vehicles
            version = VehicleAnchors.version
            candidates.clear()
            val index = VehicleAnchors.index()
            for (vehicle in vehicles) candidateAnchor(index, vehicle.path, vehicle.product)?.let { candidates[vehicle.tripId] = it }
        }
        return candidates
    }
}

// Below CITY_ZOOM the rows of dots beside the stations are laid out anew at most this often (see pushVehicles).
private const val FAR_ROWS_MILLIS = 400L

// How softly a vehicle moves into its row beside a stop and out of it: the time constant, in ms.
private const val GROUP_EASE_MILLIS = 250.0

// The text size of the badges, in sp: text offsets are given in multiples of it.
private const val BADGE_TEXT_SP = BADGE_TEXT_SIZE_SP

// The grey of the chip "+N" for the vehicles that find no row beside a stop.
private const val GROUP_CHIP_COLOR = 0xFF5A6072.toInt()
private val GROUP_CHIP_HEX = String.format("#%06X", 0xFFFFFF and GROUP_CHIP_COLOR)

// The value of "live" of every vehicle placed by live data, made once.
private val LIVE_VALUE = JsonPrimitive(true)

// The from-time of appearShare that lets vehicles be there at once (animations off), and the
// one that keeps them unseen (the start has not reached them yet).
private const val APPEAR_AT_ONCE = Long.MIN_VALUE
private const val APPEAR_HELD = Long.MAX_VALUE

// A vehicle that appears fades in over this time.
private const val VEHICLE_APPEAR_MILLIS = 260f

/**
 * How far a vehicle [born] at that uptime has come in at [millis], 0 to 1, eased out: it fades
 * in from [born], or from [from] where that is later (see APPEAR_AT_ONCE and APPEAR_HELD).
 */
private fun appearShare(born: Long, from: Long, millis: Long): Float {
    if (from == APPEAR_AT_ONCE) return 1f
    if (from == APPEAR_HELD) return 0f
    // At the system's animator duration scale; there at once without animations.
    val scale = SystemAnimation.now
    if (scale <= 0f) return 1f
    val t = ((millis - maxOf(born, from)) / (VEHICLE_APPEAR_MILLIS * scale)).coerceIn(0f, 1f)
    return 1f - (1f - t) * (1f - t)
}

/**
 * Puts every vehicle at the place of its glide right now; true while any of them still moves.
 * The layer is only given new data where that differs enough from what [gate] says it was
 * given last (see vehiclesDue); [force] gives it anyway, [cameraMoving] spaces the updates
 * while the camera moves. [leave] below 1 is how far the vehicles are still there while they
 * all pop out (see VehicleLeave): it caps the "op" of each.
 */
private fun pushVehicles(
    style: Style,
    source: GeoJsonSource,
    vehicles: List<Vehicle>,
    motions: HashMap<String, VehicleMotion>,
    badges: BadgeImages,
    groups: VehicleGroups,
    density: Float,
    mapBearing: Double,
    zoom: Double,
    direction: DirectionStyle?,
    appearFrom: Long,
    gate: VehicleGate,
    force: Boolean,
    cameraMoving: Boolean,
    leave: Float = 1f,
): Boolean {
    val millis = SystemClock.uptimeMillis()
    var gliding = false
    val seen = HashSet<String>()
    val candidates = groups.candidates(vehicles)
    // rv118map: how long a vehicle that comes into the fetched set or leaves it pops (see
    // VehicleArrivals.kt): as at the zoom threshold; none with animations off or the battery saver on.
    val popMillis = if (SystemAnimation.now > 0f && !BatterySaver.active) SystemAnimation.millis(VEHICLE_POP_MILLIS) else 0L
    // Past the fade of the start: a vehicle new now comes by its own pop (or at once), not by that fade.
    val introOver = vehiclePopsIn(appearFrom, millis, VEHICLE_APPEAR_MILLIS * SystemAnimation.now, popMillis = 1L)
    var popping = false
    var poppingCount = 0
    // Below CITY_ZOOM the rows of dots beside the stations (across the whole city) are laid out
    // anew only every FAR_ROWS_MILLIS or with new vehicles; in between each vehicle keeps its
    // row: dots this far out move too little for a row to change at the pace of the pushes.
    val farRows = zoom < CITY_ZOOM
    val keepRows = farRows && groups.farLayouts != null && vehicles === groups.farVehicles &&
        groups.farVersion == VehicleAnchors.version && millis - groups.farRowsAt < FAR_ROWS_MILLIS
    // First where each vehicle is, and which of them stand at a stop now.
    val placed = ArrayList<Pair<Vehicle, VehicleMotion>>(vehicles.size)
    val members = HashMap<String, MutableList<GroupMember>>()
    val anchors = if (keepRows) groups.farAnchors else HashMap()
    for (vehicle in vehicles) {
        if (vehicle.path.isEmpty() || !seen.add(vehicle.tripId)) continue
        val motion = motions.getOrPut(vehicle.tripId) {
            VehicleMotion(vehicle.path, millis).also { fresh ->
                // rv118map: new to the fetched set (a part of the map panned into): it pops in.
                if (introOver) {
                    fresh.born = 0L
                    if (popMillis > 0L) fresh.arrivedAt = millis
                }
            }
        }
        // Back while it popped out: it pops in again from where it was.
        if (motion.leftAt >= 0L) {
            motion.arrivedAt = if (popMillis > 0L) vehicleReturnStart(millis, motion.leftAt, popMillis) else -1L
            motion.leftAt = -1L
        }
        // Each update restarts the glide from the fresh position over the next half minute.
        if (motion.path !== vehicle.path) {
            motion.path = vehicle.path
            motion.since = millis
        }
        // Its badge text and colours once per refresh, not per frame (see VehicleLook).
        if (motion.vehicle !== vehicle) {
            motion.vehicle = vehicle
            motion.look = vehicleLook(vehicle, motion.look)
        }
        val look = motion.look ?: continue
        val progress = (millis - motion.since).toFloat() / VEHICLE_GLIDE_MILLIS
        if (progress < 1f + VEHICLE_SETTLE_SHARE) gliding = true
        placeOnPath(vehicle.path, progress, motion.spot)
        motion.glide.follow(motion.spot, millis)
        if (groundDirectionInto(vehicle.path, progress, motion.ground, motion.scratch)) {
            motion.way[0] = motion.ground[0]
            motion.way[1] = motion.ground[1]
            if (progress < 1f) motion.way[2] = millis.toDouble()
        }
        // Rows beside a stop wherever the stop signs are drawn: as badges close up, as dots in
        // the same rows further out, so a vehicle at a station stays right of its sign.
        // Further out still, as far as dots are drawn, in rows that shrink toward the station (see dotRowScale).
        val anchor = when {
            zoom < VEHICLE_DOT_MIN_ZOOM -> null
            keepRows -> motion.anchorId?.let { anchors[it] }
            else -> candidates[vehicle.tripId]?.takeIf { isAt(it, motion.spot[0], motion.spot[1]) }
        }
        if (anchor != null && !keepRows) {
            anchors[anchor.id] = anchor
            // Laid out by the text the badge is drawn with, so a long one stays in its row.
            members.getOrPut(anchor.id) { ArrayList(4) }.add(GroupMember(vehicle.tripId, look.rank, look.label, vehicle.direction))
        }
        motion.anchorId = anchor?.id
        placed.add(vehicle to motion)
    }
    // Then the vehicles on their way whose badges would overlap: they line up beside a dot at
    // their middle, as at a stop (see VehicleClusters.kt).
    // Only where clusters are made at all (see findClusters): further out the list would be made for nothing.
    val clusters = if (zoom < CLUSTER_MIN_ZOOM) {
        emptyList()
    } else {
        val free = ArrayList<FreeVehicle>()
        for ((vehicle, motion) in placed) {
            if (motion.anchorId == null) free.add(FreeVehicle(vehicle.tripId, motion.spot[0], motion.spot[1], motion.look?.label ?: ""))
        }
        findClusters(free, zoom, groups.clusterOf)
    }
    groups.clusterOf.clear()
    if (clusters.isNotEmpty()) {
        val byTrip = HashMap<String, Pair<Vehicle, VehicleMotion>>(placed.size * 2)
        for (entry in placed) byTrip[entry.first.tripId] = entry
        for (cluster in clusters) {
            anchors[cluster.id] = GroupAnchor(cluster.id, cluster.latitude, cluster.longitude, CLUSTER_DOT_RADIUS_DP)
            val group = ArrayList<GroupMember>(cluster.keys.size)
            for (key in cluster.keys) {
                val (vehicle, motion) = byTrip[key] ?: continue
                motion.anchorId = cluster.id
                groups.clusterOf[key] = cluster.id
                val look = motion.look ?: continue
                group.add(GroupMember(key, look.rank, look.label, vehicle.direction))
            }
            members[cluster.id] = group
        }
    }
    val layouts = groups.farLayouts.takeIf { keepRows } ?: members.mapValues { (id, group) ->
        val anchor = anchors.getValue(id)
        // Below the green name from STOP_NAME_ZOOM on, where it stands instead of the "H".
        val below = if (zoom >= STOP_NAME_ZOOM) anchor.nameHalfHeightDp else 0f
        // Below the sign of disruptions on the sign's corner, where it has one.
        layoutGroup(anchor.halfWidthDp, group, below, topDp = NoticeSignSpots.columnTops[id])
    }
    if (farRows && !keepRows) {
        groups.farVehicles = vehicles
        groups.farRowsAt = millis
        groups.farVersion = VehicleAnchors.version
        groups.farAnchors = anchors
        groups.farLayouts = layouts
    } else if (!farRows) {
        groups.farLayouts = null
    }
    // The columns take their room: the pills of the marked stop move aside or show as their pin
    // (see groupColumnBox). Only where the badges are drawn.
    val columns = ArrayList<SignBox>(layouts.size)
    if (zoom >= CLUSTER_MIN_ZOOM) {
        for ((id, layout) in layouts) groupColumnBox(anchors.getValue(id), layout, members.getValue(id))?.let { columns.add(it) }
    }
    if (setPillVehicleBoxes(columns)) declutterSelectedPositions(style, zoom, mapBearing)

    // Where each vehicle is drawn now, and whether anything changed enough to be seen: only
    // then the layer is given new data, which has the map lay out and draw all vehicles again.
    // Where the dots are drawn (below VEHICLE_BADGE_ZOOM): those in a row beside a stop stand
    // where their badges would, moved by their point, so they move with the zoom.
    val dotTier = !vehicleBadgesShown(zoom)
    var changed = vehicles !== gate.vehicles || direction != gate.direction || layouts != gate.layouts ||
        bearingApart(mapBearing, gate.bearing) >= VEHICLE_MIN_TURN_DEGREES || dotTier != gate.dotTier
    // rv118map: rows of dots sit on their line where no signs are drawn (see dotRowOnLineScale);
    // the marked stop's keep their shrinking row (dotRowScale): the larger drift counts.
    var moved = maxOf(
        dotRowDriftDp(gate.dotReachDp, gate.zoom, zoom, CITY_ZOOM),
        dotRowOnLineDriftDp(gate.dotReachDp, gate.zoom, zoom, CITY_ZOOM, DOT_ROW_SWITCH),
    )
    for ((vehicle, motion) in placed) {
        val anchor = motion.anchorId?.let { anchors[it] }
        val layout = motion.anchorId?.let { layouts[it] }
        // In a row beside its stop, or on its own way; hidden behind the chip "+N".
        if (anchor != null && layout != null && vehicle.tripId in layout.hidden) {
            motion.settle(anchor, layout.chip ?: GroupSlot(0f, 0f), millis, jump = true)
            // Where dots are drawn, its dot stands at the chip (see pushVehicles' features).
            motion.at[0] = motion.anchor[0]
            motion.at[1] = motion.anchor[1]
            motion.share = minOf(appearShare(motion.born, appearFrom, millis), leave)
            if (!motion.hidden) changed = true
            motion.hidden = true
            continue
        }
        if (motion.hidden) changed = true
        motion.hidden = false
        val slot = layout?.slots?.get(vehicle.tripId)
        if (anchor != null && slot != null) {
            if (motion.settle(anchor, slot, millis)) {
                gliding = true
                changed = true
            }
        } else if (motion.release(millis)) {
            gliding = true
            changed = true
        }
        motion.at[0] = motion.spot[0] + (motion.anchor[0] - motion.spot[0]) * motion.snap
        motion.at[1] = motion.spot[1] + (motion.anchor[1] - motion.spot[1]) * motion.snap
        // A vehicle that just appeared fades in (see appearFadeIn); it glides meanwhile, so
        // the frames keep coming.
        motion.share = minOf(appearShare(motion.born, appearFrom, millis), leave)
        // rv118map: new to the fetched set, it pops in (not while all of them pop out).
        val arrival = if (leave >= 1f) vehicleArrivalLook(motion.arrivedAt, millis, popMillis, leaving = false) else null
        if (arrival == null) {
            // Its pop just ended: its plain look still has to reach the map (review: else the
            // last step of the pop, half faded where the camera spaced the pushes, stayed).
            if (motion.arrivedAt >= 0L || motion.popScale != 1f) gate.popSettle = true
            motion.arrivedAt = -1L
            motion.popScale = 1f
        } else {
            motion.share = minOf(motion.share, arrival.first)
            motion.popScale = arrival.second
            popping = true
            poppingCount++
            gliding = true
            changed = true
        }
        if (motion.share < 1f) {
            gliding = true
            changed = true
        }
        val known = !motion.way[0].isNaN() && millis - motion.way[2] < VEHICLE_HEADING_KEEP_MILLIS
        // In a row beside a stop the vehicle stands: no nose, which would point off its badge.
        if (known && direction != null && motion.snap < 0.05) {
            motion.turn(millis)
            // Compass bearing, clockwise from north, as the map turns icons. Halfway through
            // a turn back the eased heading can be nearly nothing: then the way itself counts.
            val eased = abs(motion.heading[0]) + abs(motion.heading[1]) > 1e-3
            val north = if (eased) motion.heading[0] else motion.way[0]
            val east = if (eased) motion.heading[1] else motion.way[1]
            motion.nose = Math.toDegrees(atan2(east, north))
        } else {
            // Standing or unknown: nothing is drawn, and the next heading starts fresh.
            motion.heading[0] = Double.NaN
            motion.nose = Double.NaN
        }
        if (motion.nose.isNaN() != motion.pushedNose.isNaN() ||
            (!motion.nose.isNaN() && bearingApart(motion.nose, motion.pushedNose) >= VEHICLE_MIN_TURN_DEGREES)
        ) {
            changed = true
        }
        if (motion.pushed[0].isNaN()) {
            changed = true
        } else {
            moved = maxOf(moved, distanceDp(motion.pushed[0], motion.pushed[1], motion.at[0], motion.at[1], zoom))
        }
    }
    // The chips and dots of groups come in with the first vehicles, not before them.
    val introShare = minOf(appearShare(0L, appearFrom, millis), leave)
    if (introShare < 1f || leave < 1f) {
        gliding = true
        changed = true
    }
    // The dots in the middle of clusters move with their vehicles.
    if (clusters.size != gate.clusters.size) changed = true
    for (cluster in clusters) {
        val before = gate.clusters[cluster.id]
        if (before == null || before.keys != cluster.keys) {
            changed = true
        } else {
            moved = maxOf(moved, distanceDp(before.latitude, before.longitude, cluster.latitude, cluster.longitude, zoom))
        }
    }
    // rv118map: vehicles that left the fetched set (while others stay) pop out where they were
    // last drawn, then go; with no pop they go at once, as before.
    val leavers = ArrayList<VehicleMotion>()
    // Not on the first push after the layer starts again (force): the map showed none of them.
    val popOut = vehiclesPopOut(placed.size, leave, popMillis, restarted = force)
    val all = motions.entries.iterator()
    while (all.hasNext()) {
        val entry = all.next()
        if (entry.key in seen) continue
        val motion = entry.value
        if (!popOut || motion.vehicle == null || motion.look == null || motion.hidden || motion.pushed[0].isNaN()) {
            // One that was popping out goes now: the map has to be told (review).
            if (motion.leftAt >= 0L) gate.popSettle = true
            all.remove()
            continue
        }
        if (motion.leftAt < 0L) motion.leftAt = millis
        val going = vehicleArrivalLook(motion.leftAt, millis, popMillis, leaving = true)
        if (going == null) {
            // Its pop out is over: the map is given the vehicles without it (review).
            gate.popSettle = true
            all.remove()
            continue
        }
        motion.arrivedAt = -1L
        motion.share = going.first
        motion.popScale = going.second
        leavers.add(motion)
    }
    if (leavers.isNotEmpty()) {
        popping = true
        gliding = true
        changed = true
    }
    // rv118map review: the quick pace only for a handful of pops, not for hundreds at once.
    gate.popping = popping && vehiclePopsQuick(poppingCount + leavers.size)
    // A pop that ended is pushed even where the moving camera holds this round back: kept until pushed.
    if (gate.popSettle) {
        gliding = true
        changed = true
    }
    // While the camera moves, dots in rows follow the zoom: looked at at the quick pace.
    if (cameraMoving && gate.dotReachDp > 0f) gliding = true
    val usesGate = PerfLab.vehicleGate
    val movingEvery = if (MapQuiet.fresh(millis)) VEHICLE_FRESH_CAMERA_MILLIS else VEHICLE_MOVING_CAMERA_MILLIS
    if (usesGate && !vehiclesDue(force, changed, moved, cameraMoving, millis - gate.pushedAt, movingEvery)) {
        // Held back only by the moving camera: looked at again at the quick pace.
        return gliding || changed || moved >= VEHICLE_MIN_STEP_DP
    }

    AllocProbe.begin(AllocProbe.VEHICLE_PUSH)
    val features = ArrayList<Feature>(placed.size + layouts.size)
    // What each feature is made from, compared with what its last one was made from (see FeatureInputs).
    val featureValues = DoubleArray(FeatureInputs.SLOTS)
    val featureRefs = arrayOfNulls<Any>(FeatureInputs.OBJECT_SLOTS)
    var dotReach = 0f
    // Far out the rows of dots of the marked stop shrink toward it (see dotRowScale); the other
    // stations' rows come in with their signs and sit on the line without them (rv118map, see dotRowOnLineScale).
    val markedRowScale = dotRowScale(zoom, CITY_ZOOM)
    val onLineRowScale = dotRowOnLineScale(zoom, CITY_ZOOM, DOT_ROW_SWITCH)
    val markedId = VehicleAnchors.selected?.id
    // The vehicles that pop out are drawn after the others, where they were.
    val drawn = if (leavers.isEmpty()) placed else placed + leavers.mapNotNull { motion -> motion.vehicle?.let { it to motion } }
    for ((vehicle, motion) in drawn) {
        val rowScale = if (markedId != null && motion.anchorId == markedId) markedRowScale else onLineRowScale
        motion.pushed[0] = motion.at[0]
        motion.pushed[1] = motion.at[1]
        motion.pushedNose = motion.nose
        val look = motion.look ?: continue
        // In a row beside a stop where dots are drawn: its dot as a feature of its own, right of
        // the sign where its badge stands (or its chip "+N", for one hidden behind it).
        val inRow = dotTier && (motion.offset[0] != 0f || motion.offset[1] != 0f)
        if (inRow) {
            offsetByDp(motion.at[0], motion.at[1], motion.offset[0] * rowScale, motion.offset[1] * rowScale, zoom, mapBearing, motion.dotAt)
            featureValues.fill(Double.NaN)
            featureValues[0] = motion.dotAt[0]
            featureValues[1] = motion.dotAt[1]
            featureValues[2] = if (motion.share < 1f) motion.share.toDouble() else 1.0
            featureRefs.fill(null)
            featureRefs[0] = look
            // While it pops its size changes each frame: a fresh box, so the feature is made anew (rv118map).
            featureRefs[1] = if (motion.popScale != 1f) motion.popScale as Any else null
            val known = motion.dotFeature.takeIf { it.same(featureValues, featureRefs) }?.feature as? Feature
            if (known != null) {
                features.add(known)
            } else {
                val dot = JsonObject()
                dot.add("trip", look.tripValue)
                dot.add("color", look.colorValue)
                dot.add("major", look.majorValue)
                dot.add("rank", look.rankValue)
                dot.add("dot", LIVE_VALUE)
                if (motion.share < 1f) dot.addProperty("op", motion.share)
                if (motion.popScale != 1f) dot.addProperty("pz", motion.popScale)
                val made = Feature.fromGeometry(Point.fromLngLat(motion.dotAt[1], motion.dotAt[0]), dot)
                motion.dotFeature.keep(made, featureValues, featureRefs)
                features.add(made)
            }
            dotReach = maxOf(dotReach, abs(motion.offset[0]) + abs(motion.offset[1]))
        }
        if (motion.hidden) continue
        val badgeValue = look.badge(style) { badges.ensure(style, look.argb, look.hex, vehicle.realtime, density) }
        val noseShown = direction != null && !motion.nose.isNaN()
        featureValues[0] = motion.at[0]
        featureValues[1] = motion.at[1]
        featureValues[2] = if (noseShown) motion.nose else Double.NaN
        featureValues[3] = if (noseShown) mapBearing else Double.NaN
        featureValues[4] = if (motion.share < 1f) motion.share.toDouble() else 1.0
        featureValues[5] = motion.offset[0].toDouble()
        featureValues[6] = motion.offset[1].toDouble()
        featureValues[7] = (if (vehicle.realtime) 1.0 else 0.0) + (if (inRow) 2.0 else 0.0)
        featureRefs[0] = look
        featureRefs[1] = badgeValue
        featureRefs[2] = direction
        // While it pops its size changes each frame: a fresh box, so the feature is made anew (rv118map).
        featureRefs[3] = if (motion.popScale != 1f) motion.popScale as Any else null
        val knownBadge = motion.badgeFeature.takeIf { it.same(featureValues, featureRefs) }?.feature as? Feature
        if (knownBadge != null) {
            features.add(knownBadge)
            continue
        }
        // The values made once per vehicle are shared by its features (they are only read,
        // also by the map's converter, which reads them after this returns).
        val properties = JsonObject()
        properties.add("trip", look.tripValue)
        properties.add("label", look.labelValue)
        properties.add("color", look.colorValue)
        properties.add("ink", look.inkValue)
        properties.add("major", look.majorValue)
        properties.add("rank", look.rankValue)
        // Placed by live data: the badge with the live dot, whatever the vehicle. Placed by the
        // timetable: the badge without.
        if (vehicle.realtime) properties.add("live", LIVE_VALUE)
        // Its dot is the feature of its own above: this one is left to the badges.
        if (inRow) properties.add("anch", LIVE_VALUE)
        if (motion.share < 1f) properties.addProperty("op", motion.share)
        if (motion.popScale != 1f) properties.addProperty("pz", motion.popScale)
        properties.add("badge", badgeValue)
        properties.add("toff", look.textOffset(motion.offset[0], motion.offset[1], BADGE_TEXT_SP))
        if (vehicle.realtime) properties.add("poff", look.pulseOffset(motion.offset[0], motion.offset[1]))
        val feature = Feature.fromGeometry(Point.fromLngLat(motion.at[1], motion.at[0]), properties)
        if (direction != null && !motion.nose.isNaN()) direction.drawing.annotate(feature, look.label, motion.nose, mapBearing)
        motion.badgeFeature.keep(feature, featureValues, featureRefs)
        features.add(feature)
    }
    // The chips "+N" of stops with more vehicles than rows, in grey; drawn always where a
    // train is among them, as its badges are.
    // Further out, where badges are not drawn, there are no chips either.
    for ((id, layout) in layouts) {
        if (zoom < CLUSTER_MIN_ZOOM) break
        val chip = layout.chip ?: continue
        val label = layout.chipLabel ?: continue
        val anchor = anchors.getValue(id)
        val group = members.getValue(id)
        val feature = Feature.fromGeometry(Point.fromLngLat(anchor.longitude, anchor.latitude))
        feature.addStringProperty("label", label)
        feature.addBooleanProperty("chip", true)
        if (introShare < 1f) feature.addNumberProperty("op", introShare)
        val hex = GROUP_CHIP_HEX
        feature.addStringProperty("color", hex)
        feature.addStringProperty("ink", "#FFFFFF")
        val rank = group.minOf { it.rank }
        feature.addBooleanProperty("major", rank <= 1)
        feature.addNumberProperty("rank", rank)
        feature.addStringProperty("badge", badges.ensure(style, GROUP_CHIP_COLOR, hex, false, density))
        addOffsets(feature, chip.dx, chip.dy)
        features.add(feature)
    }
    // The dot at the middle of each cluster of vehicles on their way.
    for (cluster in clusters) {
        val feature = Feature.fromGeometry(Point.fromLngLat(cluster.longitude, cluster.latitude))
        feature.addBooleanProperty("cdot", true)
        if (introShare < 1f) feature.addNumberProperty("op", introShare)
        features.add(feature)
    }
    source.setGeoJsonSafely(FeatureCollection.fromFeatures(features))
    JankMeter.markMap(MAP_CAUSE_VEHICLES)
    AllocProbe.end(AllocProbe.VEHICLE_PUSH, features.size)
    gate.vehicles = vehicles
    gate.direction = direction
    gate.layouts = layouts
    gate.bearing = mapBearing
    gate.clusters = clusters.associateBy { it.id }
    gate.pushedAt = millis
    gate.popSettle = false
    gate.dotTier = dotTier
    gate.dotReachDp = dotReach
    gate.zoom = zoom
    return gliding
}

/**
 * What the vehicle layer was last given (see pushVehicles): an update follows only where the
 * vehicles changed enough since then to be seen.
 */
private class VehicleGate {
    var vehicles: List<Vehicle>? = null
    var direction: DirectionStyle? = null
    var layouts: Map<String, GroupLayout> = emptyMap()
    var bearing = Double.NaN
    var clusters: Map<String, VehicleCluster> = emptyMap()
    var pushedAt = 0L

    // Whether dots were drawn, how far the furthest dot in a row stood from its point (in dp,
    // as |dx| + |dy|), and the zoom they were placed for: a dot moved by its point drifts with the zoom.
    var dotTier = false
    var dotReachDp = 0f
    var zoom = Double.NaN

    // rv118map: whether vehicles pop in or out one by one now: the layer is fed at the quick pace meanwhile.
    var popping = false

    // rv118map review: a pop ended since the last push: the next one goes to the map even if nothing else changed.
    var popSettle = false
}

/**
 * Moves the badge of [feature] by ([dx], [dy]) dp from its point: the text, which the badge is
 * fitted around (a chip has no live dot, so no pulse to move).
 */
private fun addOffsets(feature: Feature, dx: Float, dy: Float) {
    feature.addProperty("toff", JsonArray().apply {
        add(dx / BADGE_TEXT_SP)
        add(dy / BADGE_TEXT_SP)
    })
}

/**
 * How far, in dp, the edge of the badge with [label] lies from its middle in the direction
 * [screenBearing] (degrees clockwise from up on the screen): the badge is a box about as wide
 * as its text and stays upright, while the nose turns with the heading.
 */
private fun noseReach(label: String, screenBearing: Double): Int =
    badgeEdge(label, screenBearing).roundToInt().coerceIn(NOSE_REACH_MIN, NOSE_REACH_MAX)

/**
 * How far, in dp, the edge of the upright badge with [label] lies from its middle in the
 * direction [screenBearing] (degrees clockwise from up on the screen), kept within the sizes
 * a badge can have.
 */
private fun badgeEdge(label: String, screenBearing: Double): Double {
    val halfWidth = (label.length * BADGE_CHAR_DP + BADGE_SIDE_DP) / 2.0
    val halfHeight = BADGE_HEIGHT_DP / 2.0
    val angle = Math.toRadians(screenBearing)
    val across = abs(sin(angle))
    val along = abs(cos(angle))
    val reach = minOf(if (across > 1e-6) halfWidth / across else Double.MAX_VALUE, if (along > 1e-6) halfHeight / along else Double.MAX_VALUE)
    return reach.coerceIn(NOSE_REACH_MIN.toDouble(), NOSE_REACH_MAX.toDouble())
}

// The size of a badge as the map draws it: see BADGE_CHAR_DP and its neighbours (LiveDot.kt).

/** The order in which badges are placed: trains first, then trams, then buses. */
internal fun vehicleRank(product: String): Int = when (product) {
    "subway", "suburban" -> 0
    "regional", "express" -> 1
    "tram" -> 2
    "bus" -> 3
    else -> 4
}

internal fun hexColor(color: Color): String = String.format("#%06X", 0xFFFFFF and color.toArgb())

/** The colours of the stop signs that follow the look of the app, as ARGB: the ground of the sign and the dots of places and addresses. */
data class StopSignColors(val ground: Int, val poi: Int, val address: Int)

// Sizes of a stop sign, in dp: the symbols, the gap between them, the padding of the sign, its
// corner and its shadow.
private const val SIGN_SYMBOL_DP = 22f
private const val SIGN_GAP_DP = 3f
private const val SIGN_PADDING_DP = 5f
private const val SIGN_CORNER_DP = 16f
private const val SIGN_SHADOW_DP = 3f
// The ring of the selected stop: the white gap between sign and ring, and the ring.
private const val SIGN_RING_GAP_DP = 2f
private const val SIGN_RING_DP = 2.5f

// The signs of stops: S, U, R and F for rail in this order, H for bus and tram stops.
private const val RAIL_LETTERS = "SURF"
private const val POI_SIGN = "poi"
private const val ADDRESS_SIGN = "adr"
private const val BUS_SIGN = "H"

/** Every sign a stop can have: each combination of the rail letters, the H, and the dots. */
private val ALL_SIGNS: List<String> = buildList {
    add(BUS_SIGN)
    add(POI_SIGN)
    add(ADDRESS_SIGN)
    for (mask in 1 until (1 shl RAIL_LETTERS.length)) {
        add(RAIL_LETTERS.filterIndexed { index, _ -> (mask and (1 shl index)) != 0 })
    }
}

/**
 * Draws the stop signs again in [colors] (after a change of the look of the app); a style
 * without the sign images gets them. Call on the main thread.
 */
fun setStopSignColors(style: Style, density: Float, colors: StopSignColors) {
    ALL_SIGNS.forEach { sign ->
        style.addImage(STOP_IMAGE + sign, stopSignBitmap(sign, density, colors))
        style.addImage(SELECTED_STOP_IMAGE + sign, stopSignBitmap(sign, density, colors, ring = true))
    }
}

/** The key of the sign of [stop]: its rail letters, H, or a dot for a place or an address. */
private fun signOf(stop: Stop): String = when (stop.kind) {
    PlaceKind.Poi -> POI_SIGN
    PlaceKind.Address -> ADDRESS_SIGN
    PlaceKind.Stop -> buildString {
        if ("suburban" in stop.products) append('S')
        if ("subway" in stop.products) append('U')
        if ("regional" in stop.products) append('R')
        if ("express" in stop.products) append('F')
    }.ifEmpty { BUS_SIGN }
}

/** The order in which stops are placed, lowest first: long-distance and regional stations, then S and U, then the rest. */
private fun stopRank(stop: Stop): Int {
    val products = stop.products
    var weight = 0
    if ("express" in products) weight += 8
    if ("regional" in products) weight += 4
    if ("suburban" in products) weight += 3
    if ("subway" in products) weight += 3
    return -(weight * 10 + products.size.coerceAtMost(9))
}

/** The setting "Haltestellen als Namen (grün)" while the app runs; stored in [AppPrefs.stopNames]. */
object StopNameSetting {
    var named by mutableStateOf(false)
        private set
    private var loaded = false

    /** Reads the stored setting once per process. */
    fun load(context: Context) {
        if (loaded) return
        loaded = true
        named = AppPrefs(context).stopNames
    }

    fun update(context: Context, value: Boolean) {
        named = value
        AppPrefs(context).stopNames = value
    }
}

/**
 * Puts [stops] as signs into the stop layer of [style]; stops without a position are left
 * out. The caller picks the stops by the zoom tier and leaves out the marked one, which is
 * drawn apart. With [named], bus and tram stops ("H") carry their name and go to the layers
 * that show it close up (see stopNameLayer). Call on the main thread.
 */
fun setStopSigns(style: Style, stops: List<Stop>, named: Boolean = false) {
    val source = style.getSourceAs<GeoJsonSource>(STOP_SOURCE) ?: return
    AllocProbe.begin(AllocProbe.STOP_SIGNS)
    try {
        putStopSigns(source, stops, named)
    } finally {
        AllocProbe.end(AllocProbe.STOP_SIGNS, stops.size)
    }
}

/** The work of setStopSigns, into its [source]. */
private fun putStopSigns(source: GeoJsonSource, stops: List<Stop>, named: Boolean) {
    val features = ArrayList<Feature>(stops.size)
    val anchors = ArrayList<GroupAnchor>()
    val spots = ArrayList<NoticeSignSpot>(stops.size)
    for (stop in stops) {
        val latitude: Double = stop.latitude ?: continue
        val longitude: Double = stop.longitude ?: continue
        val feature = Feature.fromGeometry(Point.fromLngLat(longitude, latitude))
        feature.addStringProperty("stop", stop.id)
        val sign = signOf(stop)
        // Where a sign of disruptions sits on it (see MapNoticeLayer): its size, and that of its name close up.
        val shownByName = named && sign == BUS_SIGN
        val title = stop.name.shortStopName()
        spots.add(
            NoticeSignSpot(
                id = stop.id,
                name = stop.name,
                latitude = latitude,
                longitude = longitude,
                halfWidthDp = signHalfWidthDp(sign.length),
                halfHeightDp = SIGN_HALF_HEIGHT_DP,
                nameHalfWidthDp = if (shownByName) stopNameHalfWidthDp(title) else 0f,
                nameHalfHeightDp = if (shownByName) stopNameHalfHeightDp(title) else 0f,
            ),
        )
        // Vehicles at a stop line up beside its sign (see VehicleGroups.kt).
        if (stop.kind == PlaceKind.Stop) {
            // A stop shown by its green name close up keeps its vehicles below the name.
            val nameHalf = if (named && sign == BUS_SIGN) stopNameHalfHeightDp(stop.name.shortStopName()) else 0f
            anchors.add(GroupAnchor(stop.id, latitude, longitude, signHalfWidthDp(sign.length), anchorProducts(stop.products), nameHalf))
        }
        feature.addStringProperty("sign", STOP_IMAGE + sign)
        feature.addNumberProperty("rank", stopRank(stop))
        if (named && sign == BUS_SIGN) {
            feature.addBooleanProperty("named", true)
            feature.addStringProperty("name", stop.name.shortStopName())
        }
        features.add(feature)
    }
    source.setGeoJsonSafely(FeatureCollection.fromFeatures(features))
    NoticeSignSpots.signs = spots
    // The station signs win over the marked stop's pills, which keep clear of them.
    setPillSignBoxes(
        stops.mapNotNull { stop ->
            val latitude = stop.latitude ?: return@mapNotNull null
            val longitude = stop.longitude ?: return@mapNotNull null
            if (stop.kind != PlaceKind.Stop) return@mapNotNull null
            val sign = signOf(stop)
            if (sign == BUS_SIGN) return@mapNotNull null
            SignBox(latitude, longitude, signHalfWidthDp(sign.length), SIGN_HALF_HEIGHT_DP)
        },
    )
    if (anchors != VehicleAnchors.signs) {
        VehicleAnchors.signs = anchors
        VehicleAnchors.version++
    }
}

/**
 * Lets the stop signs of [style] show at [share] (0 to 1) of their strength, for their fade
 * at the start (see StopSignsIntro). Call on the main thread.
 */
fun setStopSignsShare(style: Style, share: Float) {
    style.getLayer(STOP_LAYER)?.setProperties(PropertyFactory.iconOpacity(stopSignOpacity(share)))
    style.getLayer(STOP_NAMED_SIGN_LAYER)?.setProperties(PropertyFactory.iconOpacity(namedSignOpacity(share)))
    style.getLayer(STOP_NAME_LAYER)?.setProperties(PropertyFactory.textOpacity(stopNameOpacity(share)))
}

/**
 * The layer of the stop signs: they give way to each other, bigger stations placed first. A
 * bus or tram stop keeps its "H" at every zoom; a tap on it opens the stop with its lines.
 */
private fun stopLayer(): SymbolLayer =
    SymbolLayer(STOP_LAYER, STOP_SOURCE).apply {
        minZoom = CITY_ZOOM.toFloat()
        // Stops shown by name are drawn by namedSignLayer and stopNameLayer.
        setFilter(Expression.not(Expression.has("named")))
        setProperties(
            PropertyFactory.iconOpacity(stopSignOpacity()),
            PropertyFactory.iconImage(Expression.get("sign")),
            PropertyFactory.iconAnchor(Property.ICON_ANCHOR_CENTER),
            PropertyFactory.iconAllowOverlap(false),
            PropertyFactory.iconIgnorePlacement(false),
            PropertyFactory.iconPadding(1f),
            PropertyFactory.symbolSortKey(Expression.get("rank")),
        )
    }

/** The "H" of the bus and tram stops shown by name, until [STOP_NAME_ZOOM]; as the stop layer otherwise. */
private fun namedSignLayer(): SymbolLayer =
    SymbolLayer(STOP_NAMED_SIGN_LAYER, STOP_SOURCE).apply {
        minZoom = CITY_ZOOM.toFloat()
        maxZoom = STOP_NAME_ZOOM.toFloat()
        setFilter(Expression.has("named"))
        setProperties(
            PropertyFactory.iconOpacity(namedSignOpacity()),
            PropertyFactory.iconImage(Expression.get("sign")),
            PropertyFactory.iconAnchor(Property.ICON_ANCHOR_CENTER),
            PropertyFactory.iconAllowOverlap(false),
            PropertyFactory.iconIgnorePlacement(false),
            PropertyFactory.iconPadding(1f),
            PropertyFactory.symbolSortKey(Expression.get("rank")),
        )
    }

/**
 * From [STOP_NAME_ZOOM] on, the bus and tram stops shown by name: their name in the green of
 * the selected stop's name, white haloed, centred on the stop; names give way to each other.
 */
private fun stopNameLayer(font: Array<String>): SymbolLayer =
    SymbolLayer(STOP_NAME_LAYER, STOP_SOURCE).apply {
        minZoom = STOP_NAME_ZOOM.toFloat()
        setFilter(Expression.has("named"))
        setProperties(
            PropertyFactory.textField(Expression.get("name")),
            PropertyFactory.textFont(font),
            PropertyFactory.textOpacity(stopNameOpacity()),
            PropertyFactory.textSize(STOP_NAME_TEXT_SP),
            PropertyFactory.textColor(STOP_NAME_GREEN),
            PropertyFactory.textHaloColor(android.graphics.Color.WHITE),
            PropertyFactory.textHaloWidth(1.8f),
            PropertyFactory.textAnchor(Property.TEXT_ANCHOR_CENTER),
            PropertyFactory.textMaxWidth(8f),
            PropertyFactory.textAllowOverlap(false),
            PropertyFactory.textIgnorePlacement(false),
            PropertyFactory.textPadding(2f),
            PropertyFactory.symbolSortKey(Expression.get("rank")),
        )
    }

// The text size of the names of bus and tram stops close up, in sp.
private const val STOP_NAME_TEXT_SP = 12f

/**
 * Puts [stop] as the selected stop into its layer of [style]: its sign with the ring and its
 * name; null clears it. The other stops leave it out (see setStopSigns). Call on the main thread.
 */
fun setSelectedStop(style: Style, stop: Stop?) {
    val source = style.getSourceAs<GeoJsonSource>(SELECTED_STOP_SOURCE) ?: return
    val latitude = stop?.latitude
    val longitude = stop?.longitude
    if (stop == null || latitude == null || longitude == null) {
        source.setGeoJsonSafely(FeatureCollection.fromFeatures(emptyList<Feature>()))
        setPillMarkedSign(emptyList())
        NoticeSignSpots.marked = null
        if (VehicleAnchors.selected != null) {
            VehicleAnchors.selected = null
            VehicleAnchors.version++
        }
        return
    }
    val feature = Feature.fromGeometry(Point.fromLngLat(longitude, latitude))
    feature.addStringProperty("stop", stop.id)
    val sign = signOf(stop)
    feature.addStringProperty("sign", SELECTED_STOP_IMAGE + sign)
    val anchor = if (stop.kind == PlaceKind.Stop) {
        GroupAnchor(stop.id, latitude, longitude, signHalfWidthDp(sign.length, ring = true), anchorProducts(stop.products))
    } else {
        null
    }
    if (anchor != VehicleAnchors.selected) {
        VehicleAnchors.selected = anchor
        VehicleAnchors.version++
    }
    // rv161: a searched place other than a stop by its name alone, short (see mapPlaceLabel).
    val shownName = if (stop.kind == PlaceKind.Stop) stop.name.shortStopName() else mapPlaceLabel(stop.name.shortStopName())
    feature.addStringProperty("name", shownName)
    source.setGeoJsonSafely(FeatureCollection.fromFeatures(listOf(feature)))
    // Its sign with the ring, for a sign of disruptions on its corner (see MapNoticeLayer).
    NoticeSignSpots.marked = NoticeSignSpot(
        id = stop.id,
        name = stop.name,
        latitude = latitude,
        longitude = longitude,
        halfWidthDp = signHalfWidthDp(sign.length, ring = true),
        halfHeightDp = SIGN_HALF_HEIGHT_DP + SIGN_RING_GAP_DP + SIGN_RING_DP,
    )
    // Its sign and its name below it win over its own pills (see placePills).
    setPillMarkedSign(listOf(SignBox(latitude, longitude, signHalfWidthDp(sign.length, ring = true), SIGN_HALF_HEIGHT_DP + SIGN_RING_GAP_DP + SIGN_RING_DP)) + nameBox(latitude, longitude, shownName))
}

// Half the height of a stop sign in dp: its symbol and the padding around it.
private const val SIGN_HALF_HEIGHT_DP = SIGN_SYMBOL_DP / 2 + SIGN_PADDING_DP

/**
 * The name of the marked stop below its sign as a box (12 sp text from 1.9 em below the
 * middle of the sign, at most 9 em wide; rough widths per letter), for placePills.
 */
private fun nameBox(latitude: Double, longitude: Double, name: String): SignBox {
    val full = name.length * 6.6f
    val width = full.coerceAtMost(108f)
    val lines = kotlin.math.ceil(full / 108f).coerceIn(1f, 3f)
    val height = lines * 15f
    return SignBox(latitude, longitude, width / 2, height / 2, downDp = 22.8f + height / 2)
}

/**
 * One frame of the hop of the selected stop (see stopHop): its sign lifted and sized, its
 * name faded in and lifted with it, its positions popping in one after the other. Called for
 * every frame of the animation; call on the main thread.
 */
fun setSelectedStopAppear(style: Style, hop: StopHop) {
    val lift = arrayOf(0f, -hop.lift * STOP_HOP_DP)
    style.getLayer(SELECTED_STOP_LAYER)?.setProperties(
        PropertyFactory.iconSize(hop.size),
        PropertyFactory.iconTranslate(lift),
        PropertyFactory.textTranslate(lift),
        PropertyFactory.textOpacity(hop.nameAlpha),
    )
    setSelectedPositionsAppear(style, hop.positionsMillis)
}

/**
 * The layer of the selected stop: its sign with the green ring, and below it its name in the
 * green of the stop names, white haloed. Always drawn; the other stop signs give way to it.
 */
private fun selectedStopLayer(font: Array<String>): SymbolLayer =
    SymbolLayer(SELECTED_STOP_LAYER, SELECTED_STOP_SOURCE).apply {
        setProperties(
            PropertyFactory.iconImage(Expression.get("sign")),
            PropertyFactory.iconAnchor(Property.ICON_ANCHOR_CENTER),
            PropertyFactory.iconAllowOverlap(true),
            PropertyFactory.iconIgnorePlacement(false),
            PropertyFactory.textField(Expression.get("name")),
            PropertyFactory.textFont(font),
            PropertyFactory.textSize(12f),
            PropertyFactory.textColor(STOP_NAME_GREEN),
            PropertyFactory.textHaloColor(android.graphics.Color.WHITE),
            PropertyFactory.textHaloWidth(1.8f),
            PropertyFactory.textAnchor(Property.TEXT_ANCHOR_TOP),
            PropertyFactory.textOffset(arrayOf(0f, 1.9f)),
            PropertyFactory.textMaxWidth(9f),
            PropertyFactory.textAllowOverlap(true),
            PropertyFactory.textIgnorePlacement(false),
        )
    }

/** One symbol of a sign: a letter on a coloured ground, round or with small corners, or a dot. */
private class SignSymbol(val letter: String?, val ground: Int, val ink: Int, val round: Boolean)

/** The symbols of the sign [sign], as the app shows them in its lists (see PlaceSymbols). */
private fun signSymbols(sign: String, colors: StopSignColors): List<SignSymbol> = when (sign) {
    POI_SIGN -> listOf(SignSymbol(null, colors.poi, colors.ground, round = true))
    ADDRESS_SIGN -> listOf(SignSymbol(null, colors.address, colors.ground, round = true))
    BUS_SIGN -> listOf(SignSymbol("H", 0xFFFFD500.toInt(), 0xFF007A3D.toInt(), round = true))
    else -> sign.map { letter ->
        when (letter) {
            'S' -> SignSymbol("S", 0xFF008D4F.toInt(), android.graphics.Color.WHITE, round = true)
            'U' -> SignSymbol("U", 0xFF0664AB.toInt(), android.graphics.Color.WHITE, round = false)
            'R' -> SignSymbol("R", 0xFFDA251D.toInt(), android.graphics.Color.WHITE, round = false)
            else -> SignSymbol("F", 0xFF5A6072.toInt(), android.graphics.Color.WHITE, round = false)
        }
    }
}

/**
 * The sign of a stop as a picture: its symbols side by side on a rounded ground with a soft
 * shadow. With [ring], the sign of the selected stop: a white edge and a green ring around it.
 */
internal fun stopSignBitmap(sign: String, density: Float, colors: StopSignColors, ring: Boolean = false): Bitmap {
    val symbols = signSymbols(sign, colors)
    val symbol = SIGN_SYMBOL_DP * density
    val gap = SIGN_GAP_DP * density
    val padding = SIGN_PADDING_DP * density
    val shadow = SIGN_SHADOW_DP * density
    val width = 2 * padding + symbols.size * symbol + (symbols.size - 1) * gap
    val height = 2 * padding + symbol
    // Room around the sign for its shadow, and for the ring of the selected stop.
    val ringGap = SIGN_RING_GAP_DP * density
    val ringWidth = SIGN_RING_DP * density
    val margin = 2 * shadow + if (ring) ringGap + ringWidth else 0f
    val bitmap = Bitmap.createBitmap(
        (width + 2 * margin).roundToInt(),
        (height + 2 * margin).roundToInt(),
        Bitmap.Config.ARGB_8888,
    )
    val canvas = AndroidCanvas(bitmap)
    val corner = minOf(SIGN_CORNER_DP * density, height / 2)
    val ground = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        color = colors.ground
        setShadowLayer(shadow, 0f, shadow / 3, 0x40000000)
    }
    if (ring) {
        // A white edge between the sign and the ring, then the ring, both following its outline.
        val edge = ringGap + ringWidth / 2
        val outline = RectF(margin - edge, margin - edge, margin + width + edge, margin + height + edge)
        val halo = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            setShadowLayer(shadow, 0f, shadow / 3, 0x40000000)
        }
        canvas.drawRoundRect(outline, corner + edge, corner + edge, halo)
        val stroke = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = STOP_NAME_GREEN
            style = AndroidPaint.Style.STROKE
            strokeWidth = ringWidth
        }
        canvas.drawRoundRect(outline, corner + edge, corner + edge, stroke)
        ground.clearShadowLayer()
    }
    canvas.drawRoundRect(RectF(margin, margin, margin + width, margin + height), corner, corner, ground)
    val fill = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG)
    val text = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, 800, false)
        textSize = symbol * 0.6f
        textAlign = AndroidPaint.Align.CENTER
    }
    val top = margin + padding
    symbols.forEachIndexed { index, item ->
        val left = margin + padding + index * (symbol + gap)
        val centerX = left + symbol / 2
        val centerY = top + symbol / 2
        fill.color = item.ground
        if (item.round) {
            canvas.drawCircle(centerX, centerY, symbol / 2, fill)
        } else {
            val small = 5 * density
            canvas.drawRoundRect(RectF(left, top, left + symbol, top + symbol), small, small, fill)
        }
        val letter = item.letter
        if (letter != null) {
            text.color = item.ink
            canvas.drawText(letter, centerX, centerY - (text.descent() + text.ascent()) / 2, text)
        } else {
            // A dot: a small hole in the ground colour of the sign.
            fill.color = item.ink
            canvas.drawCircle(centerX, centerY, symbol / 6, fill)
        }
    }
    return bitmap
}
