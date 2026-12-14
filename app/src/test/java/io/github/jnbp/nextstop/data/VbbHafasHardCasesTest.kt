package io.github.jnbp.nextstop.data

import java.io.IOException
import java.time.OffsetDateTime
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The official VBB API, the harder cases: a made-up access id pushed through every path that
 * could carry it (failures that are no IOException, causes, texts of the server, the log and its
 * sink, the bug report, the access check), and answers as the VBB's documentation shows them but
 * leaner than a full one: stop points without their mainMastExtId, times without a date, the
 * change inside a station as a walk leg, the night the clocks go back. Nothing here asks a server.
 */
class VbbHafasHardCasesTest {
    private fun src(id: String = ID, transport: VbbTransport) = VbbHafasSource(id, VbbHafasSource.TEST_URL, transport)
    private fun ok(body: String) = VbbAnswer(200, body, "application/json; charset=UTF-8", "req-1")
    private fun clean(text: String, id: String = ID) {
        assertFalse("id in: $text", id in text)
        assertFalse("encoded id in: $text", java.net.URLEncoder.encode(id, "UTF-8") in text)
        assertFalse("%20-encoded id in: $text", java.net.URLEncoder.encode(id, "UTF-8").replace("+", "%20") in text)
    }

    private fun chain(e: Throwable): String = generateSequence(e) { it.cause }.take(10).joinToString(" <- ") { it.toString() } +
        e.suppressed.joinToString("") { " ~ $it" }

    // ---- 2. secret sinks -------------------------------------------------------------------------

    @Test
    fun s01_ioFailureNamingTheAddress() = runBlocking {
        val said = runCatching { src { url -> throw java.io.FileNotFoundException(url) }.departures("900100003", 5, PRODUCT_KEYS.toSet(), null) }.exceptionOrNull()!!
        clean(chain(said)); clean(said.stackTraceToString())
    }

    @Test
    fun s02_runtimeFailureNamingTheAddress() = runBlocking {
        // Not an IOException: e.g. IllegalArgumentException("unexpected url: …") of an HTTP stack.
        val said = runCatching { src { url -> throw IllegalArgumentException("unexpected url: $url") }.searchStops("x", 3) }.exceptionOrNull()!!
        clean(chain(said)); clean(said.stackTraceToString())
    }

    @Test
    fun s03_failureWhoseCauseNamesTheAddress() = runBlocking {
        val said = runCatching { src { url -> throw IOException("connection failed", java.net.MalformedURLException("no protocol: $url")) }.searchStops("x", 3) }.exceptionOrNull()!!
        clean(chain(said)); clean(said.stackTraceToString())
    }

    @Test
    fun s04_theAccessCheckSurvivesAnyFailureWithoutTheId() = runBlocking {
        val result = vbbAccessCheck(src { url -> throw IllegalStateException("bad $url") }, true)
        clean(result.text())
        val echo = vbbAccessCheck(src { VbbAnswer(401, "<html>denied $ID</html>", "text/html; id=$ID", "rid-$ID") }, true)
        clean(echo.text())
    }

    @Test
    fun s05_serverTextRepeatingTheIdInAnyForm() {
        for (body in listOf(
            """{"errorCode":"API_AUTH","errorText":"access denied for $ID on departureBoard"}""",
            """{"errorCode":"API_AUTH","errorText":"access denied for ${ID.lowercase()} on trip"}""",
            """{"errorCode":"API_AUTH","errorText":"access denied for ${ID.take(12)} on trip"}""",
            """<Error errorCode="API_AUTH" errorText="access denied for $ID on trip"/>""",
        )) {
            val e = runCatching { vbbRoot(VbbAnswer(401, body), ID) }.exceptionOrNull() as VbbApiException
            val all = e.toString() + "|" + e.errorText
            clean(all); assertFalse(all, ID.lowercase() in all); assertFalse(all, ID.take(12) in all)
        }
    }

