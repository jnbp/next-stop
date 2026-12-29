package io.github.jnbp.nextstop.data

import com.sun.net.httpserver.HttpServer
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.URL
import java.util.zip.GZIPOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NetCountTest {
    @Test
    fun sumsAreKeptByDayAndKind() {
        val tally = NetTally(keepDays = 2)
        tally.add("2026-12-19", "map", NetSum(1, 1))
        tally.add("2026-12-20", "map", NetSum(1_000_000, 2, 500_000))
        tally.add("2026-12-20", "map", NetSum(2_000_000, 1, 2_000_000))
        tally.add("2026-12-21", "feed", NetSum(5, 1))
        assertEquals(listOf("2026-12-21", "2026-12-20"), tally.days())
        assertEquals(NetSum(3_000_000, 3, 2_500_000), tally.sum("2026-12-20", "map"))
        val again = NetTally().apply { read(tally.write() + "broken line\n") }
        assertEquals(tally.write(), again.write())
        assertEquals(listOf("Map tiles: 3.0 MB (2.5 MB mobile), 3 requests"), again.lines("2026-12-20"))
    }

    @Test
    fun packedAnswersAreCountedAsTheyCome() {
        val text = "stop ".repeat(20_000)
        val packed = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(text.toByteArray()) } }.toByteArray()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            val zipped = exchange.requestHeaders.getFirst("Accept-Encoding") == "gzip"
            val body = if (zipped) packed else text.toByteArray()
            if (zipped) exchange.responseHeaders.add("Content-Encoding", "gzip")
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        try {
            val before = NetCount.tally.sum(NetCount.today(), NetKind.Region.key)
            val connection = URL("http://127.0.0.1:${server.address.port}/").openConnection() as HttpURLConnection
            connection.askPacked()
            assertEquals(text, connection.countedInput(NetKind.Region).bufferedReader().use { it.readText() })
            val after = NetCount.tally.sum(NetCount.today(), NetKind.Region.key)
            assertEquals(1, after.requests - before.requests)
            assertTrue(after.bytes - before.bytes in 1..packed.size.toLong())
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun requestsToMotisAreToldApart() {
        assertEquals(NetKind.Vehicles, netKindOf("/api/v6/map/trips?zoom=12"))
        assertEquals(NetKind.Trip, netKindOf("/api/v6/trip?tripId=1"))
        assertEquals(NetKind.Search, netKindOf("/api/v6/plan?fromPlace=1"))
        assertEquals(NetKind.Board, netKindOf("/api/v6/stoptimes?stopId=1"))
    }
}
