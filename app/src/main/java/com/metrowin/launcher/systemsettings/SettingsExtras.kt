package com.metrowin.launcher.systemsettings

import com.metrowin.launcher.data.WifiShell
import java.util.Locale
import kotlin.math.roundToInt

/** The bands the list of Wi-Fi networks can be cut to. */
internal enum class Band { All, G24, G5 }

/** A scene: a set of settings kept under a name and applied with one touch. A null part is left as it is. */
internal class Scene(val name: String, val brightness: Int?, val rotate: Boolean?, val dnd: Boolean?, val wifi: Boolean?, val ring: Int?, val music: Int?)

/** Plain rules of the extra blocks of the settings, apart from Android so they can be tested. */
internal object SettingsExtras {
    val FONT_SCALES = listOf(0.85f, 1.0f, 1.15f, 1.3f)
    val ANIM_SCALES = listOf(0f, 0.5f, 1f)
    val STAY_VALUES = listOf(0, 1, 2, 4, 7)
    private val ANIM_KEYS = listOf("window_animation_scale", "transition_animation_scale", "animator_duration_scale")

    private fun num(v: Float) = String.format(Locale.ROOT, "%.2f", v).trimEnd('0').trimEnd('.').ifEmpty { "0" }

    private fun put(ns: String, key: String, value: String) = arrayOf("settings", "put", ns, key, value)

    fun fontScaleCmd(scale: Float) = put("system", "font_scale", num(scale))

    fun boldCmd(on: Boolean) = put("secure", "font_weight_adjustment", if (on) "300" else "0")

    fun animationCmds(scale: Float): List<Array<String>> = ANIM_KEYS.map { put("global", it, num(scale)) }

    /** The scale the three animation keys agree on; null when they differ. */
    fun commonScale(values: List<Float>): Float? = values.firstOrNull()?.takeIf { v -> values.all { kotlin.math.abs(it - v) < 0.01f } }

    /** A host name for private DNS: dot separated labels of letters, digits and hyphens, none starting or ending with a hyphen, at least two labels. */
    fun dnsHostOk(host: String): Boolean {
        if (host.length !in 3..253 || !host.contains('.')) return false
        return host.split('.').all { it.length in 1..63 && it.all { c -> c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '-' } && !it.startsWith('-') && !it.endsWith('-') }
    }

    /** [mode] is off, opportunistic (automatic) or hostname; the name goes first so the mode never points at an old one. */
    fun dnsCmds(mode: String, host: String = ""): List<Array<String>> =
        if (mode == "hostname") listOf(put("global", "private_dns_specifier", host), put("global", "private_dns_mode", "hostname"))
        else listOf(put("global", "private_dns_mode", mode))

    fun stayCmd(value: Int) = put("global", "stay_on_while_plugged_in", value.toString())

    /** A name for the phone: not empty, 32 characters at most, no control characters. */
    fun nameOk(name: String) = name.trim().let { it.isNotEmpty() && it.length <= 32 && it.none(Char::isISOControl) }

    fun nameCmds(name: String): List<Array<String>> = name.trim().let { listOf(put("global", "device_name", it), put("secure", "bluetooth_name", it)) }

    /** The rates (Hz) the screen offers when it offers a choice; nothing for a screen with one rate. */
    fun rates(modes: List<Float>): List<Int> = modes.map { it.roundToInt() }.filter { it > 0 }.distinct().sorted().takeIf { it.size > 1 }.orEmpty()

    /** The upper limit is the choice; the lower one stays at 60 Hz (or lower) so the screen can slow down when nothing moves. */
    fun refreshCmds(rate: Int) = listOf(put("system", "peak_refresh_rate", "$rate.0"), put("system", "min_refresh_rate", "${minOf(rate, 60)}.0"))

    /** The rate chosen now: [peak] if it is one of [rates]; the highest when the key was never set (or holds a limitless value). */
    fun currentRate(peak: Float, rates: List<Int>): Int? = if (rates.isEmpty()) null else if (!peak.isFinite() || peak <= 0f) rates.last() else rates.minByOrNull { kotlin.math.abs(it - peak) }?.takeIf { kotlin.math.abs(it - peak) < 1f } ?: rates.last()

    /** The networks as the page lists them: cut to the band, the ones the phone knows first when asked; the order by signal stays. */
    fun arrange(nets: List<WifiShell.Net>, saved: Collection<String>, band: Band, savedFirst: Boolean): List<WifiShell.Net> {
        val cut = nets.filter { band == Band.All || (band == Band.G24) == (it.mhz < 3000) }
        return if (savedFirst) cut.sortedBy { if (it.ssid in saved) 0 else 1 } else cut
    }

    /** Days, hours and minutes of a time up. */
    fun uptime(millis: Long): Triple<Int, Int, Int> = (millis / 60_000).let { Triple((it / 1440).toInt(), (it % 1440 / 60).toInt(), (it % 60).toInt()) }

    /** The text for a report: one row per line, no identifiers (the caller only hands over what is safe to share). */
    fun report(rows: List<Pair<String, String>>) = rows.joinToString("\n") { "${it.first}: ${it.second}" }

    /** The commands of a scene, in the order they are run. */
    fun sceneCmds(s: Scene): List<Array<String>> = buildList {
        s.brightness?.let { add(put("system", "screen_brightness_mode", "0")); add(put("system", "screen_brightness", it.coerceIn(1, 255).toString())) }
        s.rotate?.let { add(put("system", "accelerometer_rotation", if (it) "1" else "0")) }
        s.dnd?.let { add(arrayOf("cmd", "notification", "set_dnd", if (it) "priority" else "off")) }
        s.wifi?.let { add(arrayOf("svc", "wifi", if (it) "enable" else "disable")) }
        s.ring?.let { add(arrayOf("cmd", "media_session", "volume", "--stream", "2", "--set", it.toString())) }
        s.music?.let { add(arrayOf("cmd", "media_session", "volume", "--stream", "3", "--set", it.toString())) }
    }

    private fun tri(b: Boolean?) = when (b) { true -> "1"; false -> "0"; null -> "" }

    private fun untri(s: String?) = when (s) { "1" -> true; "0" -> false; else -> null }

    /** One scene per line, parts separated by a tab: name, brightness, rotation, Do not disturb, Wi-Fi, ring volume, music volume. */
    fun encode(scenes: List<Scene>): String = scenes.joinToString("\n") { s ->
        listOf(s.name.replace(Regex("[\t\n\r]"), " "), s.brightness?.toString().orEmpty(), tri(s.rotate), tri(s.dnd), tri(s.wifi), s.ring?.toString().orEmpty(), s.music?.toString().orEmpty()).joinToString("\t")
    }

    fun decode(text: String): List<Scene> = text.lines().mapNotNull { line ->
        val p = line.split('\t')
        if (p.size < 7 || p[0].isBlank()) null else Scene(p[0], p[1].toIntOrNull(), untri(p[2]), untri(p[3]), untri(p[4]), p[5].toIntOrNull(), p[6].toIntOrNull())
    }
}
