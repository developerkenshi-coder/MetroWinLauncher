package com.metrowin.launcher.data

import android.content.Context

/**
 * The choices about the navigation bar over the apps, one by one in a preference file of their own (`metrowin_navbar`): the settings of the
 * launcher have no room for more fields, and the bar is made by a service that reads them when it is made. What a long press or a double
 * press does is one character: a [NavButtons.Kind] code, or 'n' (nothing), 'a' (the app used before) or 'x' (close the app in front).
 */
data class NavBarOpts(
    /** The button shows it is pressed (filled), while the finger is on it. */
    val pressFill: Boolean = true,
    /** A ring fills while the logo is held, so the user sees how long is left. */
    val holdRing: Boolean = true,
    val holdAction: Char = HOLD_RECENTS,
    val backHold: Char = NOTHING,
    val searchHold: Char = NOTHING,
    val doubleStart: Char = NOTHING,
    /** Three quick presses of the logo. */
    val tripleStart: Char = NOTHING,
    val swipeApps: Boolean = false,
    val swipeUp: Boolean = false,
    /** A swipe on the fingerprint sensor: down opens the Action Center of the launcher in place of the shade of the phone; up does [fingerUp]. */
    val fingerprint: Boolean = false,
    /** A swipe down on the bar puts it away, and Android's own with it (Shizuku switches the phone to the gestures); a swipe up on the handle brings both back. */
    val swipeHide: Boolean = false,
    /** The bar is away now (the phone is on the gestures because of it). Kept, so a restart still knows the handle has to undo it. */
    val hidden: Boolean = false,
    val fingerUp: Char = NOTHING,
    /** The dark bar from sunset to sunrise, at the place [sunLat], [sunLon] (NaN: not known yet). The place is kept on the phone only. */
    val sunNight: Boolean = false,
    val sunLat: Double = Double.NaN,
    val sunLon: Double = Double.NaN,
    val doubleEmpty: Boolean = false,
    val twoFingers: Boolean = false,
    val deadZones: Boolean = false,
    val debounce: Boolean = false,
    /** The size of the signs, in percent. */
    val glyphScale: Int = 100,
    /** The line of the signs, in tenths of a dp. */
    val stroke: Int = 22,
    val accentGlyphs: Boolean = false,
    /** The distance between the buttons with the phone on its side (percent), or 0 for the same as upright. */
    val spacingLandscape: Int = 0,
    /** With the keyboard up, back is the arrow that lowers it. */
    val imeChevron: Boolean = true,
    /** The buttons grow dim after a while without a touch (screens that burn in). */
    val dim: Boolean = false,
    /** The veil of the transparent bar, in percent, and the blur behind it. */
    val veil: Int = 72,
    val blur: Int = 100,
    val accentLine: Boolean = false,
    val batteryDot: Boolean = false,
    /** The dark bar from hour [nightFrom] to [nightTo] (0 to 23), or -1: it follows the phone. */
    val nightFrom: Int = -1,
    val nightTo: Int = -1,
    val notifDot: Boolean = false,
    val callGreen: Boolean = true,
    val recentsStrip: Boolean = false,
    /** With the buttons of Android at the side (a phone on its side), a bar at that side. */
    val sideBar: Boolean = false,
    /** With the gestures of Android, a thin handle over its line that opens the buttons. */
    val gestureStrip: Boolean = false,
    /** The corner of the children (Kid's Corner) shows back and the logo only. */
    val kidsTwo: Boolean = true,
    /** A long press between the buttons opens the settings of the bar. */
    val holdEmpty: Boolean = false,
    /** In the car mode of Android the signs and the distances are bigger. */
    val carBig: Boolean = true,
    /** 0 the buttons in the middle, 1 gathered to the left, 2 to the right. */
    val align: Int = 0,
    /** The buttons slide to their new places when the order or the distance changes. */
    val animate: Boolean = true,
    /** The colour a bar takes in an app, by package (ARGB). */
    val perApp: Map<String, Int> = emptyMap(),
    /** The bar is put away for now (the tile of the Quick Settings, the button of the Action Center), without changing the setting that turns it on. */
    val paused: Boolean = false,
) {
    companion object {
        const val NOTHING = 'n'
        const val LAST_APP = 'a'
        const val CLOSE_APP = 'x'
        const val HOLD_RECENTS = '3'

        const val GLYPH_MIN = 80
        const val GLYPH_MAX = 130
        const val STROKE_MIN = 15
        const val STROKE_MAX = 40
        const val VEIL_MIN = 40
        const val VEIL_MAX = 95
        const val BLUR_MIN = 20
        const val BLUR_MAX = 200

        /** What a long or double press may do, in the order the lists show them. */
        val ACTIONS: List<Char> = listOf(NOTHING, '3', 'c', '1', '7', '5', '6', '8', '4', '9', LAST_APP, CLOSE_APP)

        /** Whether [hour] (0 to 23) is in the night that goes from [from] to [to], either of which may be past midnight; false with no night chosen. */
        fun inNight(hour: Int, from: Int, to: Int): Boolean = when {
            from < 0 || to < 0 || from == to -> false
            from < to -> hour in from until to
            else -> hour >= from || hour < to
        }
    }
}