    @Test
    fun s06_anIdWithSignsAnAddressEncodes() = runBlocking {
        val odd = "ab+cd/ef=gh ij&kl"
        val said = runCatching { src(odd) { url -> throw java.io.FileNotFoundException(url) }.searchStops("x", 3) }.exceptionOrNull()!!
        clean(chain(said), odd)
        val url = "https://vbb.demo.hafas.cloud/api/fahrinfo/latest/trip?format=json&accessId=" + java.net.URLEncoder.encode(odd, "UTF-8") + "&originId=1"
        clean(loggableRequest(url), odd)
        LogSecrets.clear(); DiagLog.clear()
        try {
            LogSecrets.note(odd)
            // Without the parameter's name: only the noted value can catch it.
            DiagLog.w("Probe") { "redirected to /x/" + java.net.URLEncoder.encode(odd, "UTF-8") + "/y and /x/" + java.net.URLEncoder.encode(odd, "UTF-8").replace("+", "%20") }
            DiagLog.lines().forEach { clean(it, odd) }
        } finally { LogSecrets.clear(); DiagLog.clear() }
    }

    @Test
    fun s07_logRingAndSinkWithErrorAndCause() {
        val url = "${VbbHafasSource.TEST_URL}/trip?accessId=$ID&format=json"
        val seen = ArrayList<String>()
        val before = DiagLog.sink
        LogSecrets.clear(); DiagLog.clear()
        try {
            LogSecrets.note(ID)
            DiagLog.sink = DiagSink { _, _, message, error -> seen.add(message + " || " + (error?.stackTraceToString() ?: "")) }
            DiagLog.w("Probe", IOException("failed $url")) { "top names it, id $ID" }
            DiagLog.w("Probe", IOException("clean top", IllegalStateException("cause names $url and $ID"))) { "cause names it" }
            DiagLog.e("Crash", RuntimeException("wrapper", IOException("x $ID"))) { "uncaught exception in thread main" }
            (DiagLog.lines() + seen).forEach { clean(it) }
            assertEquals(3, seen.size)
        } finally { DiagLog.sink = before; LogSecrets.clear(); DiagLog.clear() }
    }

    @Test
    fun s08_bugReportAndCrashText() {
        val url = "${VbbHafasSource.TEST_URL}/trip?accessId=$ID&format=json"
        val crash = RuntimeException("boom $url", IOException("inner $ID")).stackTraceToString()
        val input = DiagReportInput(time = 0L, note = "it said $ID", about = listOf("a" to "b"), settings = listOf("Own VBB key" to "true"), crash = crash, log = listOf("W Probe asked $url", "W Probe denied for $ID"))
        clean(diagReportText(input, DiagRedaction(listOf(ID), emptyList())))
        // The crash text as written to the device (shown unredacted in the developer options): what LogSecrets does to it.
        LogSecrets.clear()
        try { LogSecrets.note(ID); clean(LogSecrets.scrub(crash)) } finally { LogSecrets.clear() }
    }

    @Test
    fun s09_choiceTextAndSourceChainLines() = runBlocking {
        val choice = SourceChoice(vbbAccessId = ID, builtInVbbAccessId = ID, vbbBaseUrl = VbbHafasSource.TEST_URL, vbbTestOn = true)
        clean(choice.toString())
        DiagLog.clear(); LogSecrets.clear()
        val wasVerbose = DiagLog.verbose
        DiagLog.verbose = true
        try {
            val vbb = src { url -> if ("departureBoard" in url) VbbAnswer(401, """{"errorCode":"API_AUTH","errorText":"access denied for $ID on departureBoard"}""") else throw java.net.UnknownServiceException("CLEARTEXT communication to $url not permitted") }
            val health = SourceHealth()
            val chain = SourceChain(health)
            for (block in listOf<suspend () -> Any?>({ vbb.departures("900100003", 5, PRODUCT_KEYS.toSet(), null) }, { vbb.searchStops("Alex", 3) })) {
                val e = runCatching { chain.first(DataSource.Bvg, listOf(Backend.Vbb)) { block() } }.exceptionOrNull()!!
                clean(chain(e)); clean(e.stackTraceToString())
            }
            assertTrue(DiagLog.lines().isNotEmpty())
            DiagLog.lines().forEach { clean(it) }
        } finally { DiagLog.verbose = wasVerbose; DiagLog.clear() }
    }

