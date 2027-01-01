package com.metrowin.launcher

import androidx.core.content.pm.PackageInfoCompat

import com.metrowin.launcher.ui.actioncenter.MetroToast
import com.metrowin.launcher.data.TileGrid
import com.metrowin.launcher.data.MetroCatalog
import com.metrowin.launcher.data.MetroGram
import com.metrowin.launcher.data.Prefs
import com.metrowin.launcher.data.VolumeProfiles
import com.metrowin.launcher.data.AboutInfo
import com.metrowin.launcher.data.GallerySource
import com.metrowin.launcher.gestures.LockAccessibilityService
import com.metrowin.launcher.data.BugReport
import com.metrowin.launcher.data.CrashLog
import com.metrowin.launcher.data.DataChanges
import com.metrowin.launcher.data.MiniTiles
import com.metrowin.launcher.data.AppStats
import com.metrowin.launcher.data.DataStats
import com.metrowin.launcher.data.MemoryStats
import com.metrowin.launcher.data.UsageAccess
import com.metrowin.launcher.data.VpnApp
import com.metrowin.launcher.data.VpnApps
import com.metrowin.launcher.data.ParkedCarStore
import com.metrowin.launcher.data.ParkedCar
import com.metrowin.launcher.data.RestorePart
import com.metrowin.launcher.notifications.Mute
import com.metrowin.launcher.data.MiniAppMigration
import com.metrowin.launcher.data.ProfileState
import com.metrowin.launcher.data.QuickProfile
import com.metrowin.launcher.data.SavedLayout
import com.metrowin.launcher.data.FileMatch
import com.metrowin.launcher.data.SavedApp
import com.metrowin.launcher.data.AppListBackup
import com.metrowin.launcher.data.SavedCity
import com.metrowin.launcher.model.TileData
import com.metrowin.launcher.data.WhereAmI
import com.metrowin.launcher.data.WalletStore
import com.metrowin.launcher.data.WalletCard
import com.metrowin.launcher.data.TileExtras
import com.metrowin.launcher.data.Steps
import com.metrowin.launcher.data.SiteHeadlines
import com.metrowin.launcher.data.Recordings
import com.metrowin.launcher.data.PlaceFinder
import com.metrowin.launcher.data.Code128
import com.metrowin.launcher.data.DeferWhileAway
import com.metrowin.launcher.data.Throttle
import com.metrowin.launcher.data.PowerPolicy
import com.metrowin.launcher.data.PerfJournal
import com.metrowin.launcher.data.LiveSources
import com.metrowin.launcher.data.LivePermissions
import android.app.WallpaperManager
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.location.LocationManager
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationManagerCompat
import android.graphics.Bitmap
import androidx.core.graphics.scale
import android.graphics.Rect
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.metrowin.launcher.data.AppFilter
import com.metrowin.launcher.data.AppLabels
import com.metrowin.launcher.data.AppShortcut
import com.metrowin.launcher.data.City
import com.metrowin.launcher.data.AppShortcuts
import com.metrowin.launcher.data.AppUsage
import com.metrowin.launcher.gestures.RecentsTileService
import com.metrowin.launcher.data.AppRepository
import com.metrowin.launcher.data.BatteryInfo
import com.metrowin.launcher.data.InfoBrief
import com.metrowin.launcher.data.InfoContext
import com.metrowin.launcher.data.InfoNeeds
import com.metrowin.launcher.model.InfoPart
import com.metrowin.launcher.gestures.ChargeAnnounce
import com.metrowin.launcher.data.AppSection
import com.metrowin.launcher.data.AppSections
import com.metrowin.launcher.data.DefaultStart
import com.metrowin.launcher.data.DominantColor
import com.metrowin.launcher.data.StartEntries
import com.metrowin.launcher.data.StartCache
import com.metrowin.launcher.data.StartLive
import com.metrowin.launcher.data.StartPages
import com.metrowin.launcher.data.StartSnapshot
import com.metrowin.launcher.data.IconLoader
import com.metrowin.launcher.data.LiveTileData
import kotlinx.coroutines.flow.update
import com.metrowin.launcher.data.updatedWith
import com.metrowin.launcher.data.keeping
import com.metrowin.launcher.data.IconPack
import com.metrowin.launcher.data.IconPackInfo
import com.metrowin.launcher.data.IconPicks
import com.metrowin.launcher.data.IconPackRepository
import com.metrowin.launcher.data.PhoneCalls
import com.metrowin.launcher.data.AppLinks
import com.metrowin.launcher.data.VoiceActions
import com.metrowin.launcher.data.CalendarSearch
import com.metrowin.launcher.data.CurrencyRepository
import com.metrowin.launcher.data.Currencies
import com.metrowin.launcher.data.EventMatch
import com.metrowin.launcher.data.MiniSearch
import com.metrowin.launcher.data.NoteMatch
import com.metrowin.launcher.data.TodoMatch
import com.metrowin.launcher.notes.NoteStore
import com.metrowin.launcher.data.AppLanguages
import com.metrowin.launcher.data.HomePresses
import com.metrowin.launcher.data.LevelChange
import com.metrowin.launcher.data.QuickAnswer
import com.metrowin.launcher.data.QuickAnswerActions
import com.metrowin.launcher.data.RecentSearches
import com.metrowin.launcher.data.SearchOperators
import com.metrowin.launcher.data.SearchPicks
import com.metrowin.launcher.data.PlaceMatch
import com.metrowin.launcher.data.ThirdPartyTile
import com.metrowin.launcher.data.ThirdPartyTiles
import com.metrowin.launcher.data.TileFeed
import com.metrowin.launcher.data.readAtMost
import com.metrowin.launcher.data.ThemeCodec
import com.metrowin.launcher.data.ProfileInfo
import com.metrowin.launcher.data.ProfilesController
import com.metrowin.launcher.data.LaunchAnimation
import com.metrowin.launcher.data.LauncherSettings
import com.metrowin.launcher.data.BrightnessController
import com.metrowin.launcher.data.ConnectionAccess
import com.metrowin.launcher.data.ConnectionController
import com.metrowin.launcher.data.ConnectionPanel
import com.metrowin.launcher.data.QuickAction
import com.metrowin.launcher.data.RingerMode
import com.metrowin.launcher.data.SoundController
import com.metrowin.launcher.data.RecentApps
import com.metrowin.launcher.data.QuickActionsController
import com.metrowin.launcher.data.BackupExtras
import com.metrowin.launcher.data.BackupExtrasStore
import com.metrowin.launcher.data.LayoutBackup
import com.metrowin.launcher.data.LiveTileRepository
import com.metrowin.launcher.data.SettingsStore
import com.metrowin.launcher.data.ContactMatch
import com.metrowin.launcher.data.ContactReader
import com.metrowin.launcher.data.ContactPick
import com.metrowin.launcher.data.ShortcutDef
import com.metrowin.launcher.data.HubLinks
import com.metrowin.launcher.data.MiniLink
import com.metrowin.launcher.data.ShortcutKind
import com.metrowin.launcher.data.SiteInput
import com.metrowin.launcher.data.SystemSettingDef
import com.metrowin.launcher.data.WidgetProvider
import com.metrowin.launcher.data.TabletOptions
import com.metrowin.launcher.data.forDevice
import com.metrowin.launcher.data.WidgetService
import com.metrowin.launcher.data.ShortcutStore
import com.metrowin.launcher.data.StartBackgroundStore
import com.metrowin.launcher.data.TileStore
import com.metrowin.launcher.data.WeatherData
import com.metrowin.launcher.data.WeatherRepository
import com.metrowin.launcher.data.AlbumInfo
import com.metrowin.launcher.data.Levels
import com.metrowin.launcher.data.UpdateCheckJob
import com.metrowin.launcher.data.UpdateState
import com.metrowin.launcher.data.TodayPart
import com.metrowin.launcher.data.NextAlarm
import com.metrowin.launcher.data.TodayExtras
import com.metrowin.launcher.data.ContactDirectory
import com.metrowin.launcher.data.Favourite
import com.metrowin.launcher.data.Finance
import com.metrowin.launcher.data.FinanceItems
import com.metrowin.launcher.data.FinanceRepository
import com.metrowin.launcher.data.GroupInfo
import com.metrowin.launcher.data.MediaCollections
import com.metrowin.launcher.data.NewsEdition
import com.metrowin.launcher.data.NewsRepository
import com.metrowin.launcher.data.NewsSources
import com.metrowin.launcher.data.PeopleReader
import com.metrowin.launcher.data.Places
import com.metrowin.launcher.data.RecentCall
import com.metrowin.launcher.data.Reminder
import com.metrowin.launcher.data.ReminderStore
import com.metrowin.launcher.data.Reminders
import com.metrowin.launcher.notifications.Alerts
import com.metrowin.launcher.notifications.BannerGate
import com.metrowin.launcher.data.VolumeHud
import com.metrowin.launcher.data.VolumeRow
import com.metrowin.launcher.notifications.NotifAction
import com.metrowin.launcher.notifications.NotificationControl
import com.metrowin.launcher.model.Launch
import com.metrowin.launcher.model.AppItem
import com.metrowin.launcher.model.LiveKind
import com.metrowin.launcher.model.StartEntry
import com.metrowin.launcher.model.TileSize
import com.metrowin.launcher.model.TileStyle
import com.metrowin.launcher.notifications.NotificationEntry
import com.metrowin.launcher.ui.theme.MetroAccents
import com.metrowin.launcher.notifications.NotificationHub
import com.metrowin.launcher.notifications.Snooze
import com.metrowin.launcher.notifications.NotificationService
import com.metrowin.launcher.notifications.LiveCard
import com.metrowin.launcher.notifications.LiveCardOptions
import com.metrowin.launcher.notifications.LiveCards
import com.metrowin.launcher.notifications.LiveReportLine
import com.metrowin.launcher.notifications.LiveTileInfo
import com.metrowin.launcher.notifications.NowPlaying
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.UUID

/** [count] only ever grows, so every press is a new value even when nothing else differs. */
data class HomePress(val count: Int = 0, val fromBackground: Boolean = false, val double: Boolean = false)

class LauncherViewModel(application: Application) : AndroidViewModel(application) {
    private val apps = AppRepository(application)
    private val store = TileStore(application)
    private val liveTiles = LiveTileRepository(application)
    private val settingsStore = SettingsStore.of(application)
    private val backgroundStore = StartBackgroundStore(application)
    private val lockStore = StartBackgroundStore(application, "lock_background.jpg")
    private val quickActions = QuickActionsController(application)
    private val connections = ConnectionController(application)
    private val shortcutStore = ShortcutStore(application)
    private val weatherRepository = WeatherRepository(application)
    private val currencyRepository = CurrencyRepository(application)
    private val newsRepository = NewsRepository(application)
    private val financeRepository = FinanceRepository(application)
    private val reminderStore = ReminderStore(application)
    private val directory = ContactDirectory(application)
    private val collections = MediaCollections(application)
    private val people = PeopleReader(application)
    private val profilesController = ProfilesController(application)
    private val iconPacks = IconPackRepository(application)
    /** The packs opened so far (an open pack is read once, the grid that picks an icon asks for its pictures one by one). */
    private val packCache = java.util.concurrent.ConcurrentHashMap<String, IconPack>()
    private val appShortcuts = AppShortcuts(application)
    private val sound = SoundController(application)
    private val brightnessControl = BrightnessController(application)

    /** The widgets placed on Start. */
    val widgets = WidgetService(application)

    val icons = IconLoader(application)

    private val _settings = MutableStateFlow(settingsStore.load())
    val settings: StateFlow<LauncherSettings> = _settings.asStateFlow()

    /** The icon packs installed on the phone. */
    private val _iconPacks = MutableStateFlow<List<IconPackInfo>>(emptyList())
    val installedIconPacks: StateFlow<List<IconPackInfo>> = _iconPacks.asStateFlow()

    /** The work profile and the private space, if the phone has them. */
    private val _profiles = MutableStateFlow<List<ProfileInfo>>(emptyList())
    val profiles: StateFlow<List<ProfileInfo>> = _profiles.asStateFlow()

    /** The apps of the phone. [items] adds the shortcuts to them. */
    private var appItems: List<AppItem> = emptyList()

    private val _shortcuts = MutableStateFlow(shortcutStore.load())
    val shortcuts: StateFlow<List<ShortcutDef>> = _shortcuts.asStateFlow()

    private val _items = MutableStateFlow<List<AppItem>>(emptyList())
    val items: StateFlow<List<AppItem>> = _items.asStateFlow()

