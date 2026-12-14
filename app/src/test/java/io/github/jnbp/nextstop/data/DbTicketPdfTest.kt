package io.github.jnbp.nextstop.data

import io.github.jnbp.nextstop.ui.ImportProblem
import io.github.jnbp.nextstop.ui.readPdfImport
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.LocalTime
import java.util.zip.Deflater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv133import: a DB online ticket ("Online-Ticket") as DB's ticket system
 * writes it today, rebuilt with invented content: PDF 1.7 with an xref stream and its fonts and
 * page in object streams, FlateDecode content in a page turned upside down (cm), each piece of
 * text in its own BT with a mirrored Tm and a TJ array in marked content, the timetable written
 * column by column, WinAnsi Helvetica fonts, an unused Type0 Identity-H font without ToUnicode
 * and pictures. Before, its City-Ticket lines ("Start: …, 3:00 Uhr; Tarif…") were read as the
 * first stop, the platform and seat columns stuck to the stations and the day was the first
 * day the ticket is valid instead of the day of the trip.
 */
class DbTicketPdfTest {
    private val today = LocalDate.of(2026, 12, 11)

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

    // A piece of text as the ticket writes it: in marked content, its own BT, a mirrored Tm, a TJ array.
    private fun run(font: String, y: Double, text: String, mcid: Int) =
        "/Span <</MCID $mcid>>\nBDC\nBT\n/$font 8.333 Tf\n1 0 0 -1 0 $y Tm [(${text.replace("(", "\\(").replace(")", "\\)")})] TJ\nET\nEMC\n"

    // A block of lines at (x, y) of the turned page, one line every 10 points.
    private fun block(x: Double, y: Double, lines: List<Pair<String, String>>, mcid: Int) = buildString {
        append("q\n1 0 0 1 $x $y cm\n")
        lines.forEachIndexed { i, (font, text) -> append(run(font, 10.25 + 10 * i, text, mcid + i)) }
        append("Q\n")
    }

    /** The content of a ticket: [head] lines on top, then the timetable [rows] column by column, then [tail]. */
    private fun content(head: List<String>, columns: List<Pair<Double, List<String>>>, tail: List<String>): String = buildString {
        append("Q\n1 0 0 -1 0 841.889 cm\n")
        // A picture first (the logo), as the ticket draws it.
        append("q\n120 0 0 -60 42.5 90 cm\n/Im1 Do\nQ\n")
        append(block(42.519, 100.0, head.map { (if (it.endsWith(":") || it.startsWith("Ihre")) "F3" else "F1") to it }, 0))
        val top = 100.0 + 10 * head.size + 12
        columns.forEachIndexed { c, (x, cells) ->
            append("q\n1 0 0 1 $x $top cm\n")
            append("q\n1 0 0 1 0 0.141 cm 0 0 m 40 0 l S\nQ\n")
            cells.forEachIndexed { i, cell -> if (cell.isNotEmpty()) append(run(if (i == 0) "F3" else "F1", 10.25 + 10 * i, cell, 100 + 10 * c + i)) }
            append("Q\n")
        }
        val rows = columns.first().second.size
        append(block(42.519, top + 10 * rows + 12, tail.map { "F1" to it }, 300))
    }

