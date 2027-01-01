package com.metrowin.launcher.fdroid

import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.maps.MapsStyle
import com.metrowin.launcher.ui.theme.ColorMath
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import java.util.Calendar

/**
 * What F-Droid draws with, in one place (FG84, FG85, FG86): the colours of the states in both themes with the contrast checked, the accent made
 * readable for small text, the one scale of type (the one of Maps, [MapsStyle.SCALE]) and the line of long texts. The colours are the system
 * colours of Windows Phone already in [MapsStyle]; nothing is written twice.
 */
object FdStyle {
    /** The least contrast of text of normal size (WCAG AA). */
    const val READABLE = 4.5f

    /** The line of a long text is this many times its size (FG86). */
    const val LINE = 1.4f

    fun line(sp: Int): TextUnit = (sp * LINE).sp

    /** The sizes of type, sp: the scale of Maps. */
    val SCALE: IntArray get() = MapsStyle.SCALE

    /** The colours of the states, as fills: a pill or a tile is drawn with them and its text with [ink]. Amber update, green new, red care, steel ignored. */
    val update = Color(MapsStyle.Amber)
    val fresh = Color(MapsStyle.Green)
    val warn = Color(MapsStyle.Red)
    val muted = Color(MapsStyle.Steel)

    /** Black or white on [fill], whichever reads at 4.5:1. */
    fun ink(fill: Color): Color = Color(MapsStyle.ink(fill.toArgb()))

    /**
     * [color] as text over [background]: itself when it reads at [min]:1, else mixed towards white (a dark page) or black (a light one) by the
     * least that makes it read. A state colour or the accent for small text is taken through here.
     */
    fun readable(color: Color, background: Color, min: Float = READABLE): Color {
        if (ColorMath.contrast(color, background) >= min) return color
        val target = if (ColorMath.contrast(Color.White, background) >= ColorMath.contrast(Color.Black, background)) Color.White else Color.Black
        for (i in 1..20) {
            val mixed = lerp(color, target, i / 20f)
            if (ColorMath.contrast(mixed, background) >= min) return mixed
        }
        return target
    }

    /** The letter of the privacy profile as a colour: A green to E red. */
    fun grade(letter: Char): Color = Color(
        when (letter) { 'A' -> MapsStyle.Emerald; 'B' -> MapsStyle.Green; 'C' -> MapsStyle.Amber; 'D' -> MapsStyle.Orange; else -> MapsStyle.Red },
    )

    /** The same colour for the same category, from the palette of Windows Phone. */
    fun categoryColor(id: String): Color = Color(MapsStyle.ALL[(id.hashCode() and 0x7FFFFFFF) % MapsStyle.ALL.size])

    /** A sign for a category, for a tile and for an icon that has not loaded; a plain character that every font has. */
    fun categoryGlyph(id: String): String = when (id) {
        "Games", "Puzzle Game" -> "▶"
        "Internet", "Connectivity" -> "◎"
        "Multimedia" -> "♪"
        "Navigation" -> "➤"
        "Phone & SMS", "Messaging" -> "✉"
        "Reading" -> "▤"
        "Writing", "Note", "Keyboard & IME" -> "✎"
        "Science & Education" -> "∑"
        "Security" -> "◆"
        "Sports & Health" -> "✚"
        "System" -> "⚙"
        "Theming", "Graphics" -> "◐"
        "Time", "Timer" -> "◷"
        "Money", "Finance Manager" -> "¤"
        "Development" -> "‹›"
        "Task" -> "✓"
        else -> "■"
    }

    /** The colour that stands for an app: the one of its icon when it is known, else one taken from its name (FG1). */
    fun tint(tone: Int?, id: String): Color = if (tone != null && tone != 0) Color(tone) else placeholderColor(id)

    /** The accent of the head of an app's page: the colour of its icon made to read on [background] (FD17); [fallback], the accent of the theme, when the icon has none. */
    fun headAccent(tone: Int?, background: Color, fallback: Color): Color = if (tone != null && tone != 0) readable(Color(tone), background) else fallback

    /**
     * The colour most of an icon is made of, from its pixels (FG1): the commonest of the coloured ones (the grey and the clear are the ground, not
     * the icon), by sixteen steps for each channel; 0 when nothing is coloured. Computed once for an icon and kept.
     */
    fun dominant(pixels: IntArray): Int {
        val count = HashMap<Int, IntArray>()
        for (p in pixels) {
            if ((p ushr 24) < 128) continue
            val r = (p shr 16) and 0xFF; val g = (p shr 8) and 0xFF; val b = p and 0xFF
            val hi = maxOf(r, g, b); val lo = minOf(r, g, b)
            if (hi < 40 || hi - lo < 28) continue
            val slot = count.getOrPut(((r shr 4) shl 8) or ((g shr 4) shl 4) or (b shr 4)) { IntArray(4) }
            slot[0]++; slot[1] += r; slot[2] += g; slot[3] += b
        }
        val best = count.values.maxByOrNull { it[0] } ?: return 0
        val n = best[0]
        return (0xFF shl 24) or ((best[1] / n) shl 16) or ((best[2] / n) shl 8) or (best[3] / n)
    }

    /** How far from [now] a day is, for the headings of the new apps: today, yesterday, this week, or a month (FG41). */
    enum class Day { Today, Yesterday, Week, Older }

    fun day(ms: Long, now: Long, zone: java.util.TimeZone = java.util.TimeZone.getDefault()): Day {
        val today = startOfDay(now, zone)
        val d = ((today - startOfDay(ms, zone)) / 86_400_000L).toInt()
        return when { d <= 0 -> Day.Today; d == 1 -> Day.Yesterday; d < 7 -> Day.Week; else -> Day.Older }
    }

    private fun startOfDay(ms: Long, zone: java.util.TimeZone): Long =
        Calendar.getInstance(zone).apply { timeInMillis = ms; set(Calendar.HOUR_OF_DAY, 12); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis

    /** "novembre 2026" in the language of the phone, for the apps older than a week. */
    fun month(ms: Long): String = java.text.SimpleDateFormat("LLLL yyyy", java.util.Locale.getDefault()).format(java.util.Date(ms)).replaceFirstChar { it.uppercase() }

    /** The installed app that [app] is like, for "like X, that you use": the installed one that shares the most categories with it; null when none. */
    fun likeness(app: FdApp, installedApps: List<FdApp>): FdApp? =
        installedApps.map { it to it.categories.count { c -> c in app.categories } }.filter { it.second > 0 }.maxByOrNull { it.second }?.first
}

/** The state colours as text over the page: each one made to read in the theme on show (FG84). */
@Composable
fun Color.readable(): Color = FdStyle.readable(this, LocalMetroColors.current.background)

/** The accent as small text over the page (FG85). */
@Composable
fun accentText(): Color = FdStyle.readable(LocalAccent.current, LocalMetroColors.current.background)

/** A choice chip with a touch area of 48 dp at least (FD11). */
@androidx.compose.runtime.Composable
fun FdChip(text: String, selected: Boolean, tag: String, modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier, onClick: () -> Unit) =
    com.metrowin.launcher.ui.pages.PageChip(text, selected, tag, modifier.defaultMinSize(minHeight = 48.dp), onClick)
