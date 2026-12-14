package io.github.jnbp.nextstop.data

import java.io.IOException
import java.time.OffsetDateTime
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The official VBB Fahrinfo API (HAFAS ReST 2.53) read from small hand-made answers that follow
 * the VBB's documentation (opendatavbb.github.io/hafas-api-doku): stations by their number
 * (mainMastExtId) although the answers name stop points, live times, platforms, cancellations,
 * messages, polylines, errors - and the access id in no line that leaves the source.
 * Nothing here asks a server; [ID] is made up.
 */
class VbbHafasSourceTest {
    private val asked = ArrayList<String>()

    private fun source(vararg answers: Pair<String, VbbAnswer>): VbbHafasSource =
        VbbHafasSource(ID, VbbHafasSource.TEST_URL) { url ->
            asked.add(url)
            answers.firstOrNull { (service, _) -> url.startsWith(VbbHafasSource.TEST_URL + "/" + service + "?") }?.second
                ?: throw IOException("no fixture for $url")
        }

    private fun ok(body: String) = VbbAnswer(200, body, "application/json; charset=UTF-8", "req-1")

    @Test
    fun searchNamesStationsByTheirNumberAndKeepsPlaces() = runBlocking {
        val found = source("location.name" to ok(LOCATIONS)).searchStops("Zoologischer Garten", 5)
        assertEquals(listOf("900023201", "900023172"), found.filter { it.kind == PlaceKind.Stop }.map { it.id })
        assertEquals("S+U Zoologischer Garten Bhf (Berlin)", found[0].name)
        assertEquals(setOf("suburban", "subway", "bus", "express", "regional"), found[0].products)
        val poi = found.single { it.kind == PlaceKind.Poi }
        assertEquals("Berlin, Zoologischer Garten (Eingang)", poi.name)
        assertEquals(52.5079, poi.latitude!!, 1e-6)
        val url = asked.single()
        assertTrue(url.startsWith("https://vbb.demo.hafas.cloud/api/fahrinfo/latest/location.name?accessId=$ID&format=json&"))
        assertTrue("input=Zoologischer+Garten" in url)
        assertTrue("withProducts=0" in url)
    }

    @Test
    fun nearbyStopPointsBecomeOneStationEach() = runBlocking {
        val near = source("location.nearbystops" to ok(NEARBY)).nearbyStops(52.521508, 13.411267, 4)
        // Two platforms of Alexanderplatz (300…) are one station (900100003); the tram stop is its own.
        assertEquals(listOf("900100003", "900100026"), near.map { it.id })
        assertEquals(3, near[0].distanceMeters)
        assertEquals(setOf("suburban", "subway", "regional", "bus"), near[0].products)
    }

    @Test
    fun departuresCarryLiveTimePlatformCancellationAndMessages() = runBlocking {
        val board = source("departureBoard" to ok(DEPARTURES)).departures("900100003", 5, PRODUCT_KEYS.toSet(), OffsetDateTime.parse("2026-12-02T09:45:00+01:00"))
        assertEquals(2, board.size)
        val tram = board[0]
        assertEquals("M4", tram.line)
        assertEquals("tram", tram.product)
        assertEquals("S Hackescher Markt", tram.direction)
        assertEquals(OffsetDateTime.parse("2026-12-02T09:46:00+01:00"), tram.plannedTime)
        assertEquals(OffsetDateTime.parse("2026-12-02T09:52:00+01:00"), tram.time)
        assertEquals(360, tram.delaySeconds)
        assertEquals("Pos. 15", tram.platform)
        assertEquals("1|76836|0|86|2122026", tram.tripId)
        assertFalse(tram.cancelled)
        assertEquals("Bauarbeiten.", tram.warnings.single().summary)
        val train = board[1]
        assertEquals("S7", train.line)
        assertEquals("suburban", train.product)
        assertTrue(train.cancelled)
        assertEquals("4", train.platform)
        assertNull(train.delaySeconds)
        val url = asked.single()
        assertTrue("id=900100003&date=2026-12-02&time=09:45" in url)
        assertTrue("products=127" in url)
    }