    /** The PDF of [content]: 1.7, xref stream, fonts and page in an object stream, like the real ticket. */
    private fun ticketPdf(content: String): ByteArray {
        val packed = listOf(
            // 3: catalog, 4: pages, 5: page, 6-9: fonts, 10: descendant of the Type0 font.
            3 to "<< /Type /Catalog /Pages 4 0 R >>",
            4 to "<< /Type /Pages /Kids [5 0 R] /Count 1 >>",
            5 to "<< /Type /Page /Parent 4 0 R /MediaBox [0 0 595.275 841.889] /Contents 1 0 R " +
                "/Resources << /Font << /F1 6 0 R /F2 7 0 R /F3 8 0 R /F37 9 0 R >> /XObject << /Im1 2 0 R >> >> >>",
            6 to "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>",
            7 to "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Oblique /Encoding /WinAnsiEncoding >>",
            8 to "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>",
            9 to "<< /Type /Font /Subtype /Type0 /BaseFont /EAAAAA+LiberationSans-Bold /Encoding /Identity-H /DescendantFonts [10 0 R] >>",
            10 to "<< /Type /Font /Subtype /CIDFontType2 /BaseFont /EAAAAA+LiberationSans-Bold " +
                "/CIDSystemInfo << /Registry (Adobe) /Ordering (UCS) /Supplement 0 >> /CIDToGIDMap /Identity /W [0 [750]] >>",
        )
        val header = StringBuilder()
        val bodies = StringBuilder()
        packed.forEach { (num, body) ->
            header.append("$num ${bodies.length} ")
            bodies.append(body).append('\n')
        }
        val objStmData = header.toString() + bodies.toString()
        val out = ByteArrayOutputStream()
        val offsets = HashMap<Int, Int>()
        fun w(s: String) = out.write(latin(s))
        fun stream(num: Int, dict: String, data: ByteArray) {
            offsets[num] = out.size()
            w("$num 0 obj\n<< $dict /Length ${data.size} >>\nstream\n")
            out.write(data)
            w("\nendstream\nendobj\n")
        }
        w("%PDF-1.7\n%âãÏÓ\n")
        stream(1, "/Filter /FlateDecode", deflate(latin(content)))
        // A small grey picture (8 x 8), compressed.
        stream(2, "/Type /XObject /Subtype /Image /Width 8 /Height 8 /ColorSpace /DeviceGray /BitsPerComponent 8 /Filter /FlateDecode", deflate(ByteArray(64) { 0x80.toByte() }))
        stream(11, "/Type /ObjStm /N ${packed.size} /First ${header.length} /Filter /FlateDecode", deflate(latin(objStmData)))
        w("12 0 obj\n<< /Title (Deutsche Bahn Online-Ticket) /Producer (INFINICA) >>\nendobj\n")
        offsets[12] = out.size() - "12 0 obj\n<< /Title (Deutsche Bahn Online-Ticket) /Producer (INFINICA) >>\nendobj\n".length
        // The xref stream: free 0, plain 1, 2, 11, 12, packed 3-10 in 11.
        val xrefAt = out.size()
        val rows = ByteArrayOutputStream()
        fun row(type: Int, a: Int, b: Int) {
            rows.write(type)
            for (shift in intArrayOf(24, 16, 8, 0)) rows.write((a ushr shift) and 0xFF)
            rows.write((b ushr 8) and 0xFF)
            rows.write(b and 0xFF)
        }
        row(0, 0, 0xFFFF)
        row(1, offsets[1]!!, 0)
        row(1, offsets[2]!!, 0)
        packed.forEachIndexed { i, _ -> row(2, 11, i) }
        row(1, offsets[11]!!, 0)
        row(1, offsets[12]!!, 0)
        row(1, xrefAt, 0)
        stream(13, "/Type /XRef /Size 14 /W [1 4 2] /Root 3 0 R /Info 12 0 R /ID [<0123456789ABCDEF0123456789ABCDEF> <0123456789ABCDEF0123456789ABCDEF>] /Filter /FlateDecode", deflate(rows.toByteArray()))
        w("startxref\n$xrefAt\n%%EOF\n")
        return out.toByteArray()
    }

    private val head = listOf(
        "Online-Ticket",
        "ICE Fahrkarte",
        "Fahrtantritt ab 14.01.2027 bis 18.01.2027",
        "Sie k\\366nnen Ihren Zug frei w\\344hlen.",
        "Flexpreis (Hinfahrt)",
        "Klasse 2. Klasse",
        "Reisender 1 Person (ab 15 Jahre)",
        "Hinfahrt K\\366ln+City Hamburg+City",
        "City-Ticket-G\\374ltigkeit (Hinfahrt):",
        "Start: 15.01.27\\22616.01.27, 3:00 Uhr; Tarifgebiet K\\366ln",
        "Ziel: 15.01.27\\22616.01.27, 3:00 Uhr; Tarifbereich AB Hamburg",
        "Gesamtpreis 89,90 \\200. Gebucht am 14.01.2027 um 21:16 Uhr.",
        "Erika Musterfrau",
        "Auftragsnummer: 123456789012",
        "Ihre Reiseverbindung und Reservierung - Hinfahrt am 15.01.2027",
    )

    private val tail = listOf("Wichtige Nutzungshinweise:", "- Ihre Fahrkarte ist nur g\\374ltig mit einem amtlichen Lichtbildausweis.", "Ticketcode: ABCD1234 Seite 1 / 1")

