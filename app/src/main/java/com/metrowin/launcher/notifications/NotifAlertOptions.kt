package com.metrowin.launcher.notifications

import android.content.Context
import com.metrowin.launcher.data.Prefs
import org.json.JSONObject

/**
 * How Metro alerts for a notification: the vibration and the sound, for every app and for single apps. In a file of their own (not in
 * `LauncherSettings`, which has no room for more fields). A sound is [METRO] (the Metro chime), [SILENT], or the address of a sound of the phone.
 */
internal object NotifAlertOptions {
    const val FILE = "metrowin_notif_alert"
    const val METRO = ""
    const val SILENT = "silent"

    /** Vibration length by choice (short, medium, long), in milliseconds. */
    val LENGTHS_MS = longArrayOf(120, 300, 700)

    /** Vibration strength by choice (low, medium, high), 1..255. */
    val AMPLITUDES = intArrayOf(60, 150, 255)

    private fun prefs(context: Context) = Prefs.open(context, FILE)

    fun vibrates(context: Context): Boolean = prefs(context).getBoolean("vib", true)

    fun setVibrates(context: Context, on: Boolean) = prefs(context).edit().putBoolean("vib", on).apply()

    fun strength(context: Context): Int = prefs(context).getInt("vibStrength", 1).coerceIn(0, 2)

    fun setStrength(context: Context, level: Int) = prefs(context).edit().putInt("vibStrength", level.coerceIn(0, 2)).apply()

    fun length(context: Context): Int = prefs(context).getInt("vibLength", 1).coerceIn(0, 2)

    fun setLength(context: Context, level: Int) = prefs(context).edit().putInt("vibLength", level.coerceIn(0, 2)).apply()

    /** The sound for the apps that have none of their own. */
    fun sound(context: Context): String = prefs(context).getString("sound", METRO).orEmpty()

    fun setSound(context: Context, value: String) = prefs(context).edit().putString("sound", value).apply()

    /** The sounds chosen for single apps, by package. */
    fun appSounds(context: Context): Map<String, String> = parse(prefs(context).getString("apps", null))

    fun setAppSound(context: Context, packageName: String, value: String?) {
        val all = appSounds(context).toMutableMap()
        if (value == null) all.remove(packageName) else all[packageName] = value
        prefs(context).edit().putString("apps", JSONObject(all as Map<*, *>).toString()).apply()
    }

    /** What an app plays: its own choice, else the one for all. */
    fun soundFor(context: Context, packageName: String): String = appSounds(context)[packageName] ?: sound(context)

    internal fun parse(json: String?): Map<String, String> = runCatching {
        val o = JSONObject(json ?: return emptyMap())
        o.keys().asSequence().associateWith { o.getString(it) }
    }.getOrDefault(emptyMap())
}
