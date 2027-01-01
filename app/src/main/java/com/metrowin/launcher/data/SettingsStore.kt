package com.metrowin.launcher.data

import android.content.Context
import android.content.pm.ActivityInfo
import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import com.metrowin.launcher.R
import com.metrowin.launcher.gestures.SystemAction
import androidx.core.content.edit

/** How the photo of Start fills the screen. */
/** What leads to the list of apps after the last tile of Start. */
enum class AppsHint(val code: String) {
    Arrow("arrow"),
    Dots("dots"),
    None("none");

    companion object {
        fun fromCode(code: String?) = entries.firstOrNull { it.code == code } ?: Arrow
    }
}

enum class PhotoFit(val code: String) {
    /** Covers the screen, cropped; the zoom and the point in view apply. */
    Fill("fill"),

    /** All of the photo, with bars where it does not reach the edges. */
    Fit("fit"),

    /** All of the photo, stretched to the screen. */
    Stretch("stretch"),

    /** The photo at its size, repeated to cover the screen. */
    Tile("tile"),

    /** The photo at its size, in the middle. */
    Center("center");

    companion object {
        fun fromCode(code: String?) = entries.firstOrNull { it.code == code } ?: Fill
    }
}

/** Light, dark, or one of the two automatic modes. */
enum class ThemeMode(val code: String) {
    Dark("dark"),
    Light("light"),

    /** Follows the dark theme of Android. */
    System("system"),

    /** Dark between two hours of the day, light the rest of it. */
    Schedule("schedule"),

    /** Dark from sunset to sunrise, as the weather of the chosen city says (the hours of [Schedule] when it does not know them). */
    Sun("sun");

    companion object {
        fun fromCode(code: String?) = entries.firstOrNull { it.code == code } ?: Dark

        /**
         * Whether the launcher is dark right now. In [Schedule] mode it is dark from [fromHour] up to [toHour],
         * across midnight when [fromHour] is later than [toHour] (19 to 7 is the night); equal hours mean always dark.
         */
        fun isDark(
            mode: ThemeMode,
            systemDark: Boolean,
            hour: Int,
            fromHour: Int,
            toHour: Int,
            /** For [Sun]: the minute of the day now, and the minutes of today's sunrise and sunset (null when not known). */
            minuteOfDay: Int = hour * 60,
            sunriseMinute: Int? = null,
            sunsetMinute: Int? = null,
        ): Boolean = when (mode) {
            Dark -> true
            Light -> false
            System -> systemDark
            Schedule -> byHours(hour, fromHour, toHour)
            Sun -> if (sunriseMinute != null && sunsetMinute != null && sunriseMinute != sunsetMinute) {
                if (sunriseMinute < sunsetMinute) minuteOfDay >= sunsetMinute || minuteOfDay < sunriseMinute
                else minuteOfDay in sunsetMinute until sunriseMinute
            } else {
                byHours(hour, fromHour, toHour)
            }
        }

        private fun byHours(hour: Int, fromHour: Int, toHour: Int) = when {
            fromHour == toHour -> true
            fromHour < toHour -> hour in fromHour until toHour
            else -> hour >= fromHour || hour < toHour
        }
    }
}

/** What a gesture does, chosen in the settings. */
enum class GestureAction(val code: String, @param:StringRes val label: Int) {
    None("none", R.string.gact_none),
    LockScreen("lock", R.string.gact_lock),
    OpenSettings("settings", R.string.gact_settings),
    ActionCenter("action_center", R.string.gact_action_center),
    AppList("apps", R.string.gact_apps),
    Torch("torch", R.string.gact_torch),
    Camera("camera", R.string.gact_camera),
    Voice("voice", R.string.gact_voice),
    Search("search", R.string.gact_search),

    /** An app the user chose for that gesture. */
    OpenApp("app", R.string.gact_app),

    /** The recent apps, at once (through the screen lock accessibility service). */
    Recents("recents", R.string.gact_recents),

    /** What the accessibility service can do besides: see [SystemAction]. */
    Screenshot("screenshot", R.string.gact_screenshot),
    PowerMenu("power", R.string.gact_power),
    SplitScreen("split", R.string.gact_split),
    AndroidNotifications("android_notifications", R.string.gact_android_notifications),
    AndroidQuickSettings("android_quick", R.string.gact_android_quick),

    /** The next saved layout of Start (see LayoutController.nextLayout). */
    NextLayout("next_layout", R.string.gact_next_layout);

    /** The service action behind this gesture, or null for the others. */
    val system: SystemAction?
        get() = when (this) {
            Screenshot -> SystemAction.Screenshot
            PowerMenu -> SystemAction.PowerMenu
            SplitScreen -> SystemAction.SplitScreen
            AndroidNotifications -> SystemAction.Notifications
            AndroidQuickSettings -> SystemAction.QuickSettings
            else -> null
        }

    companion object {
        fun fromCode(code: String?, default: GestureAction = None) = entries.firstOrNull { it.code == code } ?: default
    }
}

/** How the Start clock writes the hours: as the phone does, or on a 12 or 24 hour clock whatever the phone says. */
enum class ClockHours(val code: String, @param:StringRes val label: Int) {
    System("system", R.string.clock_hours_system),
    H12("12", R.string.clock_hours_12),
    H24("24", R.string.clock_hours_24);

    /** Whether the clock shows 24 hours, given what the phone uses ([system]). */
    fun is24(system: Boolean): Boolean = when (this) {
        System -> system
        H12 -> false
        H24 -> true
    }

    companion object {
        fun fromCode(code: String?) = entries.firstOrNull { it.code == code } ?: System
    }
}

/** The space between the tiles of Start, as a multiple of the one the look has. */
enum class TileSpacing(val code: String, val factor: Float, @param:StringRes val label: Int) {
    Tight("tight", 0.5f, R.string.spacing_tight),
    Normal("normal", 1f, R.string.spacing_normal),
    Wide("wide", 1.7f, R.string.spacing_wide);

    companion object {
        fun fromCode(code: String?) = entries.firstOrNull { it.code == code } ?: Normal
    }
}

