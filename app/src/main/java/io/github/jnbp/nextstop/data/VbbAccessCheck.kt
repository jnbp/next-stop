package io.github.jnbp.nextstop.data

import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/*
 * "VBB-Zugang prüfen" of the developer options: one search for a place and one departure board
 * against the system of the official VBB API this build asks, so the owner of an access id can
 * see that it works: OK, or the HTTP status with the errorCode and errorText of the server.
 * Two requests per tap, never more, and nothing on its own. The access id is in no line of the
 * result (see vbbScrub); the address of a request is never part of it.
 */

/** What one request of the check gave. [status] is null when the server did not answer; [errorText] is already scrubbed. */
data class VbbCheckStep(
    val label: String,
    val ok: Boolean,
    val status: Int?,
    val errorCode: String?,
    val errorText: String?,
    /** The places or departures in the answer. */
    val count: Int,
    val serverVersion: String?,
    val dialectVersion: String?,
    /** The header X-Request-ID, which the VBB asks for in a support request. */
    val requestId: String?,
    val millis: Long,
)

/** The check as a whole: the [host] asked, whether it is a system for development, and its [steps]. */
class VbbCheckResult(val host: String, val testSystem: Boolean, val steps: List<VbbCheckStep>) {
    val ok: Boolean
        get() = steps.size == CHECK_STEPS && steps.all { it.ok }

    /** The result as text to read and copy (German, as the other checks of the developer options). */
    fun text(): String = buildString {
        append("VBB-Zugang · ").append(host).append(if (testSystem) " (Testsystem)" else " (Produktivsystem)").append('\n')
        for (step in steps) {
            append(step.label).append(": ")
            append(if (step.ok) "OK" else "FEHLER")
            append(" · ").append(step.status?.let { "HTTP $it" } ?: "keine Antwort")
            if (step.ok) append(" · ").append(step.count).append(" Einträge")
            step.errorCode?.let { append(" · ").append(it) }
            append(" · ").append(step.millis).append(" ms\n")
            step.errorText?.let { append("  ").append(it).append('\n') }
            vbbCheckHint(step)?.let { append("  → ").append(it).append('\n') }
            step.requestId?.let { append("  X-Request-ID: ").append(it).append('\n') }
        }
        steps.firstOrNull { it.serverVersion != null }?.let {
            append("Server ").append(it.serverVersion).append(" · Dialekt ").append(it.dialectVersion ?: "?").append('\n')
        }
        append(
            when {
                ok -> "Ergebnis: Der Zugang funktioniert."
                steps.size < CHECK_STEPS -> "Ergebnis: Kein Zugang – die Abfahrtstafel wurde nicht mehr gefragt."
                else -> "Ergebnis: Der Zugang funktioniert nicht vollständig."
            },
        )
    }

    companion object {
        /** The requests of a full check: the search and the board. */
        const val CHECK_STEPS = 2
    }
}

/** What a failed [step] most likely means, by what the VBB documents; null where nothing is known. */
internal fun vbbCheckHint(step: VbbCheckStep): String? = when {
    step.ok -> null
    step.status == null -> "Keine Verbindung zum Server (Netz, Adresse in vbbBaseUrl)."
    step.errorCode == "API_AUTH" -> "Zugangskennung unbekannt, gesperrt oder für dieses System bzw. diesen Dienst nicht freigeschaltet."
    step.errorCode == "API_PARAM" -> "Der Server vermisst einen Parameter oder lehnt einen Wert ab (siehe Text)."
    step.errorCode == "API_QUOTA" || step.status == 429 -> "Anfragelimit erreicht – später erneut versuchen."
    // The web server, not the interface: a path without /latest answers 404 (production) or an empty 401 (demo).
    step.errorCode == null && (step.status == 404 || step.status == 401) ->
        "Die Adresse ist dem Server unbekannt: vbbBaseUrl muss auf …/api/fahrinfo/latest enden."
    (step.status ?: 0) >= 500 -> "Fehler des Servers – später erneut versuchen."
    else -> null
}

/**
 * Runs the check with [source]: the stops named [query], then the departures of the first one
 * (of [fallbackStop] where the search named none). After a refused search the board is not
 * asked, so a wrong id leaves one failed attempt, not two.
 */
suspend fun vbbAccessCheck(
    source: VbbHafasSource,
    testSystem: Boolean,
    query: String = "Alexanderplatz",
    fallbackStop: String = "900100003",
): VbbCheckResult = withContext(Dispatchers.IO) {
    val steps = ArrayList<VbbCheckStep>(VbbCheckResult.CHECK_STEPS)
    val found = arrayOfNulls<String>(1)
    val search = vbbCheckStep(source, "location.name „$query“", "location.name", "input=" + java.net.URLEncoder.encode(query, "UTF-8") + "&type=S&maxNo=3&withProducts=0", "stopLocationOrCoordLocation") { root ->
        found[0] = root.optJSONArray("stopLocationOrCoordLocation")?.optJSONObject(0)?.optJSONObject("StopLocation")?.let { vbbStationId(it) }
    }
    steps.add(search)
    if (search.ok) {
        val stop = found[0] ?: fallbackStop
        steps.add(vbbCheckStep(source, "departureBoard $stop", "departureBoard", "id=$stop&duration=30&maxJourneys=5", "Departure") {})
    }
    VbbCheckResult(source.host, testSystem, steps)
}

private fun vbbCheckStep(
    source: VbbHafasSource,
    label: String,
    service: String,
    query: String,
    listKey: String,
    read: (JSONObject) -> Unit,
): VbbCheckStep {
    val started = System.nanoTime()
    fun millis(): Long = (System.nanoTime() - started) / 1_000_000
    val answer = try {
        source.ask(service, query)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // Any failure, not only of the connection: the check never ends the app, and an error
        // that names an address never reaches the crash text.
        // The kind of failure and what it says, without the access id (an address may be named).
        val said = source.scrubbed(e.javaClass.simpleName + (e.message?.let { ": $it" } ?: ""))
        return VbbCheckStep(label, false, null, null, said, 0, null, null, null, millis())
    }
    val took = millis()
    val (errorCode, errorText) = vbbError(answer.body)
    val root = try {
        JSONObject(answer.body.trimStart())
    } catch (e: Exception) {
        null
    }
    val ok = answer.code in 200..299 && errorCode == null && root != null
    if (ok && root != null) read(root)
    val text = when {
        errorText != null -> source.scrubbed(errorText)
        !ok && root == null -> "Antwort ist kein JSON" + (answer.contentType?.let { " (${source.scrubbed(it)})" } ?: "")
        else -> null
    }
    return VbbCheckStep(
        label = label,
        ok = ok,
        status = answer.code,
        errorCode = errorCode,
        errorText = text,
        count = (root?.opt(listKey) as? JSONArray)?.length() ?: 0,
        serverVersion = root?.optString("serverVersion")?.ifEmpty { null } ?: vbbXmlAttribute(answer.body, "serverVersion"),
        dialectVersion = root?.optString("dialectVersion")?.ifEmpty { null } ?: vbbXmlAttribute(answer.body, "dialectVersion"),
        requestId = answer.requestId?.takeIf { it.isNotBlank() }?.let { source.scrubbed(it) },
        millis = took,
    )
}

/** An attribute of the XML error the server sends where it found the error before reading the format. */
private fun vbbXmlAttribute(body: String, name: String): String? =
    if (!body.trimStart().startsWith("<")) null else Regex("$name=\"([^\"]*)\"").find(body)?.groupValues?.get(1)?.ifEmpty { null }
