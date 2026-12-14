package io.github.jnbp.nextstop.ui

import android.content.Intent

/*
 * rv129share: what the entry for other apps (ShareReceiverActivity) does with what they send,
 * and which part of a share reads as a trip to import (TripImportIntake). Pure: no Android
 * objects, only their parts, so the rules are tested on the JVM (ShareForwardTest).
 */

/** What the share entry does with an intent: hand it to the app's page, or only bring the app to the front. */
internal enum class ShareRoute { Forward, OpenOnly }

/** What a share holds for an import: files (a calendar entry, a ticket PDF), a text that reads as a trip, or nothing for it. */
internal enum class ImportIntakeKind { Files, Text, None }

internal object ShareForward {
    /**
     * Into the app's one task, to its one page: the task is brought to the front, what lies
     * over the page goes, and the page there takes the intent (onNewIntent); without a task one
     * is made. Never a document or a task of its own (as the share sheet of some apps asks).
     */
    const val FORWARD_FLAGS: Int = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP

    /** Flags of a launch that must never reach the page from the share entry. */
    const val DROPPED_FLAGS: Int = Intent.FLAG_ACTIVITY_NEW_DOCUMENT or Intent.FLAG_ACTIVITY_MULTIPLE_TASK or
        Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY

    /**
     * The extras of a share handed on as text (with its files, Intent.EXTRA_STREAM, read
     * separately): nothing else of what the caller put in its intent reaches the page.
     */
    val TEXT_EXTRAS: List<String> = listOf(Intent.EXTRA_SUBJECT, Intent.EXTRA_TEXT)

    private val FORWARDED_ACTIONS = setOf(Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE, Intent.ACTION_VIEW)

    /**
     * A share, a calendar entry or a link goes on to the page; anything else, and the entry
     * opened again from the recent apps (its share is not asked for twice), only opens the app.
     */
    fun route(action: String?, launchedFromHistory: Boolean): ShareRoute =
        if (!launchedFromHistory && action in FORWARDED_ACTIONS) ShareRoute.Forward else ShareRoute.OpenOnly

    /**
     * The content the page must be allowed to read, in order and each once: the data of a
     * "open with", then the shared files, then what the share put in its clip. Only content
     * of other apps ([isContent]); a text or a link needs no grant.
     */
    fun <T> grants(data: T?, streams: List<T>, clip: List<T>, isContent: (T) -> Boolean): List<T> =
        (listOfNotNull(data) + streams + clip).filter(isContent).distinct()
}

/** The text of a share: its subject and its text, one under the other, at most [max] characters; null when empty. */
internal fun sharedTextOf(subject: CharSequence?, body: CharSequence?, max: Int): String? {
    val s = subject?.toString()?.takeIf { it.isNotBlank() }
    val b = body?.toString()?.takeIf { it.isNotBlank() }
    return listOfNotNull(s, b).joinToString("\n").take(max).takeIf { it.isNotBlank() }
}

/** The MIME types of files an import reads (octet-stream: what some apps call any file). */
internal val IMPORT_FILE_TYPES = setOf("application/pdf", "text/calendar", "text/x-vcalendar", "application/ics", "application/octet-stream")

/**
 * Which part of a share is a trip to import. [type] the MIME type in lower case, [streams] the
 * number of shared files, [dataScheme]/[dataName] the scheme and last path segment of the data
 * of an "open with", [text] the shared text, [looksLikeTrip] whether a text reads as a trip.
 * A shared text that reads as no trip is no import (it stays a shared place, see AppLinks).
 */
internal fun importIntakeKind(
    action: String?,
    type: String?,
    streams: Int,
    dataScheme: String?,
    dataName: String?,
    text: String?,
    looksLikeTrip: (String) -> Boolean,
): ImportIntakeKind = when (action) {
    Intent.ACTION_SEND -> when {
        streams > 0 && (type == null || type in IMPORT_FILE_TYPES || !type.startsWith("text/plain")) -> ImportIntakeKind.Files
        text != null && looksLikeTrip(text) -> ImportIntakeKind.Text
        else -> ImportIntakeKind.None
    }
    Intent.ACTION_SEND_MULTIPLE -> when {
        streams > 0 -> ImportIntakeKind.Files
        text != null -> ImportIntakeKind.Text
        else -> ImportIntakeKind.None
    }
    Intent.ACTION_VIEW -> {
        // Only content shared by another app; never a file path (that could name the app's own files).
        val name = dataName?.lowercase().orEmpty()
        if (dataScheme != "content") {
            ImportIntakeKind.None
        } else if (type in IMPORT_FILE_TYPES || name.endsWith(".pdf") || name.endsWith(".ics")) {
            ImportIntakeKind.Files
        } else {
            ImportIntakeKind.None
        }
    }
    else -> ImportIntakeKind.None
}