    /** What the app list, its search and its jump list show: [items] without the hidden apps and the Start-only shortcuts. */
    val listItems: StateFlow<List<AppItem>> =
        combine(_items, _settings) { items, settings -> AppFilter.visible(items, settings) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** The app list, grouped by first letter. */
    val sections: StateFlow<List<AppSection>> =
        listItems.map(AppSections::group).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** What is pinned to Start, one list of tiles and folders (in order) for each Start screen. */
    private val _pages = MutableStateFlow<List<List<StartEntry>>>(listOf(emptyList()))
    val pages: StateFlow<List<List<StartEntry>>> = _pages.asStateFlow()

    /** The apps opened last, most recent first. */
    private val _recents = MutableStateFlow(store.recentApps)
    val recents: StateFlow<List<String>> = _recents.asStateFlow()

    /** How many times each app was opened from the launcher, for the "most used" group of the app list. */
    private val _usage = MutableStateFlow(store.appUsage)
    val usage: StateFlow<Map<String, Int>> = _usage.asStateFlow()

    /** What the sliders and the sound buttons of the Action Center show: read when the panel opens, then kept as they are moved. */
    data class PanelControls(
        val volume: Float? = null,
        val ringer: RingerMode? = null,
        val brightness: Float? = null,
        /** The "modify system settings" access that the brightness needs has been given. */
        val canSetBrightness: Boolean = false,
        /** How strong the flashlight shines, 0 to 1: only while it is on and the phone can change it. */
        val torch: Float? = null,
        /** The volume of the ringtone and of the alarms, 0 to 1. */
        val ringVolume: Float? = null,
        val alarmVolume: Float? = null,
    )

    private val _controls = MutableStateFlow(PanelControls())
    val controls: StateFlow<PanelControls> = _controls.asStateFlow()

    fun refreshControls() {
        _controls.value = PanelControls(
            sound.volume(), sound.ringer(), brightnessControl.brightness(), brightnessControl.canWrite(), quickActions.torchStrength(),
            sound.ringVolume(), sound.alarmVolume(),
        )
    }

    /** Sets the three volumes to those of the preset at [index] of the settings, and the sliders with them. */
    fun applyVolumeProfile(index: Int) {
        val profile = _settings.value.volumeProfiles.getOrNull(index) ?: return
        VolumeProfiles.apply(sound, profile)
        _controls.value = _controls.value.copy(volume = profile.media / 100f, ringVolume = profile.ring / 100f, alarmVolume = profile.alarm / 100f)
    }

    /** Keeps the volumes the phone has now under [name]; false when the name is blank. */
    fun saveVolumeProfile(name: String): Boolean {
        val profile = VolumeProfiles.capture(name, sound.ringVolume(), sound.volume(), sound.alarmVolume()) ?: return false
        updateSettings { it.copy(volumeProfiles = VolumeProfiles.add(it.volumeProfiles, profile)) }
        return true
    }

    fun setRingVolume(fraction: Float) {
        sound.setRingVolume(fraction)
        _controls.value = _controls.value.copy(ringVolume = fraction)
    }

    fun setAlarmVolume(fraction: Float) {
        sound.setAlarmVolume(fraction)
        _controls.value = _controls.value.copy(alarmVolume = fraction)
    }

    fun setVolume(fraction: Float) {
        sound.setVolume(fraction)
        _controls.value = _controls.value.copy(volume = fraction)
    }

    fun setBrightness(fraction: Float) {
        if (brightnessControl.set(fraction)) _controls.value = _controls.value.copy(brightness = fraction)
    }

    /** Changes the sound mode; silent needs the "do not disturb" access, and without it the screen that gives it opens. */
    fun setRinger(mode: RingerMode) {
        if (!sound.setRinger(mode)) startSettings(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
        _controls.value = _controls.value.copy(ringer = sound.ringer())
    }

    /** A spoken change of the media volume. */
    fun changeVolume(change: LevelChange) {
        val now = sound.volume() ?: return
        setVolume(change.apply(now))
    }

    /** A spoken change of the brightness. False without the "modify system settings" access, and the screen that gives it opens. */
    fun changeBrightness(change: LevelChange): Boolean {
        if (!brightnessControl.canWrite()) {
            openBrightnessAccess()
            return false
        }
        val now = brightnessControl.brightness() ?: return false
        setBrightness(change.apply(now))
        return true
    }

    /** Sets the sound mode; false when silent needs the "do not disturb" access that is not given (the screen that gives it opens). */
    fun trySetRinger(mode: RingerMode): Boolean {
        val done = sound.setRinger(mode)
        if (!done) startSettings(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
        _controls.value = _controls.value.copy(ringer = sound.ringer())
        return done
    }

    /** Directions to [destination] in the first maps app that takes them. */
    fun navigate(destination: String) {
        val app = getApplication<Application>()
        val opened = VoiceActions.navigationUris(destination).any { uri ->
            runCatching { app.startActivity(Intent(Intent.ACTION_VIEW, uri.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        }
        if (!opened) tell(R.string.launch_failed)
    }

    /** The messages app with a message to [number] written in. */
    fun composeMessage(number: String, text: String) = startIntent(VoiceActions.smsIntent(number, text))

    /** The clock app (its alarms) for a touch on the time of Start. */
    fun openClock() = startIntent(Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS))

    /** The calendar app for a touch on the date of Start. */
    fun openCalendar() = startIntent(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALENDAR))

    private fun startIntent(intent: Intent) {
        val opened = runCatching { getApplication<Application>().startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        if (!opened) tell(R.string.launch_failed)
    }

    /** The screen of Android where the user lets the launcher change the brightness. */
    fun openBrightnessAccess() {
        val opened = runCatching {
            getApplication<Application>().startActivity(
                Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.fromParts("package", getApplication<Application>().packageName, null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.isSuccess
        if (!opened) tell(R.string.launch_failed)
    }

    /** What was searched for last, most recent first (see [RecentSearches]); empty while remembering is off. */
    private val _searches = MutableStateFlow(store.recentSearches)
    val recentSearches: StateFlow<List<String>> = _searches.asStateFlow()

    fun rememberSearch(query: String) {
        if (!_settings.value.rememberSearches) return
        val updated = RecentSearches.record(_searches.value, query)
        if (updated == _searches.value) return
        _searches.value = updated
        store.recentSearches = updated
    }

    private val _picks = MutableStateFlow(store.searchPicks)
    val searchPicks: StateFlow<List<SearchPicks.Pick>> = _picks.asStateFlow()

    fun rememberPick(query: String, id: String) {
        val settings = _settings.value
        // A contact, a setting or a file found by the search is not an app of the list.
        if (!settings.rememberSearches || id.startsWith("search:")) return
        val typed = if (settings.searchOperators) SearchOperators.parse(query).text else query
        _picks.value = SearchPicks.record(_picks.value, typed, id)
        store.searchPicks = _picks.value
    }

    fun clearSearches() {
        _picks.value = emptyList()
        store.searchPicks = emptyList()
        _searches.value = emptyList()
        store.recentSearches = emptyList()
    }

    /** Does what touching [answer] does: opens the dialer, a page, a message, sets the timer, or copies the result. */
    fun perform(answer: QuickAnswer) {
        val app = getApplication<Application>()
        val copy = QuickAnswerActions.copyText(answer)
        if (copy != null) {
            app.getSystemService(android.content.ClipboardManager::class.java)
                .setPrimaryClip(android.content.ClipData.newPlainText(app.getString(R.string.answer_clip_label), copy))
            tell(R.string.answer_copied)
            return
        }
        when (answer) {
            // The reminders are the launcher's own; one without a time is finished in the form of its page (see the caller).
            is QuickAnswer.Reminder -> {
                val at = answer.at
                if (at != null && addReminder(answer.text, at)) tell(R.string.reminder_added)
                return
            }
            is QuickAnswer.Note -> {
                saveNoteText(answer.text)
                return
            }
            is QuickAnswer.Command -> {
                answer.ringer?.let(::setRinger) ?: answer.action?.let { activateQuickAction(it) }
                return
            }
            else -> Unit
        }
        var intent = QuickAnswerActions.intent(answer) ?: return
        // Google first where it is installed; any other app that does the same takes over where it is not.
        when (answer) {
            is QuickAnswer.CalendarEvent -> intent = preferring(intent, QuickAnswerActions.GOOGLE_CALENDAR)
            is QuickAnswer.NearMe -> intent = preferring(intent, QuickAnswerActions.GOOGLE_MAPS)
            else -> Unit
        }
        var opened = runCatching { app.startActivity(intent) }.isSuccess
        // No Google Lens: the camera at least.
        if (!opened && answer is QuickAnswer.Scan) opened = runCatching { app.startActivity(QuickAnswerActions.cameraIntent()) }.isSuccess
        when {
            !opened && (answer is QuickAnswer.Timer || answer is QuickAnswer.Alarm) -> tell(R.string.answer_no_clock)
            !opened -> tell(R.string.launch_failed)
            answer is QuickAnswer.Timer || answer is QuickAnswer.Alarm -> tell(R.string.answer_clock_set)
        }
    }

    /** [intent] aimed at [packageName] when that app is installed and takes it, otherwise as it was. */
    private fun preferring(intent: Intent, packageName: String): Intent {
        val aimed = Intent(intent).setPackage(packageName)
        return if (getApplication<Application>().packageManager.resolveActivity(aimed, 0) != null) aimed else intent
    }

    /** A note: to Google Keep when it is installed, else a note tile on the first Start screen. */
    private fun saveNoteText(text: String) {
        val app = getApplication<Application>()
        val keep = QuickAnswerActions.noteIntent(text).setPackage(QuickAnswerActions.GOOGLE_KEEP)
        if (runCatching { app.startActivity(keep) }.isSuccess) return
        val id = addNote(0)
        saveNote(id, text)
        tell(R.string.note_saved_tile)
    }

    // The photo of each Start screen that has one of its own; declared here because the setup below reads it.
    private val pageBackgroundStores = HashMap<Int, StartBackgroundStore>()
    private fun pageBackgroundStore(page: Int) = pageBackgroundStores.getOrPut(page) { StartBackgroundStore(getApplication(), "start_background_p$page.jpg") }
    private val _pageBackgrounds = MutableStateFlow<Map<Int, ImageBitmap>>(emptyMap())
    val pageBackgrounds: StateFlow<Map<Int, ImageBitmap>> = _pageBackgrounds.asStateFlow()

    private val _battery = MutableStateFlow(BatteryInfo.read(application))
    val battery: StateFlow<BatteryInfo?> = _battery.asStateFlow()
    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            _battery.value = BatteryInfo.from(intent, context)
        }
    }

    private var plugReceiver: BroadcastReceiver? = null

    private val powerManager = application.getSystemService(PowerManager::class.java)
    private val _androidBatterySaver = MutableStateFlow(powerManager?.isPowerSaveMode == true)
    private val powerSaveReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            _androidBatterySaver.value = powerManager?.isPowerSaveMode == true
        }
    }

    /** The Alarm tile shows the alarm the clock has now, not the one read at the last refresh. */
    private fun syncAlarm() {
        if (loadedLive?.contains(LiveKind.Alarm) == true) _live.update { it.copy(nextAlarm = NextAlarm.read(getApplication())) }
    }
    private val alarmReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = syncAlarm()
    }

    /** What the phone is doing that the info tiles go by (see [InfoContext]); read again when Do Not Disturb changes and at every return to Start. */
    private val _infoContext = MutableStateFlow(InfoContext())
    val infoContext: StateFlow<InfoContext> = _infoContext.asStateFlow()

    /** An event added or changed while Start is on screen: the tiles of the calendar read it (at most once in a while). */
    private var calendarWatch: kotlinx.coroutines.Job? = null

    private val dndReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = refreshInfoContext()
    }

    /** Only reads what some info tile on Start goes by: the Wi-Fi name needs the position permission, so it is asked for only when a plan names a Wi-Fi. */
    private fun refreshInfoContext() {
        val app = getApplication<Application>()
        val configs = _items.value.mapNotNull { (it.data as? TileData.Info)?.config }
        val manager = app.getSystemService(android.app.NotificationManager::class.java)
        val dnd = manager?.currentInterruptionFilter.let { it != null && it != android.app.NotificationManager.INTERRUPTION_FILTER_ALL && it != android.app.NotificationManager.INTERRUPTION_FILTER_UNKNOWN }
        val wifi = if (configs.any { c -> c.triggers.any { it.kind == com.metrowin.launcher.model.TriggerKind.Wifi } }) com.metrowin.launcher.data.InfoDevice.wifiName(app) else ""
        val bt = configs.any { c -> c.triggers.any { it.kind == com.metrowin.launcher.model.TriggerKind.Bluetooth } } && com.metrowin.launcher.data.InfoDevice.bluetoothAudio(app)
        val next = InfoContext(
            dnd = dnd, wifi = wifi, btAudio = bt, zone = java.util.TimeZone.getDefault().id,
            restricted = _settings.value.kidsMode, hideText = _settings.value.liveHideText,
        )
        if (next != _infoContext.value) _infoContext.value = next
    }

    /**
     * Whether the launcher is sparing the battery now (see [PowerPolicy]): the screens stop what moves by itself, the
     * 120 Hz request is dropped and the data is refreshed less often.
     */
    val powerSaving: StateFlow<Boolean> =
        combine(_settings.map { it.batterySaving }.distinctUntilChanged(), _androidBatterySaver, _battery) { mode, saver, battery ->
            PowerPolicy.saving(mode, saver, battery)
        }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val throttle = Throttle()

    private val weatherCtl = WeatherController(weatherRepository, viewModelScope, _settings, ::updateSettings, powerSaving, throttle)
    val weather: StateFlow<WeatherData?> = weatherCtl.weather
    private var loadedLive: Set<LiveKind>? = null
    private var loadedNeeds: InfoNeeds = InfoNeeds()
    private var loadedAlbums: Set<String> = emptySet()
    private var loadedGroups: Set<Long> = emptySet()
    private var feedsJob: Job? = null
    private var loadedGrants = -1
    private var listening = false

    /** Apps installed, updated or removed while the launcher was off screen: the list is read once when it comes back. */
    private val packageEvents = DeferWhileAway()

    /** Whether this screen is counted as one that shows the notifications (see [NotificationHub.startWatching]). */
    private var watchingNotifications = false

    private val _live = MutableStateFlow(LiveTileData(reminders = reminderStore.load()))
    val live: StateFlow<LiveTileData> = _live.asStateFlow()


    /** The photo behind the Start tiles, if the user picked one. */
    private val _lockPhoto = MutableStateFlow<ImageBitmap?>(null)

    /** The photo of the Metro lock screen, or null when it has none of its own. */
    val lockPhoto: StateFlow<ImageBitmap?> = _lockPhoto.asStateFlow()

    private val _background = MutableStateFlow<ImageBitmap?>(null)
    val background: StateFlow<ImageBitmap?> = _background.asStateFlow()

    /** The accent that suits the Start photo, as an index into the accent colours; null without a photo or colour. */
    private val _autoAccent = MutableStateFlow<Int?>(null)
    val autoAccentIndex: StateFlow<Int?> = _autoAccent.asStateFlow()

    /**
     * Notifications for the Action Center, without the apps the user keeps out of it (see [NotificationControl]). Empty until the
     * user turns on notification access.
     */
    val notifications: StateFlow<List<NotificationEntry>> =
        combine(NotificationHub.entries, _settings) { entries, settings -> NotificationControl.forActionCenter(entries, settings) }
            .distinctUntilChanged().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** The notifications that arrive while the launcher is on screen, one after the other, for the banner (see [NotificationControl.showsBanner]). */
    private val _banners = kotlinx.coroutines.flow.MutableSharedFlow<NotificationEntry>(extraBufferCapacity = 4, onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST)
    val banners: kotlinx.coroutines.flow.SharedFlow<NotificationEntry> = _banners

    private var seenNotifications: Map<String, String> = emptyMap()
    private var bannersFrom = 0L
    private var listeningSince = 0L

    /** What the user lets the live tiles of other apps show (see [LiveCards]). */
    private val liveOptions = _settings
        .map {
            LiveCardOptions(
                messages = it.liveMessages, pictures = it.livePictures, playing = it.liveNowPlaying, progress = it.liveProgress,
                hideText = it.liveHideText, offApps = it.liveOffApps, ownPackage = application.packageName,
            )
        }
        .distinctUntilChanged()

    /**
     * What the tiles of other apps show, read from their notifications: the faces and the number of unread messages of each
     * app (see [LiveCards]). Empty unless live content is on in the settings.
     */
    val liveInfo: StateFlow<Map<String, LiveTileInfo>> =
        combine(NotificationHub.apps, liveOptions, _settings.map { it.notificationPeek }.distinctUntilChanged()) { apps, options, on ->
            if (on) LiveCards.build(apps, options) else emptyMap()
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    /** What the notification service reads from each app now, for the page that shows it (see [LiveCards.report]). */
    val liveReport: StateFlow<List<LiveReportLine>> =
        combine(NotificationHub.apps, _settings.map { it.notificationPeek }.distinctUntilChanged()) { apps, on ->
            if (on) LiveCards.report(apps, application.packageName) else emptyList()
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** How many notifications each app has: the counters on the tiles. */
    val badges: StateFlow<Map<String, Int>> =
        combine(NotificationHub.tileEntries, TileFeed.tiles, _settings, liveInfo) { entries, published, settings, info ->
            val counts = NotificationHub.countsByPackage(entries) - application.packageName
            // Messages are counted one by one: a chat with five waiting is five, not one.
            val counted = counts.mapValues { (pkg, n) -> maxOf(n, info[pkg]?.unread ?: 0) } +
                info.filter { (pkg, i) -> pkg !in counts && i.unread > 0 }.mapValues { it.value.unread } +
                NotificationHub.ownTileCounts(entries, application.packageName)
            // The number an app published for its own tile wins over the count of its notifications.
            if (settings.thirdPartyTiles) counted + ThirdPartyTiles.counts(published) else counted
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    private val _notificationAccess = MutableStateFlow(hasNotificationAccess())
    val notificationAccess: StateFlow<Boolean> = _notificationAccess.asStateFlow()

    /** The music playing in any app, for the Music tile; null when nothing plays or the setting is off. */
    val nowPlaying: StateFlow<NowPlaying?> =
        combine(NotificationHub.apps, _settings) { apps, settings ->
            if (settings.notificationPeek && settings.liveNowPlaying) {
                LiveCards.nowPlaying(apps.filter { it.packageName !in settings.liveOffApps })
            } else {
                null
            }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** The mini apps whose tile is on Start with its switch on, and the faces they have now (see [MiniTiles]); the music of the Now playing tile comes with it. */
    private val miniIds = MutableStateFlow(emptySet<String>())
    private val miniRead = MutableStateFlow(emptyMap<String, List<LiveCard>>())
    private val miniFaces: StateFlow<Map<String, List<LiveCard>>> =
        combine(miniIds, miniRead, nowPlaying) { ids, read, playing ->
            val song = playing?.takeIf { "nowplaying" in ids }?.let { mapOf(MiniTiles.tileId("nowplaying") to listOf<LiveCard>(LiveCard.Playing(it.title, it.artist, it.art, it.playing))) }.orEmpty()
            read + song
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    /** The faces of the tiles that flip to show what is going on in their app. Empty unless the setting is on. */
    val peeks: StateFlow<Map<String, List<LiveCard>>> =
        combine(liveInfo, TileFeed.tiles, _settings, miniFaces) { info, published, settings, mini ->
            val fromNotifications = info.mapValues { listOfNotNull(it.value.inbox) + it.value.cards }.filterValues { it.isNotEmpty() }
            // What an app published for its own tile is what it wants the tile to say.
            val others = if (settings.thirdPartyTiles) {
                // An app lock on MetroGram hides its words from the tile too.
                val shown = if (settings.lockedApps.any { MetroGram.PACKAGE in it }) published - MetroGram.PACKAGE else published
                fromNotifications + ThirdPartyTiles.peeks(shown).mapValues { listOf(LiveCard.Digest(it.value.title, it.value.text)) }
            } else {
                fromNotifications
            }
            // The faces of the mini apps are keyed by the id of the stock app, which no package name can be.
            others + mini
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    /** The tiles apps have published, most recent first, for the settings. */
    val publishedTiles: StateFlow<List<ThirdPartyTile>> =
        TileFeed.tiles.map { it.values.sortedByDescending(ThirdPartyTile::updatedAt) }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun clearPublishedTile(packageName: String) = TileFeed.clear(getApplication(), packageName)

    val torchOn: StateFlow<Boolean> = quickActions.torchOn

    private val _tutorialDone = MutableStateFlow(store.tutorialDone)
    val tutorialDone: StateFlow<Boolean> = _tutorialDone.asStateFlow()

    /** The Home button pressed while the launcher is already running: how many times, and how the last one found us. */
    private val _homePresses = MutableStateFlow(HomePress())
    val homePresses: StateFlow<HomePress> = _homePresses.asStateFlow()

    /** The id of the mini app the user just left by Home, when Start has to ask whether to close it or keep it open (see `MiniLeave`). */
    val askMini = MutableStateFlow<String?>(null)

    /** Asked from outside the launcher (the Action Center over other apps) to open its settings: counts the requests, back to 0 once they are met. */
    private val _settingsRequests = MutableStateFlow(0)
    val settingsRequests: StateFlow<Int> = _settingsRequests.asStateFlow()

    fun requestSettings() {
        _settingsRequests.value += 1
    }

    fun settingsRequestMet() {
        _settingsRequests.value = 0
    }

    /** Asked by the search button of the navigation bar to open the search; same counting as [settingsRequests]. */
    private val _searchRequests = MutableStateFlow(0)
    val searchRequests: StateFlow<Int> = _searchRequests.asStateFlow()

    fun requestSearch() {
        _searchRequests.value += 1
    }

    fun searchRequestMet() {
        _searchRequests.value = 0
    }

    /** Asked by a button of the navigation bar to open the voice search; same counting as [searchRequests]. */
    private val _voiceRequests = MutableStateFlow(0)
    val voiceRequests: StateFlow<Int> = _voiceRequests.asStateFlow()

    fun requestVoice() {
        _voiceRequests.value += 1
    }

    fun voiceRequestMet() {
        _voiceRequests.value = 0
    }

    /** Asked by the Action Center button of the navigation bar with the launcher in front; same counting as [searchRequests]. */
    private val _actionCenterRequests = MutableStateFlow(0)
    val actionCenterRequests: StateFlow<Int> = _actionCenterRequests.asStateFlow()

    fun requestActionCenter() {
        _actionCenterRequests.value += 1
    }

    fun actionCenterRequestMet() {
        _actionCenterRequests.value = 0
    }

    /** The page of the settings that [requestSettings] was asked to open (a name of `SettingsSection`), or null for the first screen. */
    var settingsPageAsked: String? = null

    /** Asked by the VPN button (which may be in the Action Center over other apps) to choose the VPN app; same counting as [settingsRequests]. */
    private val _vpnChoiceRequests = MutableStateFlow(0)
    val vpnChoiceRequests: StateFlow<Int> = _vpnChoiceRequests.asStateFlow()

    fun requestVpnChoice() {
        _vpnChoiceRequests.value += 1
    }

    fun vpnChoiceMet() {
        _vpnChoiceRequests.value = 0
    }

    /** The VPN apps of the phone, for the choice. */
    fun vpnApps(): List<VpnApp> = VpnApps.installed(getApplication())

    private val updates = UpdateController(application, viewModelScope)
    val update: StateFlow<UpdateState> = updates.state

    private val backup = BackupController(
        application, viewModelScope, _settings, ::updateSettings, { withWallet -> currentBackup(withWallet) }, ::restoreBackup, ::restoreBackupParts, ::tell,
    )

    private var tilesReady = false

    /** The version code of the app, for [StartCache]. */
    private val versionCode: Long by lazy {
        runCatching { getApplication<Application>().let { PackageInfoCompat.getLongVersionCode(it.packageManager.getPackageInfo(it.packageName, 0)) } }.getOrDefault(0L)
    }

    /** The real list of apps was read in this run: only then the cache is written, never from what the cache itself gave. */
    private var appsLoaded = false
    private var loadedLocale: Locale? = null

    /** The packages that came, went or changed since the list was last read: only the icons of these are dropped, not all of them. */
    private val changedPackages = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private var reloadJob: Job? = null
    private val stopObservingPackages: () -> Unit

    init {
        TileFeed.load(application)
        applyIconPack(_settings.value.iconPack, _settings.value.iconPicks)
        icons.useGlass(_settings.value.glassIcons)
        NotificationHub.clearOnOpen = _settings.value.clearOnOpen
        NotificationHub.actionCenterOn = _settings.value.actionCenterEnabled
        UpdateCheckJob.schedule(application, _settings.value.updateAuto)
        kotlin.concurrent.thread(name = "mail-schedule") { com.metrowin.launcher.mail.MailSync.schedule(application); com.metrowin.launcher.datasense.DataLimitWatch.schedule(application); com.metrowin.launcher.data.ShizukuWatch.schedule(application) }
        updates.checkIfDue(_settings.value.updateAuto)
        restoreStart()
        reloadApps()
        viewModelScope.launch { com.metrowin.launcher.data.StartBackgroundRequest.uri.collect { picked -> if (picked != null) { com.metrowin.launcher.data.StartBackgroundRequest.uri.value = null; setStartBackground(picked) } } }
        keepStartCache()
        if (_settings.value.hasStartBackground) loadBackground()
        if (_settings.value.hasLockPhoto) loadLockPhoto()
        stopObservingPackages = apps.observe { scheduleReload(it) }
        // The notification service reads the notifications in detail only while the live tiles use them.
        viewModelScope.launch {
            _settings.map { it.notificationPeek to it.livePictures }.distinctUntilChanged()
                .collect { (on, pictures) -> NotificationHub.useForLiveTiles(on, pictures) }
        }
        // The photos of the Start screens are read when the setting is on, and let go when it is turned off.
        viewModelScope.launch {
            _settings.map { it.pageBackgrounds to it.startPages }.distinctUntilChanged().collect { (on, _) ->
                if (on) loadPageBackgrounds() else _pageBackgrounds.value = emptyMap()
            }
        }
        // Turning on "hide the notifications of Android" moves what is in the shade now to the Action Center.
        viewModelScope.launch {
            _settings.map { Triple(it.hideSystemNotifications, it.notifFilterOn, it.notifFilterWords) }.distinctUntilChanged().drop(1)
                .collect { (hide, filter, _) -> if ((hide || filter) && _settings.value.actionCenterEnabled) NotificationHub.sweep() }
        }
        // The strip of the Action Center over other apps comes and goes with its switch.
        viewModelScope.launch {
            _settings.map { it.edgeActionCenter && it.actionCenterEnabled }.distinctUntilChanged().collect { NotificationHub.edgeChanged() }
        }
        // The Windows Phone buttons over the navigation bar come and go with their switch.
        viewModelScope.launch {
            _settings.map { Triple(it.metroNavBar, it.navHoldMs, it.navSpacing) }.distinctUntilChanged().collect { LockAccessibilityService.syncNavBar() }
        }
        // The Windows Phone status bar over other apps comes and goes with its switch.
        viewModelScope.launch {
            _settings.map { listOf(it.metroStatusBarOverApps, it.statusBarHidden, it.metroStatusBar, it.chargeAnimation) }.distinctUntilChanged().collect { LockAccessibilityService.syncStatusBar() }
        }
        // The bars that slide away in games: a switch changed while a game is in front takes effect at once.
        viewModelScope.launch {
            _settings.map { Triple(it.hideBarsInGames, it.gameAdd, it.gameSkip) }.distinctUntilChanged().collect { LockAccessibilityService.gameSettingChanged() }
        }
        // A notification that arrives while the launcher is on screen gets a banner. What was up when the launcher came back, and
        // what the service reads again at that moment, does not: it is old news.
        viewModelScope.launch {
            NotificationHub.entries.collect { entries ->
                val s = _settings.value
                val wall = System.currentTimeMillis()
                if (listening && s.toastBanner && s.actionCenterEnabled &&
                    com.metrowin.launcher.notifications.NotifAlertOptions.watchMode(application) != com.metrowin.launcher.notifications.WatchMode.WATCH_ALWAYS
                ) {
                    // Right after the launcher came back the service reads everything again: only what was posted since then is news.
                    val settled = android.os.SystemClock.elapsedRealtime() >= bannersFrom
                    entries
                        .filter {
                            (settled || it.postTime >= listeningSince) && BannerGate.isNew(seenNotifications, it) && wall - it.postTime < BANNER_MAX_AGE_MS && it.packageName != application.packageName && !it.summary &&
                                NotificationControl.showsBanner(it.packageName, s, wall) && !NotificationControl.filtered(it, s)
                        }
                        .maxByOrNull { it.postTime }
                        ?.takeIf { BannerGate.announce(it, wall) }
                        ?.let {
                            _banners.tryEmit(it)
                            if (s.hideSystemNotifications) NotificationHub.hold(it)
                        }
                }
                seenNotifications = BannerGate.seen(entries)
            }
        }
        // A new name for an app changes the list: the order of the letters too.
        viewModelScope.launch {
            _settings.map { it.appLabels }.distinctUntilChanged().drop(1).collect { rebuildItems() }
        }
        // What Start shows from the phone is read again when a tile of that kind is pinned.
        viewModelScope.launch {
            combine(_pages, _items) { pages, items ->
                listOf(
                    LiveSources.wanted(pages, items), LiveSources.albumIds(pages, items), LiveSources.groupIds(pages, items),
                    LiveSources.feedsWanted(pages, items),
                    // The steps, place and site tiles read for themselves as soon as one is pinned.
                    StartPages.pinnedIds(pages).let { pinned -> items.filter { it.id in pinned && it.data != null }.map { it.id }.toSet() },
                )
            }.distinctUntilChanged().collect { if (listening) refreshLive() }
        }
        // The last message of each person with a tile on Start, from the notifications that wait.
        viewModelScope.launch {
            combine(notifications, _items) { waiting, items ->
                items.filter { it.data is TileData.Contact }.mapNotNull { person ->
                    waiting.firstOrNull { it.title.equals(person.label, ignoreCase = true) }?.let { person.id to (it.longText ?: it.text) }
                }.toMap()
            }.distinctUntilChanged().collect { messages -> setExtras { it.copy(messages = messages) } }
        }
        // A new source of news, other currencies: the tiles read again, now.
        viewModelScope.launch {
            _settings.map { listOf(it.newsSource, it.newsUrl, it.financeBase, it.financeItems) }.distinctUntilChanged().drop(1)
                .collect { if (listening) refreshFeeds() }
        }
        // The source of the News tile is chosen in the news app.
        viewModelScope.launch {
            com.metrowin.launcher.news.NewsTile.changes.drop(1).collect { if (listening) refreshFeeds() }
        }
    }

    override fun onCleared() {
        stopListening()
        stopObservingPackages()
        quickActions.close()
    }

    /**
     * The receivers wake the process, so they are on only while the launcher is on screen: with another app in front
     * or the screen off the launcher is asleep, and what changed meanwhile is read once when it comes back.
     */
    private fun startListening() {
        if (listening) return
        listening = true
        val app = getApplication<Application>()
        ContextCompat.registerReceiver(app, batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
        ContextCompat.registerReceiver(app, powerSaveReceiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
        ContextCompat.registerReceiver(app, alarmReceiver, IntentFilter(android.app.AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
        ContextCompat.registerReceiver(app, dndReceiver, IntentFilter(android.app.NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
        calendarWatch = viewModelScope.launch {
            DataChanges.flow(app, DataChanges.Source.Calendar).collect {
                if (loadedLive?.contains(LiveKind.Calendar) == true && throttle.due("calendar:observer", 20_000L)) {
                    throttle.reset("live:${LiveKind.Calendar.name}")
                    refreshLive()
                }
            }
        }
        plugReceiver = ChargeAnnounce.listen(app)
        syncAlarm()
        quickActions.start()
        // The service reads the notifications again when a screen comes on: a moment of quiet, so they are not all announced.
        bannersFrom = android.os.SystemClock.elapsedRealtime() + BANNER_SETTLE_MS
        listeningSince = System.currentTimeMillis()
        if (!watchingNotifications) {
            watchingNotifications = true
            NotificationHub.launcherShown = true
            NotificationHub.startWatching()
        }
        // What changed while the receivers were off.
        BatteryInfo.read(app)?.let { _battery.value = it }
        _androidBatterySaver.value = powerManager?.isPowerSaveMode == true
    }

    private fun stopListening() {
        if (!listening) return
        listening = false
        val app = getApplication<Application>()
        runCatching { app.unregisterReceiver(batteryReceiver) }
        runCatching { app.unregisterReceiver(powerSaveReceiver) }
        runCatching { app.unregisterReceiver(alarmReceiver) }
        runCatching { app.unregisterReceiver(dndReceiver) }
        calendarWatch?.cancel()
        calendarWatch = null
        miniWatch?.cancel()
        miniWatch = null
        miniWatched = null
        plugReceiver?.let { runCatching { app.unregisterReceiver(it) } }
        plugReceiver = null
        quickActions.stop()
        if (watchingNotifications) {
            watchingNotifications = false
            NotificationHub.launcherShown = false
            NotificationHub.stopWatching()
        }
    }

    /** Called every time the launcher goes off screen: behind another app, or the screen turned off. */
    fun onStop() {
        volumeHudCtl.dismissVolumeHud()
        leftAt = android.os.SystemClock.elapsedRealtime()
        stopListening()
    }

    /** When the launcher last went off screen (elapsed time), for [onStart] to tell how long the phone was elsewhere. */
    private var leftAt = 0L

    /** Called every time the launcher comes back on screen. */
    fun onStart() = PerfJournal.time("vm.onStart") { comeBack() }

    private fun comeBack() {
        val away = if (leftAt == 0L) 0L else android.os.SystemClock.elapsedRealtime() - leftAt
        leftAt = 0L
        val limit = _settings.value.startTopAfterMin
        // Long enough away: Start is at the top, as after Home.
        if (limit > 0 && away >= limit * 60_000L) _homePresses.value = HomePress(_homePresses.value.count + 1, fromBackground = true)
        PerfJournal.time("vm.startListening") { startListening() }
        val saving = powerSaving.value
        // The profiles are a cheap question and show whether work apps are paused, so they are always asked; the icon packs
        // (a search through every installed app) only now and then.
        refreshProfiles()
        if (throttle.due("iconpacks", PowerPolicy.packagesMaxAgeMs(saving))) refreshIconPacks()
        syncIfDue(PowerPolicy.syncGapMs(SYNC_MIN_GAP_ON_START_MS, saving))
        val changedMeanwhile = packageEvents.takePending()
        if (changedMeanwhile || (loadedLocale != null && loadedLocale != Locale.getDefault())) reloadApps()
        // The buttons of a reminder's notification (done, in 10 min) change the list while the launcher is away.
        PerfJournal.time("vm.reminders") { reminderStore.load().let { kept -> if (kept != _live.value.reminders) _live.update { it.copy(reminders = kept) } } }
        PerfJournal.time("vm.refreshLive") { refreshLive() }
        refreshWeather()
        PerfJournal.time("vm.scheduledLayout") { applyScheduledLayout() }
        forgetEndedMutes()
        val access = hasNotificationAccess()
        _notificationAccess.value = access
        // The access was taken away: what the register kept goes too, nobody is allowed to read it any more.
        if (!access) NotificationHub.clearHeld()
        // After the process was killed Android does not always bind the service again by itself.
        if (access && NotificationHub.service == null) {
            NotificationListenerService.requestRebind(ComponentName(getApplication(), NotificationService::class.java))
        }
    }

    private fun hasNotificationAccess() =
        NotificationManagerCompat.getEnabledListenerPackages(getApplication()).contains(getApplication<Application>().packageName)

    fun quickActionState(action: QuickAction): Boolean? = quickActions.isOn(action)

    suspend fun readConnections(previous: ConnectionPanel, devices: Boolean): ConnectionPanel {
        connections.vpnApp = _settings.value.vpnApp
        return connections.read(previous, devices)
    }

    fun scanNetworks() = connections.scan()

    fun connectionPermission(action: QuickAction): String? =
        connections.permissionFor(action)?.takeIf {
            if (action == QuickAction.Wifi) connections.wifiAccess() == ConnectionAccess.NeedsPermission
            else connections.bluetoothAccess() == ConnectionAccess.NeedsPermission
        }

    /** The length of the screen timeout, in milliseconds, for the button that goes through them (null for the other buttons). */
    fun quickActionTimeout(action: QuickAction): Int? = if (action == QuickAction.ScreenTimeout) quickActions.screenTimeout() else null

    /**
     * Does what the button does. True when that was done on the spot (the flashlight, the quiet hours), false when a screen
     * of Android opened for it. Quiet hours without the "do not disturb" access ask for that access first.
     */
    fun activateQuickAction(action: QuickAction): Boolean {
        val inPlace = quickActions.activate(action, _settings.value.dndMinutes, _settings.value.torchAutoOffMin, _settings.value.torchStrength, _settings.value.vpnApp)
        if ((action == QuickAction.QuietHours || action == QuickAction.QuietTimed) && !inPlace) tell(R.string.qa_quiet_allow)
        return inPlace
    }

    fun checkForUpdate() = updates.check()
    fun installUpdate() = updates.install()

    /** A long press on a part of the Today card switches that part off; the settings of the search bring it back. */
    fun hideTodayPart(part: TodayPart) {
        updateSettings {
            when (part) {
                TodayPart.Weather -> it.copy(todayWeather = false)
                TodayPart.Near -> it.copy(todayNear = false)
                TodayPart.Date -> it.copy(todayDate = false)
                TodayPart.Alarm -> it.copy(todayAlarm = false)
                TodayPart.Tip -> it.copy(tipOfDay = false)
            }
        }
        tell(R.string.today_hidden)
    }

    /** The long press on a button of the Action Center: the screen of its own. */
    fun holdQuickAction(action: QuickAction) = quickActions.hold(action)

    /** The touch on a switch kept on Start: it does what the button of the Action Center does, and its state is read again a moment later. */
    fun toggleTile(actionId: String) {
        val action = QuickAction.fromId(actionId) ?: return
        activateQuickAction(action)
        viewModelScope.launch {
            delay(TOGGLE_SETTLE_MS)
            refreshExtras(force = true)
        }
    }

    /** The strength of the flashlight, 0 to 1, when the phone can change it (Android 13 and later) and the light is on. */
    fun torchStrength(): Float? = quickActions.torchStrength()

    /** How many strengths the flashlight has (1: only on and off). */
    fun torchLevels(): Int = quickActions.torchLevels

    /** Keeps [order] as the order of the buttons of the Action Center (the first four on top). */
    fun setQuickOrder(order: List<QuickAction>) = updateSettings { it.copy(quickActions = order.map(QuickAction::id)) }

    fun setTorchStrength(fraction: Float) {
        // The strength chosen is kept for when the flashlight is switched on next time; only a change of step is written down.
        val levels = quickActions.torchLevels
        if (levels > 1 && Levels.level(fraction, levels, min = 1) != Levels.level(_settings.value.torchStrength, levels, min = 1)) {
            updateSettings { it.copy(torchStrength = Levels.fraction(Levels.level(fraction, levels, min = 1), levels)) }
        }
        quickActions.setTorchStrength(fraction)
        _controls.value = _controls.value.copy(torch = fraction)
    }

    /** Silences the app of [entry] for [option]: its notifications and banners stay out of sight until then (the copies are kept). */
    fun muteApp(entry: NotificationEntry, option: Mute.Option) {
        val until = Mute.until(option, java.time.Instant.now(), java.time.ZoneId.systemDefault())
        updateSettings { it.copy(mutedUntil = it.mutedUntil + (entry.packageName to until)) }
        tell(R.string.mute_done)
    }

    /** Lets a silenced app speak again. */
    fun unmuteApp(packageName: String) = updateSettings { it.copy(mutedUntil = it.mutedUntil - packageName) }

    /** Ends the silence of the apps whose time is up, so the settings do not keep what is over. */
    private fun forgetEndedMutes() {
        val now = System.currentTimeMillis()
        if (_settings.value.mutedUntil.any { it.value <= now }) updateSettings { s -> s.copy(mutedUntil = s.mutedUntil.filterValues { it > now }) }
    }

    /** Puts a notification away for a while. */
    fun snoozeNotification(entry: NotificationEntry, option: Snooze.Option) {
        val millis = Snooze.millis(option, java.time.Instant.now(), java.time.ZoneId.systemDefault())
        if (!NotificationHub.snooze(entry.key, millis)) tell(R.string.launch_failed)
    }

    /** The notification settings of the app a notification came from. */
    fun openAppNotificationSettings(entry: NotificationEntry) = openAppNotificationSettings(entry.packageName)

    /** The page of Android where the sound, the vibration and the importance of an app's notifications are chosen. */
    fun openAppNotificationSettings(packageName: String) = startIntent(
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName),
    )

    /** Runs what the notification does when tapped, then removes it if the app asked for that. */
    fun openNotification(entry: NotificationEntry) = NotificationHub.open(getApplication(), entry)

    /** Sends the typed answer to a notification. False (and says so) when the app does not take it. */
    fun replyToNotification(entry: NotificationEntry, text: String): Boolean {
        val sent = NotificationHub.reply(getApplication(), entry, text)
        if (sent && entry.autoCancel) NotificationHub.dismiss(entry.key)
        return sent
    }

    fun dismissNotification(entry: NotificationEntry) = NotificationHub.dismiss(entry.key)

    fun clearNotifications() = NotificationHub.dismissAll()

    /** What the notifications dismissed lately were, newest first (in memory only). */
    val notificationHistory: StateFlow<List<NotificationEntry>> = NotificationHub.history

    fun clearNotificationHistory() = NotificationHub.clearHistory()

    /** Runs the button an app put on its notification. */
    fun runNotificationAction(entry: NotificationEntry, action: NotifAction) = NotificationHub.run(getApplication(), entry, action)

    fun openNotificationAccessSettings() = startSettings(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)

    fun openSystemSettings() = startSettings(Settings.ACTION_SETTINGS)

    fun openAccessibilitySettings() = startSettings(Settings.ACTION_ACCESSIBILITY_SETTINGS)

    /** Asks Android to add the Recent apps tile to the Quick Settings; the user is asked to confirm (Android 13 and later). */
    fun requestRecentsTile() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val app = getApplication<Application>()
        runCatching {
            app.getSystemService(android.app.StatusBarManager::class.java)?.requestAddTileService(
                ComponentName(app, RecentsTileService::class.java),
                app.getString(R.string.qa_recents),
                android.graphics.drawable.Icon.createWithResource(app, R.drawable.ic_tile_recents),
                app.mainExecutor,
            ) { }
        }
    }

    private fun startSettings(action: String) {
        runCatching { getApplication<Application>().startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    /** [fromBackground] is true when the launcher was stopped, behind another app, when the button was pressed. */
    fun onHomePressed(fromBackground: Boolean, now: Long = android.os.SystemClock.uptimeMillis()) {
        val double = HomePresses.isDouble(lastHomePress, now)
        // A third press starts counting again instead of being a second double.
        lastHomePress = if (double) 0L else now
        _homePresses.value = HomePress(_homePresses.value.count + 1, fromBackground, double)
    }

    private var lastHomePress = 0L

    /** The language the launcher was switched to, as a tag of [AppLanguages]; empty when it follows the phone or cannot be switched. */
    fun appLanguage(): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return ""
        val locales = getApplication<Application>().getSystemService(android.app.LocaleManager::class.java).applicationLocales
        return if (locales.isEmpty) "" else AppLanguages.normalize(locales[0].language)
    }

    /** Switches the language of the launcher (Android 13 and later); the empty tag goes back to the phone's. */
    fun setAppLanguage(tag: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        getApplication<Application>().getSystemService(android.app.LocaleManager::class.java).applicationLocales =
            if (tag.isEmpty()) android.os.LocaleList.getEmptyLocaleList() else android.os.LocaleList.forLanguageTags(tag)
    }

    /** The albums the Photos tile reads: the ticked ones, only when that is the source; none means every album. */
    private fun galleryAlbums(s: LauncherSettings) = if (s.gallerySource == GallerySource.Albums) s.galleryAlbums else emptySet()

    /** The photos picked for the Photos tile, or null when its source is not the picked photos. */
    private fun galleryPhotos(s: LauncherSettings) =
        if (s.gallerySource == GallerySource.Chosen) s.galleryPhotos.map(Uri::parse) else null

    private var miniKey: Pair<Set<String>, Int>? = null
    private var miniJob: kotlinx.coroutines.Job? = null
    private var miniWatch: kotlinx.coroutines.Job? = null
    private var miniWatched: Set<String>? = null

    /**
     * Reads the faces of the mini apps that have a tile on Start with their switch on (see [MiniTiles]). Nothing is read for the others, and
     * what is read is not read again for a minute unless a call or a text came in (the shared observers of [DataChanges]) or a permission changed.
     */
    private fun refreshMini(force: Boolean = false) {
        val app = getApplication<Application>()
        val ids = MiniTiles.wanted(app, StartPages.pinnedIds(_pages.value), _items.value)
        miniIds.value = ids
        watchMini(ids)
        if (ids.isEmpty()) {
            miniKey = null
            miniRead.value = emptyMap()
            return
        }
        val key = ids to MiniTiles.grants(app)
        if (!force && key == miniKey && !throttle.due("live:mini", 60_000L)) return
        miniKey = key
        val hideText = _settings.value.liveHideText
        miniJob?.cancel()
        miniJob = viewModelScope.launch { miniRead.value = withContext(Dispatchers.IO) { MiniTiles.read(app, ids, hideText) } }
    }

    /** One watch on the observers of the sources the faces depend on, only while the launcher is on screen. */
    private fun watchMini(ids: Set<String>) {
        if (!listening) return
        if (ids == miniWatched) return
        miniWatched = ids
        miniWatch?.cancel()
        val app = getApplication<Application>()
        val flows = MiniTiles.sources(ids).map { DataChanges.flow(app, it) }
        miniWatch = if (flows.isEmpty()) null else viewModelScope.launch {
            kotlinx.coroutines.flow.merge(*flows.toTypedArray()).collect {
                throttle.reset("live:mini")
                refreshMini()
            }
        }
    }

    /**
     * Reads what the live tiles on Start show, unless that was read lately and Start asks for nothing new. Only the
     * data of the tiles that are pinned is read, and not at all while none of them is. [force] reads in any case.
     */
    fun refreshLive(force: Boolean = false) {
        refreshFeeds(force)
        refreshExtras(force)
        refreshMini(force)
        val wanted = LiveSources.wanted(_pages.value, _items.value)
        val albumIds = LiveSources.albumIds(_pages.value, _items.value)
        val groupIds = LiveSources.groupIds(_pages.value, _items.value)
        val feeds = LiveSources.feedsWanted(_pages.value, _items.value)
        val needs = LiveSources.infoNeeds(_pages.value, _items.value)
        refreshInfoContext()
        // An info tile with a city of its own: the cities that are followed are read now.
        if (_items.value.any { (it.data as? TileData.Info)?.config?.weatherCity?.isNotEmpty() == true }) weatherCtl.refreshCities()
        // A permission given or taken away since the last read changes what there is to show at once.
        val grants = LivePermissions.all.count { LivePermissions.isGranted(getApplication(), it) }
        val everything = force || wanted != loadedLive || grants != loadedGrants || albumIds != loadedAlbums || groupIds != loadedGroups || needs != loadedNeeds
        // Every kind has its own age (see PowerPolicy.liveMaxAgeMs): the birthdays are not read again at every return to Start.
        val saving = powerSaving.value
        val stale = wanted.filterTo(HashSet()) { throttle.due("live:${it.name}", PowerPolicy.liveMaxAgeMs(it, saving)) }
        val toRead = if (everything) wanted else stale
        if (toRead.isEmpty() && !everything) {
            // Nothing to read, but a tile that went from Start must let go of what it showed.
            _live.update { it.keeping(wanted + feeds, albumIds, groupIds) }
            return
        }
        loadedLive = wanted
        loadedGrants = grants
        loadedAlbums = albumIds
        loadedGroups = groupIds
        loadedNeeds = needs
        viewModelScope.launch {
            val fresh = if (toRead.isEmpty()) LiveTileData() else withContext(Dispatchers.IO) { liveTiles.load(toRead, albumIds, groupIds, galleryAlbums(_settings.value), galleryPhotos(_settings.value), needs) }
            _live.update { it.keeping(wanted + feeds, albumIds, groupIds).updatedWith(fresh, toRead) }
        }
    }

    /**
     * Reads the headlines and the quotes of the News and Finance tiles that are on Start, unless what is kept is recent
     * ([PowerPolicy.feedMaxAgeMs]); a failed try is not repeated at every return ([PowerPolicy.feedRetryMs]). [force] reads at once.
     * The network is asked only while the launcher is on screen and only for a tile that is pinned.
     */
    private fun refreshFeeds(force: Boolean = false) {
        val feeds = LiveSources.feedsWanted(_pages.value, _items.value)
        if (feeds.isEmpty()) {
            if (_live.value.news != null || _live.value.finance != null) _live.update { it.copy(news = null, finance = null) }
            return
        }
        val s = _settings.value
        val locale = Locale.getDefault()
        val edition = NewsEdition.of(locale)
        // The news app holds the choice; what the settings kept before it is the answer until the user chooses one there.
        val (newsSource, newsUrl) = com.metrowin.launcher.news.NewsHub.tileChoice(getApplication()) ?: (s.newsSource to s.newsUrl)
        val newsKey = NewsSources.key(newsSource, newsUrl, edition)
        val base = Finance.baseFor(s.financeBase, locale)
        val items = FinanceItems.normalize(s.financeItems, base)
        val financeKey = Finance.key(base, items)
        val saving = powerSaving.value
        val maxAge = PowerPolicy.feedMaxAgeMs(saving)
        val retry = PowerPolicy.feedRetryMs(saving)
        fun stale(fetchedAt: Long, now: Long) = now < fetchedAt || now - fetchedAt >= maxAge
        feedsJob?.cancel()
        feedsJob = viewModelScope.launch {
            if (LiveKind.News in feeds) {
                // What is kept is shown at once, if it is of the source that is chosen now.
                val kept = (_live.value.news ?: withContext(Dispatchers.IO) { newsRepository.cached() })?.takeIf { it.sourceKey == newsKey }
                _live.update { it.copy(news = kept) }
                val now = System.currentTimeMillis()
                if ((force || kept == null || stale(kept.fetchedAt, now)) && (force || throttle.due("news:$newsKey", retry))) {
                    val fetched = withContext(Dispatchers.IO) { newsRepository.fetch(newsSource, newsUrl, edition, now) }
                    if (fetched != null) _live.update { it.copy(news = fetched) }
                }
            }
            if (LiveKind.Finance in feeds) {
                val kept = (_live.value.finance ?: withContext(Dispatchers.IO) { financeRepository.cached() })?.takeIf { it.key == financeKey }
                _live.update { it.copy(finance = kept) }
                val now = System.currentTimeMillis()
                if (items.isNotEmpty() && (force || kept == null || stale(kept.fetchedAt, now)) && (force || throttle.due("finance:$financeKey", retry))) {
                    val fetched = withContext(Dispatchers.IO) { financeRepository.fetch(base, items, now) }
                    if (fetched != null) _live.update { it.copy(finance = fetched) }
                }
            }
        }
    }

    /** Whether the first run still has to offer the three looks (only before the tour is done). */
    fun lookDue(): Boolean = !store.tutorialDone && !store.lookChosen

    /** The first run of a tablet: the tablet profile, or everything as on a phone (the tablet mode off). */
    fun chooseTablet(tablet: Boolean) {
        val app = getApplication<Application>()
        if (!tablet) return TabletOptions.setMode(app, com.metrowin.launcher.data.TabletMode.Never)
        TabletOptions.setSplitLayouts(app, true)
        updateSettings(TabletOptions::profile)
        com.metrowin.launcher.data.Dock.setOn(app, true)
    }

    /** The first run's choice (null: keep what there is); asked once. */
    fun chooseLook(look: com.metrowin.launcher.data.FirstLook?) {
        store.lookChosen = true
        if (look != null) updateSettings(look::apply)
    }

    /**
     * Whether the news of this version are to be shown now: after an update (or the first start of a version that has them), not on a fresh install.
     * They are marked seen when closed ([whatsNewClosed]).
     */
    fun whatsNewDue(versionCode: Long): Boolean {
        val seen = store.whatsNewSeen
        // Someone who has not finished the tour is new: they never get the news of the versions before.
        if (!store.tutorialDone) {
            store.whatsNewSeen = versionCode
            return false
        }
        return seen < versionCode
    }

    /** The news were read and closed: they are not asked for again. (Marked here, not when asked, so an activity that dies first does not lose them.) */
    fun whatsNewClosed(versionCode: Long) {
        store.whatsNewSeen = versionCode
    }

    /**
     * Whether the Ko-fi banner is to be shown now (see [com.metrowin.launcher.ui.KofiBanner]): once, to everyone who updates to 26.10.5S or later, and to a
     * fresh install after 48 hours. Asking does not mark it seen: [kofiShown] does, when the user closes the banner.
     */
    fun kofiDue(versionCode: Long): Boolean {
        val app = getApplication<Application>()
        val info = runCatching { app.packageManager.getPackageInfo(app.packageName, 0) }.getOrNull() ?: return false
        return com.metrowin.launcher.ui.KofiBanner.due(store.kofiSeen, versionCode, info.firstInstallTime, info.lastUpdateTime, System.currentTimeMillis())
    }

    /** The banner was answered (opened or closed): it is not asked for again. */
    fun kofiShown() {
        store.kofiSeen = true
    }

    fun onTutorialFinished() {
        store.tutorialDone = true
        _tutorialDone.value = true
        // The tutorial may have granted permissions the tiles were waiting for.
        refreshLive(force = true)
    }

    private fun refreshIconPacks() {
        viewModelScope.launch {
            val found = withContext(Dispatchers.IO) { runCatching { iconPacks.installed() }.getOrDefault(emptyList()) }
            _iconPacks.value = found
            packCache.clear()
            // A pack that was uninstalled: back to the icons of the apps, and the apps that had a choice in it to the default pack.
            val chosen = _settings.value.iconPack
            val installed = found.map { it.packageName }.toSet()
            val kept = IconPicks.withoutMissing(_settings.value.iconPicks, installed)
            val gone = chosen.isNotEmpty() && chosen !in installed
            if (gone || kept != _settings.value.iconPicks) updateSettings { it.copy(iconPack = if (gone) "" else it.iconPack, iconPicks = kept) }
        }
    }

    private fun openPack(packageName: String): IconPack? =
        packCache[packageName] ?: iconPacks.load(packageName)?.also { packCache[packageName] = it }

    /** Opens the default pack and those the chosen icons come from, and gives them to the loader. */
    private fun applyIconPack(packageName: String, picks: Map<String, String>) {
        viewModelScope.launch {
            val opened = withContext(Dispatchers.IO) {
                (IconPicks.packsOf(picks) + packageName).filter { it.isNotEmpty() }.mapNotNull { name -> openPack(name)?.let { name to it } }.toMap()
            }
            icons.usePack(opened[packageName], picks, opened)
        }
    }

    /** The names of the icons of [packageName], for the grid that picks one. */
    suspend fun iconPackNames(packageName: String): List<String> = withContext(Dispatchers.IO) { openPack(packageName)?.names.orEmpty() }

    /** One icon of [packageName] drawn [sizePx] square, for the grid that picks one. */
    suspend fun iconPackPreview(packageName: String, name: String, sizePx: Int): ImageBitmap? =
        withContext(Dispatchers.IO) { openPack(packageName) }?.let { icons.packIcon(it, name, sizePx)?.asImageBitmap() }

    /** Writes the theme (see [ThemeCodec]) to [uri], a file the user chose. */
    fun exportTheme(uri: Uri) {
        viewModelScope.launch {
            val written = withContext(Dispatchers.IO) {
                runCatching {
                    getApplication<Application>().contentResolver.openOutputStream(uri, "wt")!!
                        .use { it.write(ThemeCodec.encode(_settings.value).toByteArray()) }
                }.isSuccess
            }
            tell(if (written) R.string.theme_exported else R.string.theme_failed)
        }
    }

    /** Applies the theme in [uri]. */
    fun importTheme(uri: Uri) {
        viewModelScope.launch {
            val themed = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = getApplication<Application>().contentResolver.openInputStream(uri)!!.use { it.readAtMost(MAX_LAYOUT_BYTES) }!!
                    ThemeCodec.decode(bytes.decodeToString(), _settings.value)
                }.getOrNull()
            }
            if (themed == null) {
                tell(R.string.theme_not_theme)
            } else {
                updateSettings { themed }
                tell(R.string.theme_imported)
            }
        }
    }

    private fun refreshProfiles() {
        viewModelScope.launch { _profiles.value = withContext(Dispatchers.IO) { runCatching { profilesController.profiles() }.getOrDefault(emptyList()) } }
    }

    /** Pauses or resumes a profile. The list of apps follows by itself, as Android reports the apps gone or back. */
    fun setProfilePaused(serial: Long, paused: Boolean) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { profilesController.setPaused(serial, paused) }
            delay(PROFILE_REFRESH_MS)
            refreshProfiles()
            reloadApps()
        }
    }

    val cityWeather = weatherCtl.cityWeather
    fun refreshCities(force: Boolean = false) = weatherCtl.refreshCities(force)
    fun followPlace(place: PlaceMatch) = weatherCtl.follow(place)
    fun unfollowCity(city: SavedCity) = weatherCtl.unfollow(city)
    fun refreshWeather(force: Boolean = false) = weatherCtl.refresh(force)

    /** The next event and alarm for the Today card: read when the app list comes up, never in the background. */
    private val _today = MutableStateFlow(TodayExtras())
    val today: StateFlow<TodayExtras> = _today.asStateFlow()

    /**
     * Reads the next event of the calendar and the next alarm for the Today card, unless that was done lately
     * ([PowerPolicy.todayMaxAgeMs]) or the card is off. It is called only while the app list is on screen; the weather and the
     * reminders the card also shows are the ones the launcher already holds.
     */
    fun refreshToday(force: Boolean = false) {
        if (!_settings.value.searchToday) return
        if (!force && !throttle.due("today", PowerPolicy.todayMaxAgeMs(powerSaving.value))) return
        val app = getApplication<Application>()
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val read = withContext(Dispatchers.IO) {
                val note = if (_settings.value.searchMiniApps) MiniSearch.recentNote(NoteStore(app).load(), now) else null
                TodayExtras(now, CalendarSearch(app).next(now, TODAY_WINDOW_MS), NextAlarm.read(app).takeIf { it > 0L }, note)
            }
            if (read != _today.value) _today.value = read
        }
    }

    /** Calls [number] at once ([direct], the phone permission is granted) or opens the dialer with it written in. */
    fun dial(number: String, direct: Boolean) {
        val app = getApplication<Application>()
        val opened = runCatching { com.metrowin.launcher.calls.DialerRole.call(app, number, direct) }.isSuccess
        if (!opened) tell(R.string.launch_failed)
    }

    // --- the search box: see [SearchController]

    private val search = SearchController(application, { _settings.value }, { notifications.value }, directory, currencyRepository, weatherRepository)

    suspend fun phoneNumberOf(lookupUri: String): String? = search.phoneNumberOf(lookupUri)

    suspend fun pickContact(names: List<String>): ContactPick = search.pickContact(names)

    suspend fun searchContacts(query: String): List<ContactMatch> = search.searchContacts(query)

    suspend fun searchFiles(query: String): List<FileMatch> = search.searchFiles(query)

    /** Whether the search looks in the F-Droid catalog: the switch of the mini app, not a setting of the launcher. */
    fun fdroidSearchOn(): Boolean = com.metrowin.launcher.fdroid.FdStore(getApplication<Application>()).on(com.metrowin.launcher.fdroid.FdOption.SearchGlobal)

    /** Whether the search of Start offers the map for an address or a place: the switch of the mini app Maps, not a setting of the launcher. */
    fun mapsSearchOn(): Boolean = com.metrowin.launcher.maps.MapsStore(getApplication<Application>()).on(com.metrowin.launcher.maps.MapsOption.StartSearch)

    /** Opens the F-Droid mini app on the name of [item], to see apps like it (F370). */
    fun openSimilar(item: AppItem) {
        val app = getApplication<Application>()
        runCatching {
            app.startActivity(
                Intent(app, com.metrowin.launcher.fdroid.FdroidActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra(com.metrowin.launcher.fdroid.FdroidActivity.EXTRA_QUERY, item.label),
            )
        }
    }

    /** The apps of the catalog on the phone that [query] finds, the best three; none without a catalog (nothing is fetched here, F364). */
    suspend fun searchFdroid(query: String): List<com.metrowin.launcher.data.FdroidMatch> =
        withContext(Dispatchers.IO) { runCatching { com.metrowin.launcher.fdroid.FdSearchLink.find(getApplication<Application>(), query) }.getOrDefault(emptyList()) }

    fun searchNotifications(query: String): List<NotificationEntry> = search.searchNotifications(query)

    suspend fun searchMessages(query: String): List<com.metrowin.launcher.messages.Conversation> = search.searchMessages(query)

    suspend fun searchNotes(query: String): List<NoteMatch> = search.searchNotes(query)

    suspend fun searchTodos(query: String): List<TodoMatch> = search.searchTodos(query)

    suspend fun searchEvents(query: String): List<EventMatch> = search.searchEvents(query)

    suspend fun currencyAnswer(query: Currencies.Query): QuickAnswer.Currency? = search.currencyAnswer(query)

    suspend fun searchPlaces(query: String): List<PlaceMatch>? = search.searchPlaces(query)

    fun choosePlace(place: PlaceMatch) {
        updateSettings { it.copy(weatherCity = place.displayName, weatherLatitude = place.latitude, weatherLongitude = place.longitude) }
    }

    /** Takes the last known position of the phone as the weather's place. Needs the location permission. */
    @android.annotation.SuppressLint("MissingPermission")
    fun useMyLocation() {
        val app = getApplication<Application>()
        val manager = app.getSystemService(LocationManager::class.java)
        val here = runCatching {
            listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER, LocationManager.PASSIVE_PROVIDER)
                .mapNotNull { provider -> runCatching { manager.getLastKnownLocation(provider) }.getOrNull() }
                .maxByOrNull { it.time }
        }.getOrNull()
        if (here == null) {
            tell(R.string.weather_no_location)
            return
        }
        updateSettings {
            it.copy(
                weatherCity = app.getString(R.string.weather_my_location),
                weatherLatitude = here.latitude,
                weatherLongitude = here.longitude,
            )
        }
    }

    /** Ctrl and the wheel: a block of small tiles more ([by] 1) or less (-1) across the screen. */
    fun zoomColumns(by: Int, widthDp: Int) = updateSettings { s ->
        val now = TileGrid.columnsFor(widthDp.toFloat(), false, custom = s.tileColumns)
        s.copy(tileColumns = TileGrid.columnsFor(widthDp.toFloat(), false, custom = (now + by * 2).coerceAtLeast(1)))
    }

    fun updateSettings(change: (LauncherSettings) -> LauncherSettings) {
        val previous = _settings.value
        val updated = StartPages.settled(change(previous))
        if (updated != previous) {
            _settings.value = updated
            // Written at once: what reads the settings back right after (the services, see syncNavBar) must see this change, not the last.
            settingsStore.save(updated)
            NotificationHub.clearOnOpen = updated.clearOnOpen
            NotificationHub.actionCenterOn = updated.actionCenterEnabled
            LockAccessibilityService.safeSettingsChanged(updated)
            LockAccessibilityService.settingsChanged(updated)
            // Turned off, Android gets its own wallpaper back (what it had before is not kept: reading it needs a permission the launcher does not ask for).
            if (previous.systemWallpaperFollows && !updated.systemWallpaperFollows && wallpaperPrefs.contains("key")) {
                viewModelScope.launch(Dispatchers.IO) {
                    com.metrowin.launcher.data.SystemWallpaper.clear(getApplication())
                    wallpaperPrefs.edit { remove("key") }
                }
            }
            weatherCtl.onSettingsChanged(previous, updated)
            if (updated.quietSchedule != previous.quietSchedule || updated.quietFromHour != previous.quietFromHour || updated.quietToHour != previous.quietToHour || updated.quietPeople != previous.quietPeople) {
                com.metrowin.launcher.notifications.QuietSchedule.sync(getApplication())
            }
            if (updated.iconPack != previous.iconPack || updated.iconPicks != previous.iconPicks) applyIconPack(updated.iconPack, updated.iconPicks)
            icons.useGlass(updated.glassIcons)
            if (updated.updateAuto != previous.updateAuto) UpdateCheckJob.schedule(getApplication(), updated.updateAuto)
            if (updated.galleryAlbums != previous.galleryAlbums || updated.gallerySource != previous.gallerySource || updated.galleryPhotos != previous.galleryPhotos) refreshLive(force = true)
            if (updated.startPages != previous.startPages && tilesReady) {
                updatePages { StartPages.resize(it, updated.startPages) }
            }
            // The user moves the secondary Start to the other side: what is on the home screen goes with the home, so the screen they use
            // stays the main one and the other is the one that changes side. A layout or a backup that brings its own home is not this.
            if (updated.homePage != previous.homePage && updated.copy(homePage = previous.homePage) == previous && tilesReady) {
                updatePages { StartPages.movePage(it, StartPages.mainPage(it, previous.homePage), updated.homePage.coerceIn(0, it.lastIndex)) }
            }
        }
    }

    /** Shrinks and keeps the photo the user picked as the Start background. */
    fun setStartBackground(uri: Uri) {
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) { backgroundStore.save(uri) }
            if (saved) {
                updateSettings { it.copy(backgroundRevision = it.backgroundRevision + 1) }
                loadBackground()
            } else {
                MetroToast.show(getApplication(), R.string.photo_failed)
            }
        }
    }

    /** Keeps a copy of the font file the user chose and uses it; a file that is not a font is refused. */
    fun setCustomFont(uri: Uri) {
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    val target = com.metrowin.launcher.ui.theme.AppFonts.customFile(getApplication())
                    target.parentFile?.mkdirs()
                    val temp = java.io.File(target.parentFile, "custom.part")
                    getApplication<Application>().contentResolver.openInputStream(uri)?.use { input ->
                        temp.outputStream().use { out -> input.copyTo(out) }
                    } ?: error("no input")
                    val head = ByteArray(4).also { buffer -> temp.inputStream().use { it.read(buffer) } }
                    check(temp.length() in 1..com.metrowin.launcher.ui.theme.AppFonts.MAX_BYTES && com.metrowin.launcher.ui.theme.AppFonts.looksLikeFont(head))
                    check(temp.renameTo(target) || (target.delete() && temp.renameTo(target)))
                }.onFailure { java.io.File(com.metrowin.launcher.ui.theme.AppFonts.customFile(getApplication()).parentFile, "custom.part").delete() }.isSuccess
            }
            if (saved) updateSettings { it.copy(appFont = com.metrowin.launcher.ui.theme.AppFonts.CUSTOM, fontRevision = it.fontRevision + 1) }
            else tell(R.string.access_font_failed)
        }
    }

    fun clearStartBackground() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { backgroundStore.clear() }
            _background.value = null
            _autoAccent.value = null
            updateSettings { it.copy(backgroundRevision = 0) }
        }
    }

    fun setLockPhoto(uri: Uri) {
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) { lockStore.save(uri) }
            if (saved) {
                updateSettings { it.copy(lockPhotoRevision = it.lockPhotoRevision + 1) }
                loadLockPhoto()
            } else {
                tell(R.string.photo_failed)
            }
        }
    }

    fun clearLockPhoto() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { lockStore.clear() }
            _lockPhoto.value = null
            updateSettings { it.copy(lockPhotoRevision = 0) }
        }
    }

    private fun loadLockPhoto() {
        viewModelScope.launch { _lockPhoto.value = withContext(Dispatchers.IO) { lockStore.load() }?.asImageBitmap() }
    }

    /** Sets the lock screen photo (or the Start photo, or black) as the wallpaper of the lock screen of Android. */
    fun applyLockPhotoToSystem() {
        viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                // With no photo the lock screen of Android gets a black one: it shows through the hole of the fingerprint, and it must not be seen.
                val photo = lockStore.load() ?: backgroundStore.load() ?: getApplication<Application>().resources.displayMetrics.let {
                    createBitmap(it.widthPixels, it.heightPixels).apply { eraseColor(android.graphics.Color.BLACK) }
                }
                val done = runCatching {
                    WallpaperManager.getInstance(getApplication()).setBitmap(photo, null, true, WallpaperManager.FLAG_LOCK)
                }.isSuccess
                if (done) R.string.lock_applied else R.string.lock_apply_failed
            }
            tell(outcome)
        }
    }

    private val wallpaperPrefs by lazy { Prefs.open(getApplication<Application>(), Prefs.SYSTEM_WALLPAPER) }

    /**
     * While MetroWin is the home app, the wallpaper of Android is made to match Start: the screen of the recent apps draws it behind
     * the cards, and it would otherwise be the one of the launcher the phone came with. It is made again only when what it is made
     * of changes, and never over the lock screen (the one of the lock screen has its own button).
     */
    fun syncSystemWallpaper(dark: Boolean) {
        val app = getApplication<Application>()
        val s = _settings.value
        if (!s.systemWallpaperFollows || !com.metrowin.launcher.data.HomeApp.isDefault(app)) return
        viewModelScope.launch(Dispatchers.IO) {
            val (width, height) = com.metrowin.launcher.data.SystemWallpaper.size(app)
            val key = com.metrowin.launcher.data.SystemWallpaper.key(s, dark, width, height)
            if (wallpaperPrefs.getString("key", null) == key) return@launch
            val photo = if (s.hasStartBackground) backgroundStore.load() else null
            // The dynamic colours of Android are drawn from the wallpaper: a plain colour would take them from this look, so it is left alone.
            if (photo == null && s.themeStyle == com.metrowin.launcher.data.ThemeStyle.Droid && s.dynamicColor) return@launch
            val picture = com.metrowin.launcher.data.SystemWallpaper.render(
                photo, s.startPhotoFit, s.startPhotoZoom, s.startPhotoX, s.startPhotoY,
                if (dark) android.graphics.Color.BLACK else android.graphics.Color.WHITE, width, height,
            )
            if (com.metrowin.launcher.data.SystemWallpaper.apply(app, picture)) wallpaperPrefs.edit { putString("key", key) }
            picture.recycle()
        }
    }

    fun openDreamSettings() = startSettings(Settings.ACTION_DREAM_SETTINGS)

    private fun loadBackground() {
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) { backgroundStore.load() }
            _background.value = loaded?.asImageBitmap()
            _autoAccent.value = loaded?.let { withContext(Dispatchers.Default) { accentFor(it) } }
        }
    }

    /** The accent closest to the colour the picture is about, from a small copy of it. */
    private fun accentFor(bitmap: Bitmap): Int? {
        val small = bitmap.scale(SAMPLE_SIDE, SAMPLE_SIDE)
        val pixels = IntArray(SAMPLE_SIDE * SAMPLE_SIDE).also { small.getPixels(it, 0, SAMPLE_SIDE, 0, 0, SAMPLE_SIDE, SAMPLE_SIDE) }
        if (small !== bitmap) small.recycle()
        val dominant = DominantColor.of(pixels) ?: return null
        return DominantColor.nearestIndex(dominant, MetroAccents.map { it.toArgb() })
    }

    fun isPinned(id: String) = StartPages.isPinned(_pages.value, id)

    /** Pins [item] at the end of Start screen [page]. */
    fun pin(item: AppItem, page: Int = 0) = updatePages { StartPages.pin(it, item.id, page) }

    /** Pins the app with this package, when it is among the apps of the phone and not on Start yet (the banner after an install from F-Droid). */
    fun pinPackage(packageName: String) {
        val item = _items.value.firstOrNull { it.packageName == packageName && !it.pinOnly }
        if (item == null) tell(R.string.pin_missing) else if (isPinned(item.id)) tell(R.string.pin_already) else { pin(item); tell(R.string.pin_done) }
    }

    /** Pins [items] together at the end of Start screen [page]; one step to undo. */
    fun pinAll(items: List<AppItem>, page: Int = 0) =
        updatePages(R.string.undo_changed) { pages -> items.fold(pages) { acc, item -> StartPages.pin(acc, item.id, page) } }

    fun unpin(id: String) {
        // A shortcut has no other life than its tile: taking it off Start deletes it.
        // With a layout for each orientation, a shortcut the other one still shows is only taken off this one.
        if (_shortcuts.value.any { it.id == id } && !store.pinnedElsewhere(id)) removeShortcut(id)
        else updatePages(R.string.undo_removed) { StartPages.unpin(it, id) }
    }

    /** Shows the Start layout of the orientation (only ever true for a tablet with separate layouts); the first time it is a copy of the other one. */
    fun setStartLandscape(landscape: Boolean) {
        if (store.landscapeActive == landscape) return
        store.landscapeActive = landscape
        if (!tilesReady) return
        // The undo steps belong to the layout that was on screen.
        clearUndo()
        val known = _items.value.mapTo(HashSet()) { it.id }
        val saved = (if (landscape) store.landscapePages else store.portraitPages) ?: _pages.value
        _pages.value = StartPages.prune(StartPages.resize(saved, _settings.value.startPages), known)
        store.savePages(_pages.value)
    }

    /** The columns of Start now, told by the screen: free mode needs them to slide the tiles a bigger tile lands on (0 until it is known). */
    @Volatile var startColumns = 0

    /** Where the tiles of every Start screen are now (id to column and row), told by the screens in free mode (see [compactStart]). */
    @Volatile var startCells: Map<String, Pair<Int, Int>> = emptyMap()

    /** Free mode: the tiles of the screen that holds [id] flow up and close the gaps, in the order they have now. */
    fun compactStart(id: String) =
        updatePages(R.string.undo_changed) { StartPages.update(it, id) { page -> StartEntries.compact(page, startCells) } }

    fun setOwnPicture(id: String, uri: android.net.Uri) {
        viewModelScope.launch { if (!icons.setOwnPicture(id, uri)) tell(R.string.photo_failed) }
    }

    fun resize(id: String) {
        val allowLarge = _settings.value.largeTiles
        val onlyMediumOrWide = isFullWeather(id)
        updatePages(R.string.undo_changed) { StartPages.update(it, id) { page -> StartEntries.resize(page, id, allowLarge, onlyMediumOrWide, startColumns, com.metrowin.launcher.data.TabletOptions.active(getApplication())) } }
    }

    /** The group of tiles that starts with [headId] moved where the group of [targetId] is. */
    fun moveGroup(headId: String, targetId: String) =
        updatePages(R.string.undo_moved) { StartPages.update(it, headId) { page -> com.metrowin.launcher.data.TabletTiles.moveGroup(page, headId, targetId) } }

    /** The full weather tile exists in medium and wide only. */
    private fun isFullWeather(id: String) = _shortcuts.value.any { it.id == id && it.kind == ShortcutKind.WeatherPlus }

    fun setSpan(id: String, cols: Int, rows: Int) =
        updatePages(R.string.undo_changed) { StartPages.update(it, id) { page -> StartEntries.setSpan(page, id, cols, rows, startColumns, isFullWeather(id)) } }

    fun setSize(id: String, size: TileSize) =
        updatePages(R.string.undo_changed) { StartPages.update(it, id) { page -> StartEntries.setSize(page, id, if (isFullWeather(id)) size.mediumOrWide() else size, startColumns) } }

    fun setStyle(id: String, style: TileStyle) =
        updatePages(R.string.undo_changed) { StartPages.update(it, id) { page -> StartEntries.setStyle(page, id, style) } }

    /** Gives a tile or folder one of the 20 colors (ARGB), or 0 to take the color of the theme back. */
    fun setColor(id: String, color: Int) =
        updatePages(R.string.undo_changed) { StartPages.update(it, id) { page -> StartEntries.setColor(page, id, color) } }

    /** Several tiles or folders (a whole group, say) to another Start screen at once. */
    fun moveEntriesToPage(ids: Set<String>, page: Int) = updatePages(R.string.undo_moved) { StartPages.moveManyToPage(it, ids, page) }

    fun moveEntriesToEdge(ids: Set<String>, page: Int, toEnd: Boolean) = updatePages(R.string.undo_moved) { StartPages.moveToEdge(it, ids, page, toEnd) }

    fun moveToPage(id: String, page: Int) = updatePages(R.string.undo_moved) { StartPages.moveToPage(it, id, page) }

    fun moveTo(draggedId: String, targetId: String) =
        updatePages(R.string.undo_moved) { StartPages.update(it, targetId) { page -> StartEntries.moveTo(page, draggedId, targetId) } }

    /** Free mode: the tile [id] dropped on the cell ([col], [row]); [current] is where every tile is, which stay there (see [StartEntries.place]). */
    fun placeTile(id: String, col: Int, row: Int, current: Map<String, Pair<Int, Int>>) =
        updatePages(R.string.undo_moved) { StartPages.update(it, id) { page -> StartEntries.place(page, id, col, row, current) } }

    /** A small tile dropped in a free cell: it goes right after [afterId] (see [StartEntries.moveAfter]). */
    fun moveAfter(draggedId: String, afterId: String) =
        updatePages(R.string.undo_moved) { StartPages.update(it, afterId) { page -> StartEntries.moveAfter(page, draggedId, afterId) } }

    /**
     * Puts the tiles [ids] together in one folder (see [StartEntries.group]) and gives back the id of the folder that
     * was made, or null when nothing was.
     */
    fun createFolder(ids: Set<String>): String? {
        val id = UUID.randomUUID().toString()
        var made = false
        updatePages(R.string.undo_folder) { pages ->
            val anchor = ids.firstOrNull { StartPages.pageOf(pages, it) >= 0 } ?: return@updatePages pages
            StartPages.update(pages, anchor) { page -> StartEntries.group(page, ids) { id }.also { made = it.any { entry -> entry.id == id } } }
        }
        return id.takeIf { made }
    }

    /** Puts an app in a folder, pinning it first if it is not on Start. */
    fun addToFolder(appId: String, folderId: String) = updatePages(R.string.undo_folder) { StartPages.addToFolder(it, appId, folderId) }

    fun merge(draggedId: String, ontoId: String) =
        updatePages(R.string.undo_folder) { StartPages.update(it, ontoId) { page -> StartEntries.merge(page, draggedId, ontoId) } }

    fun releaseFolder(folderId: String) =
        updatePages(R.string.undo_folder) { StartPages.update(it, folderId) { page -> StartEntries.release(page, folderId) } }

    fun removeFromFolder(folderId: String, childId: String) =
        updatePages(R.string.undo_folder) { StartPages.update(it, folderId) { page -> StartEntries.removeFromFolder(page, folderId, childId) } }

    /** Writes [title] above the tile or folder [id] as the title of the group it starts; blank takes the title away. */
    fun setGroupTitle(id: String, title: String) =
        updatePages(R.string.undo_changed) { StartPages.update(it, id) { page -> StartEntries.setGroup(page, id, title) } }

    fun renameFolder(folderId: String, name: String) =
        updatePages { StartPages.update(it, folderId) { page -> StartEntries.rename(page, folderId, name) } }

    /** Returns false (and tells the user) when the app could not be opened. */
    fun launch(item: AppItem, sourceBounds: Rect? = null, growFrom: Rect? = null, anchor: android.view.View? = null, original: Boolean = false, window: LaunchAnimation = LaunchAnimation.Turnstile): Boolean {
        item.packageName?.let { LockAccessibilityService.opening(it) }
        val opened = apps.launch(item, sourceBounds, growFrom, anchor, original, window)
        if (opened) {
            // A contact, a setting or a web search found by the search is not an app of the list.
            if (!item.id.startsWith("search:")) {
                _recents.value = RecentApps.record(_recents.value, item.id)
                store.recentApps = _recents.value
                _usage.value = AppUsage.record(_usage.value, item.id)
                store.appUsage = _usage.value
                if (_settings.value.startAutoOrder && !_settings.value.freeLayout) updatePages { StartPages.update(it, item.id) { page -> StartEntries.toFront(page, item.id) } }
                // Opening the app clears its notifications, and the number on its tile with them.
                val target = item.launch
                val opened = (target as? Launch.Activity)?.component?.packageName ?: item.packageName
                if (opened != null) NotificationHub.appOpened(opened)
            }
        } else {
            MetroToast.show(getApplication(), R.string.launch_failed)
        }
        return opened
    }

    fun uninstall(item: AppItem) {
        apps.uninstall(item)
    }

    private fun scheduleReload(packages: List<String>) {
        changedPackages += packages
        scheduleReload()
    }

    private fun scheduleReload() {
        // Apps update all day, each with a handful of events; the whole list is not read again at every one of them
        // with another app in front or the screen off, only once when the launcher is back.
        if (!packageEvents.request(onScreen = listening)) return
        reloadJob?.cancel()
        reloadJob = viewModelScope.launch {
            delay(RELOAD_DEBOUNCE_MS) // an install fires several package events in a row
            reload()
        }
    }

    private fun reloadApps() {
        reloadJob?.cancel()
        reloadJob = viewModelScope.launch { reload() }
    }

    private suspend fun reload() {
        val changed = changedPackages.toSet().also { changedPackages.removeAll(it) }
        val list = withContext(Dispatchers.Default) {
            val began = System.nanoTime()
            apps.load().also { PerfJournal.note("apps.load", (System.nanoTime() - began) / 1_000_000, "apps=${it.size}") }
        }
        // Package events say which apps changed: only their icons are read again. A reload for another reason (the language, the gallery app) drops them all.
        if (changed.isEmpty() || Locale.getDefault() != loadedLocale) {
            icons.clear()
        } else {
            icons.evict((appItems + list).filter { it.packageName in changed }.mapTo(HashSet()) { it.id })
        }
        loadedLocale = Locale.getDefault()
        // An app came or went: a pack among them that is gone puts the icons of the apps back at once (a soft restart of the icons), not at the next throttled look.
        refreshIconPacks()
        appItems = list
        rebuildItems()
        syncTiles(_items.value)
        appsLoaded = true
    }

    /**
     * The first frame of Start from [StartCache]: the apps of the last load and the live values, in place of the wait for the list of apps. The tiles
     * come from the settings, as ever. With no cache, an old one, a damaged one, or a pinned app that it does not know, nothing is done and the first
     * frame waits for the load as before. Nothing is pruned or saved here: the load that follows does it, against the real list.
     */
    private fun restoreStart() {
        val saved = store.loadPages()?.takeIf { store.miniAppsMigrated } ?: return
        val cache = StartCache.read(getApplication<Application>().cacheDir, versionCode, Locale.getDefault().toLanguageTag(), android.os.Process.myUserHandle()) ?: return
        val pages = StartPages.resize(saved, _settings.value.startPages)
        val known = (cache.apps + _shortcuts.value.map { it.toItem(shortcutStore.photoPath(it.photoFile)) }).mapTo(HashSet()) { it.id }
        if (StartPages.prune(pages, known) != pages) return
        appItems = cache.apps
        loadedLocale = Locale.getDefault()
        rebuildItems()
        _pages.value = pages
        val now = System.currentTimeMillis()
        _live.update {
            it.copy(
                nextEvent = cache.live.nextEvent?.takeUnless { e -> e.isOver(now) },
                events = cache.live.events.filterNot { e -> e.isOver(now) },
                missedCalls = cache.live.missedCalls, unreadMail = cache.live.unreadMail, todo = cache.live.todo, nextAlarm = cache.live.nextAlarm,
            )
        }
    }

    /** Writes the cache a few seconds after the apps or the live values changed (not at every change), once the real list is known. */
    private fun keepStartCache() {
        viewModelScope.launch {
            combine(_items, _live.map { StartLive(it.nextEvent, it.events, it.missedCalls, it.unreadMail, it.todo, it.nextAlarm) }.distinctUntilChanged()) { _, live -> live }
                .collectLatest { live ->
                    delay(START_CACHE_DELAY_MS)
                    if (!appsLoaded) return@collectLatest
                    val snapshot = StartSnapshot(appItems, live)
                    withContext(Dispatchers.IO) { StartCache.write(getApplication<Application>().cacheDir, snapshot, versionCode, Locale.getDefault().toLanguageTag()) }
                }
        }
    }

    /** Apps first, then the shortcuts: the list every screen reads. */
    private fun rebuildItems() {
        _items.value = AppLabels.apply(appItems, _settings.value.appLabels) +
            _shortcuts.value.map { it.toItem(shortcutStore.photoPath(it.photoFile)) }
    }

    /** The shortcuts [item] offers on a long press, up to [AppShortcuts.SHOWN]; none while another launcher is the home app. */
    fun shortcutsOf(item: AppItem): List<AppShortcut> = appShortcuts.of(item)

    /** Blocking (one call to the system for each app): the names of the shortcuts of every app that has some, by app id, to find the app by them. */
    fun shortcutNames(items: List<AppItem>): Map<String, List<String>> =
        items.mapNotNull { item -> appShortcuts.of(item, limit = SHORTCUT_NAMES).map { it.label }.takeIf { it.isNotEmpty() }?.let { item.id to it } }.toMap()

    fun startShortcut(shortcut: AppShortcut) {
        if (!appShortcuts.start(shortcut)) tell(R.string.launch_failed)
    }

    /** The "app info" screen of Android for [item], where the permissions, the storage and the notifications are. */
    /** The app's page in the store app, or on the web when the phone has no store app. */
    fun openInStore(item: AppItem) {
        val pkg = item.packageName ?: return
        val app = getApplication<Application>()
        val pages = listOfNotNull(AppLinks.storeUri(pkg), AppLinks.webUrl(pkg))
        val opened = pages.any { page ->
            runCatching { app.startActivity(Intent(Intent.ACTION_VIEW, page.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        }
        if (!opened) tell(R.string.launch_failed)
    }

    /** Opens the share sheet with the name of the app and the link of its page. */
    fun shareApp(item: AppItem) {
        val pkg = item.packageName ?: return
        val text = AppLinks.shareText(item.label, pkg) ?: return
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        val opened = runCatching {
            getApplication<Application>().startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
        if (!opened) tell(R.string.launch_failed)
    }

    fun openAppInfo(item: AppItem) {
        val pkg = item.packageName ?: return
        if (apps.appInfo(item)) return
        val opened = runCatching {
            getApplication<Application>().startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.isSuccess
        if (!opened) tell(R.string.launch_failed)
    }

    /** Adds a shortcut and pins its tile at the end of Start screen [page], in [size] if one is given. */
    fun addShortcut(shortcut: ShortcutDef, page: Int = 0, size: TileSize? = null) {
        _shortcuts.value = _shortcuts.value.filter { it.id != shortcut.id } + shortcut
        shortcutStore.save(_shortcuts.value)
        rebuildItems()
        updatePages { pages ->
            val pinned = StartPages.pin(pages, shortcut.id, page)
            if (size == null) pinned else StartPages.update(pinned, shortcut.id) { StartEntries.setSize(it, shortcut.id, size) }
        }
    }

    /** Puts a widget that Android has bound to [appWidgetId] on Start. */
    fun addWidget(appWidgetId: Int, provider: WidgetProvider, page: Int, size: TileSize) {
        val id = "shortcut:widget:$appWidgetId"
        addShortcut(
            ShortcutDef(
                id = id, kind = ShortcutKind.Widget, label = provider.label.ifBlank { provider.appLabel },
                widgetProvider = provider.component.flattenToString(), widgetId = appWidgetId,
            ),
            page, size,
        )
    }

    fun removeShortcut(id: String) {
        val removed = _shortcuts.value.firstOrNull { it.id == id } ?: return
        // A widget gives its place back to Android at once, so it cannot be put back; the others can.
        if (removed.kind == ShortcutKind.Widget) clearUndo() else rememberForUndo(R.string.undo_removed)
        _shortcuts.value = _shortcuts.value.filter { it.id != id }
        shortcutStore.save(_shortcuts.value)
        shortcutStore.deletePhoto(removed.photoFile)
        if (removed.kind == ShortcutKind.Widget) widgets.delete(removed.widgetId)
        if (removed.kind == ShortcutKind.Info) {
            com.metrowin.launcher.model.InfoConfig.decode(removed.text).widget.takeIf { it != 0 }?.let { widgets.delete(it) }
            InfoBrief.schedule(getApplication(), removed.id, -1)
            com.metrowin.launcher.data.InfoTileState.forget(removed.id)
        }
        if (removed.kind == ShortcutKind.Timer) Alerts.cancelTimer(getApplication(), removed.id)
        rebuildItems()
        updatePages { StartPages.unpin(it, id) }
    }

    /** Pins the contact the picker returned, with its photo, at the end of Start screen [page]. */
    fun pinContact(uri: Uri, page: Int) {
        viewModelScope.launch {
            val picked = withContext(Dispatchers.IO) { ContactReader(getApplication()).read(uri) }
            if (picked == null) {
                tell(R.string.contact_failed)
                return@launch
            }
            val id = ShortcutDef.newId(ShortcutKind.Contact, picked.lookupUri)
            val photo = picked.photoJpeg?.let { shortcutStore.savePhoto(id, it) }
            addShortcut(ShortcutDef(id, ShortcutKind.Contact, picked.name, picked.lookupUri, photoFile = photo), page)
        }
    }

    /**
     * Keeps on Start what a mini app asked for: a note ([MiniLink] address) or a contact (its lookup address, read for the name and the photo).
     * A note already there is not pinned twice.
     */
    /** Pins a tile that turns the photos of one album of the phone (an info tile with only the photos face, its album chosen), named like the album. */
    fun pinAlbum(bucketId: String, name: String) {
        val id = ShortcutDef.newId(ShortcutKind.Info, "info")
        val config = com.metrowin.launcher.model.InfoConfig(parts = listOf(com.metrowin.launcher.model.InfoPart.Photos), album = bucketId, albumName = name)
        addShortcut(ShortcutDef(id, ShortcutKind.Info, name.ifBlank { getApplication<Application>().getString(R.string.info_default_label) }, text = config.encode()), 0, TileSize.Medium)
        tell(R.string.pin_done)
    }

    fun pinFromApp(uri: String, label: String, photoOf: String? = null, page: Int = 0) {
        val kind = MiniLink.parse(uri)?.first
        val dial = PhoneCalls.numberOf(uri)
        if (dial != null) {
            // A speed dial asked by the People hub: the name, the number and (when there is one) the contact whose photo goes on the tile.
            viewModelScope.launch {
                val photo = photoOf?.let { withContext(Dispatchers.IO) { ContactReader(getApplication()).photoOf(it) } }
                tell(if (putSpeedDial(label, dial, photo, 0)) R.string.pin_done else R.string.pin_already)
            }
        } else if (kind == MiniLink.NOTE || kind == MiniLink.FDROID || kind == MiniLink.FDROID_LIST || MiniLink.isHub(uri)) {
            val shortcut = if (MiniLink.isHub(uri)) ShortcutKind.HubLink else if (kind == MiniLink.NOTE) ShortcutKind.NoteLink else ShortcutKind.FdroidLink
            val done = _shortcuts.value.none { it.kind == shortcut && it.uri == uri }
            if (done) addShortcut(ShortcutDef(ShortcutDef.newId(shortcut, uri), shortcut, label, uri), page)
            tell(if (done) R.string.pin_done else R.string.pin_already)
        } else if (uri.startsWith("content://")) {
            if (_shortcuts.value.any { it.kind == ShortcutKind.Contact && it.uri == uri }) tell(R.string.pin_already)
            else { pinContact(uri.toUri(), 0); tell(R.string.pin_done) }
        }
    }

    /** Pins a speed dial: the number the picker returned (a row of the phone table), with the photo of its contact. */
    fun pinSpeedDial(uri: Uri, page: Int) {
        viewModelScope.launch {
            val picked = withContext(Dispatchers.IO) { ContactReader(getApplication()).readNumber(uri) }
            if (picked == null) {
                tell(R.string.speed_dial_failed)
                return@launch
            }
            if (!putSpeedDial(picked.name, picked.number, picked.photoJpeg, page)) tell(R.string.pin_already)
        }
    }

    /** Puts the speed dial tile of [number] on Start page [page]; false (and nothing pinned) when that number has one already. */
    private fun putSpeedDial(name: String, number: String, photoJpeg: ByteArray?, page: Int): Boolean {
        val address = PhoneCalls.address(number)
        if (_shortcuts.value.any { it.kind == ShortcutKind.Call && it.uri == address }) return false
        val id = ShortcutDef.newId(ShortcutKind.Call, number)
        val photo = photoJpeg?.let { shortcutStore.savePhoto(id, it) }
        addShortcut(ShortcutDef(id, ShortcutKind.Call, name, address, photoFile = photo), page)
        return true
    }

    /** Pins a screen of the Android settings. */
    fun pinSetting(def: SystemSettingDef, page: Int) {
        val label = getApplication<Application>().getString(def.label)
        addShortcut(ShortcutDef(ShortcutDef.newId(ShortcutKind.Setting, def.id), ShortcutKind.Setting, label, def.action), page)
    }

    /** Pins an empty note and gives back its id, so the editor can open on it. */
    fun addNote(page: Int): String {
        val id = ShortcutDef.newId(ShortcutKind.Note, "note")
        addShortcut(
            ShortcutDef(id, ShortcutKind.Note, getApplication<Application>().getString(R.string.note_default_label)),
            page, TileSize.Medium,
        )
        return id
    }

    fun saveNote(id: String, text: String) = updateShortcut(id) { it.copy(text = text.trim()) }

    /** Pins a countdown to [epochDay] and gives back its id. */
    fun addCountdown(title: String, epochDay: Long, page: Int): String {
        val id = ShortcutDef.newId(ShortcutKind.Countdown, title)
        val label = title.trim().ifEmpty { getApplication<Application>().getString(R.string.countdown_default_label) }
        addShortcut(ShortcutDef(id, ShortcutKind.Countdown, label, epochDay = epochDay), page, TileSize.Medium)
        return id
    }

    fun saveCountdown(id: String, title: String, epochDay: Long) = updateShortcut(id) {
        it.copy(label = title.trim().ifEmpty { getApplication<Application>().getString(R.string.countdown_default_label) }, epochDay = epochDay)
    }

    /** Pins a counter at zero and gives back its id. */
    fun addCounter(page: Int): String {
        val id = ShortcutDef.newId(ShortcutKind.Counter, "counter")
        addShortcut(ShortcutDef(id, ShortcutKind.Counter, getApplication<Application>().getString(R.string.counter_default_label)), page, TileSize.Medium)
        return id
    }

    /** One more or one less on a counter, never below zero. */
    fun countStep(id: String, delta: Int) = updateShortcut(id) { it.copy(number = (it.number + delta).coerceIn(0L, MAX_COUNT)) }

    /** The name of a counter (blank gives the default one back), and its count back to zero when [reset]. */
    fun saveCounter(id: String, name: String, reset: Boolean) = updateShortcut(id) {
        it.copy(
            label = name.trim().ifEmpty { getApplication<Application>().getString(R.string.counter_default_label) },
            number = if (reset) 0L else it.number,
        )
    }

    /** Pins an empty list of things to do and gives back its id. */
    fun addChecklist(page: Int): String {
        val id = ShortcutDef.newId(ShortcutKind.Checklist, "list")
        addShortcut(ShortcutDef(id, ShortcutKind.Checklist, getApplication<Application>().getString(R.string.checklist_default_label)), page, TileSize.Medium)
        return id
    }

    fun saveChecklist(id: String, raw: String) = updateShortcut(id) { it.copy(text = raw) }

    /** Pins an info tile that shows the time, the next events and the photos in turn, and gives back its id (its choice opens at once). */
    fun addInfo(page: Int): String {
        val id = ShortcutDef.newId(ShortcutKind.Info, "info")
        addShortcut(
            ShortcutDef(id, ShortcutKind.Info, getApplication<Application>().getString(R.string.info_default_label), text = com.metrowin.launcher.model.InfoConfig().encode()),
            page, TileSize.Wide,
        )
        return id
    }

    fun saveInfo(id: String, config: com.metrowin.launcher.model.InfoConfig) {
        val old = _shortcuts.value.firstOrNull { it.id == id }?.text?.let(com.metrowin.launcher.model.InfoConfig::decode)
        updateShortcut(id) { it.copy(text = config.encode()) }
        // A widget the tile gave up goes back to Android.
        if (old != null && old.widget != 0 && old.widget != config.widget) widgets.delete(old.widget)
        InfoBrief.schedule(getApplication(), id, config.briefHour)
        // What the tile asks for may have changed: its photos, its calendars, its city.
        refreshLive()
        refreshExtras()
    }

    /** The widget Android bound for the face of an info tile (the face is put on). */
    fun setInfoWidget(id: String, appWidgetId: Int) {
        val config = _shortcuts.value.firstOrNull { it.id == id }?.text?.let(com.metrowin.launcher.model.InfoConfig::decode) ?: return
        saveInfo(id, config.copy(widget = appWidgetId, parts = if (com.metrowin.launcher.model.InfoPart.Widget in config.parts) config.parts else config.parts + com.metrowin.launcher.model.InfoPart.Widget))
    }

    /** Pins the time in [city]. */
    fun addWorldClock(city: City, page: Int) =
        addShortcut(ShortcutDef(ShortcutDef.newId(ShortcutKind.WorldClock, city.zone), ShortcutKind.WorldClock, city.name, city.zone), page, TileSize.Medium)

    fun addMoon(page: Int) = addShortcut(
        ShortcutDef(ShortcutDef.newId(ShortcutKind.Moon, "moon"), ShortcutKind.Moon, getApplication<Application>().getString(R.string.moon_default_label)),
        page, TileSize.Medium,
    )

    fun addBirthdays(page: Int) = addShortcut(
        ShortcutDef(ShortcutDef.newId(ShortcutKind.Birthdays, "birthdays"), ShortcutKind.Birthdays, getApplication<Application>().getString(R.string.birthdays_default_label)),
        page, TileSize.Wide,
    )

    // --- the tiles that need a choice or keep a state of their own

    /** Pins a place: a name and an address; a touch starts the navigation there. False when there is no address. */
    fun addPlace(name: String, address: String, page: Int): Boolean {
        val clean = Places.clean(address) ?: return false
        val label = Places.nameFor(name, clean).ifBlank { getApplication<Application>().getString(R.string.place_default_label) }
        addShortcut(ShortcutDef(ShortcutDef.newId(ShortcutKind.Place, clean), ShortcutKind.Place, label, clean), page, TileSize.Medium)
        return true
    }

    /** The albums of photos to choose from (needs the permission to read photos). */
    suspend fun albums(): List<AlbumInfo> = withContext(Dispatchers.IO) { collections.albums() }

    /** The groups of contacts to choose from (needs the permission to read contacts). */
    suspend fun groups(): List<GroupInfo> = withContext(Dispatchers.IO) { collections.groups() }

    /** Pins an album as a Cycle tile: its photos fade into one another. */
    fun addAlbum(album: AlbumInfo, page: Int) {
        val id = ShortcutDef.newId(ShortcutKind.Album, album.id)
        addShortcut(ShortcutDef(id, ShortcutKind.Album, album.name, album.id), page, TileSize.Medium)
        setStyle(id, TileStyle.Cycle)
    }

    /** Pins a group of contacts: the faces of its people, one after the other. */
    fun addGroup(group: GroupInfo, page: Int) =
        addShortcut(ShortcutDef(ShortcutDef.newId(ShortcutKind.Group, group.id.toString()), ShortcutKind.Group, group.name, group.id.toString()), page, TileSize.Medium)

    fun addNews(page: Int) = addShortcut(
        ShortcutDef(ShortcutDef.newId(ShortcutKind.News, "news"), ShortcutKind.News, getApplication<Application>().getString(R.string.news_default_label)),
        page, TileSize.Wide,
    )

    fun addFinance(page: Int) = addShortcut(
        ShortcutDef(ShortcutDef.newId(ShortcutKind.Finance, "finance"), ShortcutKind.Finance, getApplication<Application>().getString(R.string.finance_default_label)),
        page, TileSize.Medium,
    )

    fun addDialGrid(page: Int) = addShortcut(
        ShortcutDef(ShortcutDef.newId(ShortcutKind.DialGrid, "dialgrid"), ShortcutKind.DialGrid, getApplication<Application>().getString(R.string.dialgrid_default_label)),
        page, TileSize.Medium,
    )

    fun addPeopleHub(page: Int) = addShortcut(
        ShortcutDef(ShortcutDef.newId(ShortcutKind.PeopleHub, "peoplehub"), ShortcutKind.PeopleHub, getApplication<Application>().getString(R.string.peoplehub_default_label)),
        page, TileSize.Medium,
    )

    fun addRemindersTile(page: Int) = addShortcut(
        ShortcutDef(ShortcutDef.newId(ShortcutKind.Reminders, "reminders"), ShortcutKind.Reminders, getApplication<Application>().getString(R.string.reminders_default_label)),
        page, TileSize.Medium,
    )

    // --- steps, recorder, camera, wallet, where am I

    private fun addTile(kind: ShortcutKind, @androidx.annotation.StringRes label: Int, page: Int, size: TileSize = TileSize.Medium) =
        addShortcut(ShortcutDef(ShortcutDef.newId(kind, kind.code), kind, getApplication<Application>().getString(label)), page, size)

    fun addSteps(page: Int) = addTile(ShortcutKind.Steps, R.string.steps_default_label, page)
    fun addAppsRecap(page: Int) = addTile(ShortcutKind.AppsRecap, R.string.add_appsrecap, page)
    fun addBatteryGraph(page: Int) = addTile(ShortcutKind.BatteryGraph, R.string.add_batterygraph, page)
    fun addDataUse(page: Int) = addTile(ShortcutKind.DataUse, R.string.add_datause, page)
    fun addMemoryUse(page: Int) = addTile(ShortcutKind.MemoryUse, R.string.add_memoryuse, page)
    fun addSystemMonitor(page: Int) = addTile(ShortcutKind.SystemMonitor, R.string.add_systemmonitor, page)
    fun addRecorder(page: Int) = addTile(ShortcutKind.Recorder, R.string.recorder_default_label, page)
    fun addCamera(page: Int) = addTile(ShortcutKind.Camera, R.string.camera_default_label, page)
    fun addWallet(page: Int) = addTile(ShortcutKind.Wallet, R.string.wallet_default_label, page)
    fun addWhereAmI(page: Int) = addTile(ShortcutKind.WhereAmI, R.string.whereami_default_label, page)
    fun addParking(page: Int) = addTile(ShortcutKind.Parking, R.string.parking_default_label, page)
    fun addAnalogClock(page: Int) = addTile(ShortcutKind.AnalogClock, R.string.analogclock_default_label, page)
    fun addSun(page: Int) = addTile(ShortcutKind.Sun, R.string.sun_default_label, page)
    fun addWeatherPlus(page: Int) = addTile(ShortcutKind.WeatherPlus, R.string.weatherplus_default_label, page, TileSize.Wide)

    /** Keeps the switch [action] of the Action Center on Start as a small tile. */
    fun addToggle(action: QuickAction, page: Int) = addShortcut(
        ShortcutDef(ShortcutDef.newId(ShortcutKind.Toggle, action.id), ShortcutKind.Toggle, getApplication<Application>().getString(action.label), action.id),
        page, TileSize.Small,
    )

    private val walletStore = WalletStore(application)
    private val _wallet = MutableStateFlow(walletStore.load())
    val wallet: StateFlow<List<WalletCard>> = _wallet.asStateFlow()

    /** Keeps a card; false when the name is empty, the code cannot be drawn as a barcode or the wallet is full. */
    fun addCard(name: String, code: String): Boolean {
        val clean = name.trim()
        val digits = code.trim()
        if (clean.isEmpty() || !Code128.valid(digits) || _wallet.value.size >= WalletStore.MAX_CARDS) return false
        saveWallet(_wallet.value + WalletCard("card:" + System.nanoTime().toString(36), clean, digits))
        return true
    }

    fun removeCard(id: String) = saveWallet(_wallet.value.filter { it.id != id })

    private fun saveWallet(cards: List<WalletCard>) {
        _wallet.value = cards
        walletStore.save(cards)
        setExtras { it.copy(cards = cards.size) }
    }

    private val recordings = Recordings(application)
    private val parkedCarStore = ParkedCarStore(application)
    private var extrasJob: Job? = null

    private fun setExtras(change: (TileExtras) -> TileExtras) = _live.update { it.copy(extras = change(it.extras)) }

    /** Keeps where the phone is as the place of the car; null when the place could not be found. */
    suspend fun parkHere(): ParkedCar? {
        val here = withContext(Dispatchers.IO) { PlaceFinder.find(getApplication()) } ?: return null
        val car = ParkedCar(here.latitude, here.longitude, here.address, System.currentTimeMillis())
        parkedCarStore.save(car)
        setExtras { it.copy(parked = car) }
        return car
    }

    fun forgetCar() {
        parkedCarStore.save(null)
        setExtras { it.copy(parked = null) }
    }

    /** Where the phone is, found now and kept for the tile that shows it. */
    suspend fun locate(): WhereAmI? {
        val here = withContext(Dispatchers.IO) { PlaceFinder.find(getApplication()) }
        here?.address?.let { street -> setExtras { it.copy(place = street) } }
        return here
    }

    /**
     * Reads what the steps, place, recorder, wallet, person and site tiles on Start show. Only the tiles that are pinned cost anything:
     * the step sensor and the position are asked once, and the pages of the sites only while the launcher is on screen.
     */
    fun refreshExtras(force: Boolean = false) {
        val app = getApplication<Application>()
        val pinned = StartPages.pinnedIds(_pages.value)
        val tiles = _items.value.filter { it.id in pinned }
        val kinds = tiles.mapNotNull { it.data }
        // The faces of an info tile ask for the same things as the tiles that are only that face.
        val infoParts = kinds.filterIsInstance<TileData.Info>().flatMap { it.config.everyPart() }.toSet()
        val sites = tiles.filter { it.data is TileData.Site }
        // The speed dials that show the calls missed and texts unread of their person, when the People option is on (see PeoplePrefs.tileNumbers).
        val people = if (com.metrowin.launcher.people.PeoplePrefs(app).tileNumbers) tiles.mapNotNull { t -> ((t.launch as? Launch.Link)?.uri?.let(PhoneCalls::numberOf))?.let { t.id to it } } else emptyList()
        val hubs = tiles.filter { it.data is TileData.Hub }
        setExtras { old ->
            old.copy(
                links = old.links.filterKeys { id -> hubs.any { it.id == id } || people.any { it.first == id } },
                cards = if (kinds.any { it is TileData.Wallet }) _wallet.value.size else 0,
                recordings = if (kinds.any { it is TileData.Recorder }) recordings.list().size else 0,
                battery = if (kinds.any { it is TileData.BatteryGraph } || InfoPart.BatteryGraph in infoParts) _battery.value else null,
                usageAllowed = UsageAccess.granted(app),
                parked = if (kinds.any { it is TileData.Parking } || InfoPart.Parking in infoParts) parkedCarStore.load() else null,
                sites = old.sites.filterKeys { id -> sites.any { it.id == id } },
                toggles = kinds.filterIsInstance<TileData.Toggle>().mapNotNull { tile ->
                    QuickAction.fromId(tile.action)?.let { action -> quickActions.isOn(action)?.let { tile.action to it } }
                }.toMap(),
            )
        }
        // A read that is on its way is not cut short by the next return to Start: its throttle slot is already used.
        if (!force && extrasJob?.isActive == true) return
        extrasJob?.cancel()
        extrasJob = viewModelScope.launch {
            if ((kinds.any { it is TileData.Steps } || InfoPart.Steps in infoParts) && (force || throttle.due("extra:steps", 60_000L))) {
                Steps.read(app)?.let { n -> setExtras { it.copy(steps = n, stepDays = Steps.history(app)) } }
            }
            if (kinds.any { it is TileData.WhereAmI } && (force || throttle.due("extra:where", 15 * 60_000L))) {
                locate()
            }
            // These three read what the usage access gives: the slot of the throttle depends on it, so giving the access shows at the next return to Start.
            val allowed = UsageAccess.granted(app)
            if ((kinds.any { it is TileData.AppsRecap } || InfoPart.AppsUsed in infoParts) && (force || throttle.due("extra:apps:$allowed", 5 * 60_000L))) {
                val stats = withContext(Dispatchers.IO) { AppStats.read(app, _items.value) }
                setExtras { it.copy(apps = stats) }
            }
            if ((kinds.any { it is TileData.DataUse } || InfoPart.DataUse in infoParts) && (force || throttle.due("extra:data:$allowed", 5 * 60_000L))) {
                val usage = withContext(Dispatchers.IO) { DataStats.read(app) }
                setExtras { it.copy(dataUsage = usage) }
            }
            if (kinds.any { it is TileData.MemoryUse } && (force || throttle.due("extra:memory:$allowed", 10 * 60_000L))) {
                val memory = withContext(Dispatchers.IO) { MemoryStats.read(app) }
                setExtras { it.copy(memory = memory) }
            }
            // The number of each hub shortcut (open things, unread, percent): one read at a time, at most once a minute for each.
            hubs.forEach { hub ->
                if (force || throttle.due("extra:hub:${hub.id}", 60_000L)) {
                    withContext(Dispatchers.IO) { runCatching { HubLinks.count(app, (hub.data as TileData.Hub).uri) }.getOrNull() }
                        ?.let { n -> setExtras { it.copy(links = it.links + (hub.id to n)) } }
                }
            }
            people.forEach { (id, number) ->
                if (force || throttle.due("extra:person:$id", 60_000L)) {
                    val n = withContext(Dispatchers.IO) { runCatching { HubLinks.personCount(app, number) }.getOrDefault(0) }
                    setExtras { it.copy(links = it.links + (id to n)) }
                }
            }
            val retry = PowerPolicy.feedRetryMs(powerSaving.value)
            sites.forEach { site ->
                val url = (site.data as TileData.Site).url
                if (force || throttle.due("extra:site:${site.id}", retry)) {
                    withContext(Dispatchers.IO) { SiteHeadlines.latest(url) }?.let { news -> setExtras { it.copy(sites = it.sites + (site.id to news)) } }
                }
            }
        }
    }

    // --- timer and stopwatch: see [ClockTilesController]

    private val clocks = ClockTilesController(getApplication(), { _shortcuts.value }, { def, page, size -> addShortcut(def, page, size) }, ::updateShortcut)

    fun addTimer(page: Int): String = clocks.addTimer(page)

    fun timerStart(id: String) = clocks.timerStart(id)

    fun timerPause(id: String) = clocks.timerPause(id)

    fun timerReset(id: String) = clocks.timerReset(id)

    fun timerLength(id: String, millis: Long) = clocks.timerLength(id, millis)

    fun timerAdd(id: String, millis: Long) = clocks.timerAdd(id, millis)

    fun addStopwatch(page: Int): String = clocks.addStopwatch(page)

    fun stopwatchStart(id: String) = clocks.stopwatchStart(id)

    fun stopwatchStop(id: String) = clocks.stopwatchStop(id)

    fun stopwatchLap(id: String) = clocks.stopwatchLap(id)

    fun stopwatchReset(id: String) = clocks.stopwatchReset(id)

    // --- reminders

    /** The reminders, in the order they were made (see [Reminders] for the order of the list). */
    val reminders: StateFlow<List<Reminder>> = _live.map { it.reminders }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.Eagerly, _live.value.reminders)

    /** Makes a reminder for [at] and sets its alarm. False when there is no text. */
    fun addReminder(text: String, at: Long): Boolean {
        val before = _live.value.reminders
        val after = Reminders.add(before, text, at)
        val added = after.firstOrNull { it.id == Reminders.nextId(before) } ?: return false
        saveReminders(after)
        Alerts.scheduleReminder(getApplication(), added)
        return true
    }

    fun completeReminder(id: Long) {
        saveReminders(Reminders.complete(_live.value.reminders, id))
        Alerts.cancelReminder(getApplication(), id)
    }

    fun removeReminder(id: Long) {
        saveReminders(Reminders.remove(_live.value.reminders, id))
        Alerts.cancelReminder(getApplication(), id)
    }

    fun clearDoneReminders() = saveReminders(Reminders.clearDone(_live.value.reminders))

    private fun saveReminders(list: List<Reminder>) {
        reminderStore.save(list)
        _live.update { it.copy(reminders = list) }
    }

    /** Whether Android lets the launcher ring a reminder to the minute. */
    fun canScheduleExactAlarms() = Alerts.canScheduleExact(getApplication())

    /** The screen of Android where the user lets the launcher set exact alarms (Android 12 and later). */
    fun openExactAlarmAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            startIntent(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.fromParts("package", getApplication<Application>().packageName, null)))
        }
    }

    // --- the people: favourites, recent calls

    suspend fun favourites(): List<Favourite> = withContext(Dispatchers.IO) { people.favourites() }

    /** Adds or removes a person of the speed dial page; false when the added one has no number and so cannot be shown. */
    suspend fun setQuickDial(lookupUri: String, on: Boolean): Boolean = withContext(Dispatchers.IO) {
        val key = people.lookupKeyOf(lookupUri) ?: return@withContext false
        com.metrowin.launcher.people.PeoplePrefs(getApplication<Application>()).setQuickDial(lookupUri, key, on)
        !on || people.favourites().any { people.lookupKeyOf(it.lookupUri) == key }
    }

    suspend fun recentCalls(): List<RecentCall> = withContext(Dispatchers.IO) { people.recentCalls() }

    // --- the volume keys: a panel over the launcher for what is sounding now: see [VolumeHudController]

    private val volumeHudCtl = VolumeHudController(application) { _settings.value.volumePanel }

    /** The volume panel, or null while it is away. It goes by itself (see VolumeHudPanel) and with the launcher leaving the screen. */
    val volumeHud: StateFlow<VolumeHud?> = volumeHudCtl.volumeHud

    fun onVolumeKey(raise: Boolean): Boolean = volumeHudCtl.onVolumeKey(raise)

    fun setVolume(row: VolumeRow, fraction: Float) = volumeHudCtl.setVolume(row, fraction)

    fun toggleRinger() = volumeHudCtl.toggleRinger()

    fun toggleVolumeHud() = volumeHudCtl.toggleVolumeHud()

    fun dismissVolumeHud() = volumeHudCtl.dismissVolumeHud()

    /** The gallery app, for a touch on an album tile. */
    fun openGallery() = startIntent(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_GALLERY))

    /** The contacts app, for a touch on a group tile. */
    fun openContacts() = startIntent(Intent(Intent.ACTION_VIEW, android.provider.ContactsContract.Contacts.CONTENT_URI))

    /** Opens a web page (a headline, a quote) in the browser. */
    fun openUrl(address: String) = startIntent(Intent(Intent.ACTION_VIEW, address.toUri()))

    /** The headlines and the quotes read again, now (the refresh button of their pages). */
    fun refreshFeedsNow() = refreshFeeds(force = true)

    /** Puts a shortcut of an app on Start (the app's icon, its name, and the shortcut as what it opens). */
    fun pinAppShortcut(shortcut: AppShortcut, page: Int) {
        val serial = getApplication<Application>().getSystemService(android.os.UserManager::class.java).getSerialNumberForUser(shortcut.user)
        val uri = ShortcutDef.appShortcutUri(shortcut.packageName, serial, shortcut.id)
        addShortcut(ShortcutDef(ShortcutDef.newId(ShortcutKind.AppShortcut, uri), ShortcutKind.AppShortcut, shortcut.label, uri), page, TileSize.Medium)
    }

    /**
     * Start as it was when the launcher was installed: the first tiles of the default layout, and everything the user pinned
     * that is not an app (contacts, sites, notes, widgets…) taken away. Undo brings it all back except the widgets, which give
     * their place back to Android at once.
     */
    fun resetStart() {
        rememberForUndo(R.string.undo_reset)
        _shortcuts.value.forEach { shortcut ->
            shortcutStore.deletePhoto(shortcut.photoFile)
            if (shortcut.kind == ShortcutKind.Timer) Alerts.cancelTimer(getApplication(), shortcut.id)
            if (shortcut.kind == ShortcutKind.Widget) widgets.delete(shortcut.widgetId)
        }
        _shortcuts.value = emptyList()
        shortcutStore.save(emptyList())
        rebuildItems()
        val screens = _settings.value.startPages.coerceAtLeast(1)
        var fresh = listOf<List<StartEntry>>(DefaultStart.build(_items.value)) + List(screens - 1) { emptyList() }
        // MetroGram is part of the Start a new user gets.
        if (_items.value.any { it.id == metroGramTile }) fresh = StartPages.pin(fresh, metroGramTile, 0)
        _pages.value = fresh
        store.landscapePages = null
        store.savePages(fresh)
    }

    private fun updateShortcut(id: String, change: (ShortcutDef) -> ShortcutDef) {
        if (_shortcuts.value.none { it.id == id }) return
        _shortcuts.value = _shortcuts.value.map { if (it.id == id) change(it) else it }
        shortcutStore.save(_shortcuts.value)
        rebuildItems()
    }

    /** Pins a web page. False when [address] is not a web address. */
    fun pinSite(title: String, address: String, page: Int): Boolean {
        val url = SiteInput.normalize(address) ?: return false
        val label = title.trim().ifEmpty { SiteInput.suggestedTitle(url) }
        addShortcut(ShortcutDef(ShortcutDef.newId(ShortcutKind.Site, url), ShortcutKind.Site, label, url), page)
        return true
    }

    /** A tile that opens these apps together (tablets). */
    fun pinApps(label: String, components: List<String>, page: Int) {
        val uri = MiniLink.apps(components)
        addShortcut(ShortcutDef(ShortcutDef.newId(ShortcutKind.HubLink, uri), ShortcutKind.HubLink, label, uri), page)
    }

    /** What the layout is now, as a backup file would hold it. */
    fun currentBackup(withWallet: Boolean = false) =
        LayoutBackup(
            // With separate layouts the upright one is the layout of the file, whatever is on screen.
            if (store.landscapeActive) store.portraitPages ?: _pages.value else _pages.value,
            _shortcuts.value, _settings.value, BackupExtrasStore.read(getApplication(), withWallet),
            tablet = TabletOptions.active(getApplication<Application>()),
            landscape = if (store.landscapeActive) _pages.value else store.landscapePages,
            other = store.otherPages,
        )

    /** Puts the things to do, reminders, named layouts and place of the car of a backup in place of the phone's own. */
    private fun applyExtras(extras: BackupExtras) {
        BackupExtrasStore.apply(getApplication(), extras)
        layouts_.reloadLayouts()
        _live.update { it.copy(reminders = extras.reminders, extras = it.extras.copy(parked = extras.car)) }
    }

    /** Puts a backup in place of the current layout. Tiles of apps this phone does not have are left out. */
    fun restoreBackup(file: LayoutBackup) {
        val backup = file.forDevice(TabletOptions.active(getApplication<Application>()))
        _shortcuts.value = backup.shortcuts
        shortcutStore.save(backup.shortcuts)
        rebuildItems()
        updateSettings { backup.settings }
        val known = _items.value.mapTo(HashSet()) { it.id }
        showRestored(backup, StartPages.prune(StartPages.resize(backup.pages, backup.settings.startPages), known))
        backup.extras?.let(::applyExtras)
    }

    private fun showRestored(backup: LayoutBackup, pages: List<List<StartEntry>>) {
        store.landscapeActive = false
        store.landscapePages = backup.landscape
        backup.other?.let { store.otherPages = it }
        _pages.value = pages
        store.savePages(pages)
    }

    // --- backup folder, sync and layout files: see [BackupController]

    val backupFolderName = backup.folderName
    val backupCopies = backup.copies
    val syncOthers = backup.syncOthers
    val pendingRestore = backup.pendingRestore

    fun setBackupFolder(uri: Uri) = backup.setFolder(uri)
    fun clearBackupFolder() = backup.clearFolder()
    fun backupNow(announce: Boolean = true) = backup.backupNow(announce)
    fun refreshBackupCopies() = backup.refreshCopies()
    fun restoreFromCopy(name: String) = backup.restoreFromCopy(name)
    fun restoreFromBackupFolder() = backup.restoreFromFolder()
    fun refreshSyncOthers() = backup.refreshSyncOthers()
    fun recoverSyncOther(name: String) = backup.recoverSyncOther(name)
    fun clearSyncOthers() = backup.clearSyncOthers()
    fun cancelRestore() = backup.cancelRestore()
    fun applyRestore(parts: Set<RestorePart>, adapt: Boolean = true) = backup.applyRestore(parts, adapt)
    fun shareLayout() = backup.shareLayout()
    fun shareTheme() = backup.shareTheme()
    fun backupIfDue() = backup.backupIfDue()
    fun syncIfDue(minGapMs: Long) = backup.syncIfDue(minGapMs)
    fun syncNow(announce: Boolean = true) = backup.syncNow(announce)
    fun exportLayout(uri: Uri) = backup.exportLayout(uri)
    fun importLayout(uri: Uri) = backup.importLayout(uri)
    /**
     * Puts back only [parts] of [backup]: the Start screens with their shortcuts, the settings (all but how the launcher looks, unless
     * the look is chosen too), or the look alone (see [ThemeCodec]).
     */
    fun restoreBackupParts(file: LayoutBackup, parts: Set<RestorePart>, adapt: Boolean = true) {
        val backup = file.forDevice(TabletOptions.active(getApplication<Application>()), adapt)
        val current = _settings.value
        var settings = current
        if (RestorePart.Settings in parts) {
            settings = backup.settings
            if (RestorePart.Theme !in parts) settings = ThemeCodec.decode(ThemeCodec.encode(current), settings) ?: settings
        } else if (RestorePart.Theme in parts) {
            settings = ThemeCodec.decode(ThemeCodec.encode(backup.settings), current) ?: current
        }
        if (RestorePart.Start in parts) {
            settings = settings.copy(startPages = backup.pages.size.coerceIn(1, LauncherSettings.MAX_START_PAGES))
            _shortcuts.value = backup.shortcuts
            shortcutStore.save(backup.shortcuts)
            rebuildItems()
        }
        if (settings != current) updateSettings { settings }
        if (RestorePart.Data in parts) backup.extras?.let(::applyExtras)
        if (RestorePart.Start in parts) {
            val known = _items.value.mapTo(HashSet()) { it.id }
            showRestored(backup, StartPages.prune(StartPages.resize(backup.pages, _settings.value.startPages), known))
        }
    }

    /** Opens the mail app with the bug ticket ready: to the author, with the text of the user and the log of the app attached. */
    fun sendBugReport(description: String, about: AboutInfo) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val uri = withContext(Dispatchers.IO) {
                runCatching {
                    val file = BugReport.writeLog(java.io.File(app.cacheDir, "shared"), about, CrashLog.read(app.filesDir), BugReport.lastAnr(app)) ?: return@runCatching null
                    androidx.core.content.FileProvider.getUriForFile(app, app.packageName + ".files", file)
                }.getOrNull()
            }
            val send = Intent(Intent.ACTION_SEND).setType("message/rfc822")
                .putExtra(Intent.EXTRA_EMAIL, arrayOf(BugReport.TO))
                .putExtra(Intent.EXTRA_SUBJECT, BugReport.SUBJECT)
                .putExtra(Intent.EXTRA_TEXT, BugReport.body(description, about, com.metrowin.launcher.data.LauncherStatus.read(app).joinToString("\n") { "${app.getString(it.label)}: ${if (it.ok == true) "yes" else "no"}" }))
            if (uri != null) {
                send.putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                send.clipData = android.content.ClipData.newRawUri("", uri)
            } else {
                tell(R.string.bug_log_failed)
            }
            val chooser = Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { app.startActivity(chooser) }.isFailure) tell(R.string.launch_failed)
        }
    }

    // --- quick profiles of the settings and named layouts of Start: see [LayoutController]

    private val layouts_ = LayoutController(
        application,
        object : LayoutHost {
            override val settings get() = _settings.value
            override fun updateSettings(change: (LauncherSettings) -> LauncherSettings) = this@LauncherViewModel.updateSettings(change)
            override val pages get() = _pages.value
            override fun showPages(pages: List<List<StartEntry>>) {
                _pages.value = pages
                store.savePages(pages)
            }
            override val shortcuts get() = _shortcuts.value
            override fun addShortcuts(list: List<ShortcutDef>) {
                _shortcuts.value = _shortcuts.value + list
                shortcutStore.save(_shortcuts.value)
                rebuildItems()
            }
            override fun itemIds() = _items.value.mapTo(HashSet()) { it.id }
        },
    )

    val quickProfiles: StateFlow<ProfileState> = layouts_.quickProfiles

    fun saveProfile(profile: QuickProfile) = layouts_.saveProfile(profile)

    fun forgetProfile(profile: QuickProfile) = layouts_.forgetProfile(profile)

    fun applyProfile(profile: QuickProfile) = layouts_.applyProfile(profile)

    val layouts: StateFlow<List<SavedLayout>> = layouts_.layouts

    val snapshots: StateFlow<List<SavedLayout>> = layouts_.snapshots

    fun restoreSnapshot(id: String) {
        rememberForUndo(R.string.undo_changed)
        layouts_.restoreSnapshot(id)
    }

    /** The gesture that goes through the saved layouts of Start one by one: the name of the one now on, or null when none is saved. */
    fun nextLayout(): String? = layouts_.nextLayout()

    fun saveLayout(name: String): Boolean = layouts_.saveLayout(name)

    fun resaveLayout(id: String) = layouts_.resaveLayout(id)

    fun deleteLayout(id: String) = layouts_.deleteLayout(id)

    fun setLayoutHour(id: String, hour: Int) = layouts_.setLayoutHour(id, hour)

    fun applyLayout(id: String) = layouts_.applyLayout(id)

    private fun applyScheduledLayout() =
        layouts_.applyScheduledLayout(getApplication<Application>().getSystemService(android.os.BatteryManager::class.java)?.isCharging == true)

    // --- a photo for each Start screen

    private fun loadPageBackgrounds() {
        viewModelScope.launch {
            val screens = _settings.value.startPages
            _pageBackgrounds.value = withContext(Dispatchers.IO) {
                (0 until screens).mapNotNull { page -> pageBackgroundStore(page).load()?.let { page to it.asImageBitmap() } }.toMap()
            }
        }
    }

    fun setPageBackground(page: Int, uri: Uri) {
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) { pageBackgroundStore(page).save(uri) }
            if (saved) loadPageBackgrounds() else MetroToast.show(getApplication(), R.string.photo_failed)
        }
    }

    fun clearPageBackground(page: Int) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { pageBackgroundStore(page).clear() }
            loadPageBackgrounds()
        }
    }

    /** The apps of a saved list that this phone does not have (yet), for the page of the backup. */
    private val _savedApps = MutableStateFlow<List<SavedApp>>(emptyList())
    val missingApps: StateFlow<List<SavedApp>> =
        combine(_savedApps, _items) { saved, items -> AppListBackup.missing(saved, items.mapNotNullTo(HashSet()) { it.packageName }) }
            .distinctUntilChanged().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Writes the list of the apps the user installed to [uri]. */
    fun exportApps(uri: Uri) {
        viewModelScope.launch {
            val apps = _items.value.filter { it.removable && it.packageName != null }.map { SavedApp(it.packageName!!, it.label) }.distinctBy { it.packageName }
            val written = withContext(Dispatchers.IO) {
                runCatching {
                    val text = AppListBackup.encode(apps, System.currentTimeMillis())
                    getApplication<Application>().contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) }
                }.isSuccess
            }
            tell(if (written) R.string.apps_backup_saved else R.string.backup_failed)
        }
    }

    /** Reads a saved list of apps; the ones not installed here are then offered, each with its page in the store. */
    fun importApps(uri: Uri) {
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    AppListBackup.decode(getApplication<Application>().contentResolver.openInputStream(uri)!!.use { it.readAtMost(MAX_LAYOUT_BYTES) }!!.decodeToString())
                }.getOrNull()
            }
            if (saved == null) {
                tell(R.string.apps_backup_not_list)
            } else {
                _savedApps.value = saved
                tell(R.string.apps_backup_read)
            }
        }
    }

    /** Opens the page of an app in the store, or on the web when the store is not on the phone. */
    fun openStore(packageName: String) {
        val opened = runCatching {
            getApplication<Application>().startActivity(Intent(Intent.ACTION_VIEW, AppListBackup.storeUri(packageName).toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
        if (!opened) openUrl(AppListBackup.webStoreUri(packageName))
    }

    private fun tell(message: Int) = MetroToast.show(getApplication(), message)

    private val metroGramTile get() = MetroCatalog.idOf(MetroCatalog.apps.first { it.id == MetroGram.ID })

    private fun syncTiles(items: List<AppItem>) {
        if (items.isEmpty()) return // never prune the Start screen on a failed or empty load
        val known = items.mapTo(HashSet()) { it.id }
        val base = if (tilesReady) _pages.value else {
            val saved = store.loadPages()
            when {
                saved == null -> listOf(DefaultStart.build(items))
                store.miniAppsMigrated -> saved
                else -> MiniAppMigration.apply(saved)
            }.also { store.miniAppsMigrated = true }
        }
        var kept = StartPages.prune(StartPages.resize(base, _settings.value.startPages), known)
        if (!store.metroGramPinned && metroGramTile in known) {
            kept = StartPages.pin(kept, metroGramTile, 0)
            store.metroGramPinned = true
        }
        tilesReady = true
        if (kept != _pages.value) {
            _pages.value = kept
            store.savePages(kept)
        }
    }

    private inline fun updatePages(undo: Int? = null, change: (List<List<StartEntry>>) -> List<List<StartEntry>>) {
        val updated = change(_pages.value)
        if (updated != _pages.value) {
            if (undo != null) {
                // A copy of Start before the change, for the settings (see LayoutController.snapshotBeforeChange); never worth failing a change for.
                runCatching { layouts_.snapshotBeforeChange() }
                rememberForUndo(undo)
            }
            _pages.value = updated
            store.savePages(updated)
        }
    }

    /** The last change the user made to Start, kept to be undone: how it is told, and what Start was before. */
    data class UndoState(val message: Int, val pages: List<List<StartEntry>>, val shortcuts: List<ShortcutDef>, val token: Int)

    /** The change the "Undo" message offers now: the last one, or the one before it right after an undo. */
    private val _undo = MutableStateFlow<UndoState?>(null)
    val undo: StateFlow<UndoState?> = _undo.asStateFlow()
    private var undoToken = 0

    /** The changes that can still be undone, the last on top; no more than [LauncherSettings.undoSteps]. */
    private val undoStack = ArrayDeque<UndoState>()
    private val _undoDepth = MutableStateFlow(0)
    val undoDepth: StateFlow<Int> = _undoDepth.asStateFlow()

    /** Keeps Start as it is now, to give back if the change that follows is undone. */
    private fun rememberForUndo(message: Int) {
        undoStack.addLast(UndoState(message, _pages.value, _shortcuts.value, ++undoToken))
        while (undoStack.size > _settings.value.undoSteps.coerceAtLeast(1)) undoStack.removeFirst()
        _undo.value = undoStack.last()
        _undoDepth.value = undoStack.size
    }

    /** Hides the "Undo" message; the changes stay, and the settings can still undo them. */
    fun dismissUndo() {
        _undo.value = null
    }

    /** Forgets every change that could be undone (after a widget is removed, whose place on Start cannot come back). */
    private fun clearUndo() {
        undoStack.clear()
        _undo.value = null
        _undoDepth.value = 0
    }

    /** The "Undo" message was touched: gives back Start as it was before the last change. Nothing once the message is gone. */
    fun undoLast() {
        if (_undo.value != null) undoStep()
    }

    /** Gives back Start as it was before the last change that is still kept, and offers the one before it. */
    fun undoStep() {
        val state = undoStack.removeLastOrNull() ?: return
        _undoDepth.value = undoStack.size
        _undo.value = undoStack.lastOrNull()?.copy(token = ++undoToken)
        // A tile removed with its note, its date or its number comes back with it; a photo already deleted does not.
        _shortcuts.value = state.shortcuts
        shortcutStore.save(state.shortcuts)
        rebuildItems()
        _pages.value = state.pages
        store.savePages(state.pages)
    }

    private companion object {
        const val MAX_COUNT = 99_999L
        const val RELOAD_DEBOUNCE_MS = 400L
        const val SAMPLE_SIDE = 48
        const val PROFILE_REFRESH_MS = 800L
        const val SYNC_MIN_GAP_ON_START_MS = 15 * 60_000L

        /** The Today card tells about the events of the next day. */
        const val TODAY_WINDOW_MS = 24L * 60 * 60 * 1000

        /** A banner is for a notification that came just now, not for one that is a while old. */
        const val BANNER_MAX_AGE_MS = 15_000L

        /** After the launcher comes on screen, this long nothing is announced: the service is reading what is up. */
        const val BANNER_SETTLE_MS = 1_500L

        /** The shortcuts of an app that find it in the search: more than the four of its menu. */
        const val SHORTCUT_NAMES = 12
        const val START_CACHE_DELAY_MS = 3_000L

        /** How long a switch of Android takes to show its new state, before the tile reads it again. */
        const val TOGGLE_SETTLE_MS = 700L
    }
}
