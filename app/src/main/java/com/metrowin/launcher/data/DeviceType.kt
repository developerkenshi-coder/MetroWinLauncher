package com.metrowin.launcher.data

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import com.metrowin.launcher.ui.components.WindowClass

/** What kind of device this is. The one place that decides it: everything that is "for tablets" asks here (or [TabletOptions.active]). */
enum class DeviceType {
    Phone, Tablet, Foldable, Desktop;

    companion object {
        /** A folded foldable is a phone: its smallest width says so, and it becomes [Foldable] when opened. */
        fun of(smallestWidthDp: Int, hinge: Boolean, pc: Boolean): DeviceType = when {
            pc -> Desktop
            smallestWidthDp < WindowClass.MEDIUM_DP -> Phone
            hinge -> Foldable
            else -> Tablet
        }

        fun of(context: Context): DeviceType {
            val pm = context.packageManager
            return of(
                context.resources.configuration.smallestScreenWidthDp,
                Build.VERSION.SDK_INT >= 30 && pm.hasSystemFeature(PackageManager.FEATURE_SENSOR_HINGE_ANGLE),
                Build.VERSION.SDK_INT >= 27 && pm.hasSystemFeature(PackageManager.FEATURE_PC),
            )
        }
    }
}

/** The "tablet mode" setting. */
enum class TabletMode(val code: String) {
    Auto("auto"), Always("always"), Never("never");

    companion object {
        fun fromCode(code: String?): TabletMode = entries.firstOrNull { it.code == code } ?: Auto
    }
}

/** Choices for large screens, under keys of their own ([LauncherSettings] is at the dex limit). */
object TabletOptions {
    const val MODE = "tablet_mode"
    const val SPLIT_LAYOUTS = "tablet_split_layouts"
    const val GROUP_COLUMNS = "tablet_group_columns"

    /** The apps of the catalog, and their pages of the settings, that are no use without a phone line. */
    val PHONE_APPS = setOf("phone", "callhistory", "messaging")
    private val PHONE_SETTINGS = setOf("statusbar.mainsim", "statusbar.dataSim", "voice.call", "search.messages")

    /** Wall panel: Start is read only and the screen stays on. Not kept: it ends with the app. */
    var wall by mutableStateOf(false)

    /** Tablet mode, as of the last [load]: for what asks too often to read it again. */
    var on by mutableStateOf(false)
        private set
    var mode by mutableStateOf(TabletMode.Auto)
        private set
    var splitLayouts by mutableStateOf(false)
        private set
    var noPhone by mutableStateOf(false)
        private set
    /** Groups of tiles side by side, scrolling sideways. */
    var groupColumns by mutableStateOf(true)
        private set

    fun load(context: Context) {
        mode = mode(context)
        on = active(context)
        splitLayouts = Prefs.main(context).getBoolean(SPLIT_LAYOUTS, false)
        noPhone = noPhone(context)
        groupColumns = Prefs.main(context).getBoolean(GROUP_COLUMNS, true)
    }

    fun mode(context: Context): TabletMode = TabletMode.fromCode(Prefs.main(context).getString(MODE, null))

    fun active(mode: TabletMode, type: DeviceType): Boolean = when (mode) {
        TabletMode.Auto -> type != DeviceType.Phone
        TabletMode.Always -> true
        TabletMode.Never -> false
    }

    fun active(context: Context): Boolean = active(mode(context), DeviceType.of(context))

    /** A large device with no telephony. Never true on a phone, whatever it says it has. */
    fun noPhone(context: Context): Boolean =
        DeviceType.of(context) != DeviceType.Phone && !context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)

    fun hidesSetting(id: String, noPhone: Boolean = this.noPhone): Boolean =
        noPhone && (id in PHONE_SETTINGS || PHONE_APPS.any { id.startsWith("mini.$it.") })

    fun setMode(context: Context, value: TabletMode) {
        Prefs.main(context).edit { putString(MODE, value.code) }
        mode = value
        on = active(context)
    }

    fun setSplitLayouts(context: Context, on: Boolean) {
        Prefs.main(context).edit { putBoolean(SPLIT_LAYOUTS, on) }
        splitLayouts = on
    }

    fun setGroupColumns(context: Context, on: Boolean) {
        Prefs.main(context).edit { putBoolean(GROUP_COLUMNS, on) }
        groupColumns = on
    }

    /** The tablet profile: as many columns as fit, the two panels, free rotation. */
    fun profile(settings: LauncherSettings): LauncherSettings = settings.copy(tileColumns = 0, twoPanels = true, orientation = OrientationMode.Auto)
}