/** The shape of the icon of an app: the one the look has, or one of your own. */
enum class IconShape(val code: String, @param:StringRes val label: Int) {
    Style("style", R.string.shape_style),
    Square("square", R.string.shape_square),
    Circle("circle", R.string.shape_circle),
    Squircle("squircle", R.string.shape_squircle);

    companion object {
        fun fromCode(code: String?) = entries.firstOrNull { it.code == code } ?: Style
    }
}

/** How an app opens: the modern turnstile, the tile growing into the window of the app, or the turnstile of the original Windows Phone. */
enum class LaunchAnimation(val code: String, @param:StringRes val label: Int) {
    Original("original", R.string.launch_original),
    Turnstile("turnstile", R.string.launch_turnstile),
    Expand("expand", R.string.launch_expand),
    Fade("fade", R.string.launch_fade),
    Slide("slide", R.string.launch_slide),
    Rise("rise", R.string.launch_rise),
    Zoom("zoom", R.string.launch_zoom),
    Instant("instant", R.string.launch_instant);

    companion object {
        fun fromCode(code: String?) = entries.firstOrNull { it.code == code } ?: Original
    }
}

/** How the faces of a live tile follow one another: the tile turns over, the new face slides in, or each tile uses either one in turn. */
enum class TileTransition(val code: String, @param:StringRes val label: Int) {
    Flip("flip", R.string.transition_flip),
    Slide("slide", R.string.transition_slide),
    Mixed("mixed", R.string.transition_mixed);

    companion object {
        fun fromCode(code: String?) = entries.firstOrNull { it.code == code } ?: Flip
    }
}

/** Where the apps of an open folder are laid out: on rows of their own under it, or among the tiles that follow it. */
enum class FolderOpening(val code: String, @param:StringRes val label: Int) {
    Below("below", R.string.folder_open_below),
    Flow("flow", R.string.folder_open_flow);

    companion object {
        fun fromCode(code: String?) = entries.firstOrNull { it.code == code } ?: Below
    }
}

/** How the apps of a folder come out of it and go back. */
enum class FolderAnimation(val code: String, @param:StringRes val label: Int) {
    Bloom("bloom", R.string.folder_anim_bloom),
    Slide("slide", R.string.folder_anim_slide),
    Fade("fade", R.string.folder_anim_fade),
    Instant("instant", R.string.folder_anim_instant);

    companion object {
        fun fromCode(code: String?) = entries.firstOrNull { it.code == code } ?: Bloom
    }
}

data class FolderStyle(val opening: FolderOpening = FolderOpening.Below, val animation: FolderAnimation = FolderAnimation.Bloom) {
    val code: String get() = "${opening.code},${animation.code}"

    companion object {
        fun fromCode(code: String?) = FolderStyle(FolderOpening.fromCode(code?.substringBefore(',')), FolderAnimation.fromCode(code?.substringAfter(',')))
    }
}

/** Where the pictures of the Photos tile come from: the latest of the phone, the albums ticked, or photos picked one by one. */
enum class GallerySource(val code: String) {
    Recent("recent"),
    Albums("albums"),
    Chosen("chosen");

    companion object {
        fun fromCode(code: String?) = entries.firstOrNull { it.code == code }
    }
}

/** The colour of the Windows Phone navigation bar over the one of Android: the theme of Android, always light, always dark, or a veil that blurs what is behind it. */
enum class NavBarStyle(val code: String, @param:StringRes val label: Int) {
    Auto("auto", R.string.navbar_style_auto),
    Light("light", R.string.navbar_style_light),
    Dark("dark", R.string.navbar_style_dark),

    /** The greys of the bar of Windows Phone (the same as the Retro action bar): dark or light as the phone is. */
    Phone("phone", R.string.navbar_style_phone),

    /** A veil over a blur of what is behind the bar (Android 12 and later, where the phone blurs windows); the colour of Android where it does not. */
    Transparent("transparent", R.string.navbar_style_transparent);

    companion object {
        fun fromCode(code: String?) = entries.firstOrNull { it.code == code } ?: Auto
    }
}

/** The bar of actions at the bottom of Start (while editing) and of the mini apps: the Super one, or the original of Windows Phone 8.1. */
enum class ActionBarStyle(val code: String, @param:StringRes val label: Int) {
    Super("super", R.string.action_bar_super),
    Retro("retro", R.string.action_bar_retro),

    /** The Retro bar at rest as a thin strip with only the "…": a touch opens it, as the minimized mode of Windows Phone does. */
    RetroMin("retro_min", R.string.action_bar_retro_min);

    val retro get() = this != Super

    companion object {
        fun fromCode(code: String?) = entries.firstOrNull { it.code == code } ?: Super
    }
}

enum class OrientationMode(val code: String, @param:StringRes val label: Int) {
    Portrait("portrait", R.string.screen_orient_portrait),

    /** Follows the rotation of the phone, and its rotation lock, so the launcher can be used in landscape. */
    Auto("auto", R.string.screen_orient_auto),
    Landscape("landscape", R.string.screen_orient_landscape);

    /** The value for [android.app.Activity.setRequestedOrientation]. */
    val requested: Int
        get() = when (this) {
            Portrait -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            Auto -> ActivityInfo.SCREEN_ORIENTATION_FULL_USER
            Landscape -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }

    companion object {
        fun fromCode(code: String?) = entries.firstOrNull { it.code == code } ?: Portrait
    }
}