    @Test
    fun s10_everyRequestOfTheSourceLogsItsServiceOnly() = runBlocking {
        DiagLog.clear(); LogSecrets.clear()
        val wasVerbose = DiagLog.verbose
        DiagLog.verbose = true
        try {
            val vbb = src { ok("{}") }
            val a = Stop("900100003", "A", 52.52, 13.41, null); val b = Stop("900023201", "B", 52.50, 13.33, null)
            vbb.searchStops("Zoo", 3); vbb.nearbyStops(52.5, 13.4, 3); vbb.nearestPlace(52.5, 13.4)
            vbb.departures("900100003", 5, PRODUCT_KEYS.toSet(), null); vbb.arrivals("900100003", PRODUCT_KEYS.toSet(), OffsetDateTime.now(), 30)
            vbb.journeys(a, b, SearchOptions(), 3, null, null); vbb.earlierJourneys(a, b, SearchOptions(), "ctx", 3); vbb.laterJourneys(a, b, SearchOptions(), "ctx", 3)
            vbb.refreshJourney("tok", true, true); runCatching { vbb.tripCourse("1|2|3") }
            val lines = DiagLog.lines()
            assertTrue(lines.size >= 10)
            lines.forEach { clean(it); assertFalse(it, "accessId" in it); assertFalse(it, "hafas.cloud" in it) }
        } finally { DiagLog.verbose = wasVerbose; DiagLog.clear() }
    }

    // ---- 3. the parser against the documentation ---------------------------------------------------

    private suspend fun journeysOf(body: String): List<Journey> {
        val a = Stop("900100025", "A", 52.5163, 13.3777, null); val b = Stop("900230999", "B", 52.3906, 13.0645, null)
        return src { ok(body) }.journeys(a, b, SearchOptions(), 3, OffsetDateTime.parse("2026-12-02T09:57:00+01:00"), null).journeys
    }

    @Test
    fun p01_stationWalkBetweenTwoRidesIsOneChangeNotTwo() = runBlocking {
        val withWalk = journeysOf(trip(walk = true, mast = true)).single()
        val asGap = journeysOf(trip(walk = false, mast = true)).single()
        assertEquals(listOf(false, true, false), withWalk.legs.map { it.walking })
        val walk = withWalk.legs[1]
        assertEquals("900100001", walk.fromPlace?.id); assertEquals("900100001", walk.toPlace?.id)
        val one = journeyChangesOf(withWalk); val two = journeyChangesOf(asGap)
        assertEquals(1, one.size); assertEquals(1, two.size)
        // The time for the change is the gap between the two rides, with or without the walk leg.
        assertEquals(changeGapMinutes(two[0].arriving, two[0].next), changeGapMinutes(one[0].arriving, one[0].next))
        assertEquals(ChangeKind.SameStation, changeKind(one[0].arriving, one[0].next, one[0].walkMinutes))
        // What the change needs is the same; its category is not: with a walk leg the boundary between
        // "knapp" and "Sprint" is the walk at a brisk pace (changeBriskNeed), without one the station rule.
        assertEquals(changeNeed(two[0].arriving, two[0].next, two[0].walkMinutes), changeNeed(one[0].arriving, one[0].next, one[0].walkMinutes))
        assertEquals(listOf(Tightness.VeryRisky), journeyChangeRatings(asGap))
        assertEquals(listOf(Tightness.Risky), journeyChangeRatings(withWalk))
        assertFalse(staysOnBoard(one[0].arriving, one[0].next))
        assertEquals(withWalk.legs.size, mergeThroughRuns(withWalk).legs.size)
    }

