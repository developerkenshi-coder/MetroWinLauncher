package com.metrowin.launcher.data

import android.app.ActivityOptions
import android.view.View
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import androidx.core.net.toUri
import com.metrowin.launcher.R
import com.metrowin.launcher.model.AppCategory
import com.metrowin.launcher.model.AppItem
import com.metrowin.launcher.calls.DialerRole
import com.metrowin.launcher.dialer.DialerActivity
import com.metrowin.launcher.model.Glyph
import com.metrowin.launcher.model.Launch
import com.metrowin.launcher.notes.NotesActivity
import com.metrowin.launcher.todo.TodoActivity
import com.metrowin.launcher.model.LiveKind

/**
 * Builds the app list: every launchable app of the device, in every profile (personal, work, clone),
 * plus the Windows Phone stock apps ([MetroCatalog]) that the device can play.
 *
 * An app is always listed under its own name. When a stock entry maps onto it, the stock entry is
 * added next to it ("Browser" beside "Chrome"); when both have the same name ("Calculator")
 * they are one entry, which takes the Metro glyph.
 */
class AppRepository(private val context: Context) {
    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val userManager = context.getSystemService(UserManager::class.java)
    private val pm = context.packageManager
    private val owner = Process.myUserHandle()
    private val profiles = ProfilesController(context)

    /** Blocking, call it off the main thread. Returns the list in alphabetical order. */
    fun load(): List<AppItem> {
        val own = context.packageName
        val ownerActivities = launcherApps.getActivityList(null, owner).filter { it.componentName.packageName != own }
        // A profile can be unavailable (a paused work profile): it must not take the other apps down with it.
        val otherActivities = launcherApps.profiles.filter { it != owner }.flatMap { profile ->
            runCatching { launcherApps.getActivityList(null, profile) }.getOrDefault(emptyList())
        }

        // Stock apps are matched against the owner's apps only.
        val byPackage = ownerActivities.groupBy { it.componentName.packageName }
        val claimed = HashSet<ComponentName>()
        val merged = HashSet<ComponentName>()
        val items = ArrayList<AppItem>(ownerActivities.size + otherActivities.size + MetroCatalog.apps.size)

        val noPhone = TabletOptions.noPhone(context)
        for (stock in MetroCatalog.apps) {
            if (noPhone && stock.id in TabletOptions.PHONE_APPS) continue
            val id = MetroCatalog.idOf(stock)
            val label = context.getString(stock.label)
            // With MetroGram on the phone its own app is the one the tile opens (and the number it publishes is that app's); without it, the page that explains and downloads it.
            val mini = MiniApps.activities[stock.id]?.takeUnless { stock.id == MetroGram.ID && MetroGram.PACKAGE in byPackage }
            if (stock.id == MetroGram.ID && mini != null && MetroGram.PACKAGE in TileFeed.tiles.value) TileFeed.clear(context, MetroGram.PACKAGE)
            mini?.let { activity ->
                items += AppItem(
                    id = id,
                    label = label,
                    launch = Launch.Activity(ComponentName(context, activity), owner),
                    glyph = stock.glyph,
                    live = stock.live,
                    packageName = context.packageName,
                )
                continue
            }
            val action = stock.settingsAction
            if (action != null) {
                if (queryActivities(Intent(action)).isNotEmpty()) {
                    items += AppItem(id, label, Launch.Action(action), stock.glyph, stock.live)
                }
                continue
            }
            val info = findLauncherActivity(stock, byPackage, claimed) ?: continue
            claimed += info.componentName
            if (AppSections.fold(info.label?.toString().orEmpty()) == AppSections.fold(label)) merged += info.componentName
            items += AppItem(
                id = id,
                label = label,
                launch = Launch.Activity(info.componentName, owner),
                glyph = stock.glyph,
                live = stock.live,
                packageName = info.componentName.packageName,
                removable = !info.isSystemApp(),
                category = AppCategory.fromAndroid(info.applicationInfo.category),
                installedAt = info.firstInstallTime,
            )
        }

        items += AppItem(
            id = SETTINGS_ID,
            label = context.getString(R.string.app_launcher_settings),
            launch = Launch.Internal(ROUTE_SETTINGS),
            glyph = Glyph.Settings,
        )
        items += AppItem(
            id = WEATHER_ID,
            label = context.getString(R.string.weather_title),
            launch = Launch.Internal(ROUTE_WEATHER),
            glyph = Glyph.Weather,
            live = LiveKind.Weather,
        )
        if (pm.hasSystemFeature(PackageManager.FEATURE_CAMERA_FLASH)) {
            items += AppItem(
                id = TORCH_ID,
                label = context.getString(R.string.torch_title),
                launch = Launch.Internal(ROUTE_TORCH),
                glyph = Glyph.Flashlight,
                live = LiveKind.Torch,
            )
        }
        items += AppItem(
            id = KIDS_ID,
            label = context.getString(R.string.kids_title),
            launch = Launch.Internal(ROUTE_KIDS),
            glyph = Glyph.Kids,
        )

        ownerActivities.filterNot { it.componentName in merged }.mapTo(items) { toItem(it, owner) }
        otherActivities.mapTo(items) { toItem(it, it.user) }
        return AppSections.sort(items)
    }

