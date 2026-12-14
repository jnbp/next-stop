package io.github.jnbp.nextstop.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv129share: the entry of other apps (ShareReceiverActivity) and what of a share is a trip to
 * import (TripImportIntake), by their pure rules; and the manifest that keeps the app in one task.
 */
class ShareForwardTest {
    private val send = "android.intent.action.SEND"
    private val sendMultiple = "android.intent.action.SEND_MULTIPLE"
    private val view = "android.intent.action.VIEW"
    private val trip: (String) -> Boolean = { it.contains("Hbf") }

    @Test
    fun sharesAndLinksGoOnToThePage() {
        assertEquals(ShareRoute.Forward, ShareForward.route(send, launchedFromHistory = false))
        assertEquals(ShareRoute.Forward, ShareForward.route(sendMultiple, launchedFromHistory = false))
        assertEquals(ShareRoute.Forward, ShareForward.route(view, launchedFromHistory = false))
    }

    @Test
    fun replayFromRecentsOrOtherActionsOnlyOpenTheApp() {
        assertEquals(ShareRoute.OpenOnly, ShareForward.route(send, launchedFromHistory = true))
        assertEquals(ShareRoute.OpenOnly, ShareForward.route("android.intent.action.MAIN", launchedFromHistory = false))
        assertEquals(ShareRoute.OpenOnly, ShareForward.route(null, launchedFromHistory = false))
    }

    @Test
    fun forwardGoesIntoTheOneTaskNeverADocument() {
        val newTask = 0x10000000
        val clearTop = 0x04000000
        val singleTop = 0x20000000
        val f = ShareForward.FORWARD_FLAGS
        assertEquals(newTask or clearTop or singleTop, f)
        val newDocument = 0x00080000
        val multipleTask = 0x08000000
        val clearTask = 0x00008000
        val fromHistory = 0x00100000
        val dropped = ShareForward.DROPPED_FLAGS
        for (flag in listOf(newDocument, multipleTask, clearTask, fromHistory)) assertTrue("dropped $flag", dropped and flag != 0)
        assertEquals(0, f and dropped)
    }

    @Test
    fun onlyTheTextOfAShareIsHandedOnAsExtras() {
        assertEquals(listOf("android.intent.extra.SUBJECT", "android.intent.extra.TEXT"), ShareForward.TEXT_EXTRAS)
    }

    @Test
    fun theEntryNeverCopiesTheCallersExtrasOrFlags() {
        // The entry rebuilds the intent: no bundle, component, selector or flags of the caller.
        val src = listOf("src/main/java/io/github/jnbp/nextstop/ShareReceiverActivity.kt", "app/src/main/java/io/github/jnbp/nextstop/ShareReceiverActivity.kt")
            .map(::File).firstOrNull { it.isFile }?.readText() ?: return
        for (bad in listOf("putExtras(", "source.extras", ".component", "selector", "source.flags or", "addFlags(source", "Intent(source")) {
            assertFalse("entry must not use $bad", src.contains(bad))
        }
    }

    @Test
    fun grantsTakeContentOnlyOnceInOrder() {
        val got = ShareForward.grants("content://a/1", listOf("content://a/2", "content://a/1"), listOf("content://a/3", "https://x"), { it.startsWith("content:") })
        assertEquals(listOf("content://a/1", "content://a/2", "content://a/3"), got)
        assertEquals(emptyList<String>(), ShareForward.grants(null, emptyList(), listOf("geo:0,0?q=x")) { it.startsWith("content:") })
    }

    @Test
    fun sharedTextJoinsSubjectAndTextAndCuts() {
        assertEquals("Reise\nab 08:15", sharedTextOf("Reise", "ab 08:15", 100))
        assertEquals("ab 08:15", sharedTextOf("  ", "ab 08:15", 100))
        assertEquals("Reise", sharedTextOf("Reise", null, 100))
        assertEquals(null, sharedTextOf(null, " ", 100))
        assertEquals("abc", sharedTextOf("abcdef", null, 3))
    }

