package io.github.jnbp.nextstop.data

/*
 * The schematic coverage map of the regions (docs/regions.md, "The coverage map"): country
 * outlines of the world (coarse) and of Europe (finer) and, as areas of their own because they
 * are packs of their own, the states of Germany and the voivodeships of Poland. The outlines are a small asset
 * (assets/coverage-map.txt, built by tools/build_coverage_map.py from Natural Earth, public
 * domain); no tiles, no network. This file reads it, projects it (Web Mercator), zooms and pans the
 * view within limits, finds the area under a finger and says how each area is coloured. Drawn by ui/CoverageMapView.kt. No Android: tested
 * on the JVM (CoverageMapTest).
 */

/**
 * One area of the map: a country ([regionId] null: it stands for all regions of [country]) or a
 * state that is a pack of its own ([regionId], "berlin"). [rings]: its outlines as longitude,
 * latitude pairs one after the other, in degrees.
 */
class MapArea(val country: String, val regionId: String?, val rings: List<DoubleArray>) {
    /** The key of the area: the region id of a state, the ISO code of a country. */
    val key: String get() = regionId ?: country

    val west: Double = rings.minOf { ring -> ring.filterIndexed { i, _ -> i % 2 == 0 }.min() }
    val east: Double = rings.maxOf { ring -> ring.filterIndexed { i, _ -> i % 2 == 0 }.max() }
    val south: Double = rings.minOf { ring -> ring.filterIndexed { i, _ -> i % 2 == 1 }.min() }
    val north: Double = rings.maxOf { ring -> ring.filterIndexed { i, _ -> i % 2 == 1 }.max() }

    /** The size of the area in square degrees (of its rings, as the shoelace gives it); the smaller one wins a tap. */
    val size: Double = rings.sumOf { ringArea(it) }

    /** True where the point lies in one of its rings (even-odd). */
    fun holds(lon: Double, lat: Double): Boolean {
        if (lon < west || lon > east || lat < south || lat > north) return false
        return rings.any { ringHolds(it, lon, lat) }
    }

    /** How far the point is from its outline, in degrees (flat, longitudes shrunk by [across]); 0 inside. */
    fun distance(lon: Double, lat: Double, across: Double): Double {
        if (holds(lon, lat)) return 0.0
        var best = Double.MAX_VALUE
        for (ring in rings) {
            val n = ring.size / 2
            for (i in 0 until n) {
                val j = (i + 1) % n
                val d = segmentDistance(lon * across, lat, ring[2 * i] * across, ring[2 * i + 1], ring[2 * j] * across, ring[2 * j + 1])
                if (d < best) best = d
            }
        }
        return best
    }
}

/** The outlines of the map, in the order of the asset (countries, then the states over them). */
class CoverageMap(val areas: List<MapArea>) {
    fun area(key: String): MapArea? = areas.firstOrNull { it.key == key }

    companion object {
        val EMPTY = CoverageMap(emptyList())
    }
}

/**
 * Reads the asset: "c AT" starts a country, "s DE berlin" a state of a country that is a pack of
 * its own; "r x y dx dy ..." is a ring of it in hundredths of a degree, its first point and then
 * the steps to the next. Lines starting with "#" and broken lines are left out.
 */
fun parseCoverageMap(text: String): CoverageMap {
    val areas = ArrayList<MapArea>()
    var country: String? = null
    var region: String? = null
    var rings = ArrayList<DoubleArray>()
    fun close() {
        val code = country
        if (code != null && rings.isNotEmpty()) areas += MapArea(code, region, rings)
        rings = ArrayList()
    }
    for (raw in text.lineSequence()) {
        val line = raw.trim()
        if (line.isEmpty() || line.startsWith("#")) continue
        val parts = line.split(' ')
        when (parts[0]) {
            "c" -> {
                close()
                country = parts.getOrNull(1)?.uppercase()
                region = null
            }
            "s" -> {
                close()
                country = parts.getOrNull(1)?.uppercase()
                region = parts.getOrNull(2)
            }
            "r" -> {
                val numbers = parts.drop(1).mapNotNull { it.toIntOrNull() }
                if (numbers.size < 6 || numbers.size % 2 != 0 || numbers.size != parts.size - 1) continue
                val ring = DoubleArray(numbers.size)
                var x = 0
                var y = 0
                for (i in numbers.indices step 2) {
                    x += numbers[i]
                    y += numbers[i + 1]
                    ring[i] = x / 100.0
                    ring[i + 1] = y / 100.0
                }
                rings += ring
            }
        }
    }
    close()
    return CoverageMap(areas)
}