    private fun toItem(info: LauncherActivityInfo, user: UserHandle): AppItem {
        val isOwner = user == owner
        val type = if (isOwner) null else profiles.typeOf(user)
        val component = info.componentName
        return AppItem(
            id = "app:${component.flattenToShortString()}" +
                if (isOwner) "" else "@${userManager.getSerialNumberForUser(user)}",
            label = info.label?.toString()?.takeIf { it.isNotBlank() } ?: component.packageName,
            launch = Launch.Activity(component, user),
            packageName = component.packageName,
            removable = isOwner && !info.isSystemApp(),
            isWork = !isOwner && type != ProfileType.Private,
            isPrivate = type == ProfileType.Private,
            category = AppCategory.fromAndroid(info.applicationInfo.category),
            installedAt = info.firstInstallTime,
            // Whichever weather app is pinned, its tile shows the forecast of the launcher.
            live = when {
                isOwner && WeatherApps.matches(component.packageName) -> LiveKind.Weather
                // Any gallery app (Samsung Gallery, Google Photos, the album of vivo...) shows the same turning pictures as the Photos tile.
                isOwner && GalleryApps.matches(component.packageName) -> LiveKind.Photos
                else -> null
            },
        )
    }

    /** How the window of an app comes in for each style; 0 is no animation at all. */
    private fun windowEnter(style: LaunchAnimation): Int = when (style) {
        LaunchAnimation.Fade -> R.anim.app_enter_fade
        LaunchAnimation.Slide -> R.anim.app_enter_slide
        LaunchAnimation.Rise -> R.anim.app_enter_rise
        LaunchAnimation.Zoom -> R.anim.app_enter_zoom
        LaunchAnimation.Instant -> 0
        LaunchAnimation.Turnstile -> R.anim.app_enter_turnstile
        else -> R.anim.app_enter
    }