    @Test
    fun sendWithFileIsFiles() {
        assertEquals(ImportIntakeKind.Files, importIntakeKind(send, "application/pdf", 1, null, null, null, trip))
        assertEquals(ImportIntakeKind.Files, importIntakeKind(send, "text/calendar", 1, null, null, "Termin", trip))
        assertEquals(ImportIntakeKind.Files, importIntakeKind(send, null, 1, null, null, null, trip))
        // An image or any other file type goes to the import too (it says what it could not read).
        assertEquals(ImportIntakeKind.Files, importIntakeKind(send, "image/png", 1, null, null, null, trip))
    }

    @Test
    fun sendTextIsATripOnlyWhereItReadsAsOne() {
        assertEquals(ImportIntakeKind.Text, importIntakeKind(send, "text/plain", 0, null, null, "Berlin Hbf → Potsdam Hbf", trip))
        // A place (a maps link, an address) stays a shared place.
        assertEquals(ImportIntakeKind.None, importIntakeKind(send, "text/plain", 0, null, null, "Alexanderplatz 1", trip))
        assertEquals(ImportIntakeKind.None, importIntakeKind(send, "text/plain", 0, null, null, null, trip))
        // A text file shared as text/plain with a stream is read as text, not as a file.
        assertEquals(ImportIntakeKind.None, importIntakeKind(send, "text/plain", 1, null, null, null, trip))
    }

    @Test
    fun sendMultiple() {
        assertEquals(ImportIntakeKind.Files, importIntakeKind(sendMultiple, "application/pdf", 2, null, null, null, trip))
        assertEquals(ImportIntakeKind.Text, importIntakeKind(sendMultiple, "text/plain", 0, null, null, "irgendwas", trip))
        assertEquals(ImportIntakeKind.None, importIntakeKind(sendMultiple, "application/pdf", 0, null, null, null, trip))
    }

    @Test
    fun viewOnlyContentCalendarOrTicket() {
        assertEquals(ImportIntakeKind.Files, importIntakeKind(view, "text/calendar", 0, "content", "x", null, trip))
        assertEquals(ImportIntakeKind.Files, importIntakeKind(view, null, 0, "content", "Reise.ICS", null, trip))
        assertEquals(ImportIntakeKind.Files, importIntakeKind(view, null, 0, "content", "ticket.pdf", null, trip))
        assertEquals(ImportIntakeKind.None, importIntakeKind(view, "text/calendar", 0, "file", "a.ics", null, trip))
        // The links of the app and "navigate here" are no import.
        assertEquals(ImportIntakeKind.None, importIntakeKind(view, null, 0, "nextstop", "departures", null, trip))
        assertEquals(ImportIntakeKind.None, importIntakeKind(view, null, 0, "geo", null, null, trip))
        assertEquals(ImportIntakeKind.None, importIntakeKind(view, null, 0, null, null, null, trip))
        assertEquals(ImportIntakeKind.None, importIntakeKind("android.intent.action.MAIN", null, 0, null, null, "Berlin Hbf", trip))
    }

    private fun manifest(): String? = listOf("src/main/AndroidManifest.xml", "app/src/main/AndroidManifest.xml").map(::File).firstOrNull { it.isFile }?.readText()

    private fun activity(xml: String, name: String): String {
        val start = xml.indexOf("android:name=\"$name\"")
        assertTrue("$name in the manifest", start >= 0)
        val open = xml.lastIndexOf("<activity", start)
        val end = xml.indexOf("</activity", start).let { if (it < 0) xml.length else it }
        return xml.substring(open, end)
    }

