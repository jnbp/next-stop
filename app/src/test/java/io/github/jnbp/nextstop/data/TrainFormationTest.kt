package io.github.jnbp.nextstop.data

import java.io.File
import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The train formation from the unofficial bahn.de source. The fixture
 * (test/resources/train-formation/ice-sample.json) is a synthetic answer in the shape of
 * /web/api/reisebegleitung/wagenreihung/vehicle-sequence, with the field names the community
 * parsers (KDE KPublicTransport, Travel::Status::DE::DBWagenreihung) read; train, ids,
 * positions and destination are made up.
 */
class TrainFormationTest {
    private val sample: String by lazy { fixture() }

    @Test
    fun theSampleIsReadInTheOrderOfTravel() {
        val formation = TrainFormations.parse(sample)!!
        assertEquals("7", formation.platform)
        assertEquals(listOf("G", "F", "E", "D", "C", "B", "A"), formation.sectors.map { it.name })
        assertEquals(8, formation.cars.size)
        assertEquals(listOf("11", "12", "10", "9", "8", "7", "6", "5"), formation.cars.map { it.number })
        // The first vehicle listed stands at the far end of the platform: the train runs that way.
        assertTrue(formation.frontAtEnd)
        assertTrue(formation.cars[0].firstClass)
        assertFalse(formation.cars[0].secondClass)
        assertTrue(formation.cars[2].bistro)
        assertFalse(formation.cars[1].bistro)
        assertTrue(formation.cars[3].closed)
        assertTrue(formation.cars[4].secondClass)
        assertEquals("A", formation.cars[0].sector)
        assertEquals(380.0, formation.cars[0].start, 0.01)
        assertEquals(405.0, formation.cars[0].end, 0.01)
        assertFalse(formation.changed)
        assertEquals(0.0, formation.spanStart, 0.01)
        assertEquals(420.0, formation.spanEnd, 0.01)
    }

    @Test
    fun aFormationThatDiffersFromTheTimetableIsMarked() {
        val formation = TrainFormations.parse(sample.replace("MATCHES_SCHEDULE", "DIFFERS_FROM_SCHEDULE"))!!
        assertTrue(formation.changed)
    }

    @Test
    fun errorsAndOddAnswersGiveNothing() {
        assertNull(TrainFormations.parse("""{"error":{"msg":"not found"}}"""))
        assertNull(TrainFormations.parse("""{"groups":[]}"""))
        assertNull(TrainFormations.parse("""{"groups":[{"vehicles":[]}]}"""))
        assertNull(TrainFormations.parse("<html>blocked</html>"))
        assertNull(TrainFormations.parse(""))
        assertNull(TrainFormations.parse("[]"))
    }

    @Test
    fun withoutPositionsTheCoachesStandInARowFrontFirst() {
        val json = """{"groups":[{"vehicles":[
            {"type":{"category":"LOCOMOTIVE"},"wagonIdentificationNumber":0},
            {"type":{"category":"PASSENGERCARRIAGE_FIRST_CLASS","hasFirstClass":true},"wagonIdentificationNumber":1},
            {"type":{"category":"DININGCAR"},"wagonIdentificationNumber":2,"amenities":[{"type":"BISTRO"}]}
        ]}],"platform":{"start":0,"end":0,"sectors":[{"name":"A","start":0,"end":50}]}}"""
        val formation = TrainFormations.parse(json)!!
        assertEquals(3, formation.cars.size)
        assertEquals(CarKind.Locomotive, formation.cars[0].kind)
        assertNull(formation.cars[0].number)
        assertFalse(formation.cars[0].firstClass)
        assertTrue(formation.cars[1].firstClass)
        assertTrue(formation.cars[2].bistro)
        assertFalse(formation.frontAtEnd)
        assertTrue(formation.sectors.isEmpty())
        assertTrue(formation.cars.zipWithNext().all { (a, b) -> a.end <= b.start })
    }

