package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CoverageMapTest {
    // Two squares, a big "state" and a small one inside it, and a country beside them.
    private val text = """
        # a comment
        c XX
        r 1000 4000 200 0 0 200 -200 0
        s DE big
        r 0 4000 600 0 0 600 -600 0
        s DE small
        r 200 4200 20 0 0 20 -20 0
        c YY
        r 1 2 x 3
    """.trimIndent()
    private val map = parseCoverageMap(text)

    private fun quality(realtime: Support?, paths: Support = Support.No) = RegionQuality(Support.Yes, realtime, Support.No, paths, Support.No)

    private fun row(id: String, country: String, pack: RegionPackState, quality: RegionQuality = quality(Support.Yes)) =
        RegionRow(id, id, id, country, pack, 100_000, "2026-12-01", quality)

    @Test
    fun theAssetFormatIsReadWithItsSteps() {
        // The broken ring of YY is left out, and with it the area.
        assertEquals(listOf("XX", "big", "small"), map.areas.map { it.key })
        val big = map.area("big")!!
        assertEquals("DE", big.country)
        assertEquals(0.0, big.west, 1e-9)
        assertEquals(6.0, big.east, 1e-9)
        assertEquals(40.0, big.south, 1e-9)
        assertEquals(46.0, big.north, 1e-9)
        assertEquals(36.0, big.size, 1e-9)
        assertNull(map.area("XX")!!.regionId)
    }

    @Test
    fun aTapFindsTheSmallestAreaUnderOrNearIt() {
        // Inside both: the small one, as Berlin in Brandenburg.
        assertEquals("small", hitArea(map, 2.1, 42.1, tolerance = 0.0)?.key)
        // Only in the big one.
        assertEquals("big", hitArea(map, 5.0, 45.0, tolerance = 0.0)?.key)
        // Beside the small one, within the finger's reach: the small one, not the big one under the finger.
        assertEquals("small", hitArea(map, 2.25, 42.1, tolerance = 0.1)?.key)
        // Nowhere near anything.
        assertNull(hitArea(map, 30.0, 60.0, tolerance = 0.5))
        // An area that is not offered is not hit; what lies under it is.
        assertEquals("big", hitArea(map, 2.1, 42.1, tolerance = 0.0, tappable = { it.key != "small" })?.key)
        // A country hit inside.
        assertEquals("XX", hitArea(map, 11.0, 41.0, tolerance = 0.0)?.key)
    }

    @Test
    fun theViewMapsBackAndForthInMercator() {
        val view = MapView.fit(MapBox(0.0, 40.0, 10.0, 50.0), 400f, 400f)
        // Mercator stretches latitude: ten degrees of latitude at 45° are taller than ten of longitude, so the height decides.
        assertEquals(0f, view.y(50.0, 400f), 0.01f)
        assertEquals(400f, view.y(40.0, 400f), 0.01f)
        assertEquals(200f, (view.x(0.0, 400f) + view.x(10.0, 400f)) / 2, 0.01f)
        assertTrue(view.x(10.0, 400f) - view.x(0.0, 400f) < 400f)
        assertEquals(3.3, view.lon(view.x(3.3, 400f), 400f), 1e-6)
        assertEquals(47.25, view.lat(view.y(47.25, 400f), 400f), 1e-6)
        assertEquals(60.0, MapProjection.lat(MapProjection.y(60.0)), 1e-9)
        // A finger's tolerance in pixels is fewer degrees of latitude in the north (the map is stretched there).
        assertTrue(view.degrees(30f, 60.0) < view.degrees(30f, 40.0))
    }

    @Test
    fun zoomAndPanStayWithinTheWorldAndKeepThePlaceUnderTheFingers() {
        val limits = MapLimits(800f, 600f)
        val world = limits.fit(MapBox.WORLD)
        assertEquals(limits.minScale, world.scale, 1e-9)
        // Not further out than the world, not further in than the limit.
        assertEquals(limits.minScale, limits.zoom(world, 0.1, 400f, 300f).scale, 1e-9)
        var close = world
        repeat(40) { close = limits.zoom(close, 2.0, 400f, 300f) }
        assertEquals(limits.maxScale, close.scale, 1e-9)
        // The place under the fingers stays there.
        val europe = limits.fit(MapBox.EUROPE)
        val lon = europe.lon(500f, 800f)
        val lat = europe.lat(250f, 600f)
        val zoomed = limits.zoom(europe, 1.7, 500f, 250f)
        assertEquals(500f, zoomed.x(lon, 800f), 0.5f)
        assertEquals(250f, zoomed.y(lat, 600f), 0.5f)
        // A drag moves the map with the finger; far drags stop at the edge of the world.
        val moved = limits.pan(europe, 100f, 0f)
        assertEquals(europe.x(lon, 800f) + 100f, moved.x(lon, 800f), 0.5f)
        var away = europe
        repeat(200) { away = limits.pan(away, -400f, 0f) }
        assertTrue(away.cx <= MapBox.WORLD.east)
    }

    @Test
    fun theFlightGoesFromTheWorldToTheRegionEvenly() {
        val limits = MapLimits(800f, 600f)
        val world = limits.fit(MapBox.WORLD)
        val home = limits.fit(mapHomeBox(map.area("small")))
        assertEquals(world, lerpView(world, home, 0.0))
        assertEquals(home, lerpView(world, home, 1.0))
        // Halfway in time is halfway in zoom steps (the geometric middle), and the middle on its way.
        val half = lerpView(world, home, 0.5)
        assertEquals(Math.sqrt(world.scale * home.scale), half.scale, 1e-6)
        assertTrue(half.cx in minOf(world.cx, home.cx)..maxOf(world.cx, home.cx))
        // No region known: all of Europe; a small one is shown with its neighbours, never alone.
        assertEquals(MapBox.EUROPE, mapHomeBox(null))
        val box = mapHomeBox(map.area("small"))
        assertTrue(box.north - box.south >= 5.0 - 1e-9)
        assertTrue(box.west < map.area("small")!!.west && box.east > map.area("small")!!.east)
    }

    @Test
    fun anAreaIsColouredByItsOwnLevelOrItsCountrys() {
        val rows = listOf(
            row("big", "DE", RegionPackState.Installed, quality(Support.Yes, Support.Yes)),
            row("small", "DE", RegionPackState.Available, quality(Support.No)),
            row("xx", "XX", RegionPackState.Available, quality(Support.Partly)),
        )
        val countries = mapOf(
            "XX" to RegionCountry("XX", "X", "X", listOf(rows[2]), true, RegionVerdict.Good, 0, 100_000, null),
        )
        assertEquals(RegionVerdict.VeryGood, mapAreaVerdict(map.area("big")!!, rows, countries))
        assertEquals(RegionVerdict.TimetableOnly, mapAreaVerdict(map.area("small")!!, rows, countries))
        assertEquals(RegionVerdict.Good, mapAreaVerdict(map.area("XX")!!, rows, countries))
        assertEquals(RegionVerdict.Unknown, mapAreaVerdict(MapArea("ZZ", null, listOf(doubleArrayOf(0.0, 0.0, 1.0, 0.0, 1.0, 1.0))), rows, countries))
        assertEquals(listOf("xx"), mapAreaRegions(map.area("XX")!!, rows).map { it.id })
        assertEquals(listOf("small"), mapAreaRegions(map.area("small")!!, rows).map { it.id })
    }

    @Test
    fun anAreaIsColouredByWhatItsDataGivesOnceItsPackIsThere() {
        // rv89: Berlin with live times throughout and a full pack offered is "Sehr gut" before it is
        // loaded (the outline says whether it is), as the card of the detected region says it.
        val berlin = row("small", "DE", RegionPackState.Available, quality(Support.Yes))
        val other = row("big", "DE", RegionPackState.Available, quality(Support.Partly))
        val rows = listOf(berlin, other)
        val full = PackContents(stations = true, walks = true, boarding = true)
        assertEquals(RegionVerdict.Good, mapAreaVerdict(map.area("small")!!, rows, emptyMap()))
        assertEquals(RegionVerdict.VeryGood, mapAreaVerdict(map.area("small")!!, rows, emptyMap()) { full })
        // Live times only in part stay "Gut", whatever the pack.
        assertEquals(RegionVerdict.Good, mapAreaVerdict(map.area("big")!!, rows, emptyMap()) { full })
        val looks = mapAreaLooks(map, rows, emptyMap(), emptySet()) { full }
        assertEquals(RegionVerdict.VeryGood, looks[map.areas.indexOfFirst { it.key == "small" }].verdict)
        // A country with no rows: as the page of the regions sums it up, else unknown.
        assertEquals(RegionVerdict.Unknown, mapAreaVerdict(map.area("XX")!!, rows, emptyMap()))
    }

    @Test
    fun aStateWithoutARowIsWhatItsCountrysTableSaysNotTheBestRegionOfIt() {
        // rv95: before a manifest came only Berlin has a row; its "Sehr gut" made every German
        // state "Sehr gut" on the map. A state without a row takes the table of its country.
        val berlin = row("small", "DE", RegionPackState.BuiltIn, quality(Support.Yes, Support.Yes))
        val partly = CountryCoverage(Support.Yes, Support.Partly, Support.Partly)
        val germany = RegionCountry("DE", "Deutschland", "Germany", listOf(berlin), true, RegionVerdict.VeryGood, 0, 0, partly)
        val countries = mapOf("DE" to germany)
        assertEquals(RegionVerdict.Good, mapAreaVerdict(map.area("big")!!, listOf(berlin), countries))
        assertEquals(RegionVerdict.VeryGood, mapAreaVerdict(map.area("small")!!, listOf(berlin), countries))
        // Without what the table says, unknown.
        assertEquals(RegionVerdict.Unknown, mapAreaVerdict(map.area("big")!!, listOf(berlin), mapOf("DE" to germany.copy(coverage = null))))
    }

    @Test
    fun aStateWithoutARowIsNeverVeryGoodEvenWithTheOwnSource() {
        // rv95 review: the fallback has no pack (no manifest known), so no measured change walks:
        // the own source (VBB) gives "Gut" at best, the honest word before the pack is known.
        assertEquals(RegionVerdict.Good, regionQuality(true, null, PackContents.NONE).verdict)
        assertEquals(RegionVerdict.Good, regionQuality(false, CountryCoverage(Support.Yes, Support.Yes, Support.Yes), PackContents.NONE).verdict)
        assertEquals(RegionVerdict.TimetableOnly, regionQuality(false, CountryCoverage(Support.Yes, Support.No, Support.No), PackContents.NONE).verdict)
    }

    @Test
    fun theOutlineSaysWhatIsOnThePhone() {
        val installed = row("a", "DE", RegionPackState.Installed)
        val update = row("b", "DE", RegionPackState.UpdateAvailable)
        val available = row("c", "DE", RegionPackState.Available)
        val none = row("d", "FR", RegionPackState.None)
        assertEquals(MapAreaPack.Loaded, mapAreaPack(listOf(installed, update), busy = { false }))
        assertEquals(MapAreaPack.Partly, mapAreaPack(listOf(installed, available), busy = { false }))
        assertEquals(MapAreaPack.Loading, mapAreaPack(listOf(installed, available), busy = { it == "c" }))
        assertEquals(MapAreaPack.None, mapAreaPack(listOf(available), busy = { false }))
        assertEquals(MapAreaPack.None, mapAreaPack(listOf(none), busy = { false }))
    }

    @Test
    fun theLooksOfTheAreasAreWorkedOutOnceInTheOrderOfTheAreas() {
        // rv83 review: what the drawing needs per area is worked out once per change, not per frame.
        val rows = listOf(
            row("big", "DE", RegionPackState.Installed, quality(Support.Yes, Support.Yes)),
            row("small", "DE", RegionPackState.Available, quality(Support.No)),
            row("xx", "XX", RegionPackState.Available, quality(Support.Partly)),
        )
        val countries = mapOf(
            "XX" to RegionCountry("XX", "X", "X", listOf(rows[2]), true, RegionVerdict.Good, 0, 100_000, null),
        )
        val looks = mapAreaLooks(map, rows, countries, busy = setOf("xx"))
        assertEquals(map.areas.size, looks.size)
        assertEquals(
            listOf(
                MapAreaLook(RegionVerdict.Good, MapAreaPack.Loading),
                MapAreaLook(RegionVerdict.VeryGood, MapAreaPack.Loaded),
                MapAreaLook(RegionVerdict.TimetableOnly, MapAreaPack.None),
            ),
            looks,
        )
        // The same as the rules one by one give.
        map.areas.forEachIndexed { i, area ->
            assertEquals(mapAreaVerdict(area, rows, countries), looks[i].verdict)
            assertEquals(mapAreaPack(mapAreaRegions(area, rows)) { it == "xx" }, looks[i].pack)
        }
        assertEquals(emptyList<MapAreaLook>(), mapAreaLooks(CoverageMap.EMPTY, rows, countries, emptySet()))
    }

    // ---- The asset itself ----

    private val asset: File = listOf("src/main/assets", "app/src/main/assets").map(::File).first { it.isDirectory }.resolve("coverage-map.txt")
    private val real by lazy { parseCoverageMap(asset.readText()) }

    @Test
    fun theAssetIsSmallAndHasEveryPackArea() {
        // rv89: the whole world (coarse) and all of Europe; still small.
        assertTrue("coverage-map.txt is ${asset.length()} bytes", asset.length() < 50_000)
        val states = listOf(
            "baden-wuerttemberg", "bayern", "berlin", "brandenburg", "bremen", "hamburg", "hessen", "mecklenburg-vorpommern",
            "niedersachsen", "nordrhein-westfalen", "rheinland-pfalz", "saarland", "sachsen", "sachsen-anhalt", "schleswig-holstein", "thueringen",
        )
        states.forEach { assertNotNull(it, real.area(it)) }
        assertEquals(16, real.areas.count { it.country == "PL" && it.regionId?.startsWith("poland-") == true })
        listOf("AT", "BE", "CH", "CZ", "DK", "HU", "LU", "NL", "FR", "IT").forEach { assertNotNull(it, real.area(it)) }
        // rv89: all of Europe, and the world around it.
        listOf("PT", "ES", "GB", "IE", "IS", "NO", "SE", "FI", "EE", "LV", "LT", "GR", "RO", "BG", "RS", "HR", "UA", "MT", "CY").forEach { assertNotNull(it, real.area(it)) }
        listOf("US", "CA", "BR", "AU", "JP", "IN", "ZA", "RU", "TR", "CN").forEach { assertNotNull(it, real.area(it)) }
        assertNull(real.area("AQ"))
        // Germany and Poland are their states, not one area each.
        assertNull(real.area("DE"))
        assertNull(real.area("PL"))
    }

    @Test
    fun placesInTheAssetAreFoundWhereTheyAre() {
        // City centres, by public coordinates.
        assertEquals("berlin", hitArea(real, 13.40, 52.52, 0.0)?.key)
        assertEquals("bayern", hitArea(real, 11.58, 48.14, 0.0)?.key)
        assertEquals("hamburg", hitArea(real, 10.00, 53.55, 0.05)?.key)
        assertEquals("LU", hitArea(real, 6.13, 49.61, 0.0)?.key)
        assertEquals("CH", hitArea(real, 8.54, 47.37, 0.0)?.key)
        assertEquals("poland-mazowieckie", hitArea(real, 21.01, 52.23, 0.0)?.key)
        // A finger just beside Hamburg still hits it; one in Salzburg, a few km from Bavaria, stays Austria.
        assertEquals("hamburg", hitArea(real, 10.0, 53.40, 0.05)?.key)
        assertEquals("AT", hitArea(real, 13.05, 47.80, 0.15)?.key)
        // Brandenburg around Berlin: a tap away from Berlin is Brandenburg.
        assertEquals("brandenburg", hitArea(real, 13.06, 52.40, 0.0)?.key)
        // rv89: the far ends of Europe and beyond.
        assertEquals("PT", hitArea(real, -9.14, 38.72, 0.0)?.key)
        assertEquals("NO", hitArea(real, 23.04, 69.0, 0.0)?.key)
        assertEquals("FI", hitArea(real, 24.94, 60.17, 0.2)?.key)
        assertEquals("IE", hitArea(real, -6.26, 53.35, 0.0)?.key)
        assertEquals("US", hitArea(real, -122.08, 37.42, 0.3)?.key)
    }

    @Test
    fun theCountryOfAPlaceComesFromTheOutlines() {
        // rv89: Zurich is in Switzerland (no pack there): the setup says so instead of "no region".
        assertEquals("CH" to null, mapPlaceAt(real, 47.37, 8.54))
        assertEquals("DE" to "bayern", mapPlaceAt(real, 48.14, 11.58))
        assertEquals("PL" to "poland-mazowieckie", mapPlaceAt(real, 52.23, 21.01))
        // rel030's emulator stood at Google's default position in California: the United States.
        assertEquals("US" to null, mapPlaceAt(real, 37.42, -122.08))
        // The map comes to rest around the phone there, not on all of the United States with Alaska.
        val home = mapHomeBox(real.area("US"), 37.42 to -122.08)
        assertTrue(home.west < -122.08 && home.east > -122.08 && home.east - home.west < 30.0)
        // Switzerland is small: the whole of it with its neighbours.
        val swiss = mapHomeBox(real.area("CH"), 47.37 to 8.54)
        assertTrue(swiss.west < real.area("CH")!!.west && swiss.east > real.area("CH")!!.east)
        // Out at sea: nothing.
        assertEquals(null to null, mapPlaceAt(real, 45.0, -30.0))
        // Liechtenstein is an area of its own: the small grey dot there was it, not the phone.
        assertNotNull(real.area("LI"))
    }

    @Test
    fun theToleranceBesideASmallAreaIsTheSameInPixelsEastAndNorthAtHighLatitudes() {
        // A small area at 60° north (0.2° a side): at 60° a degree of longitude is half as wide
        // on the map as a degree of latitude is tall.
        val north = parseCoverageMap("c NN\nr 1000 6000 20 0 0 20 -20 0")
        // 0.3° of longitude east of it is 0.15° as the map draws it: within a tolerance of 0.2.
        assertEquals("NN", hitArea(north, 10.5, 60.1, tolerance = 0.2)?.key)
        // 0.5° of longitude east is 0.25°: beside it, outside the tolerance.
        assertNull(hitArea(north, 10.7, 60.1, tolerance = 0.2))
        // North of it the tolerance is in degrees of latitude as before.
        assertEquals("NN", hitArea(north, 10.1, 60.35, tolerance = 0.2)?.key)
        assertNull(hitArea(north, 10.1, 60.45, tolerance = 0.2))
    }

    @Test
    fun placesBesideTheAntimeridianAreFoundInTheirCountry() {
        // Russia's outline is split at 180°: Chukotka lies west of it, the rest east.
        assertEquals("RU", mapPlaceAt(real, 66.0, -175.0).first)
        assertEquals("RU", mapPlaceAt(real, 62.0, 130.0).first)
        assertEquals("US", mapPlaceAt(real, 64.8, -147.7).first)
        assertEquals("FJ", mapPlaceAt(real, -17.8, 178.0).first)
        // No ring jumps across the map from one side to the other (it would be drawn as a band across the world).
        for (area in real.areas) for (ring in area.rings) for (i in 2 until ring.size step 2) {
            assertTrue(area.key, Math.abs(ring[i] - ring[i - 2]) < 180.0)
        }
    }

    @Test
    fun oneFingerIsThePagesTwoFingersMoveTheMap() {
        val slop = 8f
        // A finger that rests or moves a little: not decided yet (a tap or a double tap may follow).
        assertEquals(MapGesture.Undecided, mapGestureStep(MapGesture.Undecided, 1, 0f, slop))
        assertEquals(MapGesture.Undecided, mapGestureStep(MapGesture.Undecided, 1, 8f, slop))
        // One finger beyond the slop: the page scrolls (or the pager swipes), the map shows its hint.
        assertEquals(MapGesture.OneFinger, mapGestureStep(MapGesture.Undecided, 1, 9f, slop))
        // A second finger before that: the map moves and zooms.
        assertEquals(MapGesture.Transform, mapGestureStep(MapGesture.Undecided, 2, 3f, slop))
        // A second finger once the page scrolls does not take the map over.
        assertEquals(MapGesture.OneFinger, mapGestureStep(MapGesture.OneFinger, 2, 30f, slop))
        // One finger lifted in a pinch: the map keeps it to the end.
        assertEquals(MapGesture.Transform, mapGestureStep(MapGesture.Transform, 1, 40f, slop))
        // All fingers up while undecided: nothing.
        assertEquals(MapGesture.Undecided, mapGestureStep(MapGesture.Undecided, 0, 0f, slop))
    }
}
