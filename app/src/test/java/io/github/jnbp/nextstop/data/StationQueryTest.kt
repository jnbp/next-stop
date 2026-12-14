package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r62: a station typed with its sign ("S Adlershof") lists the station as a stop first, and the
 * same place is not listed twice. The shape is the one the UI walkthrough recorded on 7 Dec 2026
 * (03-destination-results): no stop row at all, but "S Adlershof | 12489 Berlin, Adlershof" twice
 * from OpenStreetMap (Photon: the bus stop signs of the station, highway=bus_stop, one per
 * direction) and "S Adlershof/Franz-Ehrlich-Straße", while the provider's stop is
 * "S Adlershof (Berlin)" (id and position as BVG sends them in its journeys). The positions of the
 * bus stop signs are those of the bundled station data (osm-berlin.json, stop area S Adlershof).
 */
class StationQueryTest {
    private val stop = Stop("bvg:900193002", "S Adlershof (Berlin)", 52.435104, 13.54055, null, setOf("suburban", "tram", "bus"))

    private fun busStopSign(id: String, latitude: Double, longitude: Double) = Stop(
        "osm:N$id", "S Adlershof", latitude, longitude, null,
        kind = PlaceKind.Address, postcode = "12489", areas = listOf("Adlershof", "Berlin"), detail = "12489 Berlin, Adlershof",
    )

    private val signA = busStopSign("1", 52.435296, 13.540561)
    private val signB = busStopSign("2", 52.43513, 13.540781)
    private val corner = Stop(
        "osm:N3", "S Adlershof/Franz-Ehrlich-Straße", 52.434018, 13.539401, null,
        kind = PlaceKind.Address, postcode = "12489", areas = listOf("Berlin-Adlershof"), detail = "12489 Berlin-Adlershof",
    )
    private val shops = (1..6).map { Stop("osm:W$it", "Adlershof Shop $it", 52.43 + it / 1000.0, 13.55, null, kind = PlaceKind.Poi, detail = "Berlin") }

    @Test
    fun theStopAnswersItsSignedNameAtLeastAsWellAsAPlaceOfThatName() {
        val query = searchTokens("S Adlershof")
        val stopScore = placeScore(query, stop, null)
        val signScore = placeScore(query, signA, null)
        // Before r62 the stop scored below zero (its short name "Adlershof" lacks the "S").
        assertTrue("stop $stopScore", stopScore >= 0.0)
        assertTrue("stop $stopScore vs place $signScore", stopScore > signScore)
        assertTrue(placeScore(searchTokens("U Alt-Tegel"), Stop("bvg:1", "U Alt-Tegel (Berlin)", 52.589, 13.283, null), null) >= 0.0)
        // The plain name still finds it.
        assertTrue(placeScore(searchTokens("Adlershof"), stop, null) >= 0.0)
    }

    @Test
    fun theStationIsNotCutOffByPlacesOfItsName() {
        // As the search hands them on: places first (OpenStreetMap answered), the provider's stop last.
        val found = listOf(signA, signB, corner) + shops + stop
        val listed = withoutStationPlaces(rankPlaces("S Adlershof", found, near = null, region = 52.52 to 13.40)).take(8)
        assertEquals(stop, listed.first())
        val sections = searchSections(instant = emptyList(), found = listed)
        assertEquals(listOf(stop), sections.local)
        // The bus stop signs of the station are the station: not listed as places beside it.
        assertTrue(sections.places.none { it.name == "S Adlershof" })
        assertTrue(corner in sections.places)
    }

    @Test
    fun oneSpotFoundTwiceShowsOnce() {
        // Without the stop: two places of one name a few metres apart are one.
        val listed = withoutStationPlaces(listOf(signA, signB, corner))
        assertEquals(listOf(signA, corner), listed)
        // Places of one name far apart stay.
        val far = busStopSign("9", 52.50, 13.40)
        assertEquals(listOf(signA, far), withoutStationPlaces(listOf(signA, far)))
    }

    @Test
    fun photonBusStopSignsAreNoPlaces() {
        val body = """{"features":[
            {"geometry":{"coordinates":[13.540561,52.435296]},"properties":{"osm_type":"N","osm_id":1,"osm_key":"highway","osm_value":"bus_stop","name":"S Adlershof","postcode":"12489","city":"Berlin","district":"Adlershof"}},
            {"geometry":{"coordinates":[13.540781,52.43513]},"properties":{"osm_type":"N","osm_id":2,"osm_key":"highway","osm_value":"bus_stop","name":"S Adlershof","postcode":"12489","city":"Berlin","district":"Adlershof"}},
            {"geometry":{"coordinates":[13.5458,52.4312]},"properties":{"osm_type":"W","osm_id":3,"osm_key":"highway","osm_value":"residential","name":"Adlershofer Weg","postcode":"12489","city":"Berlin","district":"Adlershof"}}
        ]}"""
        val places = parsePhoton(body, german = true)
        assertEquals(listOf("Adlershofer Weg"), places.map { it.name })
    }
}
