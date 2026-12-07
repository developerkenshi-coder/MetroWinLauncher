package com.metrowin.launcher.data

/**
 * Switches the phone between the three buttons and the gestures, so that Android's own navigation bar goes (the gestures leave only a thin line) while
 * the bar of the launcher is put away. An app cannot do this: the mode is a system setting and an overlay of the system, and only the shell (Shizuku)
 * may change them. It never touches anything else.
 */
object ShizukuNavMode {
    private const val GESTURES = "com.android.internal.systemui.navbar.gestural"
    private const val BUTTONS = "com.android.internal.systemui.navbar.threebutton"

    /** The overlay of the mode (the system takes the other one off), then the setting the launcher reads, so both agree at once. */
    fun commands(gestures: Boolean): List<Array<String>> = listOf(
        arrayOf("cmd", "overlay", "enable-exclusive", "--category", if (gestures) GESTURES else BUTTONS),
        arrayOf("settings", "put", "secure", "navigation_mode", if (gestures) "2" else "0"),
    )

    /** True when the phone took the mode. The setting is written only if the overlay was taken, so a phone that does not know the overlay is left as it was. */
    fun set(gestures: Boolean): Boolean {
        val (overlay, setting) = commands(gestures)
        return ShizukuShell.run(overlay).ok && ShizukuShell.run(setting).ok
    }
}
