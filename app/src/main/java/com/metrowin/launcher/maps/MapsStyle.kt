package com.metrowin.launcher.maps

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.metrowin.launcher.ui.theme.ColorMath

/**
 * What Maps draws with, in one place (MG94, MG95, MG96): the system colors of Windows Phone, the one scale of type, the least touch and the
 * choice of black or white on a color. Colors and sizes are taken from here, never written again where they are used.
 */
internal object MapsStyle {
    val Lime = 0xFFA4C400.toInt()
    val Green = 0xFF60A917.toInt()
    val Emerald = 0xFF008A00.toInt()
    val Teal = 0xFF00ABA9.toInt()
    val Cyan = 0xFF1BA1E2.toInt()
    val Cobalt = 0xFF0050EF.toInt()
    val Indigo = 0xFF6A00FF.toInt()
    val Violet = 0xFFAA00FF.toInt()
    val Magenta = 0xFFD80073.toInt()
    val Pink = 0xFFF472D0.toInt()
    val Red = 0xFFE51400.toInt()
    val Orange = 0xFFFA6800.toInt()
    val Amber = 0xFFF0A30A.toInt()
    val Yellow = 0xFFE3C800.toInt()
    val Brown = 0xFF825A2C.toInt()
    val Steel = 0xFF647687.toInt()

    val ALL = listOf(Lime, Green, Emerald, Teal, Cyan, Cobalt, Indigo, Violet, Magenta, Pink, Red, Orange, Amber, Yellow, Brown, Steel)

    /** The size of type, sp: the scale of Maps. Titles are Light (the default weight of `MetroText`). */
    const val T12 = 12
    const val T14 = 14
    const val T16 = 16
    const val T20 = 20
    const val T24 = 24
    const val T32 = 32
    const val T42 = 42
    val SCALE = intArrayOf(T12, T14, T16, T20, T24, T32, T42)

    /** The size of the scale nearest to [sp]: what a size written by hand becomes. */
    fun snap(sp: Int): Int = SCALE.minBy { kotlin.math.abs(it - sp) }

    /** The least side of anything that is touched, dp (the rule of Android). */
    const val TOUCH_DP = 48

    /** The color of a kind of place on the map and in the lists; [fallback] when the kind has no color of its own. */
    fun kindColor(kind: String?, fallback: Int = Cobalt): Int = when (kind) {
        "pharmacy" -> Emerald
        "hospital" -> Red
        "food" -> Orange
        "fuel" -> Amber
        "cafe" -> Brown
        "hotel" -> Indigo
        "toilets" -> Teal
        "atm" -> Steel
        "parking" -> Cobalt
        "charge" -> Lime
        "supermarket" -> Magenta
        "post" -> Yellow
        "transit" -> Cyan
        else -> fallback
    }

    /** A color for a line of public transport that has none of its own: always the same one for the same name. */
    fun lineColor(name: String): Int = ALL[(name.hashCode() and 0x7FFFFFFF) % ALL.size]

    /** WCAG contrast of two opaque colors, 1 to 21. */
    fun contrast(a: Int, b: Int): Float = ColorMath.contrast(Color(a), Color(b))

    /** White (the look of Windows Phone) while it reads on [background] at 4.5:1, else black, which then does (never under 4.5:1). */
    fun ink(background: Int): Int = if (contrast(Color.White.toArgb(), background) >= 4.5f) Color.White.toArgb() else Color.Black.toArgb()
}
