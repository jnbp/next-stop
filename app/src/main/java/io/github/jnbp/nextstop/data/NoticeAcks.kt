package io.github.jnbp.nextstop.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject
import java.security.MessageDigest
import java.time.OffsetDateTime

/*
 * rv120: a disruption notice the traveller has taken note of ("Ausblenden" on the page of a
 * journey or in "Störungen") no longer raises the warning sign anywhere: not on the columns of
 * the chart, not on the rows of the list, not on the cards of "My routes", not in a notification.
 * It folds into a quiet line "1 ausgeblendete Meldung" instead, where it can be shown again.
 *
 * What is acknowledged is the notice as it reads now: its key is a fingerprint of the provider's
 * words (lower case without punctuation, link placeholders or extra spaces, see [normalNotice];
 * the same in either language of the app) and the end of its validity. A notice whose text
 * changes, or whose end moves later, is news again; so is every other notice.
 * The provider's id is not part of the key: the same notice comes with another id, or none, from
 * another backend (the journeys and the overview are asked from different ones), and a notice
 * that kept its id but changed its words must come back anyway.
 *
 * Only text notices are acknowledged. A cancelled ride, a missed change or a new platform are the
 * journey's own live state (Leg.cancelled, the platforms, the ratings), never a [Warning], and
 * stay as they are; a remark that only reports a cancelled or replaced run or stop cannot be
 * hidden either (see [noticeHideable]).
 *
 * Each acknowledgement is kept until the notice's validity ends, or [NOTICE_ACK_KEEP_MILLIS]
 * where it names no end; then it goes (see [prunedNoticeAcks]).
 */

/** How long a notice without an end of its validity stays acknowledged: 30 days. */
const val NOTICE_ACK_KEEP_MILLIS = 30L * 24 * 60 * 60 * 1000

/** At most this many acknowledgements are kept (the ones that last longest). */
const val NOTICE_ACK_MAX = 400

/**
 * The words of a notice as its key reads them: the provider's own words ([original] where the app
 * shows [summary] and [text] in its language, else headline and text), [normalNotice]d. So the key
 * does not change with the app's language, and a copy of the notice put into the app's words
 * (see inAppLanguage) is the same notice as the one shown as it came.
 */
internal fun noticeFingerprint(summary: String, text: String, original: String?): String {
    val words = normalNotice(original ?: providerWords(summary, text))
    val digest = MessageDigest.getInstance("SHA-256").digest(words.toByteArray(Charsets.UTF_8))
    return digest.take(10).joinToString("") { "%02x".format(it) }
}

// Headline and text as inAppLanguage keeps them in Warning.original: each once, trimmed, one per line.
private fun providerWords(summary: String, text: String): String =
    listOf(summary, text).map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString("\n")

/** The key of a notice of [summary], [text], [original] valid until [validUntil] (see above). */
internal fun noticeAckKeyOf(summary: String, text: String, original: String?, validUntil: OffsetDateTime?): String =
    noticeFingerprint(summary, text, original) + "@" + (validUntil?.toEpochSecond()?.toString() ?: "-")

/**
 * How much later the end of a notice may be than the end it had when it was acknowledged and still
 * count as the same: one hour, for sources that round it differently ("23:59" and "23:59:59", the
 * start of the next hour). A notice extended by more is news again; one that ends sooner is not.
 */
const val NOTICE_ACK_END_SLACK_SECONDS = 60L * 60

/*
 * rv120 review (safety): a notice that is only the cancellation of the run or of a stop ("Fahrt
 * fällt aus", "Halt entfällt", "Ersatzverkehr mit Bussen", "Stop cancelled") can be the only word
 * of it: some providers send a cancellation as a remark and nothing else (the ride's own flag stays
 * false). Such a notice can never be hidden: it has no "Ausblenden", and an acknowledgement of it
 * (from an older version, or the same words in a long notice) counts for nothing. Long notices of a
 * line ("U6: Zwischen A und B fahren wegen Bauarbeiten keine Züge … Ersatzverkehr …") are the known
 * disruptions the traveller wants to take note of, and stay hideable.
 */