    @Test
    fun aBoardWithoutDeparturesIsEmptyNotAnError() = runBlocking {
        assertTrue(source("departureBoard" to ok("""{"serverVersion":"2.53.2","dialectVersion":"2.53"}""")).departures("900100003").isEmpty())
    }

    @Test
    fun journeysCarryRidesWalksLiveDataShapesAndTheWayOn() = runBlocking {
        val from = Stop(id = "900100003", name = "S+U Alexanderplatz Bhf (Berlin)", latitude = 52.521512, longitude = 13.411267, distanceMeters = null)
        val to = Stop(id = "900023201", name = "S+U Zoologischer Garten Bhf (Berlin)", latitude = 52.506919, longitude = 13.332711, distanceMeters = null)
        val page = source("trip" to ok(TRIPS)).journeys(from, to, SearchOptions(), 3, OffsetDateTime.parse("2026-12-02T09:00:00+01:00"))
        assertEquals("3|OB|MT-earlier", page.earlierRef)
        assertEquals("3|OF|MT-later", page.laterRef)
        assertEquals(2, page.journeys.size)
        val journey = page.journeys[0]
        assertEquals("T\$A=1@O=S+U Alexanderplatz Bhf (Berlin)@L=300003234@", journey.refreshToken)
        val (ride, walk) = journey.legs
        assertEquals("S7", ride.line)
        assertEquals("suburban", ride.product)
        assertFalse(ride.walking)
        assertEquals("S Potsdam Hauptbahnhof", ride.direction)
        // The platforms (300…) are named by their stations (900…).
        assertEquals("900100003", ride.fromPlace?.id)
        assertEquals("900023201", ride.toPlace?.id)
        assertEquals(OffsetDateTime.parse("2026-12-02T09:04:00+01:00"), ride.plannedDeparture)
        assertEquals(OffsetDateTime.parse("2026-12-02T09:06:00+01:00"), ride.departure)
        assertEquals(OffsetDateTime.parse("2026-12-02T09:19:00+01:00"), ride.arrival)
        assertTrue(ride.realtime)
        assertEquals("4", ride.departurePlatform)
        assertEquals("3", ride.plannedDeparturePlatform)
        assertEquals("5", ride.arrivalPlatform)
        assertEquals("1|4700|0|86|2122026|C:B", ride.tripId)
        assertFalse(ride.cancelled)
        assertEquals(listOf(52.521512 to 13.411267, 52.5145 to 13.3501, 52.506919 to 13.332711), ride.path)
        val warning = ride.warnings.single()
        assertEquals("Bauarbeiten.", warning.summary)
        assertEquals("Zwischen Tiergarten und Zoologischer Garten nur ein Gleis.\nBitte mehr Zeit einplanen.", warning.text)
        assertEquals("HIM_FREETEXT_1", warning.id)
        assertEquals(OffsetDateTime.parse("2026-12-09T19:25:00+01:00"), warning.validUntil)
        assertTrue(walk.walking)
        assertNull(walk.line)
        assertEquals(120, walk.walkMeters)
        assertEquals(listOf(52.506919 to 13.332711, 52.5072 to 13.3321), walk.path)
        // The second journey's ride is cancelled.
        assertTrue(page.journeys[1].legs.single().cancelled)
        val url = asked.single()
        assertTrue("originId=900100003&destId=900023201" in url)
        assertTrue("date=2026-12-02&time=09:00" in url)
        assertTrue("poly=1" in url && "trafficMessages=1" in url && "numF=3" in url)
        // The VBB documents minChangeTime as broken: it is not sent.
        assertFalse("minChangeTime" in url)
    }

