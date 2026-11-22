package com.metrowin.launcher.maps

import java.util.Calendar
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/** The sun for a place and a day (the formulas of NOAA, good to about a minute away from the poles): what the dark map of the drive follows (#38). Pure. */
object Sun {
    /** The sun rises and sets this day ([riseMin] and [setMin] are minutes from 00:00 UTC, may fall outside 0..1440), or it stays up ([polar] = 1) or down ([polar] = -1). */
    class Day(val riseMin: Double, val setMin: Double, val polar: Int)

    private fun rad(d: Double) = d * PI / 180
    private fun deg(r: Double) = r * 180 / PI

    /** Julian day at 00:00 UTC of a date of the Gregorian calendar. */
    private fun julian(year: Int, month: Int, day: Int): Double {
        val a = if (month <= 2) year - 1 else year
        val m = if (month <= 2) month + 12 else month
        val b = 2 - a / 100 + a / 400
        return Math.floor(365.25 * (a + 4716)) + Math.floor(30.6001 * (m + 1)) + day + b - 1524.5
    }

    fun day(lat: Double, lon: Double, year: Int, month: Int, day: Int): Day {
        // The sun is read at its local noon.
        val t = (julian(year, month, day) + 0.5 - lon / 360 - 2451545.0) / 36525.0
        val l0 = (280.46646 + t * (36000.76983 + t * 0.0003032)) % 360
        val m = 357.52911 + t * (35999.05029 - 0.0001537 * t)
        val e = 0.016708634 - t * (0.000042037 + 0.0000001267 * t)
        val c = sin(rad(m)) * (1.914602 - t * (0.004817 + 0.000014 * t)) + sin(rad(2 * m)) * (0.019993 - 0.000101 * t) + sin(rad(3 * m)) * 0.000289
        val omega = 125.04 - 1934.136 * t
        val lambda = l0 + c - 0.00569 - 0.00478 * sin(rad(omega))
        val seconds = 21.448 - t * (46.815 + t * (0.00059 - t * 0.001813))
        val eps = 23 + (26 + seconds / 60) / 60 + 0.00256 * cos(rad(omega))
        val decl = asin(sin(rad(eps)) * sin(rad(lambda)))
        val y = tan(rad(eps) / 2).let { it * it }
        val eq = 4 * deg(
            y * sin(2 * rad(l0)) - 2 * e * sin(rad(m)) + 4 * e * y * sin(rad(m)) * cos(2 * rad(l0)) - 0.5 * y * y * sin(4 * rad(l0)) - 1.25 * e * e * sin(2 * rad(m)),
        )
        // The sun is at its edge 0.833 degrees under the horizon (the size of the sun and the bending of the light).
        val cosHa = cos(rad(90.833)) / (cos(rad(lat)) * cos(decl)) - tan(rad(lat)) * tan(decl)
        if (cosHa > 1) return Day(0.0, 0.0, -1)
        if (cosHa < -1) return Day(0.0, 0.0, 1)
        val ha = deg(acos(cosHa))
        return Day(720 - 4 * (lon + ha) - eq, 720 - 4 * (lon - ha) - eq, 0)
    }

    /** True when the sun is up at [nowMs] in that place: the days around the date in UTC are looked at, since for a place far from Greenwich the sunrise falls on the day before or after. */
    fun isDay(nowMs: Long, lat: Double, lon: Double): Boolean {
        val c = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = nowMs }
        val midnight = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { clear(); set(c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)) }.timeInMillis
        val today = day(lat, lon, c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
        if (today.polar != 0) return today.polar > 0
        return (-1..1).any { k ->
            val d = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = midnight + k * 86_400_000L + 3_600_000L }
            val s = day(lat, lon, d.get(Calendar.YEAR), d.get(Calendar.MONTH) + 1, d.get(Calendar.DAY_OF_MONTH))
            s.polar == 0 && nowMs >= midnight + k * 86_400_000L + (s.riseMin * 60_000).toLong() && nowMs < midnight + k * 86_400_000L + (s.setMin * 60_000).toLong()
        }
    }
}