/** Every setting of the launcher. They are saved as one piece of JSON, see [SettingsCodec]. */
@Immutable
data class LauncherSettings(
    // --- start+theme
    val themeMode: ThemeMode = ThemeMode.Dark,
    /** In [ThemeMode.Schedule] the launcher is dark from this hour (0..23) to [darkToHour]. */
    val darkFromHour: Int = 19,
    val darkToHour: Int = 7,
    /** Index into the 20 accent colours, 4 is Windows Phone's cyan. */
    val accentIndex: Int = DEFAULT_ACCENT,
    /** The look: Classic, Modern Glass or Modern Droid. */
    val themeStyle: ThemeStyle = ThemeStyle.Classic,
    /** A color made with the sliders (ARGB), instead of one of the 20; 0 when there is none. */
    val customAccent: Int = 0,
    /** OLED screens: the dark theme is pure black, so the pixels of the background are off (see Themes.resolve). */
    val oledMode: Boolean = false,
    /** In Modern Droid, take the colors of the wallpaper where Android gives them (12 and later). */
    val dynamicColor: Boolean = true,
    /** When the launcher spares the battery: by itself, always or never (see [PowerPolicy]). */
    val batterySaving: BatterySaving = BatterySaving.Auto,
    /** The accent is taken from the Start photo, when there is one. */
    val autoAccent: Boolean = false,
    /** Three columns of medium tiles instead of two ("show more tiles"). */
    val moreTiles: Boolean = false,
    /** How many small tiles Start has across, an even number from 4: 0 keeps what the screen and "more tiles" give (see [TileGrid.columnsFor]). */
    val tileColumns: Int = 0,
    /** Free mode: a tile stays where it is dropped, on any cell of the grid, and the others do not move up to fill the gap. */
    val freeLayout: Boolean = false,
    /** 0 when Start has no background photo, otherwise bumped for every new photo. */
    val backgroundRevision: Int = 0,

    /** While MetroWin is the home app, the wallpaper of Android (what the screen of the recent apps shows behind the cards) is made to match Start: its photo, or its colour. */
    val systemWallpaperFollows: Boolean = true,
    /** The photo moves slower than the tiles when Start scrolls. */
    val parallax: Boolean = true,
    /** How fast the Start photo moves as Start scrolls, in percent of the speed of the tiles (0: it stays still, the tiles slide over it). */
    val parallaxSpeed: Int = 20,
    /** How much of the colour of a tile is left over the Start photo, in percent: below 100 the photo shows through the tiles (only with a photo). */
    val tileOpacity: Int = 100,
    /** How many Start screens there are, 1 to [MAX_START_PAGES]. */
    val startPages: Int = 1,
    /** Which of the Start screens is home, 0 for the first: where the app opens and where the Windows button returns. Screens before it are to its left. */
    val homePage: Int = 0,
    /** The Start screen the launcher returns to whatever the home is, 0 for the first; -1 is the home. */
    val favoritePage: Int = -1,
    /** The app list is to the left of Start (the pages run from the right), instead of to its right. */
    val appListLeft: Boolean = false,

    /** The round arrow at the bottom of Start (it goes to the next page, or to the list of apps) is drawn. The swipe does the same either way. */
    val appsHint: AppsHint = AppsHint.Arrow,
    /** The time and date above the tiles. */
    val showClock: Boolean = false,
    /** A touch on the time opens the clock, on the date the calendar. */
    val clockTaps: Boolean = true,
    val clockHours: ClockHours = ClockHours.System,
    /** The next alarm under the date. */
    val clockAlarm: Boolean = false,
    /** The number of the week next to the date. */
    val clockWeek: Boolean = false,
    /** The id of a time zone shown under the date of the clock, or empty for none. */
    val clockZone: String = "",
    /** The Large size is offered to the tiles, and cycled to by the resize arrow. */
    val largeTiles: Boolean = true,
    /** On a wide screen (a tablet) Start and the app list are side by side, not one swipe away. */
    val twoPanels: Boolean = true,
    /** The titles of groups of tiles are shown above them. */
    val groupTitles: Boolean = true,
    /** The Collection style (a collage of pictures) is offered to the tiles that have pictures. */
    val collectionTiles: Boolean = true,
    /** The layouts that have an hour set take Start over at that hour each day. */
    val layoutSchedule: Boolean = false,
    /** A wide Calendar tile lists the next events, a large one shows the month. */
    val calendarAgenda: Boolean = true,
    /** The Battery tile says how long the charge should last. */
    val batteryEstimate: Boolean = true,
    /** The Music tile has buttons to skip and pause. */
    val tileMusicControls: Boolean = true,
    /** Each page of Start can have a photo of its own. */
    val pageBackgrounds: Boolean = false,
    /** The search also looks in the notifications that wait in the Action Center. */
    val searchNotifications: Boolean = true,
    /** The search also looks in the text messages (needs the messages permission; the texts are read only while you search). */
    val searchMessages: Boolean = false,
    /** The tile that is opened goes to the front of its group of Start, so the ones used lately stay first. */
    val startAutoOrder: Boolean = false,
    /** A long press on a notification offers to silence its app for a while. */
    val muteFromPanel: Boolean = true,
    /** The apps silenced for a while: package to the moment (epoch milliseconds) the silence ends. */
    val mutedUntil: Map<String, Long> = emptyMap(),
    /** Notifications with one of [notifFilterWords] in them are left out of the Action Center and the banners. */
    val notifFilterOn: Boolean = false,
    val notifFilterWords: List<String> = emptyList(),
    /** Messages and calls come first in the Action Center. */
    val notifPriority: Boolean = false,
    /** How long the timed quiet mode lasts, in minutes. */
    val dndMinutes: Int = 60,
    /** Do not disturb every day from [quietFromHour] to [quietToHour], with alarms (and, if [quietPeople], starred contacts) let through. */
    val quietSchedule: Boolean = false,
    val quietFromHour: Int = 22,
    val quietToHour: Int = 7,
    val quietPeople: Boolean = true,
    /** How fast the animations go, in percent: 100 as designed, 200 twice as fast. */
    val animationSpeed: Int = 100,
    /** How far the tiles tilt when pressed, in percent of the design (0 is not at all). */
    val tiltStrength: Int = 100,
    /** How strong the vibration of a tap is, in percent of the design (0 is none). */
    val vibrationStrength: Int = 100,
    /** How loud the click of a tap and the little Metro sounds are while the launcher is on screen, in percent of the volume of the phone. */
    val soundVolume: Int = 100,
    /** The search understands prefixes such as `app:` and `contact:`. */
    val searchOperators: Boolean = true,
    /** How many backup files are kept in the backup folder (the newest ones). */
    val backupCopies: Int = 1,
    /** The About page tells about the phone itself (model, Android, memory, space, how long it has been on). */
    val showPhoneInfo: Boolean = true,
    /** The id of the saved layout that was applied last by the schedule (empty when none). */
    val activeLayout: String = "",
    /** Cities followed besides the one of the tile: the Forecast page shows them. */
    val weatherCities: List<SavedCity> = emptyList(),
    /** The name of the app under its tile. */
    val showTileNames: Boolean = true,
    /** Heavier text everywhere in the launcher. */
    val boldText: Boolean = false,
    /** The font of the phone instead of the one the look brings. */
    val systemFont: Boolean = false,
    /** The font the user picked (a code of AppFonts, or "custom"); "" is the font of the look. */
    val appFont: String = "",
    /** Counts the font files the user brought, so the font is read again when they bring another. */
    val fontRevision: Int = 0,
    /** What pressing Home twice does (once, on Start, it only goes back to the top). */
    val homeDoubleAction: GestureAction = GestureAction.None,
    val homeDoubleApp: String = "",
    val tileSpacing: TileSpacing = TileSpacing.Normal,
    /** The room the pages leave at the sides of the screen. */
    val pagePadding: PagePadding = PagePadding.Normal,
    /** The size of the text of the launcher, in percent (see [TEXT_SCALES]). */
    val textScale: Int = 100,
    /** The status bar of Android is out of the way on Start; a swipe from the top edge brings it back for a moment. */
    val hideStatusBar: Boolean = false,
    /** The status bar of Windows Phone (signal, Wi-Fi, battery, time, notifications) drawn by the launcher in place of the one of Android. */
    val metroStatusBar: Boolean = false,
    /** The same bar drawn over the apps outside the launcher, by the accessibility service. */
    val metroStatusBarOverApps: Boolean = false,
    /** The Windows Phone status bar is drawn inside the mini apps (needs [metroStatusBar]; the bar over the apps takes its place when it is on). */
    val miniStatusBar: Boolean = false,
    /** The ids of [StatusItem] the user turned off in the status bar, comma-separated; empty shows them all. */
    val statusBarHidden: String = "",
    /** The SIM (1 or 2, its slot) the status bar shows as the main one with two SIMs; 0 follows the phone. */
    val statusMainSim: Int = 0,
    /** The animations of charging: a banner when the cable goes in, the battery filling in the status bar and on the lock screen. */
    val chargeAnimation: Boolean = true,
    /** How the Start photo is framed: zoom in percent (100 to 300), and the point of the photo that stays in view, in percent. */
    val startPhotoFit: PhotoFit = PhotoFit.Fill,
    /** The Start photo shows only in the tiles, as on Windows Phone, instead of under them and between them. */
    val startPhotoInside: Boolean = false,
    val startPhotoZoom: Int = 100,
    val startPhotoX: Int = 50,
    val startPhotoY: Int = 50,

    // --- display
    val orientation: OrientationMode = OrientationMode.Portrait,
    /** What is asked of the screen's refresh rate. */
    val refreshRate: RefreshChoice = RefreshChoice.Dynamic,
    val launchAnimation: LaunchAnimation = LaunchAnimation.Original,
    /** The big title of a page (start, apps) behind the content, moving slower than it when the pages slide: off until asked for. */
    val panoramaTitles: Boolean = false,
    /** The headings of the sections of a hub (Photos, People, News) as large as in Windows Phone; the Classic look only. */
    val hubHeadings: Boolean = false,
    /** The bar at the bottom of the edit mode: its "…" button shows the names of the buttons. */
    val appBar: Boolean = true,
    /** Which action bar Start and the mini apps use. */
    val actionBar: ActionBarStyle = ActionBarStyle.Super,

    // --- gestures
    /** Pulling down from the top edge opens the Action Center from any page. */
    val edgePull: Boolean = true,

    /** Two fingers swiping up or down together in a mini app close it and go back to Start, as the two-finger gestures of Start do. Off: a pinch on a photo can drift into it. */
    val miniHomeSwipe: Boolean = false,

    /** A double tap on an empty spot of the apps list turns the screen off, and on Start too when the double tap there is set to nothing. */
    val doubleTapSleep: Boolean = false,

    /** The Action Center of the launcher (the panel that comes down with the notifications and the quick buttons) is there. Off, Android shows its own notifications and nothing here takes them away. */
    val actionCenterEnabled: Boolean = true,
    /** The back swipe from the right edge on Start goes on to the next page. */
    val edgeBackPan: Boolean = true,
    val doubleTapAction: GestureAction = GestureAction.None,
    val twoFingerDownAction: GestureAction = GestureAction.None,
    val twoFingerUpAction: GestureAction = GestureAction.None,
    /** The apps ([com.metrowin.launcher.model.AppItem.id]) that the gestures open when they are set to "open an app". */
    val doubleTapApp: String = "",
    val twoFingerDownApp: String = "",
    val twoFingerUpApp: String = "",
    val tapSound: Boolean = false,
    val tapHaptics: Boolean = false,

    // --- notifications and actions
    /** The four buttons on top of the Action Center, as [QuickAction.id]s. */
    val quickActions: List<String> = QuickAction.defaults.map { it.id },
    /** Tiles flip to show the latest notification of their app. On by default (the text of messages on Start can be left off with [liveHideText]). */
    val notificationPeek: Boolean = true,
    val inlineReply: Boolean = true,
    val groupConversations: Boolean = true,
    /** Opening an app from Start or the app list takes away its notifications, and the number on its tile. */
    val clearOnOpen: Boolean = true,
    /** The volume and the brightness sliders and the sound mode buttons in the Action Center. */
    val actionSliders: Boolean = true,
    /** With [notificationPeek] on: the conversations of messaging apps (who wrote, and what), one face for each. */
    val liveMessages: Boolean = true,
    /** Say who wrote, not what: the text of messages and notifications is left off the tiles. */
    val liveHideText: Boolean = false,
    /** The pictures that come with notifications fill the tile. */
    val livePictures: Boolean = true,
    /** The music that plays in any media app, on its tile and on the Music tile. */
    val liveNowPlaying: Boolean = true,
    /** Downloads, uploads and the like, with their progress. */
    val liveProgress: Boolean = true,
    /** Apps (package names) whose tile never shows live content. */
    val liveOffApps: Set<String> = emptySet(),
    /** The sound of the volume keys is a Metro panel, drawn over the launcher while it is on screen. */
    val volumePanel: Boolean = true,
    /** A banner at the top of the launcher for each new notification, while the launcher is on screen. */
    val toastBanner: Boolean = true,
    /** The same banner over other apps, while the launcher is not on screen (needs "display over other apps"). Off until asked for. */
    val overlayBanner: Boolean = false,
    /** Where the colour of the accent is used: the tiles of Start, the Action Center with the banners, and the app list with the settings. Grey where it is off. */
    val accentStart: Boolean = true,
    val accentPanel: Boolean = true,
    val accentApps: Boolean = true,
    /** The accent a mini app has of its own, as the index in [MetroAccents] by the id of the stock app; an app that is not here follows the theme. */
    val miniAccents: Map<String, Int> = emptyMap(),
    /** The little Metro sounds: a chime for a new notification, a glide when the Action Center comes down or goes. Off until asked for. */
    val metroSounds: Boolean = false,
    /** Android's own notification is taken away when the Metro banner shows for it, and kept in the Action Center. Off until asked for. */
    val hideSystemNotifications: Boolean = false,
    /** A swipe down from the very top edge opens the Action Center of the launcher over any app (needs "display over other apps"). Off until asked for. */
    val edgeActionCenter: Boolean = false,
    /** The three buttons of Windows Phone are drawn over the navigation bar of Android (needs the accessibility service and the three-button navigation). Off until asked for. */
    val metroNavBar: Boolean = false,
    /** The Windows Phone status bar and buttons over the apps slide away while a game is in front, and come back with a swipe from their edge (needs the accessibility service). */
    val hideBarsInGames: Boolean = true,
    /** Apps the user says are games (the bars slide away for them), and apps they say are not, whatever the phone says (see GameApps). */
    val gameAdd: Set<String> = emptySet(),
    val gameSkip: Set<String> = emptySet(),
    /** The Metro lock screen shows over the lock screen of Android when the screen comes on (needs the accessibility service). */
    val lockOverlay: Boolean = true,
    /** While a bank (by its name, or an app of [bankSafeAdd] and not one of [bankSafeSkip]) is in front, no window of the launcher is over the apps (see SafeMode). */
    val bankSafe: Boolean = true,
    val bankSafeAdd: Set<String> = emptySet(),
    val bankSafeSkip: Set<String> = emptySet(),
    /** The screen moves a few pixels every minute, so that nothing that stays the same for hours burns into the panel. */
    val antiBurnIn: Boolean = true,
    /** How long the logo of the navigation buttons is held to open the recent apps, 300 to 1500 ms. */
    val navHoldMs: Int = NAV_HOLD_DEFAULT_MS,
    /** How far apart the three buttons of the navigation bar are, as a share of the distance they have by default, 50 to 110 percent. */
    val navSpacing: Int = NAV_SPACING_DEFAULT,
    /** The places (see [ContactSource]) whose contacts the address book of the dialer shows, as a mask. */
    val dialerSources: Int = ContactSource.ALL,
    /** The choices made for each app below (what it may show in the Action Center, on the lock screen and as a banner) are applied. */
    val notifControl: Boolean = true,
    /** Apps (package names) whose notifications are left out of the Action Center / of the lock screen / of the banner. */
    val notifHideCenter: Set<String> = emptySet(),
    val notifHideLock: Set<String> = emptySet(),
    val notifNoBanner: Set<String> = emptySet(),

    // --- live tiles
    val weatherCity: String = "",
    val weatherLatitude: Double = Double.NaN,
    val weatherLongitude: Double = Double.NaN,
    val weatherFahrenheit: Boolean = false,
    /** What the forecast shows besides the temperature (codes of [WeatherBlock]); the air and the pollen ask for one more answer. */
    val weatherBlocks: Set<String> = WeatherBlock.DEFAULT,
    /** The steps to take in a day (0: no goal). */
    val stepGoal: Int = Steps.GOAL,

    // --- Start behaviour
    /** Start goes back to the top after the phone was in another app for this many minutes (0: never). */
    val startTopAfterMin: Int = 0,
    /** Tiles cannot be moved, resized, removed or added. */
    val lockStart: Boolean = false,
    /** Start begins this percent of the screen lower, so the tiles are under the thumb (0: as it is). */
    val startLowerPercent: Int = 0,
    val iconShape: IconShape = IconShape.Style,
    /** An app tile takes the colour of its icon instead of the accent. */
    val iconTileColors: Boolean = false,
    /** The icon of an app fills its tile, as the pictures of the tiles did on Windows Phone, instead of sitting small in the middle. */
    val largeTileIcons: Boolean = false,
    /** Icons of third-party apps turn to translucent glass and their tiles see-through. */
    val glassIcons: Boolean = false,
    /** Index into the accent colours used while the dark theme is on (-1: the same as by day). */
    val accentNightIndex: Int = -1,

    // --- Action Center
    /** The volumes kept under a name, and whether the Action Center shows them as buttons. */
    val volumeProfiles: List<VolumeProfile> = emptyList(),
    val volumeProfilesShow: Boolean = true,
    /** The flashlight switches itself off after this many minutes (0: never). */
    val torchAutoOffMin: Int = 0,

    // --- search, tips, undo
    /** The search box works the switches and sound modes it is asked for by name. */
    val searchCommands: Boolean = true,
    /** The Today card tells a different tip every day. */
    val tipOfDay: Boolean = true,
    /** How many changes to Start can be undone, one after the other. */
    val undoSteps: Int = 1,
    /** Apps may show their own content on their tile through the launcher's content provider. */
    val thirdPartyTiles: Boolean = true,
    /** How the faces of a live tile follow one another. */
    val tileTransition: TileTransition = TileTransition.Flip,
    /** One field for both choices: the class is near the limit of arguments of the JVM. */
    val folderStyle: FolderStyle = FolderStyle(),
    /** Where the News tile reads from: the top stories of Google News, one of its sections, or a feed of your own (see [NewsSources]). */
    val newsSource: String = NewsSources.GOOGLE_TOP,
    /** The address of the feed, for [NewsSources.CUSTOM]. */
    val newsUrl: String = "",
    /** The currency the Finance tile gives its values in, or empty for the one of the region of the phone. */
    val financeBase: String = "",
    /** What the Finance tile follows: "fx:USD", "crypto:bitcoin", at most [FinanceItems.MAX]. */
    val financeItems: List<String> = FinanceItems.DEFAULT,

    // --- apps
    /** Apps hidden from the app list, as [com.metrowin.launcher.model.AppItem.id]s. */
    val hiddenApps: Set<String> = emptySet(),
    val searchContacts: Boolean = true,
    val searchSettings: Boolean = true,
    /** The settings of the launcher itself (found by name, opened where they are). */
    val searchLauncherSettings: Boolean = true,
    /** What is written on the tiles of Start: notes, lists, countdowns, the names of sites. */
    val searchTiles: Boolean = true,
    val searchWeb: Boolean = true,
    /** The web search the search box offers. */
    val searchEngine: SearchEngine = SearchEngine.DuckDuckGo,
    /** Sums, conversions, phone numbers, links, timers and alarms answered in the search box. */
    val searchAnswers: Boolean = true,
    /** Currency conversions in the search box, with rates from the Internet: off until the user allows it. */
    val searchCurrency: Boolean = false,
    /** The notes and the things to do of the launcher that match the search. */
    val searchMiniApps: Boolean = true,
    /** The events of the calendar whose title matches the search. */
    val searchCalendar: Boolean = false,
    /** The kinds of file the search looks for by name (see [FileType.code]); none means the search does not look for files. */
    val searchFileTypes: Set<String> = emptySet(),
    /** The app list with smaller squares and tighter rows. */
    val compactList: Boolean = false,
    /** The last searches are kept on the phone and offered when the search box is touched. */
    val rememberSearches: Boolean = true,
    /** Package of the icon pack in use, or empty for the apps' own icons. */
    val iconPack: String = "",
    /** The icon chosen for single apps, by [com.metrowin.launcher.model.AppItem.id]: `pack` or `pack|drawable` (see [IconPick]); a missing app has the icon of [iconPack]. */
    val iconPicks: Map<String, String> = emptyMap(),
    /** The apps opened most often, in a group at the top of the list. */
    val showFrequentApps: Boolean = true,
    /** The apps installed in the last week, in a group at the top of the list. */
    val showNewApps: Boolean = true,
    /** The apps opened last, in a group at the top of the list (off until it is turned on). */
    val showRecentApps: Boolean = false,
    /** The button that shows the hidden apps in the app list asks for the screen lock (or the fingerprint) first. */
    val hiddenAppsLock: Boolean = false,
    /** Chips under the search box that filter the list by what the apps say they are. */
    val showCategories: Boolean = true,
    /** Names the user gave to apps, by [com.metrowin.launcher.model.AppItem.id]. */
    val appLabels: Map<String, String> = emptyMap(),
    /** Apps that ask for the screen lock before they open, as app ids. */
    val lockedApps: Set<String> = emptySet(),
    /** The lists under the search box of the app list: the ones from the start (one for each category, which can be deleted) and the user's own. */
    val appLists: List<AppList> = AppLists.DEFAULTS,

    // --- profiles
    val showWorkApps: Boolean = true,
    val showPrivateApps: Boolean = true,

    // --- lock screen
    /** Counts the photos picked for the lock screen; 0 when there is none. */
    val lockPhotoRevision: Int = 0,
    val lockShowAlarm: Boolean = true,
    val lockShowNotifications: Boolean = true,
    /** The apps with news on the lock screen in one smaller row (with a "+N" when there are too many), instead of the larger icons that wrap. */
    val lockIconsOneRow: Boolean = false,
    val lockShowBattery: Boolean = true,
    val lockShowWeather: Boolean = true,
    /** The next event's title on the lock screen: off until asked for, since anyone who sees the screen reads it. */
    val lockShowEvent: Boolean = false,
    /** Up to five apps with the number of their notifications, under the time. */
    val lockQuickStatus: Boolean = true,
    /** The apps (package names) of the quick status, in order; empty for the apps with the most notifications. */
    val lockQuickApps: List<String> = emptyList(),
    /** The app whose last notification the lock screen writes out (who and what), or empty for none: chosen, since anyone who sees the screen reads it. */
    val lockDetailApp: String = "",
    /** The song that plays, its cover and the buttons to skip and pause, on the lock screen. */
    val lockShowMusic: Boolean = true,
    /** The fingerprint sensor is under the screen: the lock screen leaves a spot for the finger at [lockSensorY]. Off for a sensor on the side or the back. */
    val lockSensorUnderScreen: Boolean = true,
    /** Where the sensor is, as a share of the screen's height from the top. */
    val lockSensorY: Float = 0.765f,
    /** Experimental: the lock screen draws its own fingerprint over the one of Android instead of leaving a hole. Some phones then stop reading the finger. */
    val lockSensorOwnIcon: Boolean = false,

    // --- voice
    val voiceOffline: Boolean = true,
    /** What was understood is shown for a moment, with a way to edit it, before it is carried out. */
    val voicePreview: Boolean = true,
    /** A microphone next to the search box of the app list. */
    val voiceButton: Boolean = true,
    /** "Call Anna" places the call at once (needs the phone permission) instead of opening the dialer with the number. */
    val voiceCallDirect: Boolean = false,
    /** What the search box does with a sentence: reminders, events, notes, "near me", scanning. */
    val searchAssistant: Boolean = true,
    /** Digits typed in the search box find contacts by the letters on the keys (T9) and by the number. */
    val searchSmartDial: Boolean = true,
    /** A card above the search box: the day, the next event, the weather, the reminders. */
    val searchToday: Boolean = true,
    /** The parts of the Today card that can be hidden one by one (also with a long press on them): the weather, the places near me, the date, the next alarm. */
    val todayWeather: Boolean = true,
    val todayNear: Boolean = true,
    val todayDate: Boolean = true,
    val todayAlarm: Boolean = true,
    /** The albums (ids of the folders of the phone) the Photos tile takes its pictures from; none chosen: every album. */
    val galleryAlbums: Set<String> = emptySet(),
    /** Where the Photos tile takes its pictures from (see [GallerySource]); [galleryAlbums] counts only for Albums. */
    val gallerySource: GallerySource = GallerySource.Recent,
    /** The photos picked for the tile (their content addresses, kept readable with a persistable permission). */
    val galleryPhotos: List<String> = emptyList(),
    /** The glide sound of the Action Center coming down and going up, while the Metro sounds are on. */
    val panelSounds: Boolean = true,
    /** Looks for a new release on GitHub every 12 hours (see AppUpdate). */
    val updateAuto: Boolean = true,
    /** How strong the flashlight shines when it is switched on, 0.05 to 1 (only where the phone has several strengths); chosen with a long press on its button. */
    val torchStrength: Float = 1f,
    /** The VPN app the VPN button opens (its package); empty: the only VPN app of the phone, or a choice when there are several. */
    val vpnApp: String = "",
    /** Switches Wi-Fi and Bluetooth through Shizuku when it runs and has been allowed; off, or without Shizuku, the buttons open the panels of Android. */
    val useShizuku: Boolean = false,
    /** The microphone on Start that starts the voice assistant. */
    val assistantIcon: Boolean = true,

    // --- accessibility
    /** Fades instead of turnstiles, flips and springs. */
    val reduceMotion: Boolean = false,
    /** Stronger frames and no see-through tiles. */
    val highContrast: Boolean = false,

    // --- backup and sync
    /** The folder (a document tree [android.net.Uri]) where backups and the sync file go. */
    val backupFolder: String = "",
    /** Days between automatic backups, 0 for never. */
    val backupEveryDays: Int = 0,
    val lastBackupAt: Long = 0L,
    val syncEnabled: Boolean = false,
    val syncPassphrase: String = "",
    /** Tells this phone apart from the others that sync the same folder. */
    val deviceId: String = "",
    /** The fingerprint of this phone's layout, and the stamp of the folder's file, at the last sync. */
    val syncLastHash: String = "",
    val syncLastStamp: Long = 0L,
    val syncLastAt: Long = 0L,

    // --- kid's corner
    /** The apps of the Kid's Corner, as [com.metrowin.launcher.model.AppItem.id]s. */
    val kidsApps: Set<String> = emptySet(),
    /** The Kid's Corner is on: Start shows only [kidsApps], until a grown-up leaves it. */
    val kidsMode: Boolean = false,
) {
    val hasStartBackground: Boolean get() = backgroundRevision > 0
    val hasLockPhoto: Boolean get() = lockPhotoRevision > 0

    companion object {
        const val DEFAULT_ACCENT = 4
        const val DEFAULT_COLUMNS = 4
        const val MAX_START_PAGES = 3
        const val NAV_HOLD_MIN_MS = 300
        const val NAV_HOLD_MAX_MS = 1500
        const val NAV_HOLD_DEFAULT_MS = 500
        const val NAV_SPACING_MIN = 50
        const val NAV_SPACING_MAX = 110
        const val NAV_SPACING_DEFAULT = 100
        const val NAV_SPACING_STEP = 10

        /** The most apps the quick status of the lock screen holds. */
        const val MAX_QUICK_APPS = 5

        /** The sizes of text to choose from, in percent. */
        val TEXT_SCALES = listOf(85, 90, 100, 110, 120, 130)
    }
}