    @Test
    fun noResultIsAnEmptyPageAlthoughItCarriesAnErrorCode() = runBlocking {
        val from = Stop(id = "900100003", name = "A", latitude = 52.52, longitude = 13.41, distanceMeters = null)
        val to = Stop(id = "900023201", name = "B", latitude = 52.5, longitude = 13.33, distanceMeters = null)
        val page = source("trip" to ok("""{"errorCode":"SVC_NO_RESULT","errorText":"no result found"}""")).journeys(from, to, SearchOptions())
        assertTrue(page.journeys.isEmpty())
    }

    @Test
    fun theCourseOfARunHasItsStopsTimesAndWay() = runBlocking {
        val course = source("journeyDetail" to ok(DETAIL)).tripCourse("1|1954|5|86|2122026")
        assertEquals("S3", course.line)
        assertEquals("suburban", course.product)
        assertEquals("S Spandau Bhf (Berlin)", course.direction)
        assertEquals(listOf("S Erkner Bhf", "S Wilhelmshagen (Berlin)", "S+U Alexanderplatz Bhf (Berlin)"), course.stops.map { it.name })
        assertEquals("900100003", course.stops[2].place?.id)
        assertEquals(OffsetDateTime.parse("2026-12-02T09:17:00+01:00"), course.stops[1].plannedDeparture)
        assertEquals(OffsetDateTime.parse("2026-12-02T09:19:00+01:00"), course.stops[1].departure)
        assertEquals(120, course.stops[1].delaySeconds)
        assertEquals(2, course.path.size)
        assertTrue("id=1%7C1954%7C5%7C86%7C2122026" in asked.single())
    }

    @Test
    fun aRefusedIdFailsWithoutRepeatingIt() = runBlocking {
        // The server names the id in its text: "access denied for <id> on departureBoard".
        val denied = VbbAnswer(401, """{"serverVersion":"2.53.2","dialectVersion":"2.53","errorCode":"API_AUTH","errorText":"access denied for $ID on departureBoard identified by departureBoard"}""", "application/json")
        val error = try {
            source("departureBoard" to denied).departures("900100003")
            null
        } catch (e: VbbApiException) {
            e
        }!!
        assertEquals(401, error.status)
        assertEquals("API_AUTH", error.errorCode)
        assertEquals("access denied for [key] on departureBoard identified by departureBoard", error.errorText)
        assertFalse(ID in error.toString())
    }

    @Test
    fun errorsAsXmlAndPagesOfTheWebServerAreFailuresOfTheSource() {
        // Found before the format was read: XML although JSON was asked for.
        val xml = VbbAnswer(400, """<Error serverVersion="2.53.2" dialectVersion="2.53" errorCode="API_PARAM" errorText="Missing value for required param accessId" requestId="default-request-id" xmlns="http://hacon.de/hafas/proxy/hafas-proxy"/>""", "application/xml")
        assertEquals("API_PARAM" to "Missing value for required param accessId", vbbError(xml.body))
        val param = try {
            vbbRoot(xml, ID)
            null
        } catch (e: VbbApiException) {
            e
        }!!
        assertEquals(400, param.status)
        // A path with a version number: the web server's 404, which must not count as "nothing found".
        val page = try {
            vbbRoot(VbbAnswer(404, "<html><body>Not Found</body></html>", "text/html"), ID)
            null
        } catch (e: VbbApiException) {
            e
        }!!
        assertEquals(404, page.status)
        assertNull(page.errorCode)
        // Not the HttpStatusException whose 404 means "nothing found" to the chain of sources.
        assertTrue((page as Exception) !is HttpStatusException)
        // A page with status 200 is no answer either.
        val notJson = try {
            vbbRoot(VbbAnswer(200, "<html></html>", "text/html"), ID)
            false
        } catch (e: IOException) {
            true
        }
        assertTrue(notJson)
    }

