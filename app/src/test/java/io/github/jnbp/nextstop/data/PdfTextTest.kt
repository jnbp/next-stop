package io.github.jnbp.nextstop.data

import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.LocalTime
import java.util.zip.Deflater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv119: the app's own PDF text reader, on small PDFs built here the way ticket systems write
 * them: a simple font with WinAnsi, compressed content with a two-byte font and its ToUnicode
 * map, a form, an encrypted file that opens without a password, and what it cannot read.
 */
class PdfTextTest {
    private val today = LocalDate.of(2026, 12, 11)

    /** A PDF of the objects [bodies] (numbered from 1) with [trailer]; stream data as bytes. */
    private fun pdf(bodies: List<Any>, trailer: String = "<< /Root 1 0 R >>"): ByteArray {
        val out = ByteArrayOutputStream()
        fun w(s: String) = out.write(s.toByteArray(Charsets.ISO_8859_1))
        w("%PDF-1.7\n%âãÏÓ\n")
        bodies.forEachIndexed { i, body ->
            w("${i + 1} 0 obj\n")
            when (body) {
                is String -> w(body)
                is Pair<*, *> -> {
                    val data = body.second as ByteArray
                    w((body.first as String).replace("LEN", data.size.toString()))
                    w("\nstream\n")
                    out.write(data)
                    w("\nendstream")
                }
            }
            w("\nendobj\n")
        }
        w("trailer\n$trailer\n%%EOF\n")
        return out.toByteArray()
    }

    private fun deflate(data: ByteArray): ByteArray {
        val d = Deflater()
        d.setInput(data)
        d.finish()
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        while (!d.finished()) out.write(buf, 0, d.deflate(buf))
        d.end()
        return out.toByteArray()
    }

    private fun latin(s: String) = s.toByteArray(Charsets.ISO_8859_1)

    private fun page(contents: String, resources: String) =
        "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources $resources /Contents $contents >>"

    private val catalog = "<< /Type /Catalog /Pages 2 0 R >>"
    private val pages = "<< /Type /Pages /Kids [3 0 R] /Count 1 >>"
    private val helvetica = "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>"

    private val ticket = "BT /F1 11 Tf 50 760 Td (Hinfahrt am 16.12.2026) Tj ET\n" +
        "BT /F1 11 Tf 50 740 Td (ab) Tj 30 0 Td (08:15) Tj 50 0 Td (Berlin Hbf) Tj ET\n" +
        "BT /F1 11 Tf 50 720 Td [(ICE)-250(1001)] TJ ET\n" +
        "BT /F1 11 Tf 50 700 Td (an) Tj 30 0 Td (12:20) Tj 50 0 Td (M\\374nchen Hbf) Tj ET\n"

    @Test
    fun simpleFontPlainContent() {
        val bytes = pdf(listOf(catalog, pages, page("5 0 R", "<< /Font << /F1 4 0 R >> >>"), helvetica, "<< /Length LEN >>" to latin(ticket)))
        val read = pdfText(bytes) as PdfTextResult.Text
        assertTrue(read.text, read.text.contains("ab 08:15 Berlin Hbf"))
        assertTrue(read.text, read.text.contains("München Hbf"))
        val trip = parseTripText(read.text, today, TripImportKind.Pdf)
        assertEquals("Berlin Hbf", trip.from)
        assertEquals("München Hbf", trip.to)
        assertEquals(LocalTime.of(8, 15), trip.departure)
        assertEquals(LocalTime.of(12, 20), trip.arrival)
        assertEquals(listOf("ICE 1001"), trip.lines)
        assertEquals(LocalDate.of(2026, 12, 16), trip.date)
    }

    @Test
    fun linesComeInTheOrderOfThePageNotOfTheStream() {
        // The arrival drawn first, lower on the page: read after the departure.
        val shuffled = "BT /F1 11 Tf 50 700 Td (an 12:20 Leipzig Hbf) Tj ET\nBT /F1 11 Tf 50 740 Td (ab 09:05 Dresden Hbf) Tj ET\n"
        val bytes = pdf(listOf(catalog, pages, page("5 0 R", "<< /Font << /F1 4 0 R >> >>"), helvetica, "<< /Length LEN >>" to latin(shuffled)))
        val text = (pdfText(bytes) as PdfTextResult.Text).text
        assertEquals("ab 09:05 Dresden Hbf\nan 12:20 Leipzig Hbf", text)
    }

    // A Type0 font with two-byte codes 0001.. and its ToUnicode map, content compressed.
    private fun twoByteTicket(): List<Any> {
        val letters = "ab08:15BerlinHbfanMünchen2ICE1 "
        val codes = letters.toSet().toList()
        fun hex(text: String) = "<" + text.map { "%04X".format(codes.indexOf(it) + 1) }.joinToString("") + ">"
        val cmap = "/CIDInit /ProcSet findresource begin 12 dict begin begincmap\n1 begincodespacerange <0000> <FFFF> endcodespacerange\n" +
            "${codes.size} beginbfchar\n" + codes.mapIndexed { i, c -> "<%04X> <%04X>".format(i + 1, c.code) }.joinToString("\n") +
            "\nendbfchar\nendcmap CMapName currentdict /CMap defineresource pop end end"
        val content = "BT /F2 10 Tf 1 0 0 1 40 700 Tm ${hex("ab 08:15 Berlin Hbf")} Tj 0 -14 Td ${hex("ICE 1001")} Tj 0 -14 Td ${hex("an 12:20 München Hbf")} Tj ET"
        return listOf(
            catalog, pages, page("5 0 R", "<< /Font << /F2 4 0 R >> >>"),
            "<< /Type /Font /Subtype /Type0 /BaseFont /ABCDEF+Sans /Encoding /Identity-H /ToUnicode 6 0 R >>",
            "<< /Length LEN /Filter /FlateDecode >>" to deflate(latin(content)),
            "<< /Length LEN /Filter [/FlateDecode] >>" to deflate(latin(cmap)),
        )
    }