/** Longer than this (in its plain words) a notice that names a cancellation is one about a line or an area, not a remark about one run. */
const val NOTICE_CANCELLATION_REMARK_MAX = 100

/** Longer than this a notice that names a replacement is one about a line ("U6: Ersatzverkehr … zwischen A und B"), not the remark "Ersatzverkehr mit Bussen". */
const val NOTICE_REPLACEMENT_REMARK_MAX = 40

// Parts of the plain words (see normalNotice: lower case, no punctuation) of a remark about a cancelled run or stop.
private val CANCELLATION_PARTS = listOf(
    "fällt aus", "fallen aus", "fällt teilweise aus", "entfällt", "entfallen", "zugausfall", "fahrtausfall", "teilausfall",
    "kein halt", "hält nicht", "halten nicht", "ohne halt", "verkehrt nicht", "verkehren nicht", "fährt nicht",
    "cancelled", "canceled", "cancellation", "does not stop", "do not stop", "not stopping", "no service",
    "not running", "does not run",
)

// "Dieser Zug fällt heute zwischen A und B aus": the verb split around its words.
private val SPLIT_CANCELLATION = Regex("""\b(fällt|fallen)\b.*\baus\b""")

// The same for a run replaced by another (a bus for the train): only as a bare remark.
private val REPLACEMENT_PARTS = listOf("ersatzverkehr", "schienenersatz", "ersatzbus", "replacement")

/** True when the notice of [summary], [text], [original] is a remark that a run or a stop is cancelled or replaced (see above). */
fun noticeReportsCancellation(summary: String, text: String, original: String?): Boolean {
    val length = normalNotice(original ?: providerWords(summary, text)).length
    if (length > NOTICE_CANCELLATION_REMARK_MAX) return false
    val words = " " + normalNotice(summary + " " + text + " " + original.orEmpty()) + " "
    return CANCELLATION_PARTS.any { it in words } || SPLIT_CANCELLATION.containsMatchIn(words) || (length <= NOTICE_REPLACEMENT_REMARK_MAX && REPLACEMENT_PARTS.any { it in words })
}

/** True when [warning] may be hidden (see above): not a remark of a cancelled or replaced run or stop. */
fun noticeHideable(warning: Warning): Boolean = ackInfoOf(warning).hideable

/** True when [item] may be hidden (see [noticeHideable]). */
fun noticeHideable(item: Disruption): Boolean = !noticeReportsCancellation(item.summary, item.text, item.original)

// What the acknowledgements need of a notice, worked out once: the chart asks for the notices of every ride while it draws.
private class AckInfo(val key: String, val hideable: Boolean)

private val infoCache = object : LinkedHashMap<Warning, AckInfo>(64, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Warning, AckInfo>?): Boolean = size > 512
}

private fun ackInfoOf(warning: Warning): AckInfo =
    synchronized(infoCache) { infoCache[warning] }
        ?: AckInfo(
            noticeAckKeyOf(warning.summary, warning.text, warning.original, warning.validUntil),
            !noticeReportsCancellation(warning.summary, warning.text, warning.original),
        ).also { info -> synchronized(infoCache) { infoCache[warning] = info } }

/** The acknowledgement key of [warning] (see above). */
fun noticeAckKey(warning: Warning): String = ackInfoOf(warning).key

/** The acknowledgement key of [item], a notice of the overview: the same as of the notice of a ride it was made of. */
fun noticeAckKey(item: Disruption): String = noticeAckKeyOf(item.summary, item.text, item.original, item.validUntil)

/** Until when an acknowledgement made at [now] (ms) holds: the end of the notice (and its slack, see [NOTICE_ACK_END_SLACK_SECONDS]), else [NOTICE_ACK_KEEP_MILLIS]. */
fun noticeAckExpiry(validUntil: OffsetDateTime?, now: Long): Long =
    validUntil?.let { it.toInstant().toEpochMilli() + NOTICE_ACK_END_SLACK_SECONDS * 1000 } ?: (now + NOTICE_ACK_KEEP_MILLIS)