    @Test
    fun theThirdToBoardFollowsTheDirectionOfTravel() {
        val formation = TrainFormations.parse(sample)!!
        assertEquals(setOf(0, 1, 2), TrainFormations.boardingCars(formation, 2))
        assertEquals(setOf(3, 4), TrainFormations.boardingCars(formation, 1))
        assertEquals(setOf(5, 6, 7), TrainFormations.boardingCars(formation, 0))
        assertEquals("A–B", TrainFormations.sectorsOf(formation, TrainFormations.boardingCars(formation, 2)))
        assertEquals("C", TrainFormations.sectorsOf(formation, setOf(3, 4)))
        assertEquals("A–B", TrainFormations.sectorsOf(formation, TrainFormations.firstClassCars(formation)))
        assertEquals("B", TrainFormations.sectorsOf(formation, TrainFormations.bistroCars(formation)))
        assertNull(TrainFormations.sectorsOf(formation, emptyList()))
    }

    @Test
    fun locomotivesAreNeverWhereToBoard() {
        val json = """{"groups":[{"vehicles":[
            {"type":{"category":"LOCOMOTIVE"},"platformPosition":{"start":0,"end":20,"sector":"A"}},
            {"type":{"category":"PASSENGERCARRIAGE_ECONOMY_CLASS"},"wagonIdentificationNumber":3,"platformPosition":{"start":20,"end":46,"sector":"A"}},
            {"type":{"category":"PASSENGERCARRIAGE_ECONOMY_CLASS"},"wagonIdentificationNumber":2,"platformPosition":{"start":46,"end":72,"sector":"B"}},
            {"type":{"category":"PASSENGERCARRIAGE_ECONOMY_CLASS"},"wagonIdentificationNumber":1,"platformPosition":{"start":72,"end":98,"sector":"B"}}
        ]}]}"""
        val formation = TrainFormations.parse(json)!!
        assertFalse(formation.frontAtEnd)
        assertEquals(setOf(1), TrainFormations.boardingCars(formation, 2))
    }

    @Test
    fun onlyLongDistanceAndRegionalTrainsWithANumberAreAsked() {
        val ice = TrainFormations.requestOf(leg("ICE 1001", "express"))!!
        assertEquals("ICE", ice.category)
        assertEquals("1001", ice.number)
        assertEquals("8000207", ice.eva)
        assertEquals("IC", TrainFormations.requestOf(leg("IC2270", "express"))!!.category)
        assertEquals("72", TrainFormations.requestOf(leg("ICE 72", "express"))!!.number)
        // A regional line names no train; its number comes apart from it.
        assertNull(TrainFormations.requestOf(leg("RE1", "regional")))
        val re = TrainFormations.requestOf(leg("RE1", "regional", trainNumber = "4321"))!!
        assertEquals("RE", re.category)
        assertEquals("4321", re.number)
        assertEquals("4321", TrainFormations.requestOf(leg("RE 4321", "regional"))!!.number)
        assertNull(TrainFormations.requestOf(leg("S1", "suburban", trainNumber = "1234")))
        assertNull(TrainFormations.requestOf(leg("FLX 1234", "express")))
        assertNull(TrainFormations.requestOf(leg("ICE 1001", "express", cancelled = true)))
        assertNull(TrainFormations.requestOf(leg(null, "express")))
        // A stop without a UIC code in its id: the station is searched by name.
        assertNull(TrainFormations.requestOf(leg("ICE 1001", "express", stopId = "900000000"))!!.eva)
    }

