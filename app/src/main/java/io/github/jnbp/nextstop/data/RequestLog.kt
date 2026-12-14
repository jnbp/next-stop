package io.github.jnbp.nextstop.data


// Positions in a logged request keep this many decimals (about 100 m).
private const val LOG_DECIMALS = 3

private val LONG_NUMBER = Regex("(-?\\d+\\.\\d{$LOG_DECIMALS})\\d+")
private val PLACE_TEXT = Regex("((?:^|[?&])(?:[A-Za-z]+\\.(?:address|name)|query|text|input)=)[^&]*")

/**
 * A request as it may be written to the log: positions cut to [LOG_DECIMALS] decimals and
 * the names of addresses and places left out, so the log shows what was asked (products,
 * walking, change time) without the exact places of the user.
 */
fun loggableRequest(url: String): String =
    redactKeys(url).replace(PLACE_TEXT, "$1…")
        .replace(LONG_NUMBER, "$1")

// Parameters of an address that carry an access key (the accessId of HAFAS ReST, tokens, API keys).
private val KEY_PARAMETER = Regex(
    "(?i)((?:^|[?&;\\s])[a-z_]*(?:key|token|secret|password|passwd|accessid|aid|clientid|client_id|auth|authorization)=)[^&\\s]*",
)

/**
 * [text] with the value of every key parameter in it ("accessId=…", "token=…") replaced by
 * "[key]": a key never goes into the log, a report or a window, whoever builds the line.
 */
fun redactKeys(text: String): String = if (text.indexOf('=') < 0) text else text.replace(KEY_PARAMETER, "$1[key]")

/**
 * The access keys in use, so that no line of the log can hold one (see DiagLog.record): a
 * failure of a connection may name its whole address. Told by the settings as they are read
 * (see AppPrefs.sourceChoice); the values stay in memory only.
 */
object LogSecrets {
    // Shorter values would replace ordinary words.
    private const val MIN_LENGTH = 6

    @Volatile
    private var secrets: List<String> = emptyList()

    /** Remembers [secret] as a value to keep out of the log; blank and very short ones are ignored. */
    fun note(secret: String) {
        val value = secret.trim()
        if (value.length < MIN_LENGTH || value in secrets) return
        // Also as an address spells it ("+" and "%2B" for a blank and a plus sign).
        val encoded = java.net.URLEncoder.encode(value, "UTF-8")
        val forms = listOf(value, encoded, encoded.replace("+", "%20")).distinct()
        synchronized(this) { if (value !in secrets) secrets = secrets + forms.filter { it !in secrets } }
    }

    /** [text] without the noted secrets and without the value of any key parameter. */
    fun scrub(text: String): String {
        var out = text
        for (secret in secrets) if (out.contains(secret)) out = out.replace(secret, "[key]")
        return redactKeys(out)
    }

    /** Forgets every secret; for tests. */
    internal fun clear() {
        secrets = emptyList()
    }
}

/** Writes a journey request to the log under the tag "Routing" (see [loggableRequest]); verbose recording only. */
fun logJourneyRequest(provider: String, url: String) {
    try {
        DiagLog.d("Routing") { "$provider ${loggableRequest(url)}" }
    } catch (e: RuntimeException) {
        // Outside Android (tests on the JVM) there is no log to write to.
    }
}

// The longest request path written to the log.
private const val LOG_PATH_LENGTH = 160

/**
 * Writes the answer to a request to the log under the tag "Http" (verbose recording only): the
 * provider, the path without places (see [loggableRequest]), the status and the time it took
 * since [startedNanos] (System.nanoTime).
 */
fun logHttpAnswer(provider: String, path: String, code: Int, startedNanos: Long) {
    DiagLog.d("Http") {
        "$provider ${loggableRequest(path).take(LOG_PATH_LENGTH)} -> $code in ${(System.nanoTime() - startedNanos) / 1_000_000} ms"
    }
}
