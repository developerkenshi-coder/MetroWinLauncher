package com.metrowin.launcher.mail

import java.net.URLDecoder

/** The message other apps ask Mail to write: a `mailto:` link or a "share" with addresses. Pure, so it is tested. Nothing here reads a file: an `attach` of a link is left out on purpose. */
object Mailto {
    private const val MAX = 20_000

    /** The draft a `mailto:` link describes (`mailto:a@x.it,b@x.it?cc=..&bcc=..&subject=..&body=..&to=..`), or null when [link] is not one. */
    fun parse(link: String?): Draft? {
        val text = link?.trim()?.take(MAX) ?: return null
        if (!text.startsWith("mailto:", ignoreCase = true)) return null
        val rest = text.substring(7).substringBefore('#')
        val query = rest.substringAfter('?', "")
        val fields = HashMap<String, MutableList<String>>()
        query.split('&').filter { '=' in it }.forEach { f -> fields.getOrPut(decode(f.substringBefore('=')).lowercase()) { ArrayList() } += decode(f.substringAfter('=')) }
        fun list(key: String) = fields[key].orEmpty().joinToString(",")
        return build(listOf(decode(rest.substringBefore('?')), list("to")), listOf(list("cc")), listOf(list("bcc")), fields["subject"]?.firstOrNull(), fields["body"]?.firstOrNull())
    }

    /** The draft of a share: the addresses of EXTRA_EMAIL, EXTRA_CC and EXTRA_BCC, EXTRA_SUBJECT and EXTRA_TEXT. */
    fun fromShare(to: List<String>?, cc: List<String>?, bcc: List<String>?, subject: String?, text: String?): Draft =
        build(to.orEmpty(), cc.orEmpty(), bcc.orEmpty(), subject, text)

    private fun build(to: List<String>, cc: List<String>, bcc: List<String>, subject: String?, body: String?) = Draft(
        to = addresses(to), cc = addresses(cc), bcc = addresses(bcc),
        // A line break in a subject or an address would let a link add headers to the message.
        subject = subject.orEmpty().replace(Regex("[\\r\\n]+"), " ").trim().take(998),
        text = body.orEmpty().replace("\r\n", "\n").replace('\r', '\n').take(MAX),
    )

    private fun addresses(parts: List<String>) = parts.flatMap { it.split(',', ';') }.map { it.replace(Regex("[\\r\\n]"), "").trim() }.filter { it.isNotEmpty() }.joinToString(", ")

    // A "+" is a plus in a link of this kind, not a space.
    private fun decode(s: String) = runCatching { URLDecoder.decode(s.replace("+", "%2B"), "UTF-8") }.getOrDefault(s)
}