    // Halt, Datum, Zeit, Gleis, Produkte, Reservierung / Hinweise: one column after the other.
    private fun table(stops: List<List<String>>): List<Pair<Double, List<String>>> {
        val titles = listOf("Halt", "Datum", "Zeit", "Gleis", "Produkte", "Reservierung / Hinweise")
        val xs = listOf(42.5, 170.0, 210.0, 255.0, 285.0, 350.0)
        return titles.indices.map { c -> xs[c] to (listOf(titles[c]) + stops.map { it[c] }) }
    }

    @Test
    fun dbOnlineTicketGivesItsTrip() {
        val pdf = ticketPdf(
            content(
                head,
                table(
                    listOf(
                        listOf("K\\366ln Hbf", "15.01.", "ab 06:43", "5", "ICE 2201", "1 Sitzplatz, Wg. 12, Pl. 45, 1 Fenster,"),
                        listOf("Hamburg Hbf", "15.01.", "an 10:51", "8", "", "WiFi, Res.-Nr. 111222333444"),
                    ),
                ),
                tail,
            ),
        )
        val read = pdfText(pdf)
        assertTrue(read.toString(), read is PdfTextResult.Text)
        val text = (read as PdfTextResult.Text).text
        assertTrue(text, text.contains("Köln Hbf 15.01. ab 06:43 5 ICE 2201"))
        val trip = parseTripText(text, today, TripImportKind.Pdf)
        assertEquals("Köln Hbf", trip.from)
        assertEquals("Hamburg Hbf", trip.to)
        assertEquals(LocalDate.of(2027, 1, 15), trip.date)
        assertEquals(LocalTime.of(6, 43), trip.departure)
        assertEquals(LocalTime.of(10, 51), trip.arrival)
        assertEquals(0, trip.arrivalDays)
        assertEquals(emptyList<String>(), trip.changes)
        assertTrue(trip.lines.toString(), "ICE 2201" in trip.lines)
        val (imported, problem) = readPdfImport(pdf, today)
        assertNull(problem)
        assertEquals("Köln Hbf", imported?.from)
    }

    @Test
    fun dbOnlineTicketWithAChangeAndNoPlatform() {
        val pdf = ticketPdf(
            content(
                head,
                table(
                    listOf(
                        listOf("K\\366ln Hbf", "15.01.", "ab 06:43", "", "ICE 2201", "1 Sitzplatz, Wg. 12, Pl. 45"),
                        listOf("Hannover Hbf", "15.01.", "an 09:30", "4", "", ""),
                        listOf("Hannover Hbf", "15.01.", "ab 09:41", "11", "IC 2083", ""),
                        listOf("Hamburg Hbf", "15.01.", "an 11:02", "", "", ""),
                    ),
                ),
                tail,
            ),
        )
        val trip = parseTripText((pdfText(pdf) as PdfTextResult.Text).text, today, TripImportKind.Pdf)
        assertEquals("Köln Hbf", trip.from)
        assertEquals("Hamburg Hbf", trip.to)
        assertEquals(listOf("Hannover Hbf"), trip.changes)
        assertEquals(LocalTime.of(6, 43), trip.departure)
        assertEquals(LocalTime.of(11, 2), trip.arrival)
        assertEquals(LocalDate.of(2027, 1, 15), trip.date)
        assertEquals(listOf("ICE 2201", "IC 2083"), trip.lines)
    }

    /** The English ticket of DB in the same layout (as text: the reader is the same). */
    @Test
    fun dbOnlineTicketInEnglish() {
        val text = """
            Online Ticket
            ICE ticket
            Valid from 14.01.2027 to 18.01.2027
            Flexpreis (outward journey)
            Outward journey Köln+City Hamburg+City
            City-Ticket validity (outward journey):
            Start: 15.01.27–16.01.27, 3:00 am; fare zone Köln
            Destination: 15.01.27–16.01.27, 3:00 am; fare zones A and B Hamburg
            Total price €89.90. Booked on 14.01.2027 at 21:16.
            Your itinerary and reservation - outward journey on 15.01.2027
            Stop Date Time Platform Products Reservation / Notes
            Köln Hbf 15.01. dep 06:43 5 ICE 2201 1 seat, coach 12, seat 45
            Hamburg Hbf 15.01. arr 10:51 8 WiFi, Res. no. 111222333444
        """.trimIndent()
        val trip = parseTripText(text, today, TripImportKind.Pdf)
        assertEquals("Köln Hbf", trip.from)
        assertEquals("Hamburg Hbf", trip.to)
        assertEquals(LocalDate.of(2027, 1, 15), trip.date)
        assertEquals(LocalTime.of(6, 43), trip.departure)
        assertEquals(LocalTime.of(10, 51), trip.arrival)
    }