/** Web Mercator in degrees: x is the longitude, y the latitude stretched towards the poles (cut at ±85°). */
object MapProjection {
    const val MAX_LAT = 85.0

    fun y(lat: Double): Double {
        val phi = Math.toRadians(lat.coerceIn(-MAX_LAT, MAX_LAT))
        return Math.toDegrees(Math.log(Math.tan(Math.PI / 4 + phi / 2)))
    }

    fun lat(y: Double): Double = Math.toDegrees(2 * Math.atan(Math.exp(Math.toRadians(y))) - Math.PI / 2)
}

/** A box in degrees of longitude and latitude. */
data class MapBox(val west: Double, val south: Double, val east: Double, val north: Double) {
    /**
     * The box with [fraction] of its size added on every side (the neighbours of a region), and at
     * least [minSpan] degrees of latitude tall and twice that wide (a city state alone says nothing).
     */
    fun grown(fraction: Double, minSpan: Double): MapBox {
        val cx = (west + east) / 2
        val cy = (south + north) / 2
        val h = Math.max((north - south) * (1 + 2 * fraction), minSpan)
        val w = Math.max((east - west) * (1 + 2 * fraction), minSpan * 2)
        return MapBox(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2)
    }

    companion object {
        /** The world as the map has it (no Antarctica, no high Arctic). */
        val WORLD = MapBox(-180.0, -58.0, 180.0, 84.0)

        /** All of Europe, from Iceland and Portugal to the Urals' foot, Crete to the North Cape. */
        val EUROPE = MapBox(-25.0, 34.0, 45.0, 71.5)

        fun of(area: MapArea): MapBox = MapBox(area.west, area.south, area.east, area.north)
    }
}

/**
 * What the map shows in a box of pixels: the projected point in its middle ([cx] longitude, [cy]
 * Mercator y in degrees) and [scale] pixels per projected degree. The outlines are drawn in
 * projected degrees and moved and scaled by it, so zooming and panning never rebuild them.
 */
data class MapView(val cx: Double, val cy: Double, val scale: Double) {
    fun x(lon: Double, width: Float): Float = (width / 2 + (lon - cx) * scale).toFloat()

    fun y(lat: Double, height: Float): Float = (height / 2 - (MapProjection.y(lat) - cy) * scale).toFloat()

    fun lon(x: Float, width: Float): Double = cx + (x - width / 2) / scale

    fun lat(y: Float, height: Float): Double = MapProjection.lat(cy - (y - height / 2) / scale)

    /** [px] pixels at latitude [lat] as degrees of latitude there (what hitArea takes as its tolerance). */
    fun degrees(px: Float, lat: Double): Double = px / scale * Math.cos(Math.toRadians(lat.coerceIn(-MapProjection.MAX_LAT, MapProjection.MAX_LAT)))

    companion object {
        /** The view that shows all of [box] in [width] by [height] pixels, centred. */
        fun fit(box: MapBox, width: Float, height: Float): MapView {
            val south = MapProjection.y(box.south)
            val north = MapProjection.y(box.north)
            val scale = Math.min(width / (box.east - box.west), height / (north - south))
            return MapView((box.west + box.east) / 2, (south + north) / 2, scale)
        }
    }
}

/**
 * How far the map may be zoomed and moved in a box of [width] by [height]: out to the whole
 * world, in to [closest] degrees of latitude; the middle of the view stays on the world.
 */
class MapLimits(val width: Float, val height: Float, closest: Double = 1.2) {
    val minScale: Double = MapView.fit(MapBox.WORLD, width, height).scale
    val maxScale: Double = Math.max(minScale, height / (MapProjection.y(52.0 + closest / 2) - MapProjection.y(52.0 - closest / 2)))
    private val top = MapProjection.y(MapBox.WORLD.north)
    private val bottom = MapProjection.y(MapBox.WORLD.south)

