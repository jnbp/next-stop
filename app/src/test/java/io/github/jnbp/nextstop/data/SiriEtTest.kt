package io.github.jnbp.nextstop.data

import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SiriEtTest {
    private val sample = """<?xml version="1.0" encoding="UTF-8"?>
<siri:Siri xmlns:siri="http://www.siri.org.uk/siri" version="2.0">
  <siri:ServiceDelivery>
    <siri:ResponseTimestamp>2026-11-20T10:00:05+01:00</siri:ResponseTimestamp>
    <siri:EstimatedTimetableDelivery>
      <siri:EstimatedJourneyVersionFrame>
        <siri:EstimatedVehicleJourney>
          <siri:RecordedAtTime>2026-11-20T09:59:50+01:00</siri:RecordedAtTime>
          <siri:LineRef>kvv:21001:E:R</siri:LineRef>
          <siri:PublishedLineName>S1</siri:PublishedLineName>
          <siri:DestinationName>Bad Herrenalb</siri:DestinationName>
          <siri:DatedVehicleJourneyRef>kvv-123</siri:DatedVehicleJourneyRef>
          <siri:EstimatedCalls>
            <siri:EstimatedCall>
              <siri:StopPointRef>de:08212:89</siri:StopPointRef>
              <siri:StopPointName>Karlsruhe Marktplatz</siri:StopPointName>
              <siri:AimedArrivalTime>2026-11-20T10:04:00+01:00</siri:AimedArrivalTime>
              <siri:ExpectedArrivalTime>2026-11-20T10:06:00+01:00</siri:ExpectedArrivalTime>
              <siri:AimedDepartureTime>2026-11-20T10:05:00+01:00</siri:AimedDepartureTime>
              <siri:ExpectedDepartureTime>2026-11-20T10:07:00+01:00</siri:ExpectedDepartureTime>
              <siri:DeparturePlatformName>2</siri:DeparturePlatformName>
            </siri:EstimatedCall>
            <siri:EstimatedCall>
              <siri:StopPointName>Ettlingen Stadt</siri:StopPointName>
              <siri:AimedArrivalTime>2026-11-20T10:20:00+01:00</siri:AimedArrivalTime>
              <siri:Cancellation>true</siri:Cancellation>
            </siri:EstimatedCall>
          </siri:EstimatedCalls>
        </siri:EstimatedVehicleJourney>
        <siri:EstimatedVehicleJourney>
          <siri:PublishedLineName>2</siri:PublishedLineName>
          <siri:Cancellation>true</siri:Cancellation>
          <siri:EstimatedCalls>
            <siri:EstimatedCall>
              <siri:StopPointName>Durlach Turmberg</siri:StopPointName>
              <siri:AimedDepartureTime>2026-11-20T10:10:00+01:00</siri:AimedDepartureTime>
            </siri:EstimatedCall>
          </siri:EstimatedCalls>
        </siri:EstimatedVehicleJourney>
      </siri:EstimatedJourneyVersionFrame>
    </siri:EstimatedTimetableDelivery>
  </siri:ServiceDelivery>
</siri:Siri>"""

    private fun at(time: String) = OffsetDateTime.parse("2026-11-20T$time:00+01:00")

    @Test
    fun readsJourneysCallsAndTimes() {
        val delivery = parseSiriEt(sample)
        assertEquals(at("10:00").plusSeconds(5), delivery.timestamp)
        assertEquals(2, delivery.journeys.size)
        val s1 = delivery.journeys[0]
        assertEquals("S1", s1.line)
        assertEquals("Bad Herrenalb", s1.direction)
        assertEquals("kvv-123", s1.journeyRef)
        assertFalse(s1.cancelled)
        assertEquals(at("09:59").plusSeconds(50), s1.recordedAt)
        assertEquals(2, s1.calls.size)
        assertEquals("Karlsruhe Marktplatz", s1.calls[0].stopName)
        assertEquals(at("10:07"), s1.calls[0].expectedDeparture)
        assertEquals("2", s1.calls[0].platform)
        assertTrue(s1.calls[1].cancelled)
    }

    @Test
    fun aCancellationInsideACallDoesNotCancelTheJourney() {
        assertFalse(parseSiriEt(sample).journeys[0].cancelled)
        assertTrue(parseSiriEt(sample).journeys[1].cancelled)
    }

    @Test
    fun keepsOnlyTheLinesAsked() {
        val delivery = parseSiriEt(sample) { it == "2" }
        assertEquals(listOf("2"), delivery.journeys.map { it.line })
    }

    @Test
    fun theLiveStopsCarryExpectedTimesAndCancellations() {
        val live = siriRunLive(parseSiriEt(sample).journeys[0], 1L)
        assertTrue(live.wholeRun)
        assertEquals(2, live.stops.size)
        assertEquals(at("10:07"), live.stops[0].departure)
        assertTrue(live.stops[1].cancelled)
        assertNull(live.stops[0].place)
    }

    @Test
    fun withoutPrefixesItReadsTheSame() {
        val plain = sample.replace("siri:", "")
        assertEquals(parseSiriEt(sample), parseSiriEt(plain))
    }
}