    @Test
    fun theRequestAsksInUtcForTheDayInGermany() {
        val request = TrainFormations.requestOf(leg("ICE 1001", "express", planned = "2026-11-21T00:30+01:00"))!!
        val url = TrainFormations.sequenceUrl(request, "8000207")
        assertTrue(url, url.startsWith("https://www.bahn.de/web/api/reisebegleitung/wagenreihung/vehicle-sequence?"))
        assertTrue(url, "category=ICE" in url)
        assertTrue(url, "number=1001" in url)
        assertTrue(url, "date=2026-11-21" in url)
        assertTrue(url, "time=2026-11-20T23%3A30%3A00Z" in url)
        assertTrue(url, "evaNumber=8000207" in url)
        assertEquals("ICE 1001 2026-11-21 8000207", request.key)
    }

    @Test
    fun theStationIsFoundNearTheStop() {
        val places = """[
            {"extId":"8000001","id":"A=1@O=Musterstadt Hbf@","lat":50.9430,"lon":6.9590,"name":"Musterstadt Hbf","type":"ST"},
            {"extId":"8000002","lat":50.9000,"lon":6.9000,"name":"Musterstadt Süd","type":"ST"},
            {"extId":"","lat":50.9431,"lon":6.9591,"name":"Musterweg 1","type":"ADR"}
        ]"""
        val near = request(50.9433, 6.9585, "Musterstadt Hbf")
        assertEquals("8000001", TrainFormations.evaFromPlaces(places, near))
        assertNull(TrainFormations.evaFromPlaces(places, request(51.5, 7.5, "Musterstadt Hbf")))
        assertEquals("8000002", TrainFormations.evaFromPlaces(places, request(null, null, "Musterstadt Süd")))
        assertNull(TrainFormations.evaFromPlaces(places, request(null, null, "Anderswo")))
        assertNull(TrainFormations.evaFromPlaces("{}", near))
        assertEquals("Musterstadt Hbf", TrainFormations.searchName("S+U Musterstadt Hbf"))
        assertTrue(TrainFormations.stationSearchUrl("S Musterstadt Hbf").endsWith("?suchbegriff=Musterstadt+Hbf&typ=ALL&limit=10"))
    }

    @Test
    fun anIceFromAVbbStopPassesEveryGate() {
        val now = OffsetDateTime.parse("2026-11-20T11:00+01:00")
        // As BVG HAFAS sends it: line "ICE 1001", fahrtNr "1001", a VBB stop id without a UIC code.
        val hafas = vbbLeg(trainNumber = "1001")
        val built = TrainFormations.gate(hafas, on = true, now = now)
        assertEquals("ICE", built.request!!.category)
        assertEquals("1001", built.request!!.number)
        assertNull(built.request!!.eva)
        assertTrue(built.reason, built.reason.startsWith("built: ICE 1001"))
        // As Transitous (DELFI) sends it: the trip number with its kind ("ICE 1001").
        assertEquals("1001", TrainFormations.gate(vbbLeg(trainNumber = "ICE 1001"), on = true, now = now).request!!.number)
        assertEquals("1001", TrainFormations.requestOf(vbbLeg(line = null, trainNumber = "ICE 1001"))!!.number)
        // Each closed gate says why.
        assertEquals("skipped: setting off", TrainFormations.gate(hafas, on = false, now = now).reason)
        val later = TrainFormations.gate(hafas, on = true, now = now.minusDays(2))
        assertNull(later.request)
        assertTrue(later.reason, later.reason.contains("outside the window"))
        assertTrue(TrainFormations.gate(vbbLeg(product = "suburban"), on = true, now = now).reason.contains("product"))
        assertTrue(TrainFormations.gate(vbbLeg(line = "FLX 1001"), on = true, now = now).reason.contains("not asked"))
        assertTrue(TrainFormations.gate(vbbLeg(line = "RE1", product = "regional"), on = true, now = now).reason.contains("without a train number"))
    }