    fun clamp(view: MapView): MapView {
        val scale = view.scale.coerceIn(minScale, maxScale)
        // Half the box in projected degrees: the edge of the world may come to the middle of the box, no further.
        val halfW = width / 2 / scale
        val halfH = height / 2 / scale
        val cx = if (halfW * 2 >= MapBox.WORLD.east - MapBox.WORLD.west) 0.0 else view.cx.coerceIn(MapBox.WORLD.west + halfW * 0.2, MapBox.WORLD.east - halfW * 0.2)
        val cy = if (halfH * 2 >= top - bottom) (top + bottom) / 2 else view.cy.coerceIn(bottom + halfH * 0.2, top - halfH * 0.2)
        return MapView(cx, cy, scale)
    }

    /** Zoomed by [factor] about the pixel ([fx], [fy]): the place under it stays under it (as far as the limits let it). */
    fun zoom(view: MapView, factor: Double, fx: Float, fy: Float): MapView {
        val scale = (view.scale * factor).coerceIn(minScale, maxScale)
        val px = view.cx + (fx - width / 2) / view.scale
        val py = view.cy - (fy - height / 2) / view.scale
        return clamp(MapView(px - (fx - width / 2) / scale, py + (fy - height / 2) / scale, scale))
    }

    /** Moved by a drag of [dx], [dy] pixels: the map follows the finger. */
    fun pan(view: MapView, dx: Float, dy: Float): MapView = clamp(MapView(view.cx - dx / view.scale, view.cy + dy / view.scale, view.scale))

    /** The view of [box], within the limits. */
    fun fit(box: MapBox): MapView = clamp(MapView.fit(box, width, height))
}

/**
 * The view on the way from [from] to [to] at [t] (0 to 1, already eased): the scale changes
 * evenly in steps of a factor, and the middle moves so that it arrives as the zoom does, which
 * reads as one calm flight in, not a slide and then a zoom.
 */
fun lerpView(from: MapView, to: MapView, t: Double): MapView {
    if (t <= 0.0) return from
    if (t >= 1.0) return to
    val scale = from.scale * Math.pow(to.scale / from.scale, t)
    val u = if (Math.abs(to.scale - from.scale) < 1e-9) t else (1 / scale - 1 / from.scale) / (1 / to.scale - 1 / from.scale)
    return MapView(from.cx + (to.cx - from.cx) * u, from.cy + (to.cy - from.cy) * u, scale)
}

/** The area that stands for region [row] on the map: its own (a state), else its country's; null where the map has neither. */
fun mapAreaOf(map: CoverageMap, row: RegionRow?): MapArea? {
    if (row == null) return null
    return map.area(row.id) ?: row.country.takeIf { it.isNotEmpty() }?.let { map.area(it.uppercase()) }
}

/** An area wider or taller than this (degrees) is a big country: the map comes to rest around the phone in it instead. */
const val MAP_BIG_AREA_SPAN = 25.0

/**
 * Where the map comes to rest when it opens: the area of [here] with its neighbours, or all of
 * Europe where none is known. In a big country (the United States with Alaska, Russia) the
 * phone's [position] (latitude, longitude) with some 12 degrees around it, where it is known.
 */
fun mapHomeBox(here: MapArea?, position: Pair<Double, Double>? = null): MapBox {
    if (here == null) return MapBox.EUROPE
    val big = here.east - here.west > MAP_BIG_AREA_SPAN || here.north - here.south > MAP_BIG_AREA_SPAN
    if (big && position != null) return MapBox(position.second, position.first, position.second, position.first).grown(0.0, 12.0)
    return MapBox.of(here).grown(if (big) 0.05 else 0.6, 5.0)
}

/**
 * The country (ISO code) and, where it is a pack of its own, the state ([MapArea.regionId]) at a
 * place, by the outlines of the map; nulls where the map has no area there (the sea, Antarctica).
 * The setup names a country no pack covers by it ("Du bist in der Schweiz").
 */