    /**
     * [growFrom] is the place on screen (in the window of [anchor]) the app grows out of, for the expand animation;
     * without it the app opens with the fade of the launcher.
     */
    fun launch(item: AppItem, sourceBounds: Rect?, growFrom: Rect? = null, anchor: View? = null, original: Boolean = false, window: LaunchAnimation = LaunchAnimation.Turnstile): Boolean {
        // The page turns itself only when the app does not also grow out of the tile: the two together overlap.
        // A result of the search inside a mini app is one of the launcher's own activities too, and opens with the same transition.
        val inside = (item.launch as? Launch.Link)?.uri?.let(MiniLink::parse)
        val ownPage = LaunchPlans.turnsOwnPage(original, window, growing = growFrom != null && anchor != null) &&
            ((item.launch as? Launch.Activity)?.component?.packageName == context.packageName || inside != null)
        val options = when {
            growFrom != null && anchor != null ->
                ActivityOptions.makeScaleUpAnimation(anchor, growFrom.left, growFrom.top, growFrom.width(), growFrom.height()).toBundle()
            // An activity of the launcher turns its own page in (see PageTurn): its window just stays.
            ownPage -> ActivityOptions.makeCustomAnimation(context, 0, R.anim.launcher_hold).toBundle()
            // The turnstile of the original Windows Phone: the window swings in around its left edge.
            original -> ActivityOptions.makeCustomAnimation(context, R.anim.app_enter_original, R.anim.launcher_hold).toBundle()
            else -> ActivityOptions.makeCustomAnimation(context, windowEnter(window), R.anim.launcher_hold).toBundle()
        }
        return runCatching {
            when (val target = item.launch) {
                is Launch.Activity -> startActivity(target, sourceBounds, options, ownPage)
                is Launch.Action ->
                    context.startActivity(Intent(target.action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), options)
                is Launch.Internal -> Unit // handled by the UI, there is no activity to start
                is Launch.Widget -> Unit // a widget tile has nothing to open
                is Launch.Link -> {
                    val shortcut = ShortcutDef.appShortcutParts(target.uri)
                    val number = PhoneCalls.numberOf(target.uri)
                    val textTo = target.uri.takeIf { it.startsWith(MiniLink.SMS) }?.removePrefix(MiniLink.SMS)?.let(android.net.Uri::decode)
                    if (textTo != null) {
                        // A text found by the search: its conversation, in the messages of the launcher.
                        context.startActivity(
                            Intent(context, com.metrowin.launcher.messages.MessagesActivity::class.java)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(com.metrowin.launcher.messages.MessagesActivity.EXTRA_ADDRESS, textTo),
                            options,
                        )
                    } else if (inside != null) {
                        val (kind, id) = inside
                        if (kind == MiniLink.SCENE) {
                            // A scene is applied at once, with no screen: the same commands as the page of the scenes.
                            applyScene(id)
                            return@runCatching
                        }
                        if (kind == MiniLink.APPS) {
                            val apps = id.split('\n').mapNotNull(android.content.ComponentName::unflattenFromString)
                            com.metrowin.launcher.gestures.MultiWindow.group(context, apps)
                            return@runCatching
                        }
                        val fdroid = kind == MiniLink.FDROID || kind == MiniLink.FDROID_LIST || kind == MiniLink.FDROID_SEARCH
                        val page = when {
                            fdroid -> com.metrowin.launcher.fdroid.FdroidActivity::class.java
                            kind == MiniLink.MAPS -> com.metrowin.launcher.maps.MapsActivity::class.java
                            kind == MiniLink.NOTE -> NotesActivity::class.java
                            kind == MiniLink.WALLET -> com.metrowin.launcher.wallet.WalletActivity::class.java
                            kind == MiniLink.MAIL -> com.metrowin.launcher.mail.MailActivity::class.java
                            kind == MiniLink.DATA_LIMIT -> com.metrowin.launcher.datasense.DataSenseActivity::class.java
                            kind == MiniLink.RECENTS -> com.metrowin.launcher.recents.RecentsActivity::class.java
                            else -> TodoActivity::class.java
                        }
                        val intent = Intent(context, page)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            .putExtra(com.metrowin.launcher.ui.mini.PageTurn.EXTRA, ownPage)
                        when (kind) {
                            MiniLink.FDROID -> intent.putExtra(com.metrowin.launcher.fdroid.FdroidActivity.EXTRA_PACKAGE, id)
                            MiniLink.FDROID_LIST -> intent.putExtra(com.metrowin.launcher.fdroid.FdroidActivity.EXTRA_LIST, id)
                            MiniLink.FDROID_SEARCH -> intent.putExtra(com.metrowin.launcher.fdroid.FdroidActivity.EXTRA_QUERY, id)
                            // The map takes the text as a shared one: a point opens at once, words go to its search.
                            MiniLink.MAPS -> intent.setAction(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, id)
                            MiniLink.NOTE -> intent.putExtra(NotesActivity.EXTRA_NOTE, id)
                            MiniLink.TODO_LIST -> intent.putExtra(TodoActivity.EXTRA_LIST, id)
                            MiniLink.WALLET -> intent.putExtra(com.metrowin.launcher.wallet.WalletActivity.EXTRA_CARD, id)
                            MiniLink.MAIL -> intent.putExtra(com.metrowin.launcher.mail.MailLink.ACCOUNT, id)
                            MiniLink.DATA_LIMIT, MiniLink.RECENTS -> Unit
                            else -> intent.putExtra(TodoActivity.EXTRA_TODO, id.toLong())
                        }
                        context.startActivity(intent, options)
                    } else if (shortcut != null) {
                        // A shortcut of an app, pinned to Start: the system starts it (only for the app that is the phone's Home).
                        val (pkg, serial, id) = shortcut
                        val own = AppShortcuts.ownIntent(context, pkg, id)
                        if (own != null) context.startActivity(own, options) else launcherApps.startShortcut(pkg, id, null, options, userManager.getUserForSerialNumber(serial) ?: owner)
                    } else if (number != null) {
                        // A speed dial tile: it calls at once when the phone permission was given, else it opens the dialer.
                        val direct = LivePermissions.isGranted(context, PhoneCalls.permission)
                        com.metrowin.launcher.calls.DialerRole.call(context, number, direct)
                    } else if (target.uri.startsWith("content://media/")) {
                        // A file the search found: opened by the app that handles its kind, which is let read it this once.
                        val file = target.uri.toUri()
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW).setDataAndType(file, context.contentResolver.getType(file))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION),
                            options,
                        )
                    } else {
                        // A navigation address tries Google Maps, then any map app, then the page of Google Maps; the others open as they are.
                        val opened = Places.fallbacks(target.uri).any { address ->
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, address.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), options)
                            }.isSuccess
                        }
                        check(opened) { "nothing opens ${target.uri}" }
                    }
                }
            }
        }.logged("apps.launch", withMessage = false).isSuccess
    }

    /** Applies the scene of the system settings called [name] (the commands of the page of the scenes, run as it runs them). */
    private fun applyScene(name: String) {
        val scene = com.metrowin.launcher.systemsettings.SettingsPrefs.scenes(context).firstOrNull { it.name == name }
        if (scene == null) {
            com.metrowin.launcher.ui.actioncenter.MetroToast.show(context, R.string.hub_scene_gone)
            return
        }
        com.metrowin.launcher.systemsettings.SettingsExtras.sceneCmds(scene).forEach { com.metrowin.launcher.systemsettings.exec(context, *it) }
        com.metrowin.launcher.ui.actioncenter.MetroToast.show(context, R.string.ssx_scene_applied)
    }

    private fun startActivity(target: Launch.Activity, sourceBounds: Rect?, options: android.os.Bundle, turnPage: Boolean = false) {
        if (target.component.packageName == context.packageName) {
            val intent = Intent().setComponent(target.component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(com.metrowin.launcher.ui.mini.PageTurn.EXTRA, turnPage)
            context.startActivity(intent, options)
            return
        }
        try {
            launcherApps.startMainActivity(target.component, target.user, sourceBounds, options)
        } catch (e: RuntimeException) {
            if (target.user != owner) throw e
            val intent = Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(target.component)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            context.startActivity(intent, options)
        }
    }

    /**
     * The info page of an app of another profile (a clone, a work app) opens in that profile: by package name alone it is the page of the owner's app of the same name,
     * and its Uninstall removes that one. False for the owner's apps, which keep the usual page.
     */
    fun appInfo(item: AppItem): Boolean {
        val launch = item.launch as? Launch.Activity ?: return false
        if (launch.user == owner) return false
        return runCatching { launcherApps.startAppDetailsActivity(launch.component, launch.user, null, null) }.logged("apps.details", withMessage = false).isSuccess
    }

    fun uninstall(item: AppItem): Boolean {
        val pkg = item.packageName ?: return false
        return runCatching {
            context.startActivity(
                Intent(Intent.ACTION_DELETE, "package:$pkg".toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.logged("apps.details", withMessage = false).isSuccess
    }

    /** Calls [onChange] whenever apps are installed, updated or removed. Returns the stop function. */
    fun observe(onChange: (packages: List<String>) -> Unit): () -> Unit {
        val callback = object : LauncherApps.Callback() {
            override fun onPackageRemoved(packageName: String, user: UserHandle) = onChange(listOf(packageName))
            override fun onPackageAdded(packageName: String, user: UserHandle) = onChange(listOf(packageName))
            override fun onPackageChanged(packageName: String, user: UserHandle) = onChange(listOf(packageName))
            override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) =
                onChange(packageNames.toList())

            override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) =
                onChange(packageNames.toList())
        }
        launcherApps.registerCallback(callback, Handler(Looper.getMainLooper()))
        return { launcherApps.unregisterCallback(callback) }
    }

    private fun findLauncherActivity(
        stock: StockApp,
        byPackage: Map<String, List<LauncherActivityInfo>>,
        claimed: Set<ComponentName>,
    ): LauncherActivityInfo? {
        // Once the launcher is the phone app of the phone, the Phone tile opens its own dialer.
        if (stock.id == "phone" && DialerRole.isDefault(context)) {
            byPackage[context.packageName]?.firstOrNull { it.name == DialerActivity::class.java.name }?.let { return it }
        }
        for (pkg in candidatePackages(stock)) {
            byPackage[pkg]?.firstOrNull { it.componentName !in claimed }?.let { return it }
        }
        return null
    }

    private fun candidatePackages(stock: StockApp): Sequence<String> = sequence {
        for (target in stock.targets) {
            when (target) {
                is Target.Pkg -> yield(target.name)
                is Target.Category ->
                    yieldAll(handlers(Intent(Intent.ACTION_MAIN).addCategory(target.category)))
                is Target.Action -> {
                    val intent = Intent(target.action)
                    target.data?.let { intent.data = it.toUri() }
                    if (target.defaultOnly) {
                        defaultHandler(intent)?.let { yield(it) }
                    } else {
                        yieldAll(handlers(intent))
                    }
                }
            }
        }
    }.distinct()

    /** Packages that handle [intent], preinstalled apps first. */
    private fun handlers(intent: Intent): List<String> =
        queryActivities(intent)
            .sortedByDescending { it.activityInfo.applicationInfo.isSystemApp() }
            .map { it.activityInfo.packageName }

    /** The app the user chose as default for [intent], or null if they never chose (or it is the chooser). */
    private fun defaultHandler(intent: Intent): String? {
        val resolved = if (Build.VERSION.SDK_INT >= 33) {
            pm.resolveActivity(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        }
        return resolved?.activityInfo?.packageName?.takeIf { it != "android" }
    }

    private fun queryActivities(intent: Intent): List<ResolveInfo> =
        if (Build.VERSION.SDK_INT >= 33) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }

    private fun LauncherActivityInfo.isSystemApp() = applicationInfo.isSystemApp()

    private fun ApplicationInfo.isSystemApp() = flags and ApplicationInfo.FLAG_SYSTEM != 0

    companion object {
        const val SETTINGS_ID = "launcher:settings"
        const val ROUTE_SETTINGS = "settings"
        const val KIDS_ID = "launcher:kids"
        const val ROUTE_KIDS = "kids"
        const val TORCH_ID = "launcher:torch"
        const val ROUTE_TORCH = "torch"
        /** The tiles of a note and of a countdown open their editor; these routes tell them apart from the launcher's pages. */
        const val ROUTE_NOTE = "note"
        const val ROUTE_COUNTDOWN = "countdown"

        /** A counter goes up by a touch, a checklist opens its list, and the world clock and the moon do nothing when touched. */
        const val ROUTE_COUNTER = "counter"
        const val ROUTE_CHECKLIST = "checklist"

        /** An info tile opens the choice of what it shows. */
        const val ROUTE_INFO = "info"
        const val ROUTE_NONE = "none"

        /** The tiles that open a page of the launcher itself: an album, a group of people, a timer, the news… */
        const val ROUTE_ALBUM = "album"
        const val ROUTE_GROUP = "group"
        const val ROUTE_TIMER = "timer"
        const val ROUTE_STOPWATCH = "stopwatch"
        const val ROUTE_NEWS = "news"
        const val ROUTE_FINANCE = "finance"
        const val ROUTE_DIALGRID = "dialgrid"
        const val ROUTE_PEOPLEHUB = "peoplehub"
        const val ROUTE_REMINDERS = "reminders"
        const val ROUTE_STEPS = "steps"
        const val ROUTE_TOGGLE = "toggle"
        const val ROUTE_RECORDER = "recorder"
        const val ROUTE_WALLET = "wallet"
        const val ROUTE_WHEREAMI = "whereami"
        const val ROUTE_PARKING = "parking"
        const val ROUTE_USAGE = "usage"
        const val ROUTE_MONITOR = "monitor"
        const val WEATHER_ID = "launcher:weather"
        const val ROUTE_WEATHER = "weather"
    }
}
