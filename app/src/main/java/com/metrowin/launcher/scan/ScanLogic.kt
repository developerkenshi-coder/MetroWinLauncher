package com.metrowin.launcher.scan

/** What a scanned code says, told apart so the screen can ask the right question. */
sealed interface ScanResult {
    data class Url(val url: String) : ScanResult
    data class Wifi(val ssid: String, val security: String, val password: String, val hidden: Boolean) : ScanResult
    data class Text(val text: String) : ScanResult
}

/** The `WIFI:T:WPA;S:name;P:password;;` text of a Wi-Fi code, written and read; plain and apart from Android so it is tested. */
object WifiCode {
    const val OPEN = "nopass"
    const val WPA = "WPA"
    const val WPA3 = "SAE"

    private const val SPECIAL = "\\;,:\""

    private fun escape(s: String) = buildString { s.forEach { if (it in SPECIAL) append('\\'); append(it) } }

    /** The text for a network; an open one has no password field. shortcut: a name or password of hex digits only is not quoted (Android's own generator does not either). */
    fun format(ssid: String, password: String, security: String): String =
        "WIFI:T:$security;S:${escape(ssid)};" + (if (security == OPEN) "" else "P:${escape(password)};") + ";"

    /** The fields of [text], or null when it is no Wi-Fi code or has no name. */
    fun parse(text: String): ScanResult.Wifi? {
        if (!text.startsWith("WIFI:", ignoreCase = true)) return null
        val fields = HashMap<String, String>()
        val cur = StringBuilder()
        var escaped = false
        fun flush() {
            val s = cur.toString(); cur.clear()
            // The first colon that is not escaped ends the key; the value has its escapes removed.
            var i = 0; var key: String? = null; val v = StringBuilder(); var esc = false
            while (i < s.length) {
                val c = s[i++]
                when {
                    esc -> { v.append(c); esc = false }
                    c == '\\' -> esc = true
                    c == ':' && key == null -> { key = v.toString().uppercase(); v.clear() }
                    else -> v.append(c)
                }
            }
            if (key != null && key.isNotEmpty()) fields[key] = v.toString()
        }
        for (c in text.substring(5)) {
            when {
                escaped -> { cur.append('\\').append(c); escaped = false }
                c == '\\' -> escaped = true
                c == ';' -> flush()
                else -> cur.append(c)
            }
        }
        flush()
        val ssid = fields["S"]?.takeIf { it.isNotEmpty() } ?: return null
        val security = fields["T"]?.takeIf { it.isNotEmpty() } ?: OPEN
        return ScanResult.Wifi(ssid, security, fields["P"].orEmpty(), fields["H"].equals("true", ignoreCase = true))
    }
}

object ScanLogic {
    /** A Wi-Fi code, a web address (http or https, no spaces) or anything else as text. */
    fun classify(raw: String): ScanResult {
        val text = raw.trim()
        WifiCode.parse(text)?.let { return it }
        return if (Regex("(?i)^https?://\\S+$").matches(text)) ScanResult.Url(text) else ScanResult.Text(raw)
    }
}
