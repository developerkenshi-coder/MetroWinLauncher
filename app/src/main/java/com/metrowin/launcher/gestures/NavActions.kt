package com.metrowin.launcher.gestures

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import com.metrowin.launcher.MainActivity
import com.metrowin.launcher.data.NavBarOpts
import com.metrowin.launcher.data.NavButtons
import com.metrowin.launcher.data.RecentTasks
import com.metrowin.launcher.data.ShizukuNavMode
import com.metrowin.launcher.data.ShizukuShell
import com.metrowin.launcher.notifications.NotificationHub
import kotlin.concurrent.thread

/**
 * What a button of the navigation bar does, by its character (a [NavButtons.Kind] code, or [NavBarOpts.LAST_APP] and [NavBarOpts.CLOSE_APP]): a tap on
 * the button, the long press that was chosen for another, the swipe that changes app. Runs on the main thread; what needs the list of the apps used
 * last (the usage access) is asked on another and comes back here.
 */
internal object NavActions {
    private val main = Handler(Looper.getMainLooper())

    fun run(service: AccessibilityService, code: Char) {
        when (code) {
            NavButtons.Kind.Back.code -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            NavButtons.Kind.Start.code -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            NavButtons.Kind.Search.code -> openLauncher(service) { it.putExtra(MainActivity.EXTRA_SEARCH, true) }
            NavButtons.Kind.Recents.code -> LockAccessibilityService.recents()
            NavButtons.Kind.Notifications.code -> openActionCenter(service)
            NavButtons.Kind.Lock.code -> LockAccessibilityService.lock()
            NavButtons.Kind.Screenshot.code -> LockAccessibilityService.perform(SystemAction.Screenshot)
            NavButtons.Kind.Voice.code -> openLauncher(service) { it.putExtra(MainActivity.EXTRA_VOICE, true) }
            NavButtons.Kind.PowerMenu.code -> LockAccessibilityService.perform(SystemAction.PowerMenu)
            NavButtons.Kind.ActionCenter.code -> openActionCenter(service)
            NavButtons.Kind.Settings.code -> openLauncher(service) { it.putExtra(MainActivity.EXTRA_SETTINGS, true) }
            NavBarOpts.LAST_APP -> otherApp(service, 1)
            NavBarOpts.CLOSE_APP -> closeFront(service)
        }
    }

    /**
     * The Action Center of the launcher: its own panel when the launcher is in front, over the app otherwise. Where it is off, or cannot be put up
     * over an app, the shade of Android opens, so the button is never dead.
     */
    private fun openActionCenter(service: AccessibilityService) {
        when {
            !com.metrowin.launcher.data.SettingsStore.of(service).actionCenterOn() -> LockAccessibilityService.perform(SystemAction.Notifications)
            LockAccessibilityService.launcherInFront -> openLauncher(service) { it.putExtra(MainActivity.EXTRA_ACTION_CENTER, true) }
            !NotificationHub.openActionCenter() -> LockAccessibilityService.perform(SystemAction.Notifications)
        }
    }

    /**
     * Puts the bar away, and Android's with it: the phone goes to the gestures (Shizuku, the only way to change that), the bar of the launcher has nothing to
     * sit on, and a handle stays over the line of the gestures. Without Shizuku nothing changes and the user is told why.
     */
    fun hideBar(service: AccessibilityService) {
        if (!ShizukuShell.ready()) return com.metrowin.launcher.ui.actioncenter.MetroToast.show(service, com.metrowin.launcher.R.string.nav_hide_no_shizuku)
        thread(name = "nav-hide") {
            val ok = ShizukuNavMode.set(gestures = true)
            main.post {
                if (!ok) return@post com.metrowin.launcher.ui.actioncenter.MetroToast.show(service, com.metrowin.launcher.R.string.nav_hide_failed)
                com.metrowin.launcher.data.NavBarOptions.of(service).update { it.copy(hidden = true) }
                LockAccessibilityService.syncNavBar()
            }
        }
    }

    /** Brings the three buttons of Android and the bar of the launcher back (the handle, or the switch turned off). */
    fun showBar(service: AccessibilityService) {
        thread(name = "nav-show") {
            val ok = ShizukuShell.ready() && ShizukuNavMode.set(gestures = false)
            main.post {
                if (!ok) return@post com.metrowin.launcher.ui.actioncenter.MetroToast.show(service, com.metrowin.launcher.R.string.nav_show_failed)
                com.metrowin.launcher.data.NavBarOptions.of(service).update { it.copy(hidden = false) }
                LockAccessibilityService.syncNavBar()
            }
        }
    }

    /** The settings of the bar, from a long press between its buttons. */
    fun openBarSettings(service: AccessibilityService) = openLauncher(service) {
        it.putExtra(MainActivity.EXTRA_SETTINGS, true).putExtra(MainActivity.EXTRA_SETTINGS_PAGE, "NavBar")
    }

    private fun openLauncher(service: AccessibilityService, extras: (Intent) -> Intent) {
        runCatching {
            service.startActivity(extras(Intent(service, MainActivity::class.java)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        }
    }

    /** A touch on the bar where there is no button, during a call: the way back to the call (the logo always goes Home). */
    fun openCall(service: AccessibilityService) {
        runCatching {
            service.startActivity(Intent(service, com.metrowin.launcher.calls.InCallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
        }
    }

    /** A call is on (set by the service that follows the calls). */
    @Volatile
    var callActive = false

    /**
     * The app used [back] places before the one in front (1: the one before). Without the usage access there is no list, and nothing happens: the
     * recent apps open instead, so the user is not left wondering.
     */
    fun otherApp(service: AccessibilityService, back: Int) {
        thread(name = "nav-other-app") {
            val cards = RecentTasks.read(service, 6)
            val front = NotificationHub.foregroundPackage
            // The list is newest first and starts with the app in front, unless it is the launcher itself.
            val at = cards.indexOfFirst { it.packageName == front }.coerceAtLeast(0)
            val target = cards.getOrNull(at + back) ?: cards.getOrNull(back)
            main.post { if (target == null || !RecentTasks.launch(service, target)) LockAccessibilityService.recents() }
        }
    }

    /** The app in front is stopped (with Shizuku, for good; without, as far as Android lets a launcher) and the phone goes Home. */
    private fun closeFront(service: AccessibilityService) {
        val front = NotificationHub.foregroundPackage ?: return
        if (front == service.packageName) return
        RecentTasks.close(service, RecentTasks.Card(front, null, 0L))
        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
        // Said once, so that nobody wonders why the app is still there: without Shizuku this only stops its background work.
        if (!ShizukuShell.ready()) com.metrowin.launcher.ui.actioncenter.MetroToast.show(service, com.metrowin.launcher.R.string.nav_close_no_shizuku)
    }

    /** Whether [context] has the usage access the list of apps needs. */
    fun hasList(context: Context) = com.metrowin.launcher.data.UsageAccess.granted(context)
}