class SettingsStore(context: Context) {
    private val prefs = Prefs.main(context)
    private val owner: Context = context.applicationContext ?: context

    /**
     * Prefs hand back the same String until the settings are saved again (and after a restore, which writes a new one), so the decoded
     * settings are kept against that string: 31 callers do not decode the JSON each. [LauncherSettings] is immutable.
     */
    fun load(): LauncherSettings {
        if (SafeStart.on) return LauncherSettings()
        freeTabletRotationOnce()
        val json = (if (prefs.getBoolean(KEY_BANK_ON, false)) prefs.getString(KEY_JSON, null) else bankSafeForAll()) ?: return legacy()
        decoded?.let { if (it.first === json) return it.second }
        val settings = SettingsCodec.decode(json) ?: return legacy()
        decoded = json to settings
        return settings
    }

    private fun isTablet() = TabletOptions.active(owner)

    /**
     * A tablet held in landscape showed the launcher as a portrait window, scaled (the lock to portrait is the default): from 26.11.6S a tablet starts
     * with the rotation free, and one that still has the old default gets it freed, once. The user can lock it again in the settings, and it stays.
     */
    private fun freeTabletRotationOnce() {
        if (prefs.getBoolean(KEY_TABLET_ROTATION, false)) return
        if (!isTablet()) return prefs.edit { putBoolean(KEY_TABLET_ROTATION, true) }
        val json = prefs.getString(KEY_JSON, null) ?: return
        prefs.edit { putBoolean(KEY_TABLET_ROTATION, true) }
        val saved = SettingsCodec.decode(json) ?: return
        if (saved.orientation == OrientationMode.Portrait) save(saved.copy(orientation = OrientationMode.Auto))
    }