    @Test
    fun manifestKeepsOnePageInOneTask() {
        val xml = manifest() ?: return
        val main = activity(xml, ".MainActivity")
        assertTrue(main.contains("android:launchMode=\"singleTask\""))
        assertTrue(main.contains("android:documentLaunchMode=\"never\""))
        assertFalse("no share filter on MainActivity", main.contains("android.intent.action.SEND"))
        assertFalse("no link filter on MainActivity", main.contains("android.intent.action.VIEW"))
        val entry = activity(xml, ".ShareReceiverActivity")
        for (attr in listOf("android:noHistory=\"true\"", "android:excludeFromRecents=\"true\"", "android:exported=\"true\"")) assertTrue(attr, entry.contains(attr))
        assertTrue(entry.contains("android.intent.action.SEND"))
        assertTrue(entry.contains("android:scheme=\"nextstop\""))
        assertTrue(entry.contains("android:scheme=\"geo\""))
        val alias = xml.substring(xml.indexOf("android:name=\".TripImport\""))
        assertTrue(alias.substringBefore(">").contains("android:targetActivity=\".ShareReceiverActivity\""))
    }

    // rv136: the res folder next to the manifest found, and a string of it in [folder] ("values", "values-de").
    private fun string(folder: String, name: String): String? {
        val res = listOf("src/main/res", "app/src/main/res").map(::File).firstOrNull { it.isDirectory } ?: return null
        val pattern = Regex("<string name=\"" + Regex.escape(name) + "\"[^>]*>([^<]*)</string>")
        return File(res, folder).listFiles { f -> f.name.endsWith(".xml") }?.firstNotNullOfOrNull { f -> pattern.find(f.readText())?.groupValues?.get(1) }
    }

    /**
     * rv136 (the owner): in Android's share sheet the label of a share target was long ("Reise
     * übernehmen" with the app name) and cut off. Every exported share and VIEW entry is named by
     * at most 12 characters in German and English: the filter's own label, else its activity's.
     */
    @Test
    fun shareAndOpenWithLabelsAreShort() {
        val xml = manifest() ?: return
        val entries = Regex("<(activity-alias|activity)\\s([^>]*[^/])>(.*?)</\\1>", RegexOption.DOT_MATCHES_ALL).findAll(xml).toList()
        var checked = 0
        for (entry in entries) {
            val head = entry.groupValues[2]
            if (!head.contains("android:exported=\"true\"")) continue
            val own = Regex("android:label=\"@string/(\\w+)\"").find(head)?.groupValues?.get(1)
            for (filter in Regex("<intent-filter([^>]*)>(.*?)</intent-filter>", RegexOption.DOT_MATCHES_ALL).findAll(entry.groupValues[3])) {
                val actions = filter.groupValues[2]
                if (listOf("SEND\"", "SEND_MULTIPLE\"", "VIEW\"").none { actions.contains("android.intent.action.$it") }) continue
                val label = Regex("android:label=\"@string/(\\w+)\"").find(filter.groupValues[1])?.groupValues?.get(1) ?: own
                assertTrue("a label for every share or VIEW entry", label != null)
                // rv136 review: "Open with" (VIEW) keeps the app's name; only the share entries read "Importieren".
                if (listOf("SEND\"", "SEND_MULTIPLE\"").none { actions.contains("android.intent.action.$it") }) {
                    assertEquals("VIEW entry named by the app", "app_name", label)
                }
                for (folder in listOf("values", "values-de")) {
                    val text = string(folder, label!!) ?: string("values", label)
                    assertTrue("@string/$label in $folder", text != null)
                    assertTrue("\"$text\" ($folder) is at most 12 characters", text!!.length <= 12)
                }
                checked++
            }
        }
        assertTrue("share entries found", checked >= 3)
        // rv136 review: pictures are not offered (the import reads text, calendar files and PDFs, no OCR).
        assertFalse("no image or catch-all type in the manifest", Regex("android:mimeType=\"(image/[^\"]*|\\*/\\*|\\*)\"").containsMatchIn(xml))
        // The share of a ticket or calendar entry and of a text read "Importieren" / "Import".
        assertEquals("Importieren", string("values-de", "share_import_label"))
        assertEquals("Import", string("values", "share_import_label"))
    }
}