    @Test
    fun aPdfSaysWhyItGivesNoTrip() {
        // Text, but no trip in it.
        val noTrip = ticketPdf(content(listOf("Rechnung", "Gesamtpreis 89,90 \\200", "Vielen Dank f\\374r Ihre Buchung."), table(emptyList()), tail))
        assertEquals(ImportProblem.PdfNoTrip, readPdfImport(noTrip, today).second)
        // A file that starts as a PDF but holds nothing readable.
        assertEquals(ImportProblem.PdfBroken, readPdfImport(latin("%PDF-1.7\n%%EOF\n"), today).second)
    }

    // rv133review: a ticket for both ways, two travellers, a Sparpreis.
    private val bothWays = """
        Online-Ticket
        Sparpreis (Hin- und Rückfahrt)
        Reisende 2 Personen (ab 15 Jahre)
        Hinfahrt Köln+City Hamburg+City
        Rückfahrt Hamburg+City Köln+City
        City-Ticket-Gültigkeit (Rückfahrt):
        Start: 18.01.27–19.01.27, 3:00 Uhr; Tarifbereich AB Hamburg
        Gesamtpreis 119,80 €. Gebucht am 14.01.2027 um 21:16 Uhr.
        Erika Musterfrau, Max Mustermann
        Ihre Reiseverbindung und Reservierung - Hinfahrt am 15.01.2027
        Halt Datum Zeit Gleis Produkte Reservierung / Hinweise
        Köln Hbf 15.01. ab 06:43 5 ICE 2201 2 Sitzplätze, Wg. 12, Pl. 45, 46
        Hamburg Hbf 15.01. an 10:51 8 WiFi
        Ihre Reiseverbindung und Reservierung - Rückfahrt am 18.01.2027
        Halt Datum Zeit Gleis Produkte Reservierung / Hinweise
        Hamburg Hbf 18.01. ab 17:05 7 ICE 2214
        Köln Hbf 18.01. an 21:15 3 WiFi
    """.trimIndent()

    @Test
    fun aTicketForBothWaysGivesTheWayThereFirst() {
        val trip = parseTripText(bothWays, today, TripImportKind.Pdf)
        assertEquals("Köln Hbf", trip.from)
        assertEquals("Hamburg Hbf", trip.to)
        assertEquals(LocalDate.of(2027, 1, 15), trip.date)
        assertEquals(LocalTime.of(6, 43), trip.departure)
        assertEquals(LocalTime.of(10, 51), trip.arrival)
        assertEquals(emptyList<String>(), trip.changes)
        assertEquals(listOf("ICE 2201"), trip.lines)
    }

    @Test
    fun aTicketForBothWaysGivesTheWayBackOnceTheWayThereIsPast() {
        val trip = parseTripText(bothWays, LocalDate.of(2027, 1, 16), TripImportKind.Pdf)
        assertEquals("Hamburg Hbf", trip.from)
        assertEquals("Köln Hbf", trip.to)
        assertEquals(LocalDate.of(2027, 1, 18), trip.date)
        assertEquals(LocalTime.of(17, 5), trip.departure)
        assertEquals(LocalTime.of(21, 15), trip.arrival)
        assertEquals(listOf("ICE 2214"), trip.lines)
    }

    /** rv133review: only the changes marked with "ab"/"an": the ends stay the trip's ends. */
    @Test
    fun unmarkedEndsStayWhereOnlyTheChangeIsMarked() {
        val trip = parseTripText("Köln Hbf 06:43\nHannover Hbf an 09:30\nHannover Hbf ab 09:41\nHamburg Hbf 11:02", today)
        assertEquals("Köln Hbf", trip.from)
        assertEquals("Hamburg Hbf", trip.to)
        assertEquals(listOf("Hannover Hbf"), trip.changes)
    }
}