    @Test
    fun aFailedConnectionThatNamesTheAddressIsScrubbed() = runBlocking {
        val failing = VbbHafasSource(ID, VbbHafasSource.TEST_URL) { url -> throw java.io.FileNotFoundException(url) }
        val said = try {
            failing.searchStops("Alexanderplatz")
            ""
        } catch (e: IOException) {
            e.toString()
        }
        assertTrue(said.isNotEmpty())
        assertFalse(ID in said)
        assertTrue("accessId=[key]" in said)
    }

    @Test
    fun theAccessIdIsInNoLogLineReportOrCheck() {
        val url = "https://vbb.demo.hafas.cloud/api/fahrinfo/latest/trip?accessId=$ID&format=json&originId=900100003"
        // Requests as they are logged, the bug report, and any line of the log.
        assertEquals("https://vbb.demo.hafas.cloud/api/fahrinfo/latest/trip?accessId=[key]&format=json&originId=900100003", loggableRequest(url))
        assertFalse(ID in DiagRedaction(emptyList(), emptyList()).redact("failed: $url"))
        assertFalse(ID in DiagRedaction(listOf(ID), emptyList()).redact("access denied for $ID on trip"))
        assertEquals("access denied for [key] on trip", vbbScrub("access denied for $ID on trip", ID))
        assertEquals("x?accessId=[key]&a=1", vbbScrub("x?accessId=something-else&a=1", ID))
        LogSecrets.clear()
        try {
            LogSecrets.note(ID)
            assertEquals("denied for [key]", LogSecrets.scrub("denied for $ID"))
            DiagLog.clear()
            DiagLog.w("Test", IOException("java.io.FileNotFoundException: $url")) { "board failed for $ID" }
            val lines = DiagLog.lines()
            assertTrue(lines.isNotEmpty())
            assertTrue(lines.none { ID in it })
            assertTrue(lines.any { "accessId=[key]" in it })
        } finally {
            LogSecrets.clear()
            DiagLog.clear()
        }
        // An id that was never noted still does not pass as a parameter.
        DiagLog.w("Test") { "asked $url" }
        assertTrue(DiagLog.lines().none { ID in it })
        DiagLog.clear()
    }

    @Test
    fun polylinesAreReadFlatWithHeightsAndAsDifferences() {
        assertEquals(listOf(52.5 to 13.4, 52.6 to 13.5), vbbPolyline(JSONObject("""{"dim":2,"delta":false,"crd":[13.4,52.5,13.5,52.6]}""")))
        assertEquals(listOf(52.5 to 13.4, 52.6 to 13.5), vbbPolyline(JSONObject("""{"dim":3,"crd":[13.4,52.5,34.0,13.5,52.6,35.0]}""")))
        val delta = vbbPolyline(JSONObject("""{"delta":true,"crd":[13.4,52.5,0.25,0.5]}"""))
        assertEquals(2, delta.size)
        assertEquals(53.0, delta[1].first, 1e-9)
        assertEquals(13.65, delta[1].second, 1e-9)
        assertTrue(vbbPolyline(JSONObject("{}")).isEmpty())
    }

    @Test
    fun theAccessCheckSaysOkWithTwoRequests() = runBlocking {
        val result = vbbAccessCheck(source("location.name" to ok(LOCATIONS), "departureBoard" to ok(DEPARTURES)), testSystem = true)
        assertTrue(result.ok)
        assertEquals(2, asked.size)
        assertTrue("departureBoard?" in asked[1] && "id=900023201" in asked[1])
        val text = result.text()
        assertTrue(text.startsWith("VBB-Zugang · vbb.demo.hafas.cloud (Testsystem)"))
        assertTrue("OK · HTTP 200 · 3 Einträge" in text)
        assertTrue("OK · HTTP 200 · 2 Einträge" in text)
        assertTrue("Server 2.53.2 · Dialekt 2.53" in text)
        assertTrue("X-Request-ID: req-1" in text)
        assertTrue("Der Zugang funktioniert." in text)
        assertFalse(ID in text)
        assertFalse("accessId" in text)
    }