/** [acks] (key to the time it ends) at [now]: without those that ended, at most [NOTICE_ACK_MAX]. */
fun prunedNoticeAcks(acks: Map<String, Long>, now: Long): Map<String, Long> {
    val left = acks.filterValues { it > now }
    return if (left.size <= NOTICE_ACK_MAX) left else left.entries.sortedByDescending { it.value }.take(NOTICE_ACK_MAX).associate { it.key to it.value }
}

// The acknowledgements by the words of their notices: each fingerprint to the ends (epoch s, null: none named) and expiries.
private class AckIndex(val source: Map<String, Long>, val byWords: Map<String, List<Pair<Long?, Long>>>)

@Volatile
private var lastIndex: AckIndex? = null

private fun indexOf(acks: Map<String, Long>): AckIndex {
    lastIndex?.takeIf { it.source === acks }?.let { return it }
    val byWords = HashMap<String, MutableList<Pair<Long?, Long>>>()
    for ((key, expiry) in acks) {
        val at = key.lastIndexOf('@')
        if (at <= 0) continue
        byWords.getOrPut(key.substring(0, at)) { ArrayList(1) }.add(key.substring(at + 1).toLongOrNull() to expiry)
    }
    return AckIndex(acks, byWords).also { lastIndex = it }
}

/**
 * True when the notice of key [key] is among [acks] at [now] (ms): the same words acknowledged, not
 * yet over, and its end not moved later than the acknowledged one (beyond [NOTICE_ACK_END_SLACK_SECONDS]).
 * A notice naming no end, or acknowledged without one, matches on its words alone: one source names
 * the end, another not (the journeys and the overview are asked from different ones).
 */
internal fun noticeKeyAcknowledged(key: String, acks: Map<String, Long>, now: Long): Boolean {
    if (acks.isEmpty()) return false
    acks[key]?.let { if (it > now) return true }
    val at = key.lastIndexOf('@')
    if (at <= 0) return false
    val end = key.substring(at + 1).toLongOrNull()
    val known = indexOf(acks).byWords[key.substring(0, at)] ?: return false
    return known.any { (ackedEnd, expiry) ->
        expiry > now && (end == null || ackedEnd == null || end <= ackedEnd + NOTICE_ACK_END_SLACK_SECONDS)
    }
}

/** True when [warning] is among [acks] (keys), at [now] (ms): acknowledged and not yet over; never a cancellation remark (see [noticeHideable]). */
fun noticeAcknowledged(warning: Warning, acks: Map<String, Long>, now: Long = System.currentTimeMillis()): Boolean {
    if (acks.isEmpty()) return false
    val info = ackInfoOf(warning)
    return info.hideable && noticeKeyAcknowledged(info.key, acks, now)
}

/** True when [item] is among [acks] at [now] (see [noticeAcknowledged]). */
fun noticeAcknowledged(item: Disruption, acks: Map<String, Long>, now: Long = System.currentTimeMillis()): Boolean =
    acks.isNotEmpty() && noticeHideable(item) && noticeKeyAcknowledged(noticeAckKey(item), acks, now)

/** [acks] without every acknowledgement of the words of [key] (whatever end it was made with): "Wieder anzeigen", "Rückgängig". */
internal fun withoutWordsOf(acks: Map<String, Long>, key: String): Map<String, Long> {
    val words = key.substringBeforeLast('@')
    return acks.filterKeys { it.substringBeforeLast('@') != words }
}

/** [items] without those acknowledged among [acks] (the cards and the pill of "My routes"). */
fun unacknowledged(items: List<Disruption>, acks: Map<String, Long>, now: Long = System.currentTimeMillis()): List<Disruption> =
    if (acks.isEmpty()) items else items.filterNot { noticeAcknowledged(it, acks, now) }