    @Test
    fun p02_longStationWalkAndTheSprintRule() = runBlocking {
        // 314 m inside a station in 6 minutes, the next ride as the walk ends: the walk and one more are needed, never the walk twice.
        val long = journeysOf(trip(walk = true, mast = true, dist = 314, walkMinutes = 6, wait = 0)).single()
        val change = journeyChangesOf(long).single()
        assertEquals(6L, changeGapMinutes(change.arriving, change.next))
        assertEquals(7L, changeNeed(change.arriving, change.next, change.walkMinutes))
        // The same line on both sides of a station walk is not joined into one ride.
        val same = journeysOf(trip(walk = true, mast = true, secondLine = "S26")).single()
        assertEquals(3, mergeThroughRuns(same).legs.size)
        // A walk leg of no minutes between a ride and the next one a minute later: Sprint, as for a gap.
        val zero = journeysOf(trip(walk = true, mast = true, dist = 0, walkMinutes = 0, wait = 1)).single()
        assertEquals(listOf(Tightness.VeryRisky), journeyChangeRatings(zero))
    }

    @Test
    fun p03_withoutMainMastTheStationComesFromTheDhid() = runBlocking {
        val j = journeysOf(trip(walk = true, mast = false)).single()
        assertEquals("900100001", j.legs[0].toPlace?.id)
        assertEquals("900100001", j.legs[2].fromPlace?.id)
        assertEquals(ChangeKind.SameStation, journeyChangesOf(j).single().let { changeKind(it.arriving, it.next, it.walkMinutes) })
        // Neither mainMastExtId nor a DHID: the platform number stays (nothing better is known).
        assertEquals("300005612", vbbStationId(JSONObject("""{"extId":"300005612","name":"x"}""")))
        assertEquals("900100026", vbbStationId(JSONObject("""{"stopExtId":"300306026","mainMastAltId":["A×de:11000:900100026","b×BVG_100026"],"altId":["A×de:11000:900100026::1"]}""")))
        assertEquals("900245026", vbbStationId(JSONObject("""{"extId":"300245026","altId":["b×BVG_1","A×de:12072:900245026:1:1"]}""")))
        // A DHID that is no VBB number is not taken for one.
        assertEquals("300000001", vbbStationId(JSONObject("""{"extId":"300000001","altId":["A×de:11000:8011160:1:1"]}""")))
    }

    @Test
    fun p04_timesBerlinAndTheNightTheClocksGoBack() = runBlocking {
        // 31 Oct 2027: 02:30 happens twice. With the offset the answer names, the second one is told apart.
        assertEquals(OffsetDateTime.parse("2027-10-31T02:30:00+02:00"), vbbTime("2027-10-31", "02:30:00"))
        assertEquals(OffsetDateTime.parse("2027-10-31T02:30:00+01:00"), vbbTime("2027-10-31", "02:30:00", tzMinutes = 60))
        assertEquals(OffsetDateTime.parse("2027-10-31T02:30:00+02:00"), vbbTime("2027-10-31", "02:30:00", tzMinutes = 120))
        // An offset that is not Berlin's at that time is not believed.
        assertEquals(OffsetDateTime.parse("2026-12-02T09:00:00+01:00"), vbbTime("2026-12-02", "09:00:00", tzMinutes = 0))
        // 28 Mar 2027 02:30 does not exist: it is 03:30 summer time.
        assertEquals(OffsetDateTime.parse("2027-03-28T03:30:00+02:00"), vbbTime("2027-03-28", "02:30:00"))
        // A live time without its date, also over midnight, both ways.
        assertEquals(OffsetDateTime.parse("2026-12-03T00:02:00+01:00"), vbbTime(null, "00:02:00", "2026-12-02", "23:58:00"))
        assertEquals(OffsetDateTime.parse("2026-12-02T23:59:00+01:00"), vbbTime(null, "23:59:00", "2026-12-03", "00:01:00"))
        assertEquals(null, vbbTime(null, "09:00:00")); assertEquals(null, vbbTime("2026-12-02", "25:00:00")); assertEquals(null, vbbTime("x", "09:00"))
        val board = src { ok("""{"Departure":[{"name":"M4","stop":"x","stopExtId":"300306026","mainMastExtId":"900100026","time":"23:58:00","date":"2026-12-02","rtTime":"00:02:00","direction":"y","ProductAtStop":{"name":"M4","line":"M4","cls":"4"}}]}""") }
            .departures("900100026", 5, PRODUCT_KEYS.toSet(), OffsetDateTime.parse("2026-12-02T23:50:00+01:00"))
        assertEquals(OffsetDateTime.parse("2026-12-03T00:02:00+01:00"), board.single().time)
        assertEquals(240, board.single().delaySeconds)
    }