    @Test
    fun theAccessCheckShowsARefusalOnceAndWithoutTheId() = runBlocking {
        val denied = VbbAnswer(401, """{"serverVersion":"2.53.2","dialectVersion":"2.53","errorCode":"API_AUTH","errorText":"access denied for $ID on location.name identified by location.name"}""", "application/json", "req-9")
        val result = vbbAccessCheck(source("location.name" to denied), testSystem = true)
        assertFalse(result.ok)
        // The board is not asked after a refusal.
        assertEquals(1, asked.size)
        val text = result.text()
        assertTrue("FEHLER · HTTP 401 · API_AUTH" in text)
        assertTrue("access denied for [key] on location.name" in text)
        assertTrue("nicht freigeschaltet" in text)
        assertFalse(ID in text)
    }

    @Test
    fun theAccessCheckTellsAWrongAddressFromAWrongId() = runBlocking {
        // The demo system answers an unknown path with an empty 401, the production system with the web server's 404.
        val empty = vbbAccessCheck(source("location.name" to VbbAnswer(401, "", null)), testSystem = true).text()
        assertTrue("FEHLER · HTTP 401" in empty)
        assertTrue("vbbBaseUrl muss auf …/api/fahrinfo/latest enden" in empty)
        asked.clear()
        val unreachable = vbbAccessCheck(VbbHafasSource(ID, VbbHafasSource.TEST_URL) { url -> throw java.net.UnknownHostException("vbb.demo.hafas.cloud") }, testSystem = true).text()
        assertTrue("keine Antwort" in unreachable)
        assertTrue("UnknownHostException" in unreachable)
        assertFalse(ID in unreachable)
    }