    @Test
    fun twoByteFontWithToUnicodeCompressed() {
        val text = (pdfText(pdf(twoByteTicket())) as PdfTextResult.Text).text
        assertEquals("ab 08:15 Berlin Hbf\nICE 1001\nan 12:20 München Hbf", text)
    }

    @Test
    fun textInAFormXObject() {
        val form = "BT /F1 11 Tf 0 0 Td (ab 08:15 Berlin Hbf) Tj 0 -20 Td (an 12:20 M\\374nchen Hbf) Tj ET"
        val bytes = pdf(
            listOf(
                catalog, pages, page("5 0 R", "<< /Font << /F1 4 0 R >> /XObject << /X1 6 0 R >> >>"), helvetica,
                "<< /Length LEN >>" to latin("q 1 0 0 1 50 700 cm /X1 Do Q"),
                "<< /Type /XObject /Subtype /Form /BBox [0 0 500 100] /Resources << /Font << /F1 4 0 R >> >> /Length LEN >>" to latin(form),
            ),
        )
        val trip = parseTripText((pdfText(bytes) as PdfTextResult.Text).text, today)
        assertEquals("Berlin Hbf", trip.from)
        assertEquals("München Hbf", trip.to)
    }

    @Test
    fun objectsInAnObjectStream() {
        // The font dictionary (object 7) packed in an object stream (object 4), as PDF 1.5 writers do.
        val header = "7 0 "
        val objStm = "<< /Type /ObjStm /N 1 /First ${header.length} /Length LEN /Filter /FlateDecode >>" to deflate(latin(header + helvetica))
        val bytes = pdf(listOf(catalog, pages, page("5 0 R", "<< /Font << /F1 7 0 R >> >>"), objStm, "<< /Length LEN >>" to latin(ticket)))
        val text = (pdfText(bytes) as PdfTextResult.Text).text
        assertTrue(text, text.contains("an 12:20 München Hbf"))
    }

    @Test
    fun encryptedWithoutAUserPasswordOpens() {
        val o = ByteArray(32) { (it * 7 + 3).toByte() }
        val id = ByteArray(16) { (it * 13 + 1).toByte() }
        val p = -4
        val (key, u) = PdfCrypt.rev3ForTest(o, p, id, 128)
        fun hex(b: ByteArray) = "<" + b.joinToString("") { "%02X".format(it) } + ">"
        // RC4 is its own inverse: "decrypting" the plain stream encrypts it.
        val encrypted = PdfCrypt.rc4ForTest(key, 5, 0, latin(ticket))
        val bytes = pdf(
            listOf(
                catalog, pages, page("5 0 R", "<< /Font << /F1 4 0 R >> >>"), helvetica,
                "<< /Length LEN >>" to encrypted,
                "<< /Filter /Standard /V 2 /R 3 /Length 128 /O ${hex(o)} /U ${hex(u)} /P $p >>",
            ),
            trailer = "<< /Root 1 0 R /Encrypt 6 0 R /ID [${hex(id)} ${hex(id)}] >>",
        )
        val read = pdfText(bytes)
        assertTrue(read.toString(), read is PdfTextResult.Text && read.text.contains("ab 08:15 Berlin Hbf"))
    }

    @Test
    fun encryptedWithAPasswordStaysClosed() {
        fun hex(b: ByteArray) = "<" + b.joinToString("") { "%02X".format(it) } + ">"
        val bytes = pdf(
            listOf(
                catalog, pages, page("5 0 R", "<< /Font << /F1 4 0 R >> >>"), helvetica,
                "<< /Length LEN >>" to latin(ticket),
                "<< /Filter /Standard /V 2 /R 3 /Length 128 /O ${hex(ByteArray(32))} /U ${hex(ByteArray(32) { 1 })} /P -4 >>",
            ),
            trailer = "<< /Root 1 0 R /Encrypt 6 0 R /ID [<00112233445566778899AABBCCDDEEFF> <00112233445566778899AABBCCDDEEFF>] >>",
        )
        assertSame(PdfTextResult.Encrypted, pdfText(bytes))
    }

    @Test
    fun aScanHasNoText() {
        val bytes = pdf(
            listOf(
                catalog, pages, page("5 0 R", "<< /XObject << /Im1 4 0 R >> >>"),
                "<< /Type /XObject /Subtype /Image /Width 1 /Height 1 /BitsPerComponent 8 /ColorSpace /DeviceGray /Length LEN >>" to byteArrayOf(0),
                "<< /Length LEN >>" to latin("q 500 0 0 800 0 0 cm /Im1 Do Q"),
            ),
        )
        assertSame(PdfTextResult.NoText, pdfText(bytes))
    }

    @Test
    fun notAPdfAndBrokenOnes() {
        assertSame(PdfTextResult.NotPdf, pdfText(latin("BEGIN:VCALENDAR")))
        assertSame(PdfTextResult.NotPdf, pdfText(ByteArray(0)))
        val broken = pdf(listOf(catalog, pages, page("5 0 R", "<< /Font << /F1 4 0 R >> >>"), helvetica, "<< /Length LEN /Filter /FlateDecode >>" to latin("not deflated")))
        val read = pdfText(broken)
        assertTrue(read.toString(), read === PdfTextResult.NoText || read === PdfTextResult.NotPdf)
        // Cut off in the middle: no exception.
        val whole = pdf(twoByteTicket())
        pdfText(whole.copyOf(whole.size / 2))
    }
}