fun mapPlaceAt(map: CoverageMap, lat: Double, lon: Double): Pair<String?, String?> {
    // On the coast the coarse outlines of the world may leave a city in the sea: the nearest area within half a degree.
    val area = hitArea(map, lon, lat, tolerance = 0.0) ?: run {
        val across = Math.cos(Math.toRadians(lat))
        val aside = MAP_COAST / Math.max(across, 0.01)
        map.areas.asSequence()
            .filter { it.west - aside <= lon && lon <= it.east + aside && it.south - MAP_COAST <= lat && lat <= it.north + MAP_COAST }
            .map { it to it.distance(lon, lat, across) }
            .filter { it.second <= MAP_COAST }
            .minByOrNull { it.second }
            ?.first
    }
    return (area?.country) to (area?.regionId)
}

/** How far off a coast (degrees) a place still counts as in the country of that coast (mapPlaceAt). */
const val MAP_COAST = 0.5

/** Areas smaller than this (square degrees: the city states, Luxembourg, Saarland) can be hit beside them too. */
const val MAP_SMALL_AREA = 0.5

/**
 * The area under a tap at [lon], [lat]: of those that hold the point, and the small ones
 * ([small], square degrees) within [tolerance] degrees of it, the smallest. So Berlin wins over
 * the Brandenburg around it, and Bremen or Hamburg can be hit with a finger beside them, while a
 * tap in Austria near Bavaria stays Austria. [tappable] leaves out areas that are not offered;
 * null where none is under or near the finger.
 */
fun hitArea(
    map: CoverageMap,
    lon: Double,
    lat: Double,
    tolerance: Double,
    small: Double = MAP_SMALL_AREA,
    tappable: (MapArea) -> Boolean = { true },
): MapArea? {
    val across = Math.cos(Math.toRadians(lat))
    // The tolerance is in degrees of latitude: as many pixels across are more degrees of longitude (rv89 review).
    val aside = tolerance / Math.max(across, 0.01)
    return map.areas.asSequence()
        .filter(tappable)
        .filter { it.west - aside <= lon && lon <= it.east + aside && it.south - tolerance <= lat && lat <= it.north + tolerance }
        .filter { area -> area.holds(lon, lat) || (area.size < small && area.distance(lon, lat, across) <= tolerance) }
        .minByOrNull { it.size }
}

/**
 * rv105world: the map with an area for every country that has packs ([regions]: country code and
 * cover of each pack) but no outline in the asset (Singapore, Hong Kong, Bermuda are too small
 * for the outlines of the world): the box around the covers of its packs, a little grown. Drawn
 * as a dot at most zooms, tappable, coloured like any country. The map as it is where nothing is
 * missing.
 */
fun coverageMapWithPackAreas(map: CoverageMap, regions: List<Pair<String, Set<Long>>>, cell: Double = REGION_COVER_CELL): CoverageMap {
    val known = map.areas.mapTo(HashSet()) { it.country }
    val missing = regions.filter { (code, cover) -> code.isNotEmpty() && code !in known && cover.isNotEmpty() }.groupBy({ it.first }, { it.second })
    if (missing.isEmpty()) return map
    val extra = missing.map { (code, covers) ->
        var south = Double.MAX_VALUE
        var north = -Double.MAX_VALUE
        var west = Double.MAX_VALUE
        var east = -Double.MAX_VALUE
        for (cover in covers) {
            for (key in cover) {
                val column = (key and 0xFFFFFFFFL).toInt().toLong()
                val row = (key - (column and 0xFFFFFFFFL)) shr 32
                south = Math.min(south, row * cell)
                north = Math.max(north, (row + 1) * cell)
                west = Math.min(west, column * cell)
                east = Math.max(east, (column + 1) * cell)
            }
        }
        val pad = cell / 2
        MapArea(code, null, listOf(doubleArrayOf(west - pad, south - pad, east + pad, south - pad, east + pad, north + pad, west - pad, north + pad)))
    }
    // Countries first, as in the asset: the states and these small boxes are drawn over them.
    return CoverageMap(map.areas + extra.sortedBy { it.country })
}

