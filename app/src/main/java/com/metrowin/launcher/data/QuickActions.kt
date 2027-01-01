package com.metrowin.launcher.data

import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.core.location.LocationManagerCompat
import com.metrowin.launcher.R
import com.metrowin.launcher.model.Glyph
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The buttons of the Action Center. Four of them sit on top, the user chooses which ones. Android does not let
 * an app switch Wi-Fi, Bluetooth and the like any more, so those buttons show the state and open the matching
 * system panel; the flashlight is switched on the spot.
 */
enum class QuickAction(val id: String, @param:StringRes val label: Int, val glyph: Glyph) {
    Wifi("wifi", R.string.qa_wifi, Glyph.Wifi),
    Bluetooth("bluetooth", R.string.qa_bluetooth, Glyph.Bluetooth),
    Airplane("airplane", R.string.qa_airplane, Glyph.Airplane),
    Flashlight("flashlight", R.string.qa_flashlight, Glyph.Flashlight),
    QuietHours("quiet", R.string.qa_quiet_hours, Glyph.Moon),

    /** Quiet hours that switch themselves off after the length chosen in the settings (see [LauncherSettings.dndMinutes]). */
    QuietTimed("quiettimed", R.string.qa_quiet_timed, Glyph.Moon),
    Rotation("rotation", R.string.qa_rotation, Glyph.Rotation),
    Location("location", R.string.qa_location, Glyph.Maps),
    Hotspot("hotspot", R.string.qa_hotspot, Glyph.Hotspot),

    /** The mobile data, on or off: its state is shown, and a touch opens the panel of Android that has the switch (see [QuickActionsController.activate]). */
    MobileData("mobiledata", R.string.qa_mobile_data, Glyph.Data),
    Vpn("vpn", R.string.qa_vpn, Glyph.Vpn),
    Cast("cast", R.string.qa_cast, Glyph.Cast),
    Brightness("brightness", R.string.qa_brightness, Glyph.Brightness),
    Camera("camera", R.string.qa_camera, Glyph.Camera),

    /** Opens the settings of the launcher itself, which are otherwise only an entry in the app list. */
    LauncherSettings("launcher", R.string.qa_launcher_settings, Glyph.Launcher),

    /** Opens the recent apps at once, through the accessibility service (the same one that locks the screen). */
    Recents("recents", R.string.qa_recents, Glyph.Recents),

    /** Puts the navigation buttons of Windows Phone away, or brings them back, without changing the setting that turns them on. */
    NavBar("navbar", R.string.nav_tile, Glyph.Launcher),

    /** Takes a screenshot once the panel is out of the way, through the accessibility service. */
    Screenshot("screenshot", R.string.qa_screenshot, Glyph.Photos),

    /** How long the screen stays on: each touch goes to the next length (15 seconds to 10 minutes), and the button says which. */
    ScreenTimeout("timeout", R.string.qa_timeout, Glyph.Timeout),

    /** The brightness that follows the light of the room, on or off. */
    AutoBrightness("autobrightness", R.string.qa_auto_brightness, Glyph.AutoBrightness),

    /** The settings of Android itself, as against [LauncherSettings] (the settings of this launcher): another picture and another name. */
    DeviceSettings("device", R.string.qa_device_settings, Glyph.DeviceSettings),

    /** The voice recorder, the notes and the calculator of the launcher, opened with the page turn (see [miniApp]). */
    Recorder("recorder", R.string.qa_recorder, Glyph.Mic),
    Notes("notes", R.string.qa_notes, Glyph.Notes),
    Calculator("calculator", R.string.qa_calculator, Glyph.Calculator),

    BatterySaver("batterysaver", R.string.qa_battery_saver, Glyph.Battery),
    Nfc("nfc", R.string.qa_nfc, Glyph.Wallet),

    /** The dark theme of Android, not the one of the launcher. */
    DarkTheme("darktheme", R.string.qa_dark_theme, Glyph.Theme),
    NightLight("nightlight", R.string.qa_night_light, Glyph.Moon),

