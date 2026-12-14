package io.github.jnbp.nextstop.data

import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.util.zip.Deflater
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv119 review: hostile and broken files for the PDF reader. Each must end quickly (well under
 * the reader's own time limit), without an exception and without taking the memory of the app.
 */
class PdfHostileTest {
    private fun latin(s: String) = s.toByteArray(Charsets.ISO_8859_1)

    private fun deflate(data: ByteArray): ByteArray {
        val d = Deflater(Deflater.BEST_COMPRESSION)
        d.setInput(data)
        d.finish()
        val out = ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        while (!d.finished()) out.write(buf, 0, d.deflate(buf))
        d.end()
        return out.toByteArray()
    }

    private fun file(vararg parts: Any): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(latin("%PDF-1.7\n"))
        parts.forEach { if (it is String) out.write(latin(it)) else out.write(it as ByteArray) }
        return out.toByteArray()
    }

    // Runs [block] and says how long it took; fails over [limitMillis].
    private fun quick(name: String, limitMillis: Long = 8_000, block: () -> PdfTextResult) {
        val start = System.nanoTime()
        val result = block()
        val took = (System.nanoTime() - start) / 1_000_000
        assertTrue("$name took $took ms ($result)", took < limitMillis)
    }

    @Test
    fun zipBombStreamIsCapped() {
        // 200 MB of zeros, deflated to a few hundred KB, as the content of a page.
        val big = ByteArray(200 * 1024 * 1024 / 8)
        val bomb = deflate(big)
        val streams = StringBuilder()
        val bytes = file(
            "1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj\n",
            "2 0 obj << /Type /Pages /Kids [3 0 R] /Count 1 >> endobj\n",
            "3 0 obj << /Type /Page /Parent 2 0 R /Contents [4 0 R 5 0 R 6 0 R 7 0 R 8 0 R 9 0 R 10 0 R 11 0 R] >> endobj\n",
            *(4..11).flatMap { n -> listOf("$n 0 obj << /Length ${bomb.size} /Filter /FlateDecode >>\nstream\n", bomb, "\nendstream\nendobj\n") }.toTypedArray(),
        )
        streams.clear()
        quick("zip bomb") { pdfText(bytes) }
    }

    @Test
    fun manyObjectsWithoutEndsAreNoQuadraticSearch() {
        val sb = StringBuilder()
        repeat(400_000) { sb.append(it + 1).append(" 0 obj << /A 1 >>\n") }
        quick("objects without endobj") { pdfText(file(sb.toString())) }
        val streams = StringBuilder()
        repeat(200_000) { streams.append(it + 1).append(" 0 obj << /Length 9 >>\nstream\nabc\n") }
        quick("streams without endstream") { pdfText(file(streams.toString())) }
    }

    @Test
    fun deepNestingAndStrayBracketsDoNotOverflowTheStack() {
        val deep = "[".repeat(500_000) + " (x) Tj"
        val strays = "]".repeat(2_000_000) + ")".repeat(1_000_000) + " BT (Hello world text) Tj ET"
        val dicts = "<<>>".repeat(500_000)
        listOf(deep, strays, dicts).forEachIndexed { i, content ->
            val bytes = file(
                "1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj\n",
                "2 0 obj << /Type /Pages /Kids [3 0 R] /Count 1 >> endobj\n",
                "3 0 obj << /Type /Page /Parent 2 0 R /Contents 4 0 R >> endobj\n",
                "4 0 obj << /Length ${content.length} >>\nstream\n$content\nendstream\nendobj\n",
            )
            quick("nesting $i") { pdfText(bytes) }
        }
    }

    @Test
    fun formsThatCallThemselvesAndSharedHugeContentAreBounded() {
        // A form drawn 200,000 times, which draws itself 200,000 times (up to the depth limit).
        val calls = "/X Do ".repeat(200_000)
        val bytes = file(
            "1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj\n",
            "2 0 obj << /Type /Pages /Kids [3 0 R] /Count 1 >> endobj\n",
            "3 0 obj << /Type /Page /Parent 2 0 R /Resources << /XObject << /X 5 0 R >> >> /Contents 4 0 R >> endobj\n",
            "4 0 obj << /Length ${calls.length} >>\nstream\n$calls\nendstream\nendobj\n",
            "5 0 obj << /Type /XObject /Subtype /Form /Resources << /XObject << /X 5 0 R >> >> /Length ${calls.length} >>\nstream\n$calls\nendstream\nendobj\n",
        )
        quick("form recursion") { pdfText(bytes) }
        // 5,000 pages that all show one 1 MB content stream.
        val text = "BT (Berlin Hbf 08:15) Tj ET\n".repeat(40_000)
        val kids = (0 until 5_000).joinToString(" ") { "${it + 10} 0 R" }
        val pages = (0 until 5_000).joinToString("") { "${it + 10} 0 obj << /Type /Page /Parent 2 0 R /Contents 4 0 R >> endobj\n" }
        val shared = file(
            "1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj\n",
            "2 0 obj << /Type /Pages /Kids [$kids] /Count 5000 >> endobj\n",
            "4 0 obj << /Length ${text.length} >>\nstream\n$text\nendstream\nendobj\n",
            pages,
        )
        quick("shared content") { pdfText(shared) }
    }

    @Test
    fun pageTreeCyclesAndHugeCMapsAreBounded() {
        val kids = (0 until 2_000).joinToString(" ") { "2 0 R" }
        val cycle = file(
            "1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj\n",
            "2 0 obj << /Type /Pages /Kids [$kids 3 0 R] /Count 1 >> endobj\n",
            "3 0 obj << /Type /Page /Parent 2 0 R /Contents 4 0 R >> endobj\n",
            "4 0 obj << /Length 30 >>\nstream\nBT (Berlin Hbf nach Potsdam) Tj ET\nendstream\nendobj\n",
        )
        quick("page tree cycle") { pdfText(cycle) }
        val ranges = StringBuilder("begincodespacerange <0000> <FFFF> endcodespacerange\n")
        repeat(200) { ranges.append("beginbfrange\n") }
        ranges.append("beginbfrange\n")
        repeat(50_000) { ranges.append("<0000> <FFFF> <0041>\n") }
        ranges.append("endbfrange\n")
        val cmap = ranges.toString()
        val content = "BT /F1 10 Tf <00410042> Tj ET"
        val bytes = file(
            "1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj\n",
            "2 0 obj << /Type /Pages /Kids [3 0 R] /Count 1 >> endobj\n",
            "3 0 obj << /Type /Page /Parent 2 0 R /Resources << /Font << /F1 5 0 R >> >> /Contents 4 0 R >> endobj\n",
            "4 0 obj << /Length ${content.length} >>\nstream\n$content\nendstream\nendobj\n",
            "5 0 obj << /Type /Font /Subtype /Type0 /ToUnicode 6 0 R >> endobj\n",
            "6 0 obj << /Length ${cmap.length} >>\nstream\n$cmap\nendstream\nendobj\n",
        )
        quick("huge cmap") { pdfText(bytes) }
    }

    @Test
    fun malformedNumbersAndEncryptionDoNotThrow() {
        val odd = file(
            "99999999999999 0 obj << /Length 99999999999 >>\nstream\nxx\nendstream\nendobj\n",
            "1 0 obj << /Type /Catalog /Pages 2147483647 0 R >> endobj\n",
            "2 0 obj << /Length 2147483647 >>\nstream\nBT 1e999 1.2.3 -- Td (x) Tj ET\nendstream\nendobj\n",
            "3 0 obj << /Type /ObjStm /N 2147483647 /First 99999999999 /Length 5 >>\nstream\n1 2 3\nendstream\nendobj\n",
            "trailer << /Encrypt << /Filter /Standard /V 4 /R 4 /Length 999999 /O (x) /U (y) /P -1 /StmF /StdCF /CF << /StdCF << /CFM /AESV2 >> >> >> /ID [(abc" + "\\(".repeat(50_000),
        )
        quick("malformed") { pdfText(odd) }
        val aes = file(
            "trailer << /Encrypt << /Filter /Standard /V 5 /R 6 /O <00> /U <" + "00".repeat(48) + "> /UE <" + "00".repeat(32) + "> /P -1 >> >>",
        )
        quick("aes256 wrong key") { pdfText(aes) }
        // Random bytes after a valid header, many times.
        val random = java.util.Random(7)
        repeat(200) {
            val noise = ByteArray(4_096).also { random.nextBytes(it) }
            pdfText(file(String(noise, Charsets.ISO_8859_1)))
        }
    }

    @Test
    fun hostileTextsAreReadQuickly() {
        val today = LocalDate.of(2026, 12, 11)
        val long = "ab 08:15 Berlin Hbf ".repeat(200_000)
        val start = System.nanoTime()
        parseTripText(long, today)
        parseTripText("(".repeat(500_000) + "Gl. " + "1".repeat(100_000), today)
        parseTripText("https://" + "a".repeat(500_000), today)
        parseTripIcs("BEGIN:VCALENDAR\n" + "BEGIN:VEVENT\nSUMMARY:" + "x".repeat(1_000) + "\nEND:VEVENT\n".repeat(1) + "\n ".repeat(100_000), today, java.time.ZoneId.of("Europe/Berlin"))
        val took = (System.nanoTime() - start) / 1_000_000
        assertTrue("texts took $took ms", took < 8_000)
    }
}