/** The regions an area of the map stands for: the state itself, or every region of the country. */
fun mapAreaRegions(area: MapArea, rows: List<RegionRow>): List<RegionRow> =
    if (area.regionId != null) rows.filter { it.id == area.regionId } else rows.filter { it.country == area.country }

/**
 * The colour of an area as a verdict: what its data gives once its pack is there (regionExpect,
 * as the card of the detected region says it; [offered]: the parts of the pack the host offers
 * for a region, null where none or not known), so Berlin with its full pack is "Sehr gut" before
 * it is loaded too; the outline says whether it is. A state its own, a country the least of its
 * regions; a country without rows as the page of the regions sums it up ([countries] by code), a
 * state without a row as the table says of its country; Unknown where the app knows nothing of it.
 */
fun mapAreaVerdict(
    area: MapArea,
    rows: List<RegionRow>,
    countries: Map<String, RegionCountry>,
    offered: (RegionRow) -> PackContents? = { null },
): RegionVerdict {
    val regions = mapAreaRegions(area, rows)
    if (regions.isEmpty()) {
        // rv95: a state without a row of its own (no manifest known yet) is what the table says of
        // its country without a pack, never the country's verdict: that is the least of the rows
        // there are, which before a manifest came is Berlin's alone and coloured all of Germany "Sehr gut".
        if (area.regionId != null) {
            val coverage = countries[area.country]?.coverage ?: return RegionVerdict.Unknown
            return regionQuality(area.regionId in OWN_SOURCE_REGIONS, coverage, PackContents.NONE).verdict
        }
        return countries[area.country]?.verdict ?: RegionVerdict.Unknown
    }
    return regions.map { regionExpect(it, offered(it)).verdict }.minByOrNull { MAP_VERDICT_ORDER.indexOf(it) } ?: RegionVerdict.Unknown
}

private val MAP_VERDICT_ORDER = listOf(RegionVerdict.Unknown, RegionVerdict.TimetableOnly, RegionVerdict.Good, RegionVerdict.VeryGood)

/** rv105world: a tapped country of more regions than this lists only a few of them (AreaRows) under a count. */
const val MAP_AREA_ROWS_MAX = 4

/**
 * rv105world: what the card of a tapped area lists: all its regions where they are few; else
 * ([MAP_AREA_ROWS_MAX] and more, the United States are 51) the count ("3 von 51 Regionen
 * geladen") and only the regions that matter now, at most [shown]: the region of the phone
 * ([hereId]), those loading ([busy]), those on the phone, in that order.
 */
data class AreaRows(val rows: List<RegionRow>, val loaded: Int, val total: Int, val summed: Boolean)

fun areaRows(regions: List<RegionRow>, hereId: String?, busy: (String) -> Boolean, shown: Int = 3): AreaRows {
    val withPack = regions.filter { it.pack != RegionPackState.None }
    val loaded = withPack.count { regionLoaded(it) }
    if (regions.size <= MAP_AREA_ROWS_MAX) return AreaRows(regions, loaded, withPack.size, summed = false)
    val picked = LinkedHashSet<RegionRow>()
    regions.firstOrNull { it.id == hereId }?.let { picked += it }
    regions.filter { busy(it.id) }.forEach { picked += it }
    regions.filter { regionLoaded(it) }.forEach { picked += it }
    return AreaRows(picked.take(shown), loaded, withPack.size, summed = true)
}

/** How the pack of an area stands, for its outline: all loaded, some, loading, none. */
enum class MapAreaPack { Loaded, Partly, Loading, None }

/** [loaded]: a region on the phone (or in the app); [busy]: one in the download manager. */
fun mapAreaPack(regions: List<RegionRow>, busy: (String) -> Boolean): MapAreaPack {
    val withPack = regions.filter { it.pack != RegionPackState.None }
    if (withPack.isEmpty()) return MapAreaPack.None
    if (withPack.any { busy(it.id) }) return MapAreaPack.Loading
    val loaded = withPack.count { regionLoaded(it) }
    return when {
        loaded == 0 -> MapAreaPack.None
        loaded == withPack.size -> MapAreaPack.Loaded
        else -> MapAreaPack.Partly
    }
}

/** How an area of the map looks: the level of its fill and how its pack stands. */
data class MapAreaLook(val verdict: RegionVerdict, val pack: MapAreaPack)