    /**
     * The protection for banking apps is on for everybody from 26.11.4S: settings saved with it off get it on, once (the user can switch it off again, and then it stays off).
     * A first start has nothing saved and nothing to change. Returns the saved settings, as text.
     */
    private fun bankSafeForAll(): String? {
        val json = prefs.getString(KEY_JSON, null)
        val settings = json?.let { SettingsCodec.decode(it) }
        if (settings != null && !settings.bankSafe) save(settings.copy(bankSafe = true))
        // Marked only once saved: a load on another thread must not see the mark with the old settings still there.
        prefs.edit { putBoolean(KEY_BANK_ON, true) }
        return prefs.getString(KEY_JSON, null)
    }

    fun save(settings: LauncherSettings) { if (!SafeStart.on) prefs.edit { putString(KEY_JSON, SettingsCodec.encode(settings)) } }

    /** Only the switch of the tiles that apps publish: other apps call the provider that asks, and the whole settings are not decoded for each call. */
    fun thirdPartyTilesOn(): Boolean = switchOn("thirdPartyTiles", LauncherSettings().thirdPartyTiles)

    /** One switch of the settings without decoding all the others: what the notification service asks, at each notification and each time the launcher leaves the screen. */
    fun overlayBannerOn(): Boolean = switchOn("overlayBanner", false)

