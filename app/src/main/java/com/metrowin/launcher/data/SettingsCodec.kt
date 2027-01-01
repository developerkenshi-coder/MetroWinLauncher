package com.metrowin.launcher.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * [LauncherSettings] as JSON, kept apart from Android storage so it can be unit tested. It is what the
 * launcher saves, and what backups, syncing and theme files carry. Unknown keys are ignored and missing
 * ones take their default, so files from older and newer versions both load.
 */
object SettingsCodec {
    private const val OPAQUE = 0xFF000000.toInt()

    /** Written with every save: a file without it comes from before the live tiles of notifications were on by default. */
    private const val PEEK_ON_BY_DEFAULT = "peekOnByDefault"

    /** The most words the notification filter keeps. */
    const val NOTIF_WORDS_MAX = 30
    const val MAX_GALLERY_PHOTOS = 60

    /**
     * With [portable] the settings that belong to this phone alone are left out (the backup folder, the sync
     * passphrase and device id, the last backup time, the weather position, whether the Kid's Corner is on): a
     * file that is shared or copied to another phone must not carry them.
     */
    fun encode(s: LauncherSettings, portable: Boolean = false): String = JSONObject().apply {
        put("themeMode", s.themeMode.code)
        put("darkFromHour", s.darkFromHour)
        put("darkToHour", s.darkToHour)
        put("accentIndex", s.accentIndex)
        put("themeStyle", s.themeStyle.code)
        put("customAccent", s.customAccent)
        put("dynamicColor", s.dynamicColor)
        put("oledMode", s.oledMode)
        put("batterySaving", s.batterySaving.code)
        put("autoAccent", s.autoAccent)
        put("moreTiles", s.moreTiles)
        put("tileColumns", s.tileColumns)
        put("freeLayout", s.freeLayout)
        put("parallax", s.parallax)
        put("parallaxSpeed", s.parallaxSpeed)
        put("tileOpacity", s.tileOpacity)
        put("startPages", s.startPages)
        put("homePage", s.homePage)
        put("favoritePage", s.favoritePage)
        put("appListLeft", s.appListLeft)
        put("appsHint", s.appsHint.code)
        put("systemWallpaperFollows", s.systemWallpaperFollows)
        put("showClock", s.showClock)
        put("clockTaps", s.clockTaps)
        put("clockHours", s.clockHours.code)
        put("clockAlarm", s.clockAlarm)
        put("clockWeek", s.clockWeek)
        put("clockZone", s.clockZone)
        put("largeTiles", s.largeTiles)
        put("groupTitles", s.groupTitles)
        put("twoPanels", s.twoPanels)
        put("collectionTiles", s.collectionTiles)
        put("layoutSchedule", s.layoutSchedule)
        put("calendarAgenda", s.calendarAgenda)
        put("batteryEstimate", s.batteryEstimate)
        put("tileMusicControls", s.tileMusicControls)
        put("pageBackgrounds", s.pageBackgrounds)
        put("searchNotifications", s.searchNotifications)
        put("searchMessages", s.searchMessages)
        put("startAutoOrder", s.startAutoOrder)
        put("muteFromPanel", s.muteFromPanel)
        put("notifFilterOn", s.notifFilterOn)
        put("notifFilterWords", JSONArray(s.notifFilterWords))
        put("notifPriority", s.notifPriority)
        put("dndMinutes", s.dndMinutes)
        put("quietSchedule", s.quietSchedule)
        put("quietFromHour", s.quietFromHour)
        put("quietToHour", s.quietToHour)
        put("quietPeople", s.quietPeople)
        put("animationSpeed", s.animationSpeed)
        put("tiltStrength", s.tiltStrength)
        put("vibrationStrength", s.vibrationStrength)
        put("soundVolume", s.soundVolume)
        put("searchOperators", s.searchOperators)
        put("backupCopies", s.backupCopies)
        put("showPhoneInfo", s.showPhoneInfo)
        put("weatherCities", SavedCities.encode(s.weatherCities))
        put("textScale", s.textScale)
        put("showTileNames", s.showTileNames)
        put("boldText", s.boldText)
        put("systemFont", s.systemFont)
        put("appFont", s.appFont)
        put("fontRevision", s.fontRevision)
        put("homeDoubleAction", s.homeDoubleAction.code)
        put("homeDoubleApp", s.homeDoubleApp)
        put("tileSpacing", s.tileSpacing.code)
        put("pagePadding", s.pagePadding.code)
        put("hideStatusBar", s.hideStatusBar)
        put("metroStatusBar", s.metroStatusBar)
        put("metroStatusBarOverApps", s.metroStatusBarOverApps)
        put("miniStatusBar", s.miniStatusBar)
        put("statusBarHidden", s.statusBarHidden)
        put("statusMainSim", s.statusMainSim)
        put("chargeAnimation", s.chargeAnimation)

        put("orientation", s.orientation.code)
        put("refreshRate", s.refreshRate.code)
        put("launchAnimation", s.launchAnimation.code)
        put("panoramaTitles", s.panoramaTitles)
        put("hubHeadings", s.hubHeadings)
        put("appBar", s.appBar)
        put("actionBar", s.actionBar.code)

        put("edgePull", s.edgePull)
        put("miniHomeSwipe", s.miniHomeSwipe)
        put("doubleTapSleep", s.doubleTapSleep)
        put("actionCenterEnabled", s.actionCenterEnabled)
        put("edgeBackPan", s.edgeBackPan)
        put("doubleTapAction", s.doubleTapAction.code)
        put("twoFingerDownAction", s.twoFingerDownAction.code)
        put("twoFingerUpAction", s.twoFingerUpAction.code)
        put("doubleTapApp", s.doubleTapApp)
        put("twoFingerDownApp", s.twoFingerDownApp)
        put("twoFingerUpApp", s.twoFingerUpApp)
        put("tapSound", s.tapSound)
        put("tapHaptics", s.tapHaptics)

        put("quickActions", JSONArray(s.quickActions))
        put("notificationPeek", s.notificationPeek)
        put(PEEK_ON_BY_DEFAULT, true)
        put("inlineReply", s.inlineReply)
        put("groupConversations", s.groupConversations)
        put("clearOnOpen", s.clearOnOpen)
        put("actionSliders", s.actionSliders)
        put("liveMessages", s.liveMessages)
        put("liveHideText", s.liveHideText)
        put("livePictures", s.livePictures)
        put("liveNowPlaying", s.liveNowPlaying)
        put("liveProgress", s.liveProgress)
        put("liveOffApps", JSONArray(s.liveOffApps.sorted()))
        put("volumePanel", s.volumePanel)
        put("toastBanner", s.toastBanner)
        put("overlayBanner", s.overlayBanner)
        put("accentStart", s.accentStart)
        put("accentPanel", s.accentPanel)
        put("accentApps", s.accentApps)
        put("miniAccents", JSONObject(s.miniAccents))
        put("metroSounds", s.metroSounds)
        put("hideSystemNotifications", s.hideSystemNotifications)
        put("edgeActionCenter", s.edgeActionCenter)
        put("metroNavBar", s.metroNavBar)
        put("hideBarsInGames", s.hideBarsInGames)
        put("gameAdd", JSONArray(s.gameAdd.sorted()))
        put("gameSkip", JSONArray(s.gameSkip.sorted()))
        put("lockOverlay", s.lockOverlay)
        put("bankSafe", s.bankSafe)
        put("bankSafeAdd", JSONArray(s.bankSafeAdd.sorted()))
        put("bankSafeSkip", JSONArray(s.bankSafeSkip.sorted()))
        put("antiBurnIn", s.antiBurnIn)
        put("navHoldMs", s.navHoldMs)
        put("navSpacing", s.navSpacing)
        put("dialerSources", s.dialerSources)
        put("notifControl", s.notifControl)
        put("notifHideCenter", JSONArray(s.notifHideCenter.sorted()))
        put("notifHideLock", JSONArray(s.notifHideLock.sorted()))
        put("notifNoBanner", JSONArray(s.notifNoBanner.sorted()))

        put("weatherCity", s.weatherCity)
        put("weatherFahrenheit", s.weatherFahrenheit)
        put("weatherBlocks", JSONArray(s.weatherBlocks.sorted()))
        put("stepGoal", s.stepGoal)
        put("startTopAfterMin", s.startTopAfterMin)
        put("lockStart", s.lockStart)
        put("startLowerPercent", s.startLowerPercent)
        put("iconShape", s.iconShape.code)
        put("iconTileColors", s.iconTileColors)
        put("largeTileIcons", s.largeTileIcons)
        put("glassIcons", s.glassIcons)
        put("accentNightIndex", s.accentNightIndex)
        put("volumeProfiles", VolumeProfiles.encode(s.volumeProfiles))
        put("volumeProfilesShow", s.volumeProfilesShow)
        put("torchAutoOffMin", s.torchAutoOffMin)
        put("searchCommands", s.searchCommands)
        put("tipOfDay", s.tipOfDay)
        put("undoSteps", s.undoSteps)
        put("thirdPartyTiles", s.thirdPartyTiles)
        put("tileTransition", s.tileTransition.code)
        put("folderStyle", s.folderStyle.code)
        put("newsSource", s.newsSource)
        put("newsUrl", s.newsUrl)
        put("financeBase", s.financeBase)
        put("financeItems", JSONArray(s.financeItems))

        put("hiddenApps", JSONArray(s.hiddenApps.sorted()))
        put("searchContacts", s.searchContacts)
        put("searchSettings", s.searchSettings)
        put("searchLauncherSettings", s.searchLauncherSettings)
        put("searchTiles", s.searchTiles)
        put("searchWeb", s.searchWeb)
        put("searchEngine", s.searchEngine.code)
        put("searchAnswers", s.searchAnswers)
        put("searchCurrency", s.searchCurrency)
        put("searchCalendar", s.searchCalendar)
        put("searchMiniApps", s.searchMiniApps)
        put("searchFileTypes", JSONArray(s.searchFileTypes.sorted()))
        put("compactList", s.compactList)
        put("rememberSearches", s.rememberSearches)
        put("iconPack", s.iconPack)
        put("iconPicks", IconPicks.encode(s.iconPicks))
        put("showFrequentApps", s.showFrequentApps)
        put("showNewApps", s.showNewApps)
        put("showRecentApps", s.showRecentApps)
        put("hiddenAppsLock", s.hiddenAppsLock)
        put("showCategories", s.showCategories)
        put("appLabels", AppLabels.encode(s.appLabels))
        put("lockedApps", JSONArray(s.lockedApps.sorted()))
        put("appLists", AppLists.encode(s.appLists))

        put("showWorkApps", s.showWorkApps)
        put("showPrivateApps", s.showPrivateApps)
        put("lockShowAlarm", s.lockShowAlarm)
        put("lockShowNotifications", s.lockShowNotifications)
        put("lockIconsOneRow", s.lockIconsOneRow)
        put("lockShowBattery", s.lockShowBattery)
        put("lockShowWeather", s.lockShowWeather)
        put("lockShowEvent", s.lockShowEvent)
        put("lockQuickStatus", s.lockQuickStatus)
        put("lockQuickApps", JSONArray(s.lockQuickApps))
        put("lockDetailApp", s.lockDetailApp)
        put("lockShowMusic", s.lockShowMusic)
        put("lockSensorUnderScreen", s.lockSensorUnderScreen)
        put("lockSensorY", s.lockSensorY.toDouble())
        put("lockSensorOwnIcon", s.lockSensorOwnIcon)
        put("voiceOffline", s.voiceOffline)
        put("voicePreview", s.voicePreview)
        put("voiceButton", s.voiceButton)
        put("voiceCallDirect", s.voiceCallDirect)
        put("searchAssistant", s.searchAssistant)
        put("searchSmartDial", s.searchSmartDial)
        put("searchToday", s.searchToday)
        put("todayWeather", s.todayWeather)
        put("todayNear", s.todayNear)
        put("todayDate", s.todayDate)
        put("todayAlarm", s.todayAlarm)
        put("galleryAlbums", JSONArray(s.galleryAlbums.sorted()))
        put("gallerySource", s.gallerySource.code)
        put("galleryPhotos", JSONArray(s.galleryPhotos))
        put("panelSounds", s.panelSounds)
        put("assistantIcon", s.assistantIcon)
        put("torchStrength", s.torchStrength.toDouble())
        put("vpnApp", s.vpnApp)
        put("useShizuku", s.useShizuku)
        put("updateAuto", s.updateAuto)
        put("reduceMotion", s.reduceMotion)
        put("highContrast", s.highContrast)

        put("backupEveryDays", s.backupEveryDays)
        put("syncEnabled", s.syncEnabled)

        put("kidsApps", JSONArray(s.kidsApps.sorted()))

        if (!portable) {
            // Whether the Kid's Corner is on is a state of this phone, not a preference to carry over.
            put("kidsMode", s.kidsMode)
            // The photos are files of this phone: a copy would point at pictures that are not there.
            put("backgroundRevision", s.backgroundRevision)
            put("startPhotoFit", s.startPhotoFit.code)
            put("startPhotoInside", s.startPhotoInside)
            put("startPhotoZoom", s.startPhotoZoom)
            put("startPhotoX", s.startPhotoX)
            put("startPhotoY", s.startPhotoY)
            put("lockPhotoRevision", s.lockPhotoRevision)
            if (!s.weatherLatitude.isNaN()) put("weatherLatitude", s.weatherLatitude)
            if (!s.weatherLongitude.isNaN()) put("weatherLongitude", s.weatherLongitude)
            put("backupFolder", s.backupFolder)
            // Who is silenced for now, and which layout the schedule put on, are states of this phone.
            put("mutedUntil", JSONObject().apply { s.mutedUntil.forEach { (pkg, until) -> put(pkg, until) } })
            put("activeLayout", s.activeLayout)
            put("lastBackupAt", s.lastBackupAt)
            put("syncPassphrase", s.syncPassphrase)
            put("deviceId", s.deviceId)
            put("syncLastHash", s.syncLastHash)
            put("syncLastStamp", s.syncLastStamp)
            put("syncLastAt", s.syncLastAt)
        }
    }.toString()