/** Reads and writes [NavBarOpts]; each choice is a key of its own, so one that is missing is the default. */
class NavBarOptions private constructor(context: Context) {
    private val prefs = Prefs.open(context, FILE)

    fun load(): NavBarOpts {
        val d = NavBarOpts()
        return NavBarOpts(
            pressFill = prefs.getBoolean("pressFill", d.pressFill), holdRing = prefs.getBoolean("holdRing", d.holdRing),
            holdAction = action("holdAction", d.holdAction), backHold = action("backHold", d.backHold), searchHold = action("searchHold", d.searchHold), doubleStart = action("doubleStart", d.doubleStart), tripleStart = action("tripleStart", d.tripleStart), fingerUp = action("fingerUp", d.fingerUp),
            swipeApps = prefs.getBoolean("swipeApps", d.swipeApps), swipeUp = prefs.getBoolean("swipeUp", d.swipeUp), fingerprint = prefs.getBoolean("fingerprint", d.fingerprint), swipeHide = prefs.getBoolean("swipeHide", d.swipeHide), hidden = prefs.getBoolean("hidden", d.hidden),
            sunNight = prefs.getBoolean("sunNight", d.sunNight), sunLat = prefs.getFloat("sunLat", Float.NaN).toDouble(), sunLon = prefs.getFloat("sunLon", Float.NaN).toDouble(), doubleEmpty = prefs.getBoolean("doubleEmpty", d.doubleEmpty),
            twoFingers = prefs.getBoolean("twoFingers", d.twoFingers), deadZones = prefs.getBoolean("deadZones", d.deadZones), debounce = prefs.getBoolean("debounce", d.debounce),
            glyphScale = prefs.getInt("glyphScale", d.glyphScale).coerceIn(NavBarOpts.GLYPH_MIN, NavBarOpts.GLYPH_MAX),
            stroke = prefs.getInt("stroke", d.stroke).coerceIn(NavBarOpts.STROKE_MIN, NavBarOpts.STROKE_MAX),
            accentGlyphs = prefs.getBoolean("accentGlyphs", d.accentGlyphs), spacingLandscape = prefs.getInt("spacingLandscape", d.spacingLandscape),
            imeChevron = prefs.getBoolean("imeChevron", d.imeChevron), dim = prefs.getBoolean("dim", d.dim),
            veil = prefs.getInt("veil", d.veil).coerceIn(NavBarOpts.VEIL_MIN, NavBarOpts.VEIL_MAX), blur = prefs.getInt("blur", d.blur).coerceIn(NavBarOpts.BLUR_MIN, NavBarOpts.BLUR_MAX),
            accentLine = prefs.getBoolean("accentLine", d.accentLine), batteryDot = prefs.getBoolean("batteryDot", d.batteryDot),
            nightFrom = prefs.getInt("nightFrom", d.nightFrom), nightTo = prefs.getInt("nightTo", d.nightTo),
            notifDot = prefs.getBoolean("notifDot", d.notifDot), callGreen = prefs.getBoolean("callGreen", d.callGreen),
            recentsStrip = prefs.getBoolean("recentsStrip", d.recentsStrip),
            sideBar = prefs.getBoolean("sideBar", d.sideBar), gestureStrip = prefs.getBoolean("gestureStrip", d.gestureStrip),
            kidsTwo = prefs.getBoolean("kidsTwo", d.kidsTwo), holdEmpty = prefs.getBoolean("holdEmpty", d.holdEmpty), carBig = prefs.getBoolean("carBig", d.carBig),
            align = prefs.getInt("align", d.align).coerceIn(0, 2), animate = prefs.getBoolean("animate", d.animate), perApp = perApp(), paused = prefs.getBoolean("paused", d.paused),
        )
    }