/**
 * How every area of [map] looks, in the order of its areas ([busy]: the ids in the download
 * manager). Worked out once per change of the regions, not per frame of the drawing.
 */
fun mapAreaLooks(
    map: CoverageMap,
    rows: List<RegionRow>,
    countries: Map<String, RegionCountry>,
    busy: Set<String>,
    offered: (RegionRow) -> PackContents? = { null },
): List<MapAreaLook> {
    val byId = rows.groupBy { it.id }
    val byCountry = rows.groupBy { it.country }
    return map.areas.map { area ->
        val regions = if (area.regionId != null) byId[area.regionId].orEmpty() else byCountry[area.country].orEmpty()
        MapAreaLook(mapAreaVerdict(area, rows, countries, offered), mapAreaPack(regions) { it in busy })
    }
}

/** A region whose station data is there: on the phone (also with an update waiting), or in the app. */
fun regionLoaded(row: RegionRow): Boolean =
    row.pack == RegionPackState.Installed || row.pack == RegionPackState.UpdateAvailable ||
        row.pack == RegionPackState.BuiltIn || row.pack == RegionPackState.Bundled

/** The areas with a pack to offer or on the phone: what the frame of the map is fitted around. */
fun mapAreasWithPacks(map: CoverageMap, rows: List<RegionRow>): List<MapArea> {
    val ids = rows.filter { it.pack != RegionPackState.None }.map { it.id }.toSet()
    val countries = rows.filter { it.pack != RegionPackState.None }.map { it.country }.toSet()
    return map.areas.filter { area -> if (area.regionId != null) area.regionId in ids else area.country in countries }
}

private fun ringArea(ring: DoubleArray): Double {
    val n = ring.size / 2
    var sum = 0.0
    for (i in 0 until n) {
        val j = (i + 1) % n
        sum += ring[2 * i] * ring[2 * j + 1] - ring[2 * j] * ring[2 * i + 1]
    }
    return Math.abs(sum) / 2
}

private fun ringHolds(ring: DoubleArray, x: Double, y: Double): Boolean {
    val n = ring.size / 2
    var inside = false
    var j = n - 1
    for (i in 0 until n) {
        val xi = ring[2 * i]
        val yi = ring[2 * i + 1]
        val xj = ring[2 * j]
        val yj = ring[2 * j + 1]
        if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) inside = !inside
        j = i
    }
    return inside
}

private fun segmentDistance(px: Double, py: Double, ax: Double, ay: Double, bx: Double, by: Double): Double {
    val dx = bx - ax
    val dy = by - ay
    val length = dx * dx + dy * dy
    val t = if (length == 0.0) 0.0 else (((px - ax) * dx + (py - ay) * dy) / length).coerceIn(0.0, 1.0)
    val x = ax + t * dx - px
    val y = ay + t * dy - py
    return Math.sqrt(x * x + y * y)
}

/**
 * rv89 review: who a touch on the map belongs to. The map sits in a page that scrolls and, in the
 * setup, in a pager that swipes: one finger is the page's, two fingers move and zoom the map.
 */
enum class MapGesture {
    /** Down, not yet moved beyond the touch slop with one finger, no second finger yet. */
    Undecided,

    /** Two fingers came: the map moves and zooms with them until all fingers are up. */
    Transform,

    /** One finger moved beyond the slop: the page scrolls (or the pager swipes); the map shows "Mit zwei Fingern verschieben". */
    OneFinger,
}

/**
 * The next state of a touch on the map with [pressed] fingers down that have moved [travelled]
 * pixels with one finger, for a touch slop of [slop] pixels. A decision stays until all fingers
 * are up: a second finger after the page has begun to scroll does not take the map over, and a
 * lifted finger of a pinch does not hand it to the page.
 */
fun mapGestureStep(current: MapGesture, pressed: Int, travelled: Float, slop: Float): MapGesture = when {
    current != MapGesture.Undecided -> current
    pressed >= 2 -> MapGesture.Transform
    pressed == 1 && travelled > slop -> MapGesture.OneFinger
    else -> MapGesture.Undecided
}