/**
 * The acknowledged notices, kept in a small preferences file of their own. [acks] is state: what
 * reads it while composing (the chart, the page of a journey, "Störungen") follows a change at
 * once. Read at the start of the process (NextStopApp), so the workers behind the app (the
 * disruption watch, the planned trips) know it too.
 */
object NoticeAcks {
    /** The keys of the acknowledged notices, each to the time (ms) its acknowledgement ends. */
    var acks by mutableStateOf<Map<String, Long>>(emptyMap())
        private set

    private var loaded = false

    fun install(context: Context) {
        if (loaded) return
        loaded = true
        val text = store(context).getString(KEY_ACKS, null) ?: return
        val read = try {
            val json = JSONObject(text)
            json.keys().asSequence().associateWith { json.optLong(it) }
        } catch (e: Exception) {
            emptyMap()
        }
        val now = System.currentTimeMillis()
        val pruned = prunedNoticeAcks(read, now)
        acks = pruned
        if (pruned.size != read.size) save(context, pruned)
    }

    fun isAcknowledged(warning: Warning): Boolean = noticeAcknowledged(warning, acks)

    fun isAcknowledged(item: Disruption): Boolean = noticeAcknowledged(item, acks)

    fun hide(context: Context, warning: Warning) {
        if (!noticeHideable(warning)) return
        hideKey(context, noticeAckKey(warning), noticeAckExpiry(warning.validUntil, System.currentTimeMillis()))
    }

    fun hide(context: Context, item: Disruption) {
        if (!noticeHideable(item)) return
        hideKey(context, noticeAckKey(item), noticeAckExpiry(item.validUntil, System.currentTimeMillis()))
    }

    fun show(context: Context, warning: Warning) = showKey(context, noticeAckKey(warning))

    fun show(context: Context, item: Disruption) = showKey(context, noticeAckKey(item))

    private fun hideKey(context: Context, key: String, until: Long) = hideAll(context, listOf(key to until))

    /**
     * rv149: hides the notices [items] (each key to the end of its acknowledgement) at once, as
     * "Ausblenden" in a notification does, without the app open: reads what is stored first.
     */
    fun hideAll(context: Context, items: List<Pair<String, Long>>) {
        if (items.isEmpty()) return
        install(context)
        save(context, noticeAcksWithHidden(acks, items, System.currentTimeMillis()))
    }

    private fun showKey(context: Context, key: String) {
        // Every acknowledgement of these words: the notice may have matched one with another end (see noticeKeyAcknowledged).
        val left = withoutWordsOf(acks, key)
        if (left.size == acks.size) return
        save(context, left)
    }

    private fun save(context: Context, items: Map<String, Long>) {
        acks = items
        store(context).edit().putString(KEY_ACKS, JSONObject(items).toString()).apply()
    }

    private fun store(context: Context) = context.getSharedPreferences(STORE, Context.MODE_PRIVATE)

    private const val STORE = "notice-acks"
    private const val KEY_ACKS = "acks"
}

/** A notice hidden whose end has passed already still goes for the day: it was on screen. */
internal const val NOTICE_ACK_MIN_KEEP_MILLIS = 24L * 60 * 60 * 1000

/** rv149: [acks] with [items] (key to end) hidden as well, each for at least a day from [now]; the same twice is the same. */
fun noticeAcksWithHidden(acks: Map<String, Long>, items: List<Pair<String, Long>>, now: Long): Map<String, Long> =
    prunedNoticeAcks(acks + items.map { (key, until) -> key to maxOf(until, now + NOTICE_ACK_MIN_KEEP_MILLIS, acks[key] ?: 0L) }, now)

/** rv149: what "Ausblenden" in a notification of [items] hides: each notice that can be hidden, by its key, to its end. */
fun disruptionHideRequest(items: List<Disruption>, now: Long): List<Pair<String, Long>> =
    items.filter { noticeHideable(it) }.map { noticeAckKey(it) to noticeAckExpiry(it.validUntil, now) }.distinctBy { it.first }