    /** The scanner of codes of the launcher. */
    Scan("scan", R.string.qa_scan, Glyph.Search),

    /** An app of the user's choice, picked in the options of the panel. */
    AppChosen("app", R.string.qa_app, Glyph.Widget);

    companion object {
        /** The four buttons on top until the user chooses others. */
        val defaults = listOf(Wifi, Bluetooth, Flashlight, LauncherSettings)

        /** The buttons that can be kept on Start as a switch: the ones that have a state to show. */
        val toggles = listOf(Wifi, Bluetooth, Airplane, MobileData, Flashlight, QuietHours, QuietTimed, Rotation, Location, AutoBrightness, BatterySaver, Nfc, DarkTheme, NightLight)

        /** What the four buttons were before the launcher's settings joined them: nobody chose that, so it is replaced. */
        private val previousDefaults = listOf("wifi", "bluetooth", "airplane", "flashlight")

        /** The saved buttons, with the first version's untouched default moved on to the current one. */
        fun migrate(saved: List<String>): List<String> = if (saved == previousDefaults) defaults.map { it.id } else saved

        /** The id in [MiniApps.activities] of the mini app a button opens, or null for the buttons that are not one. */
        fun miniApp(action: QuickAction): String? = when (action) {
            Recorder -> "voicerecorder"
            Notes -> "notes"
            Calculator -> "calculator"
            else -> null
        }

        fun fromId(id: String): QuickAction? = entries.firstOrNull { it.id == id }

        /**
         * The screen a long press on [action] opens: every button has one of its own, next to what a touch does. Null for Wi-Fi and
         * Bluetooth, whose long press opens the list of networks and devices in the panel.
         */
        fun holdScreen(action: QuickAction): String? = when (action) {
            Wifi, Bluetooth -> null
            // A long press goes to what is outside the launcher: the recorder of Android, and the list of apps to pick another notes or calculator app.
            Recorder -> MediaStore.Audio.Media.RECORD_SOUND_ACTION
            Notes, Calculator -> Settings.ACTION_APPLICATION_SETTINGS
            Airplane -> Settings.ACTION_WIRELESS_SETTINGS
            Hotspot -> "android.settings.TETHER_SETTINGS"
            MobileData -> "android.settings.DATA_USAGE_SETTINGS"
            Flashlight -> MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA
            QuietHours, QuietTimed -> "android.settings.ZEN_MODE_SETTINGS"
            Rotation, Brightness, ScreenTimeout, AutoBrightness -> Settings.ACTION_DISPLAY_SETTINGS
            Location -> Settings.ACTION_PRIVACY_SETTINGS
            Vpn -> Settings.ACTION_VPN_SETTINGS // only when the phone has no VPN app: otherwise a long press chooses the app, see hold()
            Cast -> Settings.ACTION_DISPLAY_SETTINGS
            Camera -> MediaStore.INTENT_ACTION_VIDEO_CAMERA
            LauncherSettings -> Settings.ACTION_HOME_SETTINGS
            Recents -> Settings.ACTION_MANAGE_ALL_APPLICATIONS_SETTINGS
            NavBar -> Settings.ACTION_ACCESSIBILITY_SETTINGS
            Screenshot -> Settings.ACTION_ACCESSIBILITY_SETTINGS
            DeviceSettings -> Settings.ACTION_DEVICE_INFO_SETTINGS
            BatterySaver -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            Nfc -> Settings.ACTION_NFC_SETTINGS
            DarkTheme, NightLight -> Settings.ACTION_DISPLAY_SETTINGS
            Scan -> MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA
            AppChosen -> Settings.ACTION_APPLICATION_SETTINGS
        }

        /**
         * Every button in the order the user gave them: the four on top first, then the rest that opens out. Unknown ids are dropped;
         * what the list does not name follows, the defaults first.
         */
        fun order(ids: List<String>): List<QuickAction> {
            val chosen = ids.mapNotNull(::fromId).distinct()
            return chosen + (defaults + entries).distinct().filter { it !in chosen }
        }

        /** [ids] as the four buttons on top: unknown ids are dropped, the gaps filled from the defaults. */
        fun slots(ids: List<String>): List<QuickAction> = order(ids).take(SLOTS)

        /** Puts [action] in [slot], swapping with the slot it was in so no button shows twice. */
        fun assign(current: List<QuickAction>, slot: Int, action: QuickAction): List<QuickAction> {
            val slots = current.toMutableList()
            val previous = slots.indexOf(action)
            if (previous >= 0) slots[previous] = slots[slot]
            slots[slot] = action
            return slots
        }

        /** [current] with the button at [from] moved to [to], the ones between moving over by one. */
        fun move(current: List<QuickAction>, from: Int, to: Int): List<QuickAction> {
            if (from !in current.indices || to !in current.indices) return current
            return current.toMutableList().also { it.add(to, it.removeAt(from)) }
        }

        const val SLOTS = 4
    }
}