    fun edgeActionCenterOn(): Boolean = switchOn("edgeActionCenter", false)

    fun actionCenterOn(): Boolean = switchOn("actionCenterEnabled", true)

    fun metroNavBarOn(): Boolean = switchOn("metroNavBar", false)

    fun useShizukuOn(): Boolean = switchOn("useShizuku", false)

    fun hideBarsInGamesOn(): Boolean = switchOn("hideBarsInGames", true)

    fun metroStatusBarOverAppsOn(): Boolean = switchOn("metroStatusBarOverApps", false)

    fun chargeAnimationOn(): Boolean = switchOn("chargeAnimation", true)

    fun antiBurnInOn(): Boolean = switchOn("antiBurnIn", true)

    fun lockOverlayOn(): Boolean = switchOn("lockOverlay", true)

    /** How long the logo of the navigation bar is held to open the recent apps, in milliseconds. */
    fun navHoldMs(): Int = prefs.getString(KEY_JSON, null)?.let { runCatching { parsed(it).optInt("navHoldMs", LauncherSettings.NAV_HOLD_DEFAULT_MS) }.getOrNull() }
        ?.coerceIn(LauncherSettings.NAV_HOLD_MIN_MS, LauncherSettings.NAV_HOLD_MAX_MS) ?: LauncherSettings.NAV_HOLD_DEFAULT_MS