    private companion object {
        // Made up; no access id of anyone.
        const val ID = "made-up-test-id-0000"

        const val LOCATIONS = """{
          "stopLocationOrCoordLocation": [
            {"StopLocation": {"id": "A=1@O=S+U Zoologischer Garten Bhf (Berlin)@X=13332711@Y=52506919@U=86@L=900023201@p=1@",
              "extId": "900023201", "name": "S+U Zoologischer Garten Bhf (Berlin)", "lon": 13.332711, "lat": 52.506919,
              "weight": 24772, "products": 107, "isMainMast": true, "altId": ["A×de:11000:900023201"]}},
            {"StopLocation": {"extId": "900023172", "name": "S+U Zoologischer Garten/Jebensstr. (Berlin)", "lon": 13.3321, "lat": 52.5072, "products": 8, "isMainMast": true}},
            {"CoordLocation": {"id": "A=4@O=Berlin, Zoologischer Garten (Eingang)@X=13337000@Y=52507900@", "name": "Berlin, Zoologischer Garten (Eingang)", "type": "POI", "lon": 13.337, "lat": 52.5079}}
          ],
          "serverVersion": "2.53.2", "dialectVersion": "2.53"
        }"""

        const val NEARBY = """{
          "stopLocationOrCoordLocation": [
            {"StopLocation": {"extId": "300003233", "name": "S+U Alexanderplatz Bhf (Berlin)", "lon": 13.411223, "lat": 52.521517, "dist": 3,
              "products": 65, "hasMainMast": true, "mainMastExtId": "900100003"}},
            {"StopLocation": {"extId": "300003234", "name": "S+U Alexanderplatz Bhf (Berlin)", "lon": 13.4113, "lat": 52.5216, "dist": 10,
              "products": 10, "hasMainMast": true, "mainMastExtId": "900100003"}},
            {"StopLocation": {"extId": "300306026", "name": "S+U Alexanderplatz Bhf/Gontardstr. (Berlin)", "lon": 13.411339, "lat": 52.521032, "dist": 55,
              "products": 4, "hasMainMast": true, "mainMast": {"extId": "900100026", "name": "S+U Alexanderplatz Bhf/Gontardstr. (Berlin)"}}}
          ]
        }"""

        const val DEPARTURES = """{
          "Departure": [
            {"name": "M4", "type": "ST", "stop": "S+U Alexanderplatz Bhf/Gontardstr. (Berlin)", "stopExtId": "300306026", "mainMastExtId": "900100026",
              "lon": 13.411339, "lat": 52.521032, "time": "09:46:00", "date": "2026-12-02", "rtTime": "09:52:00", "rtDate": "2026-12-02",
              "prognosisType": "PROGNOSED", "track": "Pos. 15", "direction": "S Hackescher Markt", "reachable": true, "JourneyStatus": "P",
              "JourneyDetailRef": {"ref": "1|76836|0|86|2122026"},
              "ProductAtStop": {"name": "M4", "displayNumber": "M4", "line": "M4", "catOut": "Tram", "cls": "4", "operatorCode": "BVG", "operator": "Berliner Verkehrsbetriebe"},
              "Messages": {"Message": [{"id": "HIM_FREETEXT_1", "act": true, "head": "Bauarbeiten.", "text": "Umleitung."}]},
              "Notes": {"Note": [{"key": "bf", "type": "A", "value": "barrierefrei", "priority": 920}]}},
            {"name": "S7", "type": "ST", "stop": "S+U Alexanderplatz Bhf (Berlin)", "stopExtId": "300003234", "mainMastExtId": "900100003",
              "time": "09:48:00", "date": "2026-12-02", "track": "4", "direction": "S Potsdam Hauptbahnhof", "cancelled": true,
              "JourneyDetailRef": {"ref": "1|4700|0|86|2122026"},
              "ProductAtStop": {"name": "S7", "line": "S7", "catOut": "S", "cls": "1", "operatorCode": "DBS"}}
          ],
          "serverVersion": "2.53.2", "dialectVersion": "2.53", "planRtTs": "2026-12-02T09:49:24.000+01:00"
        }"""

        const val TRIPS = """{
          "Trip": [
            {"idx": 0, "tripId": "C-0", "duration": "PT17M",
              "LegList": {"Leg": [
                {"type": "JNY", "name": "S7", "direction": "S Potsdam Hauptbahnhof", "duration": "PT13M",
                  "Origin": {"name": "S+U Alexanderplatz Bhf (Berlin)", "type": "ST", "extId": "300003234", "mainMastExtId": "900100003",
                    "lon": 13.411267, "lat": 52.521512, "time": "09:04:00", "date": "2026-12-02", "rtTime": "09:06:00", "rtDate": "2026-12-02",
                    "track": "3", "rtTrack": "4"},
                  "Destination": {"name": "S+U Zoologischer Garten Bhf (Berlin)", "type": "ST", "extId": "300023205", "mainMastExtId": "900023201",
                    "lon": 13.332711, "lat": 52.506919, "time": "09:17:00", "date": "2026-12-02", "rtTime": "09:19:00", "rtDate": "2026-12-02", "track": "5"},
                  "JourneyDetailRef": {"ref": "1|4700|0|86|2122026|C:B"},
                  "Product": [{"name": "S7", "line": "S7", "catOut": "S", "cls": "1", "operatorCode": "DBS"}],
                  "Messages": {"Message": [{"id": "HIM_FREETEXT_1", "act": true, "head": "Bauarbeiten.",
                    "text": "Zwischen Tiergarten und Zoologischer Garten nur ein Gleis.<br/>Bitte mehr Zeit einplanen.",
                    "sDate": "2026-12-02", "sTime": "06:47:00", "eDate": "2026-12-09", "eTime": "19:25:00"},
                    {"id": "HIM_FREETEXT_2", "act": false, "head": "Abgelaufen."}]},
                  "Notes": {"Note": [{"key": "FB", "type": "A", "value": "Fahrradmitnahme möglich"}, {"key": "bf", "type": "A", "value": "barrierefrei"}]},
                  "PolylineGroup": {"polylineDesc": [{"dim": 2, "delta": false, "crd": [13.411267, 52.521512, 13.3501, 52.5145, 13.332711, 52.506919]}]}},
                {"type": "WALK", "name": "Fußweg", "dist": 120, "duration": "PT2M",
                  "Origin": {"name": "S+U Zoologischer Garten Bhf (Berlin)", "type": "ST", "extId": "300023205", "mainMastExtId": "900023201",
                    "lon": 13.332711, "lat": 52.506919, "time": "09:19:00", "date": "2026-12-02"},
                  "Destination": {"name": "S+U Zoologischer Garten/Jebensstr. (Berlin)", "type": "ST", "extId": "300023172", "mainMastExtId": "900023172",
                    "lon": 13.3321, "lat": 52.5072, "time": "09:21:00", "date": "2026-12-02"},
                  "GisRoute": {"dist": 120, "polylineGroup": {"polylineDesc": [{"dim": 2, "delta": false, "crd": [13.332711, 52.506919, 13.3321, 52.5072]}]}}}
              ]},
              "ctxRecon": "T${'$'}A=1@O=S+U Alexanderplatz Bhf (Berlin)@L=300003234@", "checksum": "c1"},
            {"idx": 1, "tripId": "C-1",
              "LegList": {"Leg": [
                {"type": "JNY", "name": "S5", "direction": "S Westkreuz (Berlin)", "cancelled": true,
                  "Origin": {"name": "S+U Alexanderplatz Bhf (Berlin)", "extId": "300003233", "mainMastExtId": "900100003", "time": "09:14:00", "date": "2026-12-02"},
                  "Destination": {"name": "S+U Zoologischer Garten Bhf (Berlin)", "extId": "300023205", "mainMastExtId": "900023201", "time": "09:27:00", "date": "2026-12-02"},
                  "Product": [{"name": "S5", "line": "S5", "catOut": "S", "cls": "1"}]}
              ]},
              "ctxRecon": "T${'$'}second"}
          ],
          "scrB": "3|OB|MT-earlier", "scrF": "3|OF|MT-later", "serverVersion": "2.53.2", "dialectVersion": "2.53"
        }"""

        const val DETAIL = """{
          "ref": "1|1954|5|86|2122026|C:B", "dayOfOperation": "2026-12-02", "JourneyStatus": "P",
          "Directions": {"Direction": [{"value": "S Spandau Bhf (Berlin)", "flag": "1", "routeIdxFrom": 0, "routeIdxTo": 29}]},
          "Product": [{"name": "S3", "line": "S3", "catOut": "S", "cls": "1", "operatorCode": "DBS"}],
          "Stops": {"Stop": [
            {"name": "S Erkner Bhf", "extId": "300269032", "mainMastExtId": "900310004", "routeIdx": 0, "lon": 13.752, "lat": 52.428,
              "depTime": "09:14:00", "depDate": "2026-12-02", "rtDepTime": "09:14:00", "rtDepDate": "2026-12-02", "depTrack": "32"},
            {"name": "S Wilhelmshagen (Berlin)", "extId": "300268001", "mainMastExtId": "900183001", "routeIdx": 1, "lon": 13.72, "lat": 52.438,
              "arrTime": "09:17:00", "arrDate": "2026-12-02", "depTime": "09:17:00", "depDate": "2026-12-02",
              "rtDepTime": "09:19:00", "rtDepDate": "2026-12-02", "arrTrack": "1"},
            {"name": "S+U Alexanderplatz Bhf (Berlin)", "extId": "300003234", "mainMastExtId": "900100003", "routeIdx": 17, "lon": 13.411267, "lat": 52.521512,
              "arrTime": "09:52:00", "arrDate": "2026-12-02"}
          ]},
          "PolylineGroup": {"polylineDesc": [{"crd": [13.752, 52.428, 13.411267, 52.521512]}]}
        }"""
    }
}