/** The lengths of time the screen may stay on, that the screen timeout button goes through. */
/**
 * Whether mobile data is switched on. The telephony service answers the same on every maker's phone (needs the phone permission); the global key
 * `mobile_data` is AOSP's and some makers (vivo, Xiaomi) keep the switch elsewhere, so it only answers when the service cannot.
 */
fun mobileDataOn(context: Context): Boolean {
    val allowed = androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_PHONE_STATE) == android.content.pm.PackageManager.PERMISSION_GRANTED
    if (allowed) runCatching { context.getSystemService(android.telephony.TelephonyManager::class.java)?.isDataEnabled }.getOrNull()?.let { return it }
    return Settings.Global.getInt(context.contentResolver, "mobile_data", 1) == 1
}

object ScreenTimeouts {
    val STEPS = listOf(15_000, 30_000, 60_000, 120_000, 300_000, 600_000)

    /** The step after [current] (the first one after the longest); a value that is not a step goes to the next longer step. */
    fun next(current: Int): Int = STEPS.firstOrNull { it > current } ?: STEPS.first()

    /** The length as the button says it: 15 and 30 seconds, then minutes. */
    fun parts(millis: Int): Pair<Int, Boolean> = if (millis < 60_000) millis / 1000 to true else millis / 60_000 to false
}

class QuickActionsController(private val context: Context) {
    private val cameras = context.getSystemService(CameraManager::class.java)
    private val torchId: String? = runCatching {
        cameras.cameraIdList.firstOrNull { id ->
            val c = cameras.getCameraCharacteristics(id)
            c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                c.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
        }
    }.getOrNull()

    init {
        ShizukuButtons.attach(context)
    }