    /** How far apart the buttons of the navigation bar are, in percent of the default (see [LauncherSettings.navSpacing]). */
    fun navSpacing(): Int = prefs.getString(KEY_JSON, null)?.let { runCatching { parsed(it).optInt("navSpacing", LauncherSettings.NAV_SPACING_DEFAULT) }.getOrNull() }
        ?.coerceIn(LauncherSettings.NAV_SPACING_MIN, LauncherSettings.NAV_SPACING_MAX) ?: LauncherSettings.NAV_SPACING_DEFAULT

    /**
     * The colour of the navigation bar over Android's. Kept in a preference of its own, not in [LauncherSettings]: that class has as many
     * constructor parameters as the dex format lets one call pass (255 words), and one more makes the app fail to load (VerifyError).
     */
    fun navBarStyle(): NavBarStyle = NavBarStyle.fromCode(prefs.getString(KEY_NAV_STYLE, null))

    fun setNavBarStyle(style: NavBarStyle) = prefs.edit().putString(KEY_NAV_STYLE, style.code).apply()

    /** The navigation bar takes the colour of the page in the screens of the launcher itself (Start, the mini apps). On unless the user turns it off. */
    fun navBarTintOn(): Boolean = prefs.getBoolean(KEY_NAV_TINT, true)

    fun setNavBarTint(on: Boolean) = prefs.edit().putBoolean(KEY_NAV_TINT, on).apply()