    /** Null when [json] is not JSON at all. [base] supplies the values the file leaves out. */
    fun decode(json: String, base: LauncherSettings = LauncherSettings()): LauncherSettings? = runCatching {
        val o = JSONObject(json)
        fun strings(key: String, default: Collection<String>): List<String> =
            o.optJSONArray(key)?.let { a -> List(a.length()) { a.getString(it) } } ?: default.toList()

        // The home and the favourite Start screen must name a screen that exists (see StartPages.settled): the clock and the Start the launcher opens on follow them.
        val pageCount = o.optInt("startPages", base.startPages).coerceIn(1, LauncherSettings.MAX_START_PAGES)
        LauncherSettings(
            themeMode = if (o.has("themeMode")) ThemeMode.fromCode(o.optString("themeMode")) else base.themeMode,
            darkFromHour = o.optInt("darkFromHour", base.darkFromHour).coerceIn(0, 23),
            darkToHour = o.optInt("darkToHour", base.darkToHour).coerceIn(0, 23),
            accentIndex = o.optInt("accentIndex", base.accentIndex).coerceIn(0, ACCENT_COUNT - 1),
            themeStyle = if (o.has("themeStyle")) ThemeStyle.fromCode(o.optString("themeStyle")) else base.themeStyle,
            // Always opaque; 0 means "no custom color".
            customAccent = o.optInt("customAccent", base.customAccent).let { if (it == 0) 0 else it or OPAQUE },
            dynamicColor = o.optBoolean("dynamicColor", base.dynamicColor),
            oledMode = o.optBoolean("oledMode", base.oledMode),
            batterySaving = if (o.has("batterySaving")) BatterySaving.fromCode(o.optString("batterySaving")) else base.batterySaving,
            autoAccent = o.optBoolean("autoAccent", base.autoAccent),
            moreTiles = o.optBoolean("moreTiles", base.moreTiles),
            tileColumns = o.optInt("tileColumns", base.tileColumns).let { if (it <= 0) 0 else (it - it % 2).coerceIn(TileGrid.DEFAULT_COLUMNS, TileGrid.MAX_CUSTOM_COLUMNS) },
            freeLayout = o.optBoolean("freeLayout", base.freeLayout),
            backgroundRevision = o.optInt("backgroundRevision", base.backgroundRevision).coerceAtLeast(0),
            parallax = o.optBoolean("parallax", base.parallax),
            parallaxSpeed = o.optInt("parallaxSpeed", base.parallaxSpeed).coerceIn(0, 50),
            tileOpacity = o.optInt("tileOpacity", base.tileOpacity).coerceIn(30, 100),
            startPages = pageCount,
            homePage = o.optInt("homePage", base.homePage).coerceIn(0, pageCount - 1),
            favoritePage = o.optInt("favoritePage", base.favoritePage).coerceIn(-1, pageCount - 1),
            appListLeft = o.optBoolean("appListLeft", base.appListLeft),
            // A backup from before the dots: the arrow switched off is "none".
            appsHint = if (o.has("appsHint")) AppsHint.fromCode(o.optString("appsHint")) else if (!o.optBoolean("showAppsArrow", true)) AppsHint.None else base.appsHint,
            systemWallpaperFollows = o.optBoolean("systemWallpaperFollows", base.systemWallpaperFollows),
            showClock = o.optBoolean("showClock", base.showClock),
            clockTaps = o.optBoolean("clockTaps", base.clockTaps),
            clockHours = if (o.has("clockHours")) ClockHours.fromCode(o.optString("clockHours")) else base.clockHours,
            clockAlarm = o.optBoolean("clockAlarm", base.clockAlarm),
            clockWeek = o.optBoolean("clockWeek", base.clockWeek),
            largeTiles = o.optBoolean("largeTiles", base.largeTiles),
            groupTitles = o.optBoolean("groupTitles", base.groupTitles),
            twoPanels = o.optBoolean("twoPanels", base.twoPanels),
            collectionTiles = o.optBoolean("collectionTiles", base.collectionTiles),
            layoutSchedule = o.optBoolean("layoutSchedule", base.layoutSchedule),
            calendarAgenda = o.optBoolean("calendarAgenda", base.calendarAgenda),
            batteryEstimate = o.optBoolean("batteryEstimate", base.batteryEstimate),
            tileMusicControls = o.optBoolean("tileMusicControls", base.tileMusicControls),
            pageBackgrounds = o.optBoolean("pageBackgrounds", base.pageBackgrounds),
            searchNotifications = o.optBoolean("searchNotifications", base.searchNotifications),
            searchMessages = o.optBoolean("searchMessages", base.searchMessages),
            startAutoOrder = o.optBoolean("startAutoOrder", base.startAutoOrder),
            muteFromPanel = o.optBoolean("muteFromPanel", base.muteFromPanel),
            mutedUntil = o.optJSONObject("mutedUntil")?.let { m -> m.keys().asSequence().associateWith { m.optLong(it) }.filterValues { it > 0L } } ?: base.mutedUntil,
            notifFilterOn = o.optBoolean("notifFilterOn", base.notifFilterOn),
            notifFilterWords = strings("notifFilterWords", base.notifFilterWords).map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(NOTIF_WORDS_MAX),
            notifPriority = o.optBoolean("notifPriority", base.notifPriority),
            dndMinutes = o.optInt("dndMinutes", base.dndMinutes).coerceIn(5, 480),
            quietSchedule = o.optBoolean("quietSchedule", base.quietSchedule),
            quietFromHour = o.optInt("quietFromHour", base.quietFromHour).coerceIn(0, 23),
            quietToHour = o.optInt("quietToHour", base.quietToHour).coerceIn(0, 23),
            quietPeople = o.optBoolean("quietPeople", base.quietPeople),
            animationSpeed = o.optInt("animationSpeed", base.animationSpeed).coerceIn(50, 200),
            tiltStrength = o.optInt("tiltStrength", base.tiltStrength).coerceIn(0, 150),
            vibrationStrength = o.optInt("vibrationStrength", base.vibrationStrength).coerceIn(0, 200),
            soundVolume = o.optInt("soundVolume", base.soundVolume).coerceIn(0, 100),
            searchOperators = o.optBoolean("searchOperators", base.searchOperators),
            backupCopies = o.optInt("backupCopies", base.backupCopies).coerceIn(1, 10),
            showPhoneInfo = o.optBoolean("showPhoneInfo", base.showPhoneInfo),
            activeLayout = o.optString("activeLayout", base.activeLayout),
            clockZone = o.optString("clockZone", base.clockZone).takeIf { zone -> zone.isEmpty() || runCatching { java.time.ZoneId.of(zone) }.isSuccess } ?: base.clockZone,
            weatherCities = if (o.has("weatherCities")) SavedCities.decode(o.optString("weatherCities")) else base.weatherCities,
            textScale = o.optInt("textScale", base.textScale).let { v -> LauncherSettings.TEXT_SCALES.minByOrNull { kotlin.math.abs(it - v) } ?: 100 },
            hideStatusBar = o.optBoolean("hideStatusBar", base.hideStatusBar),
            metroStatusBar = o.optBoolean("metroStatusBar", base.metroStatusBar),
            metroStatusBarOverApps = o.optBoolean("metroStatusBarOverApps", base.metroStatusBarOverApps),
            miniStatusBar = o.optBoolean("miniStatusBar", base.miniStatusBar),
            statusBarHidden = o.optString("statusBarHidden", base.statusBarHidden),
            statusMainSim = o.optInt("statusMainSim", base.statusMainSim).coerceIn(0, 2),
            chargeAnimation = o.optBoolean("chargeAnimation", base.chargeAnimation),
            showTileNames = o.optBoolean("showTileNames", base.showTileNames),
            boldText = o.optBoolean("boldText", base.boldText),
            systemFont = o.optBoolean("systemFont", base.systemFont),
            appFont = o.optString("appFont", base.appFont),
            fontRevision = o.optInt("fontRevision", base.fontRevision),
            homeDoubleAction = GestureAction.fromCode(o.optString("homeDoubleAction").ifEmpty { null }, base.homeDoubleAction),
            homeDoubleApp = o.optString("homeDoubleApp", base.homeDoubleApp),
            tileSpacing = if (o.has("tileSpacing")) TileSpacing.fromCode(o.optString("tileSpacing")) else base.tileSpacing,
            pagePadding = if (o.has("pagePadding")) PagePadding.fromCode(o.optString("pagePadding")) else base.pagePadding,
            startPhotoFit = if (o.has("startPhotoFit")) PhotoFit.fromCode(o.optString("startPhotoFit")) else base.startPhotoFit,
            startPhotoInside = o.optBoolean("startPhotoInside", base.startPhotoInside),
            startPhotoZoom = o.optInt("startPhotoZoom", base.startPhotoZoom).coerceIn(100, 300),
            startPhotoX = o.optInt("startPhotoX", base.startPhotoX).coerceIn(0, 100),
            startPhotoY = o.optInt("startPhotoY", base.startPhotoY).coerceIn(0, 100),

            orientation = if (o.has("orientation")) OrientationMode.fromCode(o.optString("orientation")) else base.orientation,
            refreshRate = when {
                o.has("refreshRate") -> RefreshChoice.fromCode(o.optString("refreshRate"))
                // Up to 26.11.6S an on/off switch: off left the rate to Android, which is closest to 60 Hz.
                o.has("highRefreshRate") -> if (o.optBoolean("highRefreshRate", true)) RefreshChoice.Dynamic else RefreshChoice.Sixty
                else -> base.refreshRate
            },
            launchAnimation = if (o.has("launchAnimation")) LaunchAnimation.fromCode(o.optString("launchAnimation")) else base.launchAnimation,
            panoramaTitles = o.optBoolean("panoramaTitles", base.panoramaTitles),
            hubHeadings = o.optBoolean("hubHeadings", base.hubHeadings),
            appBar = o.optBoolean("appBar", base.appBar),
            actionBar = if (o.has("actionBar")) ActionBarStyle.fromCode(o.optString("actionBar")) else base.actionBar,

            edgePull = o.optBoolean("edgePull", base.edgePull),
            miniHomeSwipe = o.optBoolean("miniHomeSwipe", base.miniHomeSwipe),
            doubleTapSleep = o.optBoolean("doubleTapSleep", base.doubleTapSleep),
            actionCenterEnabled = o.optBoolean("actionCenterEnabled", base.actionCenterEnabled),
            edgeBackPan = o.optBoolean("edgeBackPan", base.edgeBackPan),
            doubleTapAction = GestureAction.fromCode(o.optString("doubleTapAction").ifEmpty { null }, base.doubleTapAction),
            twoFingerDownAction = GestureAction.fromCode(o.optString("twoFingerDownAction").ifEmpty { null }, base.twoFingerDownAction),
            twoFingerUpAction = GestureAction.fromCode(o.optString("twoFingerUpAction").ifEmpty { null }, base.twoFingerUpAction),
            doubleTapApp = o.optString("doubleTapApp", base.doubleTapApp),
            twoFingerDownApp = o.optString("twoFingerDownApp", base.twoFingerDownApp),
            twoFingerUpApp = o.optString("twoFingerUpApp", base.twoFingerUpApp),
            tapSound = o.optBoolean("tapSound", base.tapSound),
            tapHaptics = o.optBoolean("tapHaptics", base.tapHaptics),

            quickActions = QuickAction.slots(QuickAction.migrate(strings("quickActions", base.quickActions))).map { it.id },
            // Settings saved before the live tiles became the default hold an "off" nobody chose: they are turned on once.
            notificationPeek = if (o.has(PEEK_ON_BY_DEFAULT)) o.optBoolean("notificationPeek", base.notificationPeek) else true,
            inlineReply = o.optBoolean("inlineReply", base.inlineReply),
            groupConversations = o.optBoolean("groupConversations", base.groupConversations),
            clearOnOpen = o.optBoolean("clearOnOpen", base.clearOnOpen),
            actionSliders = o.optBoolean("actionSliders", base.actionSliders),
            liveMessages = o.optBoolean("liveMessages", base.liveMessages),
            liveHideText = o.optBoolean("liveHideText", base.liveHideText),
            livePictures = o.optBoolean("livePictures", base.livePictures),
            liveNowPlaying = o.optBoolean("liveNowPlaying", base.liveNowPlaying),
            liveProgress = o.optBoolean("liveProgress", base.liveProgress),
            liveOffApps = strings("liveOffApps", base.liveOffApps).toSet(),
            volumePanel = o.optBoolean("volumePanel", base.volumePanel),
            toastBanner = o.optBoolean("toastBanner", base.toastBanner),
            overlayBanner = o.optBoolean("overlayBanner", base.overlayBanner),
            accentStart = o.optBoolean("accentStart", base.accentStart),
            accentPanel = o.optBoolean("accentPanel", base.accentPanel),
            accentApps = o.optBoolean("accentApps", base.accentApps),
            miniAccents = o.optJSONObject("miniAccents")?.let { j -> j.keys().asSequence().mapNotNull { k -> j.optInt(k, -1).takeIf { it in 0 until ACCENT_COUNT }?.let { (if (k == "photohub") "photos" else k) to it } }.toMap() } ?: base.miniAccents,
            metroSounds = o.optBoolean("metroSounds", base.metroSounds),
            hideSystemNotifications = o.optBoolean("hideSystemNotifications", base.hideSystemNotifications),
            edgeActionCenter = o.optBoolean("edgeActionCenter", base.edgeActionCenter),
            metroNavBar = o.optBoolean("metroNavBar", base.metroNavBar),
            hideBarsInGames = o.optBoolean("hideBarsInGames", base.hideBarsInGames),
            gameAdd = strings("gameAdd", base.gameAdd).toSet(),
            gameSkip = strings("gameSkip", base.gameSkip).toSet(),
            lockOverlay = o.optBoolean("lockOverlay", base.lockOverlay),
            bankSafe = o.optBoolean("bankSafe", base.bankSafe),
            bankSafeAdd = strings("bankSafeAdd", base.bankSafeAdd).toSet(),
            bankSafeSkip = strings("bankSafeSkip", base.bankSafeSkip).toSet(),
            antiBurnIn = o.optBoolean("antiBurnIn", base.antiBurnIn),
            navHoldMs = o.optInt("navHoldMs", base.navHoldMs).coerceIn(LauncherSettings.NAV_HOLD_MIN_MS, LauncherSettings.NAV_HOLD_MAX_MS),
            navSpacing = o.optInt("navSpacing", base.navSpacing).coerceIn(LauncherSettings.NAV_SPACING_MIN, LauncherSettings.NAV_SPACING_MAX),
            dialerSources = o.optInt("dialerSources", base.dialerSources) and ContactSource.ALL,
            notifControl = o.optBoolean("notifControl", base.notifControl),
            notifHideCenter = strings("notifHideCenter", base.notifHideCenter).toSet(),
            notifHideLock = strings("notifHideLock", base.notifHideLock).toSet(),
            notifNoBanner = strings("notifNoBanner", base.notifNoBanner).toSet(),

            weatherCity = o.optString("weatherCity", base.weatherCity),
            weatherLatitude = if (o.has("weatherLatitude")) o.optDouble("weatherLatitude") else base.weatherLatitude,
            weatherLongitude = if (o.has("weatherLongitude")) o.optDouble("weatherLongitude") else base.weatherLongitude,
            weatherFahrenheit = o.optBoolean("weatherFahrenheit", base.weatherFahrenheit),
            weatherBlocks = strings("weatherBlocks", base.weatherBlocks).filter { it in WeatherBlock.CODES }.toSet(),
            stepGoal = o.optInt("stepGoal", base.stepGoal).coerceIn(0, 100_000),
            startTopAfterMin = o.optInt("startTopAfterMin", base.startTopAfterMin).coerceIn(0, 24 * 60),
            lockStart = o.optBoolean("lockStart", base.lockStart),
            startLowerPercent = o.optInt("startLowerPercent", base.startLowerPercent).coerceIn(0, 60),
            iconShape = if (o.has("iconShape")) IconShape.fromCode(o.optString("iconShape")) else base.iconShape,
            iconTileColors = o.optBoolean("iconTileColors", base.iconTileColors),
            largeTileIcons = o.optBoolean("largeTileIcons", base.largeTileIcons),
            glassIcons = o.optBoolean("glassIcons", base.glassIcons),
            accentNightIndex = o.optInt("accentNightIndex", base.accentNightIndex).coerceIn(-1, 19),
            volumeProfiles = if (o.has("volumeProfiles")) VolumeProfiles.decode(o.optString("volumeProfiles")) else base.volumeProfiles,
            volumeProfilesShow = o.optBoolean("volumeProfilesShow", base.volumeProfilesShow),
            torchAutoOffMin = o.optInt("torchAutoOffMin", base.torchAutoOffMin).coerceIn(0, 120),
            searchCommands = o.optBoolean("searchCommands", base.searchCommands),
            tipOfDay = o.optBoolean("tipOfDay", base.tipOfDay),
            undoSteps = o.optInt("undoSteps", base.undoSteps).coerceIn(1, 20),
            thirdPartyTiles = o.optBoolean("thirdPartyTiles", base.thirdPartyTiles),
            tileTransition = if (o.has("tileTransition")) TileTransition.fromCode(o.optString("tileTransition")) else base.tileTransition,
            folderStyle = if (o.has("folderStyle")) FolderStyle.fromCode(o.optString("folderStyle")) else base.folderStyle,
            newsSource = if (o.has("newsSource")) NewsSources.normalize(o.optString("newsSource")) else base.newsSource,
            newsUrl = o.optString("newsUrl", base.newsUrl).take(NewsSources.MAX_URL),
            financeBase = o.optString("financeBase", base.financeBase).let { if (it in Currencies.codes) it else "" },
            financeItems = FinanceItems.normalize(strings("financeItems", base.financeItems), ""),

            hiddenApps = strings("hiddenApps", base.hiddenApps).toSet(),
            searchContacts = o.optBoolean("searchContacts", base.searchContacts),
            searchSettings = o.optBoolean("searchSettings", base.searchSettings),
            searchLauncherSettings = o.optBoolean("searchLauncherSettings", base.searchLauncherSettings),
            searchTiles = o.optBoolean("searchTiles", base.searchTiles),
            searchWeb = o.optBoolean("searchWeb", base.searchWeb),
            searchEngine = if (o.has("searchEngine")) SearchEngine.fromCode(o.optString("searchEngine")) else base.searchEngine,
            searchAnswers = o.optBoolean("searchAnswers", base.searchAnswers),
            searchCurrency = o.optBoolean("searchCurrency", base.searchCurrency),
            searchCalendar = o.optBoolean("searchCalendar", base.searchCalendar),
            searchMiniApps = o.optBoolean("searchMiniApps", base.searchMiniApps),
            searchFileTypes = strings("searchFileTypes", base.searchFileTypes).filter { FileType.fromCode(it) != null }.toSet(),
            compactList = o.optBoolean("compactList", base.compactList),
            rememberSearches = o.optBoolean("rememberSearches", base.rememberSearches),
            iconPack = o.optString("iconPack", base.iconPack),
            iconPicks = if (o.has("iconPicks")) IconPicks.decode(o.optJSONObject("iconPicks")).mapKeys { if (it.key == "stock:photohub") "stock:photos" else it.key } else base.iconPicks,
            showFrequentApps = o.optBoolean("showFrequentApps", base.showFrequentApps),
            showNewApps = o.optBoolean("showNewApps", base.showNewApps),
            showRecentApps = o.optBoolean("showRecentApps", base.showRecentApps),
            hiddenAppsLock = o.optBoolean("hiddenAppsLock", base.hiddenAppsLock),
            showCategories = o.optBoolean("showCategories", base.showCategories),
            appLabels = if (o.has("appLabels")) AppLabels.decode(o.optJSONObject("appLabels")) else base.appLabels,
            lockedApps = strings("lockedApps", base.lockedApps).toSet(),
            // Present in the file means the user's lists, even none at all: a deleted list does not come back.
            appLists = if (o.has("appLists")) AppLists.decode(o.optJSONArray("appLists") ?: JSONArray()) else base.appLists,

            showWorkApps = o.optBoolean("showWorkApps", base.showWorkApps),
            showPrivateApps = o.optBoolean("showPrivateApps", base.showPrivateApps),
            lockPhotoRevision = o.optInt("lockPhotoRevision", base.lockPhotoRevision).coerceAtLeast(0),
            lockShowAlarm = o.optBoolean("lockShowAlarm", base.lockShowAlarm),
            lockShowNotifications = o.optBoolean("lockShowNotifications", base.lockShowNotifications),
            lockIconsOneRow = o.optBoolean("lockIconsOneRow", base.lockIconsOneRow),
            lockShowBattery = o.optBoolean("lockShowBattery", base.lockShowBattery),
            lockShowWeather = o.optBoolean("lockShowWeather", base.lockShowWeather),
            lockShowEvent = o.optBoolean("lockShowEvent", base.lockShowEvent),
            lockQuickStatus = o.optBoolean("lockQuickStatus", base.lockQuickStatus),
            lockQuickApps = strings("lockQuickApps", base.lockQuickApps).distinct().take(LauncherSettings.MAX_QUICK_APPS),
            lockDetailApp = o.optString("lockDetailApp", base.lockDetailApp),
            lockShowMusic = o.optBoolean("lockShowMusic", base.lockShowMusic),
            lockSensorUnderScreen = o.optBoolean("lockSensorUnderScreen", base.lockSensorUnderScreen),
            lockSensorOwnIcon = o.optBoolean("lockSensorOwnIcon", base.lockSensorOwnIcon),
            lockSensorY = o.optDouble("lockSensorY", base.lockSensorY.toDouble()).toFloat().coerceIn(0.3f, 0.95f),
            voiceOffline = o.optBoolean("voiceOffline", base.voiceOffline),
            voicePreview = o.optBoolean("voicePreview", base.voicePreview),
            voiceButton = o.optBoolean("voiceButton", base.voiceButton),
            voiceCallDirect = o.optBoolean("voiceCallDirect", base.voiceCallDirect),
            searchAssistant = o.optBoolean("searchAssistant", base.searchAssistant),
            searchSmartDial = o.optBoolean("searchSmartDial", base.searchSmartDial),
            searchToday = o.optBoolean("searchToday", base.searchToday),
            todayWeather = o.optBoolean("todayWeather", base.todayWeather),
            todayNear = o.optBoolean("todayNear", base.todayNear),
            todayDate = o.optBoolean("todayDate", base.todayDate),
            todayAlarm = o.optBoolean("todayAlarm", base.todayAlarm),
            galleryAlbums = strings("galleryAlbums", base.galleryAlbums).take(200).toSet(),
            // Backups from before the source existed: albums ticked meant "only these albums".
            gallerySource = GallerySource.fromCode(o.optString("gallerySource"))
                ?: if ((o.optJSONArray("galleryAlbums")?.length() ?: 0) > 0) GallerySource.Albums else base.gallerySource,
            galleryPhotos = strings("galleryPhotos", base.galleryPhotos).filter { it.startsWith("content://") }.distinct().take(MAX_GALLERY_PHOTOS),
            panelSounds = o.optBoolean("panelSounds", base.panelSounds),
            assistantIcon = o.optBoolean("assistantIcon", base.assistantIcon),
            torchStrength = o.optDouble("torchStrength", base.torchStrength.toDouble()).toFloat().coerceIn(0.05f, 1f),
            vpnApp = o.optString("vpnApp", base.vpnApp).take(256),
            useShizuku = o.optBoolean("useShizuku", base.useShizuku),
            updateAuto = o.optBoolean("updateAuto", base.updateAuto),
            reduceMotion = o.optBoolean("reduceMotion", base.reduceMotion),
            highContrast = o.optBoolean("highContrast", base.highContrast),

            backupFolder = o.optString("backupFolder", base.backupFolder),
            backupEveryDays = o.optInt("backupEveryDays", base.backupEveryDays).coerceIn(0, 365),
            lastBackupAt = o.optLong("lastBackupAt", base.lastBackupAt),
            syncEnabled = o.optBoolean("syncEnabled", base.syncEnabled),
            syncPassphrase = o.optString("syncPassphrase", base.syncPassphrase),
            deviceId = o.optString("deviceId", base.deviceId),
            syncLastHash = o.optString("syncLastHash", base.syncLastHash),
            syncLastStamp = o.optLong("syncLastStamp", base.syncLastStamp),
            syncLastAt = o.optLong("syncLastAt", base.syncLastAt),

            kidsApps = strings("kidsApps", base.kidsApps).toSet(),
            kidsMode = o.optBoolean("kidsMode", base.kidsMode),
        )
    }.getOrNull()

    private const val ACCENT_COUNT = 20
}