    private val _torchOn = MutableStateFlow(false)
    val torchOn: StateFlow<Boolean> = _torchOn.asStateFlow()

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (cameraId == torchId) _torchOn.value = enabled
        }
    }

    private var listening = false

    /** What a radio was just asked to become: Android takes a moment to say so, and the button must not show the old state meanwhile. */
    private val pending = java.util.concurrent.ConcurrentHashMap<QuickAction, Pair<Boolean, Long>>()

    private fun asked(action: QuickAction): Boolean? =
        pending[action]?.takeIf { System.currentTimeMillis() - it.second < PENDING_MS }?.first

    /**
     * Follows the flashlight (the callback also fires whenever a camera app opens or closes, which wakes the process),
     * so it is only registered while the launcher is on screen. Android reports the current state right away.
     */
    fun start() {
        if (listening || torchId == null) return
        listening = true
        cameras.registerTorchCallback(torchCallback, Handler(Looper.getMainLooper()))
    }

    fun stop() {
        if (!listening) return
        listening = false
        cameras.unregisterTorchCallback(torchCallback)
    }

    fun close() = stop()

    /** On or off, or null for the buttons that have no state to show. */
    fun isOn(action: QuickAction): Boolean? = runCatching {
        when (action) {
            QuickAction.Wifi -> asked(action) ?: context.getSystemService(WifiManager::class.java).isWifiEnabled
            QuickAction.Bluetooth -> asked(action) ?: context.getSystemService(BluetoothManager::class.java).adapter?.isEnabled
            QuickAction.Airplane -> asked(action) ?: (Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1)
            // The mobile data the user switched on, whatever network is in use (Android keeps this switch in its global settings, readable by anyone).
            QuickAction.MobileData -> asked(action) ?: mobileDataOn(context)
            QuickAction.Flashlight -> if (torchId == null) null else _torchOn.value
            QuickAction.Vpn -> context.getSystemService(ConnectivityManager::class.java).let { cm ->
                cm.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
            }
            QuickAction.QuietHours, QuickAction.QuietTimed ->
                context.getSystemService(android.app.NotificationManager::class.java).currentInterruptionFilter !=
                    android.app.NotificationManager.INTERRUPTION_FILTER_ALL
            QuickAction.Rotation ->
                asked(action) ?: (Settings.System.getInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 1) == 0)
            QuickAction.Location ->
                asked(action) ?: LocationManagerCompat.isLocationEnabled(context.getSystemService(android.location.LocationManager::class.java))
            QuickAction.NavBar -> com.metrowin.launcher.gestures.LockAccessibilityService.barShown(context)
            QuickAction.AutoBrightness ->
                asked(action) ?: (Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL) ==
                    Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC)
            QuickAction.BatterySaver -> asked(action) ?: context.getSystemService(android.os.PowerManager::class.java).isPowerSaveMode
            QuickAction.Nfc -> android.nfc.NfcAdapter.getDefaultAdapter(context)?.let { asked(action) ?: it.isEnabled }
            // The theme of Android, not the one the launcher may be drawn with.
            QuickAction.DarkTheme -> asked(action) ?: (android.content.res.Resources.getSystem().configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES)
            QuickAction.NightLight -> asked(action) ?: (Settings.Secure.getInt(context.contentResolver, "night_display_activated", 0) == 1)
            else -> null
        }
    }.getOrNull()

    private fun brightness(): Int? = runCatching { Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS) }.getOrNull()

    /** How long the screen stays on, in milliseconds, or null when it cannot be read. */
    fun screenTimeout(): Int? = runCatching { Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT) }.getOrNull()

    /** How many strengths the flashlight has (1 when it only goes on and off, and before Android 13). */
    val torchLevels: Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && torchId != null) strengthLevelsOf(torchId) else 1

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun strengthLevelsOf(id: String): Int =
        runCatching { cameras.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL) }.getOrNull() ?: 1

    /** The strength of the lit flashlight as a fraction, or null when it is off or has only one strength. */
    fun torchStrength(): Float? {
        val torch = torchId ?: return null
        if (torchLevels <= 1 || !_torchOn.value || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        return runCatching { Levels.fraction(cameras.getTorchStrengthLevel(torch), torchLevels) }.getOrNull()
    }

    /** Lights the flashlight at [fraction] of its strength (never off: the lowest strength is the first). */
    fun setTorchStrength(fraction: Float) {
        val torch = torchId ?: return
        if (torchLevels <= 1 || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        runCatching { cameras.turnOnTorchWithStrengthLevel(torch, Levels.level(fraction, torchLevels, min = 1)) }
    }

    /**
     * Switches the flashlight or the quiet hours on the spot, or opens the system screen of the button. True when it was
     * done on the spot. Quiet hours need the "do not disturb" access: without it the screen that gives it opens.
     */
    fun activate(action: QuickAction, quietMinutes: Int = 60, torchMinutes: Int = 0, torchStrength: Float = 1f, vpnApp: String = "", useShizuku: Boolean = ShizukuButtons.allowed(context, action)): Boolean {
        val torch = torchId
        // The buttons the user chose in the Shizuku Terminal do their work for real; the others (and all of them without Shizuku) fall through to the panels below, as they always did.
        val shizuku = ShizukuRadio.route(useShizuku, ShizukuRadio.running(), ShizukuRadio.granted())
        val quiet = action == QuickAction.QuietHours || action == QuickAction.QuietTimed
        // The recent apps are the launcher's own cards: Shizuku's key press would open the stock ones.
        if (shizuku && !quiet && action != QuickAction.Recents) {
            val plan = ShizukuButtons.plan(action, isOn(action), screenTimeout(), brightness())
            if (plan != null) {
                plan.becomes?.let { pending[action] = it to System.currentTimeMillis() }
                if (action == QuickAction.Rotation) sayRotation(plan.becomes == true)
                ShizukuShell.async(plan.commands) { ok -> if (!ok) pending.remove(action) }
                return true
            }
        }
        // The hotspot has no command of its own and needs no choice in the Terminal: with Shizuku it switches, without (or refused) Android's page opens.
        if (action == QuickAction.Hotspot && ShizukuRadio.running() && ShizukuRadio.granted()) {
            val want = isOn(action) != true
            pending[action] = want to System.currentTimeMillis()
            ShizukuShell.async(listOf(com.metrowin.launcher.shizukuservice.TetherMain.command(context, want))) { ok ->
                if (!ok) {
                    pending.remove(action)
                    start("android.settings.TETHER_SETTINGS")
                }
            }
            return true
        }
        if (action == QuickAction.NavBar) {
            // Put away or back; with the buttons not wanted or the service off, the screen that turns them on.
            if (SettingsStore.of(context).metroNavBarOn() && com.metrowin.launcher.gestures.LockAccessibilityService.isRunning()) {
                com.metrowin.launcher.gestures.LockAccessibilityService.togglePaused(context)
                return true
            }
            start(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            return false
        }
        // The scanner is a mini app too, without a tile of its own in [MiniApps].
        (if (action == QuickAction.Scan) com.metrowin.launcher.scan.ScanActivity::class.java else QuickAction.miniApp(action)?.let { MiniApps.activities[it] })?.let { activity ->
            // A mini app of the launcher: it opens with the page turn, as from a tile.
            runCatching {
                context.startActivity(Intent(context, activity).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(com.metrowin.launcher.ui.mini.PageTurn.EXTRA, true))
            }
            return false
        }
        if (action == QuickAction.AppChosen) {
            val pkg = com.metrowin.launcher.ui.actioncenter.AcOptions.prefs(context).getString("app_button", "").orEmpty()
            if (pkg.isEmpty() || !openApp(pkg)) {
                com.metrowin.launcher.ui.actioncenter.MetroToast.show(context, com.metrowin.launcher.R.string.ac_app_choose)
                return true
            }
            return false
        }
        if (action == QuickAction.Vpn) {
            // Android cannot connect another app's VPN: the app that does is opened (most connect by themselves), or the choice of it.
            val apps = VpnApps.installed(context)
            val app = VpnApps.pick(vpnApp, apps)
            when {
                app != null -> if (!openApp(app.packageName)) start(Settings.ACTION_VPN_SETTINGS)
                apps.isEmpty() -> start(Settings.ACTION_VPN_SETTINGS)
                else -> askVpnChoice()
            }
            return false
        }
        if (action == QuickAction.Flashlight && torch != null) {
            val turnOn = !_torchOn.value
            // Lit at the strength the user chose, the maximum included: setTorchMode would light it at the phone's default level, below the maximum.
            if (turnOn && torchLevels > 1 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) setTorchStrength(torchStrength)
            else runCatching { cameras.setTorchMode(torch, turnOn) }
            // An alarm of Android puts it out when the time is up; switching it off by hand cancels that.
            if (turnOn && torchMinutes > 0) com.metrowin.launcher.notifications.Alerts.scheduleTorchOff(context, torchMinutes)
            else com.metrowin.launcher.notifications.Alerts.cancelTorchOff(context)
            return true
        }
        if (action == QuickAction.QuietHours || action == QuickAction.QuietTimed) {
            val manager = context.getSystemService(android.app.NotificationManager::class.java)
            // Shizuku does it without the "do not disturb" access.
            if (manager.isNotificationPolicyAccessGranted || shizuku) {
                val on = manager.currentInterruptionFilter != android.app.NotificationManager.INTERRUPTION_FILTER_ALL
                // Quiet hours on lets the calls and alarms the user allowed through; off lets everything through.
                if (manager.isNotificationPolicyAccessGranted) {
                    runCatching {
                        manager.setInterruptionFilter(
                            if (on) android.app.NotificationManager.INTERRUPTION_FILTER_ALL else android.app.NotificationManager.INTERRUPTION_FILTER_PRIORITY,
                        )
                    }
                } else {
                    ShizukuShell.async(ShizukuButtons.plan(action, on, null, null)!!.commands)
                }
                // The timed one asks Android to wake the launcher when the time is up; any other switch-off cancels that.
                if (action == QuickAction.QuietTimed && !on) com.metrowin.launcher.notifications.Alerts.scheduleQuietEnd(context, quietMinutes)
                else com.metrowin.launcher.notifications.Alerts.cancelQuietEnd(context)
                return true
            }
            return start(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).let { false }
        }
        if (action == QuickAction.ScreenTimeout || action == QuickAction.AutoBrightness || action == QuickAction.Rotation) {
            // These are system settings an app may only write once the user has allowed it, in a screen of Android (never in a dialog).
            if (!Settings.System.canWrite(context)) {
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, android.net.Uri.fromParts("package", context.packageName, null))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
                return false
            }
            runCatching {
                val resolver = context.contentResolver
                if (action == QuickAction.Rotation) {
                    val lock = isOn(QuickAction.Rotation) != true
                    Settings.System.putInt(resolver, Settings.System.ACCELEROMETER_ROTATION, if (lock) 0 else 1)
                    // Some phones keep the lock in the window manager and put the setting back: look again, and say what can do it.
                    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                        if (isOn(QuickAction.Rotation) == lock) sayRotation(lock)
                        else com.metrowin.launcher.ui.actioncenter.MetroToast.show(context, com.metrowin.launcher.R.string.qa_rotation_needs_shizuku)
                    }, ROTATION_CHECK_MS)
                } else if (action == QuickAction.AutoBrightness) {
                    val auto = isOn(QuickAction.AutoBrightness) == true
                    Settings.System.putInt(
                        resolver, Settings.System.SCREEN_BRIGHTNESS_MODE,
                        if (auto) Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL else Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC,
                    )
                } else {
                    Settings.System.putInt(resolver, Settings.System.SCREEN_OFF_TIMEOUT, ScreenTimeouts.next(screenTimeout() ?: 0))
                }
            }
            return true
        }
        // Android does not let an app switch the radios (Wi-Fi, Bluetooth, mobile data, flight mode) any more. What it does give is its own
        // panels, a sheet with the switch over whatever is on screen, and a dialog that asks to turn Bluetooth on: one touch from here, not a trip through the settings.
        if (action == QuickAction.Bluetooth && isOn(QuickAction.Bluetooth) == false) {
            // The dialog of Android that asks to turn Bluetooth on needs the Bluetooth permission from Android 12.
            val allowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || LivePermissions.isGranted(context, android.Manifest.permission.BLUETOOTH_CONNECT)
            if (allowed && start(android.bluetooth.BluetoothAdapter.ACTION_REQUEST_ENABLE)) return false
        }
        val intentAction = when (action) {
            QuickAction.Wifi -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) PANEL_WIFI else Settings.ACTION_WIFI_SETTINGS
            QuickAction.Bluetooth -> Settings.ACTION_BLUETOOTH_SETTINGS
            QuickAction.Airplane, QuickAction.MobileData ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) PANEL_INTERNET else if (action == QuickAction.MobileData) Settings.ACTION_DATA_ROAMING_SETTINGS else Settings.ACTION_AIRPLANE_MODE_SETTINGS
            QuickAction.QuietHours, QuickAction.QuietTimed -> "android.settings.ZEN_MODE_SETTINGS"
            QuickAction.Brightness, QuickAction.Flashlight -> Settings.ACTION_DISPLAY_SETTINGS
            QuickAction.Location -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
            QuickAction.Hotspot -> "android.settings.TETHER_SETTINGS"
            QuickAction.Vpn -> Settings.ACTION_VPN_SETTINGS
            QuickAction.Cast -> Settings.ACTION_CAST_SETTINGS
            QuickAction.Camera -> MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA
            // Not screens of Android: the launcher opens its own settings and the recent apps itself (see LauncherApp).
            QuickAction.LauncherSettings, QuickAction.Recents, QuickAction.Screenshot, QuickAction.NavBar -> return false
            QuickAction.DeviceSettings -> Settings.ACTION_SETTINGS
            QuickAction.ScreenTimeout, QuickAction.AutoBrightness, QuickAction.Rotation -> return false
            QuickAction.Recorder, QuickAction.Notes, QuickAction.Calculator, QuickAction.Scan, QuickAction.AppChosen -> return false
            QuickAction.BatterySaver -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            QuickAction.Nfc -> Settings.ACTION_NFC_SETTINGS
            QuickAction.DarkTheme -> Settings.ACTION_DISPLAY_SETTINGS
            // Android 8 has no screen of its own for it.
            QuickAction.NightLight -> "android.settings.NIGHT_DISPLAY_SETTINGS"
        }
        if (!start(intentAction)) start(Settings.ACTION_SETTINGS)
        return false
    }

    /** A long press on a button: the screen of its own (see [QuickAction.holdScreen]), or the settings of Android when the phone has no such screen. */
    fun hold(action: QuickAction) {
        if (action == QuickAction.Vpn && VpnApps.installed(context).isNotEmpty()) return askVpnChoice()
        val screen = QuickAction.holdScreen(action) ?: return
        if (!start(screen)) start(Settings.ACTION_SETTINGS)
    }

    private fun openApp(packageName: String): Boolean = runCatching {
        context.startActivity(context.packageManager.getLaunchIntentForPackage(packageName)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.isSuccess

    /** The launcher comes to the front and lists the VPN apps (from the Action Center over other apps too). */
    private fun askVpnChoice() {
        runCatching {
            context.startActivity(
                Intent(context, com.metrowin.launcher.MainActivity::class.java).putExtra(com.metrowin.launcher.MainActivity.EXTRA_VPN_CHOICE, true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    /** The start screen stays upright, so the switch would otherwise show nothing. */
    private fun sayRotation(locked: Boolean) = com.metrowin.launcher.ui.actioncenter.MetroToast.show(
        context, if (locked) com.metrowin.launcher.R.string.qa_rotation_locked else com.metrowin.launcher.R.string.qa_rotation_free,
    )

    private companion object {
        const val ROTATION_CHECK_MS = 700L
        /** The panel of Android with the Wi-Fi switch and the networks (Android 11 and later), and the one with Wi-Fi, mobile data and flight mode (Android 10 and later). */
        const val PANEL_WIFI = "android.settings.panel.action.WIFI"
        const val PANEL_INTERNET = "android.settings.panel.action.INTERNET_CONNECTIVITY"
        const val PENDING_MS = 3_000L
    }

    private fun start(intentAction: String): Boolean =
        runCatching { context.startActivity(Intent(intentAction).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
}

/** Puts the flashlight out, from the alarm that was set when it was lit. Nothing happens when the phone has no flashlight. */
fun switchTorchOff(context: Context) {
    runCatching {
        val cameras = context.getSystemService(CameraManager::class.java) ?: return
        val id = cameras.cameraIdList.firstOrNull { id ->
            val c = cameras.getCameraCharacteristics(id)
            c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true && c.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
        } ?: return
        cameras.setTorchMode(id, false)
    }
}
