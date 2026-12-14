package io.github.jnbp.nextstop.ui

/**
 * The text of a shared link as it lands in a chat: the line [lead] when given ("Ich bin
 * unterwegs nach …"), a blank line, then the [label] ("Meine Fahrt live verfolgen:") with the
 * [url] on a line of its own, so messengers show it as a link of its own and nothing of the
 * label runs into it. Pure, so it is tested on its own.
 */
fun linkShareText(lead: String?, label: String, url: String): String {
    val block = label.trim() + "\n" + url.trim()
    val first = lead?.trim()?.takeIf { it.isNotEmpty() } ?: return block
    return first + "\n\n" + block
}
