package com.metrowin.launcher.data

import android.content.Context
import androidx.annotation.StringRes
import androidx.core.content.edit
import com.metrowin.launcher.R
import org.json.JSONObject
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.tan

/** The kinds of local alert the forecast already downloaded can raise. */
enum class WeatherAlertKind(@param:StringRes val text: Int) {
    Storm(R.string.wxa_storm),
    Heat(R.string.wxa_heat),
    Snow(R.string.wxa_snow),
}

/** [value] is the peak temperature for heat, null for the others. */
data class WeatherAlert(val kind: WeatherAlertKind, val value: Int? = null)

/**
 * Local alerts worked out from the forecast the Weather page already has (no new host, no key): thunderstorms, snow or heat today or tomorrow.
 * They are NOT official warnings: the text says so.
 */
object WeatherAlerts {
    const val HEAT_C = 35
    const val HEAT_F = 95

    fun of(weather: WeatherData): List<WeatherAlert> {
        val soon = weather.days.take(2)
        fun has(c: WeatherCondition) = weather.condition == c || weather.hours.any { it.condition == c } || soon.any { it.condition == c }
        val peak = soon.maxOfOrNull { it.high }
        return buildList {
            if (has(WeatherCondition.Thunderstorm)) add(WeatherAlert(WeatherAlertKind.Storm))
            if (peak != null && peak >= if (weather.fahrenheit) HEAT_F else HEAT_C) add(WeatherAlert(WeatherAlertKind.Heat, peak))
            if (has(WeatherCondition.Snow)) add(WeatherAlert(WeatherAlertKind.Snow))
        }
    }

    /** What a notification was told about: the same alerts on the same day are told once. */
    fun key(alerts: List<WeatherAlert>, day: LocalDate): String = alerts.joinToString(",") { it.kind.name } + "@" + day
}

/** The two switches of the local alerts, in a file of their own: both off until the user turns them on. */
class WeatherExtras(context: Context) {
    private val prefs = Prefs.open(context, "metrowin_weather_extras")

    /** The Today page shows the local alerts. */
    var alerts: Boolean
        get() = prefs.getBoolean("alerts", false)
        set(value) = prefs.edit { putBoolean("alerts", value) }

    /** A notification when a new alert appears (needs [alerts]). */
    var notify: Boolean
        get() = prefs.getBoolean("notify", false)
        set(value) = prefs.edit { putBoolean("notify", value) }

    var lastKey: String
        get() = prefs.getString("last_key", "") ?: ""
        set(value) = prefs.edit { putString("last_key", value) }
}

/** The precipitation radar of RainViewer (free, no key) over OpenStreetMap tiles, at a fixed zoom on the place, loaded only when the user asks. */
object WeatherRadar {
    const val ZOOM = 6
    const val INDEX_URL = "https://api.rainviewer.com/public/weather-maps.json"
    val HOSTS = setOf("api.rainviewer.com", "tilecache.rainviewer.com", "tile.openstreetmap.org")

    /** The last radar picture: the address of its tiles is host + path. */
    data class Frame(val host: String, val path: String, val time: Long)

    /** The latest past frame of the index, or null when the answer has none or points at another host than RainViewer's. */
    fun parseFrame(json: String): Frame? = runCatching {
        val root = JSONObject(json)
        val host = root.getString("host")
        if (!host.startsWith("https://tilecache.rainviewer.com")) return null
        val past = root.getJSONObject("radar").getJSONArray("past")
        val last = past.getJSONObject(past.length() - 1)
        val path = last.getString("path")
        if (!path.matches(Regex("/v2/radar/[0-9a-f]+"))) return null
        Frame(host, path, last.getLong("time"))
    }.getOrNull()

    fun radarUrl(frame: Frame, x: Int, y: Int, z: Int = ZOOM) = "${frame.host}${frame.path}/256/$z/$x/$y/2/1_1.png"

    fun baseUrl(x: Int, y: Int, z: Int = ZOOM) = "https://tile.openstreetmap.org/$z/$x/$y.png"

    /** The tile column and row (fractions: the whole part is the tile, the rest is where in it) of a place. */
    fun tilePosition(latitude: Double, longitude: Double, z: Int = ZOOM): Pair<Double, Double> {
        val n = 2.0.pow(z)
        val lat = Math.toRadians(latitude.coerceIn(-85.0511, 85.0511))
        val x = (longitude + 180.0) / 360.0 * n
        val y = (1.0 - ln(tan(lat) + 1.0 / cos(lat)) / PI) / 2.0 * n
        return x to y
    }

    /** The 3 by 3 tiles around the place, row by row, as (column, row); columns wrap around the world, rows stay on it. */
    fun grid(latitude: Double, longitude: Double, z: Int = ZOOM): List<Pair<Int, Int>> {
        val n = 1 shl z
        val (fx, fy) = tilePosition(latitude, longitude, z)
        val cx = floor(fx).toInt()
        val cy = floor(fy).toInt()
        return buildList {
            for (dy in -1..1) for (dx in -1..1) add(Math.floorMod(cx + dx, n) to (cy + dy).coerceIn(0, n - 1))
        }
    }
}