    @Test
    fun p05_whatTheAbridgedExamplesOfTheDocumentationGive() = runBlocking {
        // The documentation's own (abridged) trip example: legs without "date", a last walk without ends.
        val abridged = runCatching { journeysOf(DOC_TRIP_ABRIDGED) }
        // Its last walk has no ends: unreadable, and that is a failure of the source (the next one answers), not "no connection".
        assertTrue(abridged.exceptionOrNull() is IOException)
        // Without that walk: the legs name no date, the journey's Origin does. Read, on the right day.
        val dated = journeysOf(DOC_TRIP_ABRIDGED.replace(""",
            {"type": "WALK", "name": "Fußweg", "dist": 296, "duration": "PT6M"}""", "")).single()
        assertEquals(OffsetDateTime.parse("2026-12-02T09:57:00+01:00"), dated.legs.first().departure)
        assertEquals(OffsetDateTime.parse("2026-12-02T10:02:00+01:00"), dated.legs.last().arrival)
        // Over midnight without dates: 23:58 → 00:03 is the next day.
        val night = journeysOf(DOC_TRIP_ABRIDGED.replace(""",
            {"type": "WALK", "name": "Fußweg", "dist": 296, "duration": "PT6M"}""", "").replace("09:57:00", "23:50:00").replace("10:01:00", "23:58:00").replace("10:02:00", "00:03:00")).single()
        assertEquals(OffsetDateTime.parse("2026-12-03T00:03:00+01:00"), night.legs.last().arrival)
        // A board whose departures cannot be read is a failure too, an empty one is not.
        assertTrue(runCatching { src { ok("""{"Departure":[{"name":"M4","direction":"y"}]}""") }.departures("900100026", 5, PRODUCT_KEYS.toSet(), null) }.exceptionOrNull() is IOException)
        assertEquals(0, src { ok("""{"serverVersion":"2.53.2"}""") }.departures("900100026", 5, PRODUCT_KEYS.toSet(), null).size)
        // partCancelled, reachable=false and an unknown leg type.
        val j = journeysOf(trip(walk = false, mast = true, firstExtra = """"partCancelled": true, "reachable": false,""")).single()
        // A ride cancelled in part is not marked as cancelled (as for the other sources).
        assertFalse(j.legs[0].cancelled)
        val odd = journeysOf(trip(walk = true, mast = true, walkType = "TETA")).single()
        assertTrue(odd.legs[1].walking)
    }

    @Test
    fun p06_errorEnvelope() {
        assertEquals(0, vbbRoot(ok("""{"errorCode":"SVC_NO_RESULT","errorText":"no result"}"""), ID).length())
        for ((status, body) in listOf(400 to """{"errorCode":"SVC_LOC","errorText":"location missing or invalid (LOCATION)."}""", 200 to """{"errorCode":"SVC_DATATIME_PERIOD","errorText":"x"}""", 404 to "<html>404</html>", 502 to "", 200 to "<html>login</html>", 200 to "[]", 200 to "{broken")) {
            val e = runCatching { vbbRoot(VbbAnswer(status, body), ID) }.exceptionOrNull()
            assertTrue("$status $body", e is IOException)
        }
    }