    private fun action(key: String, default: Char): Char = prefs.getString(key, null)?.singleOrNull()?.takeIf { it in NavBarOpts.ACTIONS } ?: default

    /** The colour a bar takes in each app, from "package=colour" lines. */
    private fun perApp(): Map<String, Int> = prefs.getString("perApp", "").orEmpty().lines().mapNotNull { line ->
        val at = line.lastIndexOf('=')
        if (at <= 0) null else line.substring(0, at) to (line.substring(at + 1).toIntOrNull() ?: return@mapNotNull null)
    }.toMap()

    fun save(o: NavBarOpts) {
        prefs.edit()
            .putBoolean("pressFill", o.pressFill).putBoolean("holdRing", o.holdRing)
            .putString("holdAction", o.holdAction.toString()).putString("backHold", o.backHold.toString()).putString("searchHold", o.searchHold.toString()).putString("doubleStart", o.doubleStart.toString()).putString("tripleStart", o.tripleStart.toString()).putString("fingerUp", o.fingerUp.toString())
            .putBoolean("swipeApps", o.swipeApps).putBoolean("swipeUp", o.swipeUp).putBoolean("fingerprint", o.fingerprint).putBoolean("swipeHide", o.swipeHide).putBoolean("hidden", o.hidden).putBoolean("sunNight", o.sunNight)
            .putFloat("sunLat", o.sunLat.toFloat()).putFloat("sunLon", o.sunLon.toFloat()).putBoolean("doubleEmpty", o.doubleEmpty).putBoolean("twoFingers", o.twoFingers)
            .putBoolean("deadZones", o.deadZones).putBoolean("debounce", o.debounce).putInt("glyphScale", o.glyphScale).putInt("stroke", o.stroke)
            .putBoolean("accentGlyphs", o.accentGlyphs).putInt("spacingLandscape", o.spacingLandscape).putBoolean("imeChevron", o.imeChevron).putBoolean("dim", o.dim)
            .putInt("veil", o.veil).putInt("blur", o.blur).putBoolean("accentLine", o.accentLine).putBoolean("batteryDot", o.batteryDot)
            .putInt("nightFrom", o.nightFrom).putInt("nightTo", o.nightTo).putBoolean("notifDot", o.notifDot).putBoolean("callGreen", o.callGreen)
            .putBoolean("recentsStrip", o.recentsStrip).putBoolean("sideBar", o.sideBar).putBoolean("gestureStrip", o.gestureStrip)
            .putBoolean("kidsTwo", o.kidsTwo).putBoolean("holdEmpty", o.holdEmpty).putBoolean("carBig", o.carBig).putInt("align", o.align).putBoolean("animate", o.animate)
            .putString("perApp", o.perApp.entries.joinToString("\n") { "${it.key}=${it.value}" }).putBoolean("paused", o.paused)
            .apply()
    }

    /** Changes one choice and keeps it. */
    fun update(change: (NavBarOpts) -> NavBarOpts): NavBarOpts = change(load()).also(::save)

    companion object {
        const val FILE = "metrowin_navbar"
        fun of(context: Context) = NavBarOptions(context.applicationContext)
    }
}