    @Test
    fun aVbbNameIsSearchedAsTheDbWritesIt() {
        assertEquals("Musterstadt Nordkreuz", TrainFormations.searchName("S Nordkreuz Bhf (Musterstadt)"))
        assertEquals("Musterstadt Hbf", TrainFormations.searchName("S+U Musterstadt Hbf"))
        assertEquals("Musterdorf", TrainFormations.searchName("S Musterdorf Bhf"))
        assertEquals("Muster (Saale) Hbf", TrainFormations.searchName("Muster (Saale) Hbf"))
        assertEquals("Muster (Saale)", TrainFormations.searchName("Muster (Saale)"))
        // Without a position the name found must be the DB's.
        val places = """[{"extId":"8000003","name":"Musterstadt Nordkreuz","type":"ST"}]"""
        assertEquals("8000003", TrainFormations.evaFromPlaces(places, request(null, null, "S Nordkreuz Bhf (Musterstadt)")))
        // The nearby search names no type.
        val nearby = """[{"extId":"8000003","lat":50.9430,"lon":6.9590,"name":"Musterstadt Nordkreuz"}]"""
        assertEquals("8000003", TrainFormations.evaFromPlaces(nearby, request(50.9433, 6.9585, "S Nordkreuz Bhf (Musterstadt)")))
        val url = TrainFormations.nearbyUrl(50.943, 6.959)
        assertTrue(url, url.startsWith("https://www.bahn.de/web/api/reiseloesung/orte/nearby?lat=50.943&long=6.959&radius=1500"))
    }

    @Test
    fun onlyAskedShortlyBeforeTheDeparture() {
        val now = OffsetDateTime.parse("2026-11-20T12:00+01:00")
        assertTrue(TrainFormations.wanted(now.plusHours(2), now))
        assertTrue(TrainFormations.wanted(now.minusMinutes(10), now))
        assertFalse(TrainFormations.wanted(now.plusHours(25), now))
        assertFalse(TrainFormations.wanted(now.minusMinutes(31), now))
    }

    private fun request(lat: Double?, lon: Double?, name: String) = FormationRequest(
        category = "ICE",
        number = "1001",
        departure = OffsetDateTime.parse("2026-11-20T12:00+01:00"),
        stationName = name,
        eva = null,
        latitude = lat,
        longitude = lon,
    )

    private fun leg(
        line: String?,
        product: String,
        trainNumber: String? = null,
        cancelled: Boolean = false,
        planned: String = "2026-11-20T12:00+01:00",
        stopId: String = "de:05315:8000207",
    ): Leg {
        val time = OffsetDateTime.parse(planned)
        return Leg(
            line = line,
            product = product,
            walking = false,
            from = "Musterstadt Hbf",
            to = "Anderswo",
            departure = time.plusMinutes(3),
            plannedDeparture = time,
            arrival = time.plusHours(1),
            plannedArrival = time.plusHours(1),
            departurePlatform = "7",
            arrivalPlatform = null,
            direction = null,
            cancelled = cancelled,
            fromPlace = Stop(stopId, "Musterstadt Hbf", 50.9430, 6.9590, null, setOf("express")),
            trainNumber = trainNumber,
        )
    }

    private fun vbbLeg(line: String? = "ICE 1001", product: String = "express", trainNumber: String? = null): Leg {
        val base = leg(line, product, trainNumber = trainNumber, stopId = "900000001")
        return base.copy(from = "S Nordkreuz Bhf (Musterstadt)", fromPlace = base.fromPlace!!.copy(name = "S Nordkreuz Bhf (Musterstadt)"))
    }

    private fun fixture(): String {
        javaClass.classLoader?.getResourceAsStream(FIXTURE)?.use { return it.readBytes().toString(Charsets.UTF_8) }
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            listOf(File(dir, "src/test/resources/$FIXTURE"), File(dir, "app/src/test/resources/$FIXTURE"))
                .firstOrNull { it.isFile }?.let { return it.readText() }
            dir = dir.parentFile
        }
        throw AssertionError("$FIXTURE not found")
    }

    private companion object {
        const val FIXTURE = "train-formation/ice-sample.json"
    }
}