    companion object {
        const val ID = "Made-Up_Access.Id-0123456789abcdef"

        private fun end(name: String, point: String, mast: String, withMast: Boolean, time: String, track: String? = null): String =
            """{"name": "$name", "type": "ST", "extId": "$point", ${if (withMast) "\"mainMastExtId\": \"$mast\", \"hasMainMast\": true," else ""}
               "altId": ["A×de:11000:$mast:2:52", "b×DBS_1"], "lon": 13.38, "lat": 52.52, "time": "$time", "date": "2026-12-02"${track?.let { ", \"track\": \"$it\"" } ?: ""}}"""

        /** S26 to a station, the change there (as a WALK leg between two platforms or as a plain gap), then the S7. */
        fun trip(walk: Boolean, mast: Boolean, dist: Int = 81, walkMinutes: Int = 2, wait: Int = 0, secondLine: String = "S7", walkType: String = "WALK", firstExtra: String = ""): String {
            fun at(minutes: Int) = "10:%02d:00".format(minutes)
            val leave = 2 + walkMinutes + wait
            val walkLeg = if (!walk) "" else """
                {"type": "$walkType", "name": "Fußweg", "dist": $dist, "duration": "PT${walkMinutes}M",
                  "Origin": ${end("S+U Mittelstation Bhf (Berlin)", "300005612", "900100001", mast, at(2))},
                  "Destination": ${end("S+U Mittelstation Bhf (Berlin)", "300005466", "900100001", mast, at(2 + walkMinutes))}},"""
            return """{"Trip": [{"idx": 0, "tripId": "C-0", "LegList": {"Leg": [
                {"type": "JNY", "name": "S26", "direction": "Nordende", $firstExtra
                  "Origin": ${end("S+U Startstation (Berlin)", "300223072", "900100025", mast, at(1), "2")},
                  "Destination": ${end("S+U Mittelstation Bhf (Berlin)", "300005612", "900100001", mast, at(2), "3")},
                  "JourneyDetailRef": {"ref": "1|8579|6|86|2122026|C:B"}, "Product": [{"name": "S26", "line": "S26", "catOut": "S", "cls": "1"}], "minimumChangeDuration": "PT0S"},$walkLeg
                {"type": "JNY", "name": "$secondLine", "direction": "Westende",
                  "Origin": ${end("S+U Mittelstation Bhf (Berlin)", "300005466", "900100001", mast, at(leave), "6")},
                  "Destination": ${end("S Zielstation", "300501057", "900230999", mast, at(leave + 38))},
                  "JourneyDetailRef": {"ref": "1|4700|0|86|2122026|C:B"}, "Product": [{"name": "$secondLine", "line": "$secondLine", "catOut": "S", "cls": "1"}]}
              ]}, "ctxRecon": "T${'$'}x"}], "scrB": "b", "scrF": "f"}"""
        }

        // The trip example of the documentation as printed there (abridged by its authors), places renamed.
        const val DOC_TRIP_ABRIDGED = """{"Trip": [{"idx": 0, "tripId": "C-0", "duration": "PT51M",
          "Origin": {"name": "Start", "type": "ADR", "time": "09:57:00", "date": "2026-12-02"},
          "Destination": {"name": "52.390600, 13.064500", "type": "ADR", "time": "10:48:00"},
          "LegList": {"Leg": [
            {"type": "WALK", "name": "Fußweg", "dist": 295, "duration": "PT4M", "Origin": {"name": "Start", "time": "09:57:00"}, "Destination": {"name": "A", "extId": "300223072", "time": "10:01:00"}},
            {"type": "JNY", "name": "S26", "Origin": {"name": "A", "extId": "300223072", "time": "10:01:00", "track": "2"}, "Destination": {"name": "B", "extId": "300005612", "time": "10:02:00"}, "Product": [{"name": "S26", "catOut": "S", "cls": "1"}]},
            {"type": "WALK", "name": "Fußweg", "dist": 296, "duration": "PT6M"}
          ]}}]}"""
    }
}
