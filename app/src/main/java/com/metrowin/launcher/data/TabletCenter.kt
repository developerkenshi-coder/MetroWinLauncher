package com.metrowin.launcher.data

/** Which half of the Action Center a tablet shows. A phone has the whole one. */
enum class CenterSide { Full, Notifications, Controls }

/** The rules of the bars and of the Action Center on a tablet. */
object TabletCenter {
    const val CONTROLS_DP = 420
    const val NOTIFICATIONS_DP = 760
    /** From this width the notifications stand in two columns. */
    const val TWO_COLUMNS_DP = 600
    /** A toast in the corner is this wide, and at most [BANNER_STACK] are up. */
    const val BANNER_DP = 400
    const val BANNER_STACK = 3
    const val HUD_DP = 360

    /** Pulled from the left half: the notifications; from the right half: the switches. */
    fun side(tablet: Boolean, x: Float, width: Float): CenterSide = when {
        !tablet -> CenterSide.Full
        x < width / 2f -> CenterSide.Notifications
        else -> CenterSide.Controls
    }

    /** The banners on screen, the newest last: the same notification takes its place again, the oldest goes when there are too many. */
    fun <T> stack(shown: List<T>, new: T, key: (T) -> String, max: Int = BANNER_STACK): List<T> =
        (shown.filter { key(it) != key(new) } + new).takeLast(max)

    /** The name of the network for the status bar of a tablet: the Wi-Fi's (Android says "<unknown ssid>" without the location), or else the operator. */
    fun networkName(ssid: String?, operator: String?): String? =
        ssid?.removeSurrounding("\"")?.takeIf { it.isNotBlank() && !it.startsWith("<") } ?: operator?.takeIf { it.isNotBlank() }

    /** The centres of the running apps of the navigation bar: in the middle, [slot] wide each, only as many as fit between the buttons at the two ends. */
    fun taskCenters(length: Float, slot: Float, apps: Int, buttons: Int): FloatArray {
        val free = length - 2 * ((buttons + 1) / 2) * (length / 12f)
        val n = minOf(apps, (free / slot).toInt()).coerceAtLeast(0)
        return FloatArray(n) { length / 2f + (it - (n - 1) / 2f) * slot }
    }

    /** The volume keys are on the right edge of the upright device: turned upside down or a quarter the other way ([rotation] 2 or 3), the panel goes left. */
    fun hudAtStart(rotation: Int): Boolean = rotation == 2 || rotation == 3
}