    /**
     * Which button sits in each place of the navigation bar, from the left (see [NavButtons.valid]). Kept in a preference of its own, like the
     * colour above (the dex limit of [LauncherSettings]).
     * shortcut: so it is not in the backup file and the "put the page back" button leaves it; upgrade when the settings are split in two classes.
     */
    fun navOrder(): String = NavButtons.orDefault(prefs.getString(KEY_NAV_ORDER, null))

    fun setNavOrder(order: String) = prefs.edit().putString(KEY_NAV_ORDER, NavButtons.orDefault(order)).apply()

    fun hideSystemOn(): Boolean = switchOn("hideSystemNotifications", false)

    fun filterOn(): Boolean = switchOn("notifFilterOn", false)

    private fun switchOn(key: String, default: Boolean): Boolean {
        val json = prefs.getString(KEY_JSON, null) ?: return default
        return runCatching { parsed(json).optBoolean(key, default) }.getOrDefault(default)
    }

    /** Prefs hand back the same String until the settings are saved again, so a notification burst parses the JSON once, not once per switch. */
    private fun parsed(json: String): org.json.JSONObject {
        last?.let { if (it.first === json) return it.second }
        return org.json.JSONObject(json).also { last = json to it }
    }

    /** The settings of the first versions, one key each. */
    private fun legacy() = LauncherSettings(
        orientation = if (isTablet()) OrientationMode.Auto else OrientationMode.Portrait,
        themeMode = if (prefs.getBoolean("dark_theme", true)) ThemeMode.Dark else ThemeMode.Light,
        accentIndex = prefs.getInt("accent", LauncherSettings.DEFAULT_ACCENT),
        moreTiles = prefs.getBoolean("more_tiles", false),
        backgroundRevision = prefs.getInt("background_revision", 0),
        quickActions = prefs.getString("quick_actions", null)?.split(',')
            ?.let { ids -> QuickAction.slots(ids).map { it.id } }
            ?: QuickAction.defaults.map { it.id },
        kidsApps = prefs.getStringSet("kids_apps", null)?.toSet().orEmpty(),
        kidsMode = prefs.getBoolean("kids_mode", false),
    )

    companion object {
        private const val KEY_JSON = "settings_json"
        private const val KEY_BANK_ON = "bank_safe_for_all"
        private const val KEY_TABLET_ROTATION = "tablet_rotation_freed"
        private const val KEY_NAV_STYLE = "nav_bar_style"
        private const val KEY_NAV_TINT = "nav_bar_tint"
        private const val KEY_NAV_ORDER = "nav_order"

        @Volatile
        private var last: Pair<String, org.json.JSONObject>? = null

        /** One immutable pair, swapped as a whole, so readers on any thread see a string with its own settings. */
        @Volatile
        private var decoded: Pair<String, LauncherSettings>? = null

        @Volatile
        private var shared: SettingsStore? = null

        /** The store of the app: it keeps nothing but the file, so services and screens share one instead of making one at every event. */
        fun of(context: Context): SettingsStore {
            val app = context.applicationContext ?: context
            return shared?.takeIf { it.owner === app } ?: SettingsStore(app).also { shared = it }
        }
    }
}
