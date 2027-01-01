package com.metrowin.launcher.gestures

import com.metrowin.launcher.data.TabletCenter
import com.metrowin.launcher.data.RecentTasks
import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeProvider
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import com.metrowin.launcher.R
import com.metrowin.launcher.data.LauncherSettings
import com.metrowin.launcher.data.NavBarOpts
import com.metrowin.launcher.data.NavBarFit
import com.metrowin.launcher.data.NavBarStyle
import com.metrowin.launcher.data.NavButtons
import com.metrowin.launcher.data.NavGlyphs
import com.metrowin.launcher.data.NavTouch
import com.metrowin.launcher.notifications.NotificationHub
import com.metrowin.launcher.notifications.overBars
import com.metrowin.launcher.ui.anim.HapticPolicy
import com.metrowin.launcher.ui.anim.HapticRoute
import com.metrowin.launcher.ui.anim.TapFeedbackPlayer
import java.util.Calendar
import kotlin.concurrent.thread

/** Everything the bar is made from, read when it is made (and again when a setting changes): what the bar does and how it looks. */
internal data class NavConfig(
    val holdMs: Int,
    val spacing: Int,
    val style: NavBarStyle,
    val tint: Boolean,
    val order: String,
    val opts: NavBarOpts,
    /** The launcher's own tap vibration and click (as the settings say), or the system's effect. */
    val ownHaptics: Boolean = false,
    val strength: Int = 100,
    val sound: Boolean = false,
    val volume: Int = 100,
    /** The accent of the theme, for what is drawn in it. */
    val accent: Int = Color.rgb(27, 161, 226),
    /** With the gestures of Android: the buttons come up from a handle for a few seconds, and are away otherwise. */
    val peek: Boolean = false,
    /** The bar is put away (the phone is on the gestures for it): the handle brings the buttons of Android back, instead of showing the bar for a moment. */
    val hidden: Boolean = false,
)

/**
 * The buttons of Windows Phone (back, the Windows logo, search, and what the user chose to have) drawn over the navigation bar area.
 * Appears immediately when enabled and stays visible until disabled by the user; the logo held for the time chosen opens the recent apps (or what
 * the user set) without waiting for the finger to lift. See [NavConfig] for what can be chosen and [NavTouch] for how a finger is read.
 */
internal class NavBarOverlay(private val service: AccessibilityService) {
    private var bar: Bar? = null
    private var cfg: NavConfig? = null
    // The bar of Android is on screen (it goes away in a video or a game): ours is out of sight and takes no touch while it is not.
    private var systemBarShown = true
    private val blurListener = java.util.function.Consumer<Boolean> { handler.post { restyle() } }
    private var blurListening = false
    init {
        NavBarColor.onOwnChanged = { handler.post { restyle() } }
    }
    private var attempts = 0
    private val handler = Handler(Looper.getMainLooper())
    private val player by lazy { TapFeedbackPlayer(service) }
    private var curBg = Color.BLACK
    private var curInk = Color.WHITE
    private val strips = NavStrips(service, { lift() }, { curBg to curInk }) { peek() }

    // With the gestures of Android the buttons are away until the handle is touched.
    private var peeking = false
    private val unpeekRun = Runnable { unpeek() }

    private fun lift(): Int = if (cfg?.peek == true) barHeight(service) + (PEEK_DP * service.resources.displayMetrics.density).toInt() else heightPx() - bleedPx()

    /** The handle was touched: the buttons come up and stay while they are used, then go. */
    private fun peek() {
        val view = bar ?: return
        if (cfg?.hidden == true) return NavActions.showBar(service)
        peeking = true
        strips.hideHandle()
        (view.layoutParams as? WindowManager.LayoutParams)?.let { applyTouch(view, it) }
        view.animate().cancel()
        view.alpha = 0f
        view.animate().alpha(1f).setDuration(SLIDE_MS).start()
        handler.removeCallbacks(unpeekRun)
        handler.postDelayed(unpeekRun, PEEK_MS)
    }

    private fun unpeek() {
        val view = bar ?: return
        peeking = false
        view.animate().cancel()
        view.animate().alpha(0f).setDuration(SLIDE_MS).withEndAction {
            (view.layoutParams as? WindowManager.LayoutParams)?.let { applyTouch(view, it) }
            if (cfg?.peek == true) strips.showHandle(barHeight(service))
        }.start()
    }

    /** A touch on the bar while it is up keeps it up. */
    private fun touchedBar() {
        if (peeking) { handler.removeCallbacks(unpeekRun); handler.postDelayed(unpeekRun, PEEK_MS) }
    }

    /** Whether the buttons are in sight: the bar of Android is on screen, no lock screen, no game. */
    private fun inSight() = systemBarShown && !locked && !gameHidden

    private fun pushStrips() {
        val c = cfg ?: return
        strips.sync(inSight())
    }

    /** A game is in front: the buttons are slid away, and take no touch (see [GameBars]). */
    private var gameHidden = false

    // What the bar tells besides the buttons: unread notifications, a low battery, a call on.
    private var notifCount = 0
    private var batteryLevel = 100
    private var charging = false

    // The lock screen of Android is up: the buttons are out of sight and take no touch, so a tap can never reach it through them (Back and Home sent
    // from here to the lock screen are what left the phone stuck until the screen was turned off and on).
    private var locked = false
    private var receiving = false
    private val lockCheck = Runnable { checkLock() }
    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_BATTERY_CHANGED -> {
                    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                    batteryLevel = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, scale) * 100 / scale
                    charging = intent.getIntExtra(BatteryManager.EXTRA_STATUS, 0).let { it == BatteryManager.BATTERY_STATUS_CHARGING || it == BatteryManager.BATTERY_STATUS_FULL }
                    pushIndicators()
                }
                // The minute: a night that begins or ends changes the colour.
                Intent.ACTION_TIME_TICK -> restyle()
                // The screen came on or went off: the phone may have changed its theme meanwhile, or made its bar again.
                else -> { checkLock(); restyle(); recoverSystemBar() }
            }
        }
    }

    private fun checkLock() {
        handler.removeCallbacks(lockCheck)
        locked = service.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true
        val view = bar ?: return
        view.visibility = if (locked) View.INVISIBLE else View.VISIBLE
        (view.layoutParams as? WindowManager.LayoutParams)?.let { applyTouch(view, it) }
        syncStrip()
        // Android says "unlocked" to a service some tenths of a second late: asked again until the lock screen is gone (only with the screen on).
        if (locked && service.getSystemService(android.os.PowerManager::class.java)?.isInteractive == true) handler.postDelayed(lockCheck, LOCK_CHECK_MS)
    }

    fun isShown() = bar != null

    /**
     * The bar of Android is made again when the phone changes its theme, and the word that it is back may never reach the window of ours (it was out of
     * sight, or the screen was off): the buttons would stay away, as for a game, until the switch is turned off and on. Asked of the insets now; this only
     * brings the bar back, never takes it away (a window over the bars may never see them).
     */
    private fun recoverSystemBar() {
        val view = bar ?: return
        if (systemBarShown || android.os.Build.VERSION.SDK_INT < 30) return
        if (view.rootWindowInsets?.isVisible(android.view.WindowInsets.Type.navigationBars()) == true) setShown(view, true)
    }

    /** A swipe up on the bar with the strip of the last apps on. */
    private fun showRecentsStrip() = strips.showRecents()

    /** Unread notifications, for the dot on the logo. */
    fun notifications(count: Int) {
        notifCount = count
        pushIndicators()
    }

    /** A call began or ended: the bar is green while it is on. */
    fun callChanged() { restyle(); bar?.callTouch() }

    /** The app in front changed: a bar with a colour for it takes it. */
    fun appChanged() {
        restyle()
        scheduleRealign()
        scheduleTasks()
    }

    // A tablet (the buttons at the ends) shows the apps used last in the middle, as a taskbar.
    private val tasksRun = Runnable {
        if (cfg?.opts?.align != NavButtons.ALIGN_EDGES || locked) return@Runnable
        thread(name = "nav-tasks") {
            val pm = service.packageManager
            val found = RecentTasks.read(service, TASKS).mapNotNull { card ->
                val pkg = card.packageName ?: return@mapNotNull null
                runCatching { Task(card, pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString(), pm.getApplicationIcon(pkg)) }.getOrNull()
            }
            handler.post { bar?.tasks(found) }
        }
    }

    private fun scheduleTasks() {
        handler.removeCallbacks(tasksRun)
        handler.postDelayed(tasksRun, TASKS_AFTER_MS)
    }

    private fun pushIndicators() {
        val o = cfg?.opts ?: return
        bar?.indicators(if (o.notifDot) notifCount else 0, if (!o.batteryDot || charging) 0 else if (batteryLevel <= LOW_RED) 2 else if (batteryLevel <= LOW_AMBER) 1 else 0)
    }

    /** Light, dark, the one of Android now, the greys of Windows Phone: the colours of the bar and of its buttons. */
    private fun palette(style: NavBarStyle): Pair<Int, Int> {
        val night = nightNow(style)
        return when {
            style == NavBarStyle.Phone -> if (night) Color.rgb(31, 31, 31) to Color.WHITE else Color.rgb(221, 221, 221) to Color.rgb(32, 32, 32)
            night -> Color.BLACK to Color.WHITE
            else -> Color.rgb(230, 230, 230) to Color.rgb(32, 32, 32)
        }
    }

    /** Dark when the style says so, when the hours the user chose say so, or when the phone is dark. */
    private fun nightNow(style: NavBarStyle): Boolean {
        val o = cfg?.opts
        return when {
            style == NavBarStyle.Dark -> true
            style == NavBarStyle.Light -> false
            o != null && o.sunNight && !o.sunLat.isNaN() && !o.sunLon.isNaN() -> !com.metrowin.launcher.maps.Sun.isDay(System.currentTimeMillis(), o.sunLat, o.sunLon)
            o != null && o.nightFrom >= 0 && o.nightTo >= 0 -> NavBarOpts.inNight(Calendar.getInstance().get(Calendar.HOUR_OF_DAY), o.nightFrom, o.nightTo)
            else -> service.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        }
    }

    /**
     * Puts the colours on the bar that is up, at once (the phone went dark or light, the user chose another colour): no need to turn the service
     * off and on. A call on makes it green; an app with a colour of its own gives it; in one of our own screens, with the tint on, they are the colour of
     * its page (or of its action bar); elsewhere the ones of the style.
     */
    fun restyle() {
        val view = bar ?: return
        val c = cfg ?: return
        val own = if (c.opts.perApp.isEmpty()) null else c.opts.perApp[NotificationHub.foregroundPackage]
        // The colour of the launcher's page is for the launcher's own screens: with another app in front it can be a stale one (the launcher was
        // in front when the screen went off, and the theme of the phone changed meanwhile), and the bar would keep it until the switch is turned off and on.
        // Windows of other apps that are made again (the display changed) can say "an app is in front" after the launcher came over it, so the launcher that is resumed counts too.
        val page = if (NotificationHub.foregroundPackage == null || LockAccessibilityService.launcherInFront) NavBarColor.effective else 0
        var (bg, ink) = when {
            c.opts.callGreen && NavActions.callActive -> CALL_GREEN to Color.WHITE
            own != null -> own to NavBarColor.inkOn(own)
            c.tint && page != 0 -> page to NavBarColor.inkOn(page)
            else -> palette(c.style)
        }
        if (c.opts.accentGlyphs && ColorUtils.calculateContrast(c.accent or (0xFF shl 24), bg or (0xFF shl 24)) >= ACCENT_CONTRAST) ink = c.accent
        // Transparent: a veil over a blur of what is behind the bar, in a window of its own under the buttons (the buttons of Android below are smeared out of sight).
        veil = ColorUtils.setAlphaComponent(bg, c.opts.veil * 255 / 100)
        syncStrip()
        // The strip carries the colour while it is up; if it cannot be (not blurring, broken), the bar is opaque as the others.
        view.look(if (strip.active) Color.TRANSPARENT else bg, ink, true)
        curBg = bg
        curInk = ink
        pushStrips()
    }

    @SuppressLint("NewApi")
    private fun blurOn() = !blurBroken && android.os.Build.VERSION.SDK_INT >= 31 && service.getSystemService(WindowManager::class.java).isCrossWindowBlurEnabled

    // The blurred window could not be made on this phone: the style is the colour of Android from then on.
    private var blurBroken = false

    private var veil = 0

    /** The blurred strip is up when the style asks for it, the phone blurs windows, and the bar is in sight (the bar of Android is on screen, no lock screen, no game). */
    private fun syncStrip() {
        val view = bar
        val wanted = view != null && cfg?.style == NavBarStyle.Transparent && blurOn() && systemBarShown && !locked && !gameHidden && sideOf() == SIDE_BOTTOM
        if (!wanted) return strip.hide()
        strip.show(widthPx(), heightPx(), veil)
        // Under the buttons: the window of the buttons is put up again, after the strip.
        if (strip.fresh) { strip.fresh = false; raise(view!!) }
    }

    private fun raise(view: View) {
        val windows = service.getSystemService(WindowManager::class.java)
        val params = view.layoutParams as? WindowManager.LayoutParams ?: return
        runCatching { windows.removeViewImmediate(view); windows.addView(view, params) }
    }

    /** The window that blurs what is behind the bar: a dialog of the accessibility kind, whose blur is clipped to its own area. Only looks, takes no touch. */
    @SuppressLint("NewApi")
    private inner class BlurStrip {
        private var dialog: android.app.Dialog? = null
        var fresh = false
        val active get() = dialog != null

        fun show(width: Int, height: Int, veil: Int) {
            runCatching { put(width, height, veil) }.onFailure {
                blurBroken = true
                hide()
            }
        }

        private fun put(width: Int, height: Int, veil: Int) {
            val d = dialog ?: android.app.Dialog(android.view.ContextThemeWrapper(service, android.R.style.Theme_Translucent_NoTitleBar)).also {
                // The window has no decor, and nothing to blur through, until it has a content.
                it.setContentView(View(service))
                dialog = it
                fresh = true
            }
            val w = d.window ?: return
            w.setType(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)
            w.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(veil))
            w.setBackgroundBlurRadius(cfg?.opts?.blur ?: NavBarOpts().blur)
            w.setFlags(
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                -1,
            )
            w.setGravity(Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
            w.setLayout(width, height)
            w.attributes = w.attributes.apply { y = -bleedPx() }.overBars()
            if (!d.isShowing) d.show()
        }

        fun hide() {
            val d = dialog ?: return
            dialog = null
            fresh = false
            runCatching { d.dismiss() }
        }
    }

    private val strip = BlurStrip()

    /** Slides the buttons down out of the screen (or back), and leaves the window there but untouchable and clear while they are away. */
    fun gameHidden(hidden: Boolean) {
        gameHidden = hidden
        syncStrip()
        pushStrips()
        val view = bar ?: return
        val params = view.layoutParams as? WindowManager.LayoutParams ?: return
        val away = (if (view.vertical) view.width else view.height).toFloat().coerceAtLeast(1f)
        if (hidden) {
            view.animate().cancel()
            view.animate().translationY(if (view.vertical) 0f else away).translationX(if (view.vertical) away * view.sideSign else 0f).alpha(0f).setDuration(SLIDE_MS).withEndAction { applyTouch(view, params) }.start()
        } else {
            applyTouch(view, params)
            view.animate().cancel()
            view.animate().translationY(0f).translationX(0f).alpha(if (systemBarShown) 1f else 0f).setDuration(SLIDE_MS).start()
        }
    }

    private fun applyTouch(view: View, params: WindowManager.LayoutParams) {
        val flags = if (gameHidden || locked || !systemBarShown || (cfg?.peek == true && !peeking)) params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE else params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        if (flags == params.flags) return
        params.flags = flags
        runCatching { service.getSystemService(WindowManager::class.java).updateViewLayout(view, params) }
    }

    /** Where the bar is: along the bottom (0), at the left (1) or at the right (2) edge, the last two for a phone that puts Android's buttons at the side and a user who asked for it. */
    private fun sideOf(): Int {
        if (cfg?.opts?.sideBar != true) return SIDE_BOTTOM
        val (left, right) = sideInsets(service)
        return if (right > 0) SIDE_RIGHT else if (left > 0) SIDE_LEFT else SIDE_BOTTOM
    }

    private fun heightPx(): Int {
        val fallback = (48 * service.resources.displayMetrics.density).toInt()
        // The height of the bar of the system, not more: a taller one would cover the bottom of the apps (the tabs of Reddit, for one).
        if (cfg?.peek == true) return (PEEK_DP * service.resources.displayMetrics.density).toInt() + bleedPx()
        val real = barHeight(service)
        // A little more than the bar below it, off the screen (see [bleedPx]), and not a pixel above it: the top edge is where the bar of the
        // system starts, so the bottom bars of the apps (Reddit's, for one) are not covered.
        return (if (real <= 0) fallback else real) + bleedPx()
    }

    /** The thickness of the bar at a side: what Android's buttons take there, and the bleed. */
    private fun sidePx(): Int = sideInsets(service).let { maxOf(it.first, it.second) } + bleedPx()

    // A phone that keeps the window inside the screen (ignoring FLAG_LAYOUT_NO_LIMITS) would lift the bleed over the app in front: then there is none.
    private var bleedOff = false

    private fun bleedPx() = if (bleedOff) 0 else (BLEED_DP * service.resources.displayMetrics.density).toInt()

    private val realignRun = Runnable { realign() }
    private var settle = 0

    // The size or the density of the display changed: Android tells the service later than the metrics it reads change, so it is measured again after.
    private val displayListener = object : android.hardware.display.DisplayManager.DisplayListener {
        override fun onDisplayChanged(displayId: Int) {
            bleedOff = false
            scheduleRealign(SETTLE_TIMES)
        }
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
    }

    /** The bar of Android may have changed (the app in front, the keyboard, a bar that came back): the window is measured again shortly, not on every event. */
    private fun scheduleRealign(settling: Int = 0) {
        settle = maxOf(settle, settling)
        handler.removeCallbacks(realignRun)
        handler.postDelayed(realignRun, REALIGN_MS)
    }

    /** Puts the window where [params] says now (the height of the bar of Android, the bleed). True when it moved. */
    private fun relayout(view: View): Boolean {
        val params = view.layoutParams as? WindowManager.LayoutParams ?: return false
        val fresh = params()
        if (params.height == fresh.height && params.width == fresh.width && params.gravity == fresh.gravity && params.y == fresh.y && params.x == fresh.x) return false
        params.height = fresh.height
        params.width = fresh.width
        params.gravity = fresh.gravity
        params.x = fresh.x
        params.y = fresh.y
        runCatching { service.getSystemService(WindowManager::class.java).updateViewLayout(view, params) }
        return true
    }

    /**
     * The window is read against the bar of Android as it is now, and measured where it really sits: its top edge is never above the top of
     * that bar, so the bottom bar of an app (Reddit's tabs, for one) is never under it.
     */
    private fun realign() {
        val view = bar ?: return
        if (sideOf() != SIDE_BOTTOM || cfg?.peek == true) return
        if (relayout(view)) {
            coverPx = if (systemBarShown) heightPx() - bleedPx() else 0
            syncStrip()
        }
        view.post { checkTop(view) }
        // The metrics of the service follow a change of the display about a second late, with no word of it: measured again a few times.
        if (settle > 0) { settle--; handler.postDelayed(realignRun, SETTLE_MS) }
    }

    private fun checkTop(view: Bar) {
        if (bar !== view || bleedOff || !view.isAttachedToWindow || view.height == 0 || view.translationY != 0f) return
        val at = IntArray(2)
        view.getLocationOnScreen(at)
        val screenHeight = if (android.os.Build.VERSION.SDK_INT >= 30) service.getSystemService(WindowManager::class.java).currentWindowMetrics.bounds.height() else service.resources.displayMetrics.heightPixels
        val real = barHeight(service)
        if (real > 0 && NavBarFit.excess(at[1], screenHeight - real) > 1) {
            bleedOff = true
            realign()
        }
    }

    /** The width of the screen and a bleed at each side: the corners and the edges of the bar of Android are covered too. */
    private fun widthPx(): Int {
        val screen = if (android.os.Build.VERSION.SDK_INT >= 30) service.getSystemService(WindowManager::class.java).currentWindowMetrics.bounds.width() else service.resources.displayMetrics.widthPixels
        return screen + 2 * bleedPx()
    }

    private fun params(): WindowManager.LayoutParams {
        val side = sideOf()
        val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        return if (side == SIDE_BOTTOM) {
            WindowManager.LayoutParams(widthPx(), heightPx(), WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, flags, PixelFormat.TRANSLUCENT).apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                // Pushed down by the bleed, so the part of it below the bar of Android is off the screen (the flags above allow that).
                // With the gestures of Android the buttons sit just over their line, not on it.
                y = (if (cfg?.peek == true) barHeight(service) else 0) - bleedPx()
            }.overBars()
        } else {
            WindowManager.LayoutParams(sidePx(), WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, flags, PixelFormat.TRANSLUCENT).apply {
                gravity = (if (side == SIDE_RIGHT) Gravity.END else Gravity.START) or Gravity.CENTER_VERTICAL
                x = -bleedPx()
            }.overBars()
        }
    }

    fun show(config: NavConfig) {
        val windows = service.getSystemService(WindowManager::class.java)
        cfg = config
        if (config.sound) thread(name = "nav-click") { player.prepare() } else player.release()
        val side = sideOf()
        bar?.let { view ->
            // The system took the window away (it makes its own bar again with a new theme) and it did not come back to the window: made again, as the switch turned off and on does.
            if (!view.isAttachedToWindow && SystemClock.elapsedRealtime() - view.createdAt > LOST_MS) {
                hide()
                show(config)
                return
            }
            // Shown already: what can have changed is the choices, the size (the phone turned, the bar of the system changed) or the side.
            // Not over the lock screen: the lock check puts it back when the phone is unlocked.
            view.visibility = if (locked) View.INVISIBLE else View.VISIBLE
            view.configure(config, side)
            relayout(view)
            coverPx = if (side == SIDE_BOTTOM && !config.peek) heightPx() - bleedPx() else 0
            recoverSystemBar()
            syncStrip()
            restyle()
            pushIndicators()
            scheduleTasks()
            if (config.peek) strips.showHandle(barHeight(service)) else strips.hideHandle()
            scheduleRealign(SETTLE_TIMES)
            return
        }
        val view = Bar(service, config, side, ::feedback, ::showRecentsStrip, ::touchedBar) { visible -> bar?.let { setShown(it, visible) } }
        if (runCatching { windows.addView(view, params()) }.isSuccess) {
            bar = view
            scheduleRealign()
            service.getSystemService(android.hardware.display.DisplayManager::class.java).registerDisplayListener(displayListener, handler)
            coverPx = if (side == SIDE_BOTTOM && !config.peek) heightPx() - bleedPx() else 0
            attempts = 0
            view.visibility = View.VISIBLE
            if (config.peek) { view.alpha = 0f; peeking = false; strips.showHandle(barHeight(service)) } else strips.hideHandle()
            restyle()
            pushIndicators()
            scheduleTasks()
            if (android.os.Build.VERSION.SDK_INT >= 31 && !blurListening) {
                blurListening = true
                windows.addCrossWindowBlurEnabledListener(service.mainExecutor, blurListener)
            }
            if (!receiving) {
                ContextCompat.registerReceiver(
                    service, screen,
                    IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_USER_PRESENT); addAction(Intent.ACTION_BATTERY_CHANGED); addAction(Intent.ACTION_TIME_TICK) },
                    ContextCompat.RECEIVER_NOT_EXPORTED,
                )
                receiving = true
            }
            checkLock()
            // Created while a game is in front: it never shows.
            if (gameHidden) { view.alpha = 0f; (view.layoutParams as? WindowManager.LayoutParams)?.let { it.flags = it.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE; runCatching { windows.updateViewLayout(view, it) } } }
        } else if (attempts < MAX_ATTEMPTS) {
            // Right after the service connects Android may not take the window yet: it is tried again a moment later.
            attempts++
            handler.postDelayed({ if (bar == null) show(config) }, RETRY_MS * attempts)
        }
    }

    /** The tap or the long press was felt: the vibration and the click the settings ask for, or the effect of the system. */
    private fun feedback(view: View, long: Boolean) {
        val c = cfg ?: return
        when (HapticPolicy.route(c.ownHaptics, c.strength)) {
            HapticRoute.None -> Unit
            HapticRoute.Own -> player.tick(c.strength)
            HapticRoute.System -> view.performHapticFeedback(if (long) HapticFeedbackConstants.LONG_PRESS else HapticFeedbackConstants.KEYBOARD_TAP)
        }
        if (c.sound) player.click(c.volume / 100f)
    }

    /**
     * The bar of the system goes away in a video or a game that takes the whole screen, and comes back with a swipe from the edge: ours
     * follows, as a sliver that takes no touch while it is away.
     */
    private fun setShown(view: View, visible: Boolean) {
        if (systemBarShown == visible) return
        systemBarShown = visible
        coverPx = if (visible && sideOf() == SIDE_BOTTOM) heightPx() - bleedPx() else 0
        // At full size all the time, only out of sight (alpha) and out of reach (no touch) while the bar of Android is away: when it comes back with a
        // swipe it is covered in the very frame it appears, not after a window had to grow.
        view.alpha = if (visible && !gameHidden && (cfg?.peek != true || peeking)) 1f else 0f
        (view.layoutParams as? WindowManager.LayoutParams)?.let { applyTouch(view, it) }
        syncStrip()
        pushStrips()
        if (visible) scheduleRealign()
    }

    /**
     * Moves the buttons a few pixels, now and then, so that no pixel of the screen shows the same thing for hours (burn-in). Only the
     * buttons move: the whole view moving would leave a strip of the screen uncovered along the edge it came away from.
     */
    fun nudge(dx: Float, dy: Float) {
        bar?.shift(dx, dy)
    }

    @SuppressLint("NewApi")
    fun hide() {
        if (blurListening) runCatching { service.getSystemService(WindowManager::class.java).removeCrossWindowBlurEnabledListener(blurListener) }
        blurListening = false
        runCatching { service.getSystemService(android.hardware.display.DisplayManager::class.java).unregisterDisplayListener(displayListener) }
        systemBarShown = true
        bleedOff = false
        // A new start gets all its tries: the five of an earlier one may have been used up when the phone would not take the window yet.
        attempts = 0
        strip.hide()
        handler.removeCallbacksAndMessages(null)
        strips.hideAll()
        peeking = false
        if (receiving) runCatching { service.unregisterReceiver(screen) }
        receiving = false
        player.release()
        coverPx = 0
        val view = bar ?: return
        bar = null
        view.release()
        runCatching { service.getSystemService(WindowManager::class.java).removeViewImmediate(view) }
    }

    @SuppressLint("ClickableViewAccessibility", "ViewConstructor")
    private class Bar(
        private val service: AccessibilityService,
        config: NavConfig,
        side: Int,
        private val feedback: (View, Boolean) -> Unit,
        private val onStrip: () -> Unit,
        private val onTouched: () -> Unit,
        private val onSystemBar: (Boolean) -> Unit,
    ) : View(service) {
        private var cfg = config
        var side = side
            private set
        val vertical get() = side != SIDE_BOTTOM

        /** When the bar was made: a window is not attached the very moment it is added, so only an old bar that is not attached is a lost one. */
        val createdAt = SystemClock.elapsedRealtime()

        /** Which way the bar slides out at a side: towards the right edge (1) or the left (-1). */
        val sideSign get() = if (side == SIDE_RIGHT) 1f else -1f
        private val density = resources.displayMetrics.density
        private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.SQUARE
        }
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val path = Path()
        private val slop = ViewConfiguration.get(service).scaledTouchSlop.toFloat()
        private val handler = Handler(Looper.getMainLooper())
        private var bg = Color.BLACK
        private var ink = Color.WHITE

        // The place of each button along the bar (the pixels from the left, or from the bottom at a side), as they slide to their new places.
        private var positions = HashMap<Char, Float>()
        private var slide: ValueAnimator? = null
        private var touch = newTouch()
        private var pressed: Char? = null
        private var holdButton: Char? = null
        private var holdStart = 0L
        private var imeVisible = false
        private var glyphAlpha = 1f
        private var dimmer: ValueAnimator? = null
        private var notifs = 0
        private var battery = 0

        private val holdRun = Runnable { fireHold() }
        private val dimRun = Runnable { dimTo(DIM_ALPHA) }

        // The bar goes away only after it was seen to be there: if the phone never says so, ours is never taken away.
        private var seenSystemBar = false

        init {
            visibility = VISIBLE
            setBackgroundColor(bg)
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                setOnApplyWindowInsetsListener { view, insets ->
                    val shown = insets.isVisible(android.view.WindowInsets.Type.navigationBars())
                    if (shown) seenSystemBar = true
                    if (shown || seenSystemBar) onSystemBar(shown)
                    val ime = insets.isVisible(android.view.WindowInsets.Type.ime())
                    if (ime != imeVisible) { imeVisible = ime; invalidate() }
                    view.onApplyWindowInsets(insets)
                }
            }
            scheduleDim()
        }

        private val carMode get() = resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK == Configuration.UI_MODE_TYPE_CAR && cfg.opts.carBig
        private val rtl get() = resources.configuration.layoutDirection == LAYOUT_DIRECTION_RTL
        private fun length() = (if (vertical) height else width).toFloat()

        /** The distance between the buttons now: the one for the phone on its side, the biggest in the car. */
        private fun spacing(): Int {
            val o = cfg.opts
            var sp = if (o.spacingLandscape > 0 && resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) o.spacingLandscape else cfg.spacing
            if (carMode) sp = LauncherSettings.NAV_SPACING_MAX
            return sp
        }

        /** The bar went green or back: a touch between the buttons now goes to the call (and the dead places are there for it). */
        fun callTouch() { touch = newTouch() }

        private fun newTouch(): NavTouch {
            val o = cfg.opts
            val callTap = o.callGreen && NavActions.callActive
            return NavTouch(
                NavTouch.Config(
                    length(), spacing(), cfg.order, o.align, slop,
                    // With the buttons at the ends the middle is nobody's: the nearest button must not answer for it.
                    deadRadius = if (o.deadZones || o.doubleEmpty || o.holdEmpty || callTap || o.align == NavButtons.ALIGN_EDGES) DEAD_DP * density else null,
                    debounceMs = if (o.debounce) DEBOUNCE_MS else 0, doubleOn = if (o.doubleStart != NavBarOpts.NOTHING) setOf(NavButtons.Kind.Start.code) else emptySet(),
                    tripleOn = if (o.tripleStart != NavBarOpts.NOTHING) setOf(NavButtons.Kind.Start.code) else emptySet(),
                    swipeApps = o.swipeApps, swipeUp = o.swipeUp || o.recentsStrip, doubleEmpty = o.doubleEmpty && !callTap, twoFingers = o.twoFingers, emptyTap = callTap, swipeDown = o.swipeHide,
                ),
            )
        }

        private fun targets(): HashMap<Char, Float> {
            val centers = NavButtons.centers(length(), spacing(), cfg.order.length, cfg.opts.align)
            return HashMap<Char, Float>().also { m -> cfg.order.forEachIndexed { i, c -> m[c] = centers[i] } }
        }

        /** A new choice of buttons, order, distance or look: the bar changes without being made again, the buttons sliding to their new places. */
        fun configure(config: NavConfig, newSide: Int) {
            cfg = config
            side = newSide
            cancelHold()
            touch = newTouch()
            retarget(animate = config.opts.animate)
            scheduleDim()
            invalidate()
        }

        private fun retarget(animate: Boolean) {
            slide?.cancel()
            val to = targets()
            val from = HashMap(positions)
            if (!animate || from.isEmpty() || !ValueAnimator.areAnimatorsEnabled() || from == to) {
                positions = to
                return
            }
            slide = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = SLIDE_BUTTONS_MS
                addUpdateListener { a ->
                    val t = a.animatedFraction
                    positions = HashMap<Char, Float>().also { m -> to.forEach { (c, x) -> m[c] = (from[c] ?: x).let { f -> f + (x - f) * t } } }
                    invalidate()
                }
                start()
            }
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            touch = newTouch()
            retarget(animate = false)
        }

        /** The colours of the bar and of the buttons, now or in a short fade. */
        private var fade: ValueAnimator? = null

        fun look(newBg: Int, newInk: Int, animate: Boolean) {
            fade?.cancel()
            if (newBg == bg && newInk == ink) return
            if (!animate || !isAttachedToWindow) {
                paint(newBg, newInk)
                return
            }
            val fromBg = bg
            val fromInk = ink
            val mix = ArgbEvaluator()
            fade = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = LOOK_MS
                addUpdateListener { paint(mix.evaluate(it.animatedFraction, fromBg, newBg) as Int, mix.evaluate(it.animatedFraction, fromInk, newInk) as Int) }
                start()
            }
        }

        private fun paint(newBg: Int, newInk: Int) {
            bg = newBg
            ink = newInk
            setBackgroundColor(newBg)
            invalidate()
        }

        private var shiftX = 0f
        private var shiftY = 0f

        fun shift(dx: Float, dy: Float) {
            shiftX = dx
            shiftY = dy
            invalidate()
        }

        /** Unread notifications and the state of the battery (0 fine, 1 low, 2 very low), for the marks on the logo. */
        fun indicators(notifications: Int, batteryState: Int) {
            if (notifs == notifications && battery == batteryState) return
            notifs = notifications
            battery = batteryState
            invalidate()
        }

        private var tasks = emptyList<Task>()
        private var taskDown = -1

        fun tasks(list: List<Task>) {
            tasks = list
            nodesChanged()
            invalidate()
        }

        private fun nodesChanged() = sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)

        private fun thickness() = (if (vertical) width else height).toFloat()

        private fun taskCenters() = if (cfg.opts.align != NavButtons.ALIGN_EDGES) FloatArray(0) else TabletCenter.taskCenters(length(), thickness(), tasks.size, cfg.order.length)

        private fun taskAt(along: Float) = taskCenters().indexOfFirst { kotlin.math.abs(it - along) <= thickness() / 2f }

        private fun openTask(i: Int) {
            val task = tasks.getOrNull(i) ?: return
            feedback(this, false)
            RecentTasks.launch(service, task.card)
        }

        fun release() {
            handler.removeCallbacksAndMessages(null)
            slide?.cancel()
            fade?.cancel()
            dimmer?.cancel()
        }

        // --- dimming: the buttons grow dim after a while without a touch, so a screen that burns in is not lit all the time.

        private fun scheduleDim() {
            handler.removeCallbacks(dimRun)
            if (!cfg.opts.dim) {
                if (glyphAlpha != 1f) dimTo(1f)
                return
            }
            handler.postDelayed(dimRun, DIM_AFTER_MS)
        }

        private fun dimTo(target: Float) {
            dimmer?.cancel()
            if (glyphAlpha == target) return
            dimmer = ValueAnimator.ofFloat(glyphAlpha, target).apply {
                duration = if (ValueAnimator.areAnimatorsEnabled()) DIM_MS else 0
                addUpdateListener { glyphAlpha = it.animatedValue as Float; invalidate() }
                start()
            }
        }

        // --- drawing

        private fun buttonKind(c: Char) = NavButtons.Kind.of(c)

        private fun xy(along: Float): Pair<Float, Float> = if (vertical) (width / 2f) to (height - along) else along to (height / 2f)

        override fun onDraw(canvas: Canvas) {
            canvas.translate(shiftX, shiftY)
            val o = cfg.opts
            val thickness = (if (vertical) width else height).toFloat()
            val s = thickness * GLYPH_SHARE * (o.glyphScale / 100f) * (if (carMode) CAR_GROWTH else 1f)
            val alpha = (255 * glyphAlpha).toInt()
            val inkNow = ColorUtils.setAlphaComponent(ink, alpha)
            val inverse = if (Color.alpha(bg) < 255 || ColorUtils.calculateLuminance(ink) > 0.5) (if (ColorUtils.calculateLuminance(ink) > 0.5) Color.BLACK else Color.WHITE) else bg
            line.strokeWidth = o.stroke / 10f * density
            ring.strokeWidth = (o.stroke / 10f * density).coerceAtMost(3f * density)
            if (o.accentLine) {
                fill.color = ColorUtils.setAlphaComponent(cfg.accent, 255)
                val w = density.coerceAtLeast(1f)
                if (vertical) canvas.drawRect(if (side == SIDE_RIGHT) 0f else width - w, 0f, if (side == SIDE_RIGHT) w else width.toFloat(), height.toFloat(), fill)
                else canvas.drawRect(0f, 0f, width.toFloat(), w, fill)
            }
            val icon = (thickness * TASK_SHARE).toInt()
            taskCenters().forEachIndexed { i, along ->
                val (tx, ty) = xy(along)
                tasks[i].icon.setBounds((tx - icon / 2).toInt(), (ty - icon / 2).toInt(), (tx + icon / 2).toInt(), (ty + icon / 2).toInt())
                tasks[i].icon.alpha = if (taskDown == i) alpha / 2 else alpha
                tasks[i].icon.draw(canvas)
            }
            for (ch in cfg.order) {
                val kind = buttonKind(ch) ?: continue
                val (cx, cy) = xy(positions[ch] ?: continue)
                val down = pressed == ch && o.pressFill
                if (down) {
                    fill.color = inkNow
                    canvas.drawCircle(cx, cy, PRESS_RADIUS * s, fill)
                }
                val color = if (down) inverse else inkNow
                line.color = color
                fill.color = color
                canvas.save()
                // The arrow of back points the other way where the text runs from right to left.
                if (kind == NavButtons.Kind.Back && rtl && !(imeVisible && o.imeChevron)) canvas.scale(-1f, 1f, cx, cy)
                val prims = if (kind == NavButtons.Kind.Back && imeVisible && o.imeChevron) CHEVRON_DOWN else NavGlyphs.of(kind)
                glyph(canvas, prims, cx, cy, s)
                canvas.restore()
                if (holdButton == ch && holdStart != 0L) holdRing(canvas, cx, cy, s, inkNow)
                if (kind == NavButtons.Kind.Start) marks(canvas, cx, cy, s)
                // The Action Center button carries the same square for unread notifications: it is where they are read.
                else if (kind == NavButtons.Kind.ActionCenter) marks(canvas, cx, cy, s, battery = false)
            }
        }

        private fun glyph(canvas: Canvas, prims: List<NavGlyphs.Prim>, cx: Float, cy: Float, s: Float) {
            for (p in prims) when (p) {
                is NavGlyphs.Line -> canvas.drawLine(cx + p.x1 * s, cy + p.y1 * s, cx + p.x2 * s, cy + p.y2 * s, line)
                is NavGlyphs.Box -> canvas.drawRect(cx + p.left * s, cy + p.top * s, cx + p.right * s, cy + p.bottom * s, if (p.filled) fill else line)
                is NavGlyphs.Round -> canvas.drawCircle(cx + p.cx * s, cy + p.cy * s, p.radius * s, if (p.filled) fill else line)
                is NavGlyphs.Path -> {
                    path.rewind()
                    p.points.forEachIndexed { i, (x, y) -> if (i == 0) path.moveTo(cx + x * s, cy + y * s) else path.lineTo(cx + x * s, cy + y * s) }
                    canvas.drawPath(path, line)
                }
            }
        }

        /** The ring that fills while the logo is held; with the animations off, a whole ring at once. */
        private fun holdRing(canvas: Canvas, cx: Float, cy: Float, s: Float, color: Int) {
            val progress = if (ValueAnimator.areAnimatorsEnabled()) ((SystemClock.uptimeMillis() - holdStart).toFloat() / cfg.holdMs).coerceIn(0f, 1f) else 1f
            ring.color = ColorUtils.setAlphaComponent(color, (Color.alpha(color) * RING_ALPHA).toInt())
            canvas.drawArc(cx - RING_RADIUS * s, cy - RING_RADIUS * s, cx + RING_RADIUS * s, cy + RING_RADIUS * s, -90f, 360f * progress, false, ring)
            if (progress < 1f) postInvalidateOnAnimation()
        }

        /** A square of the accent for unread notifications, one of amber or red for a low battery, at the corner of the logo. */
        private fun marks(canvas: Canvas, cx: Float, cy: Float, s: Float, battery: Boolean = true) {
            val q = MARK_SIZE * s
            if (notifs > 0) {
                fill.color = cfg.accent or (0xFF shl 24)
                canvas.drawRect(cx + 0.95f * s, cy - 0.95f * s - q, cx + 0.95f * s + q, cy - 0.95f * s, fill)
            }
            if (battery && this.battery > 0) {
                fill.color = if (this.battery == 2) Color.rgb(229, 20, 0) else Color.rgb(240, 150, 9)
                canvas.drawRect(cx - 0.95f * s - q, cy - 0.95f * s - q, cx - 0.95f * s, cy - 0.95f * s, fill)
            }
        }

        // --- touch

        private fun along(e: MotionEvent) = if (vertical) height - e.y else e.x
        private fun across(e: MotionEvent) = if (vertical) e.x else e.y

        /** What a long press on [button] (null: between the buttons) does, as a character; [NavBarOpts.NOTHING] for nothing. */
        private fun holdFor(button: Char?): Char {
            val o = cfg.opts
            return when (button) {
                null -> if (o.holdEmpty) EMPTY_HOLD else NavBarOpts.NOTHING
                NavButtons.Kind.Start.code -> o.holdAction
                NavButtons.Kind.Back.code -> o.backHold
                NavButtons.Kind.Search.code -> o.searchHold
                else -> NavBarOpts.NOTHING
            }
        }

        private fun startHold(button: Char?) {
            val action = holdFor(button)
            if (action == NavBarOpts.NOTHING) return
            holdButton = button
            if (cfg.opts.holdRing && button != null) {
                holdStart = SystemClock.uptimeMillis()
                postInvalidateOnAnimation()
            }
            handler.postDelayed(holdRun, cfg.holdMs.toLong())
        }

        private fun cancelHold() {
            handler.removeCallbacks(holdRun)
            holdButton = null
            holdStart = 0L
        }

        private fun fireHold() {
            val button = holdButton
            val action = holdFor(button)
            cancelHold()
            pressed = null
            touch.held()
            invalidate()
            feedback(this, true)
            if (button == null) NavActions.openBarSettings(service) else NavActions.run(service, action)
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            onTouched()
            if (cfg.opts.dim) { if (glyphAlpha != 1f) dimTo(1f); scheduleDim() }
            // A touch that starts on a running app is that app's, not the bar's.
            if (event.actionMasked == MotionEvent.ACTION_DOWN) taskDown = taskAt(along(event))
            if (taskDown >= 0) {
                when (event.actionMasked) {
                    MotionEvent.ACTION_UP -> { if (taskAt(along(event)) == taskDown) openTask(taskDown); taskDown = -1 }
                    MotionEvent.ACTION_CANCEL -> taskDown = -1
                }
                invalidate()
                return true
            }
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val b = touch.down(along(event), across(event))
                    pressed = b
                    startHold(b)
                    invalidate()
                }
                MotionEvent.ACTION_POINTER_DOWN -> {
                    cancelHold()
                    pressed = null
                    touch.secondFinger()?.let(::handle)
                    invalidate()
                }
                MotionEvent.ACTION_MOVE -> if (touch.move(along(event), across(event))) {
                    cancelHold()
                    if (pressed != null) { pressed = null; invalidate() }
                }
                MotionEvent.ACTION_CANCEL -> { cancelHold(); pressed = null; invalidate() }
                MotionEvent.ACTION_UP -> {
                    cancelHold()
                    pressed = null
                    invalidate()
                    touch.up(along(event), across(event), event.eventTime)?.let(::handle)
                }
            }
            return true
        }

        private fun handle(out: NavTouch.Out) {
            val o = cfg.opts
            when (out) {
                is NavTouch.Out.Press -> { feedback(this, false); NavActions.run(service, out.button) }
                is NavTouch.Out.Double -> { feedback(this, false); NavActions.run(service, o.doubleStart) }
                is NavTouch.Out.Triple -> { feedback(this, false); NavActions.run(service, o.tripleStart) }
                NavTouch.Out.SwipeDown -> { feedback(this, true); NavActions.hideBar(service) }
                NavTouch.Out.NextApp -> { feedback(this, false); NavActions.otherApp(service, 1) }
                NavTouch.Out.PreviousApp -> { feedback(this, false); NavActions.otherApp(service, 2) }
                is NavTouch.Out.SwipeUp -> { feedback(this, true); if (o.recentsStrip) onStrip() else NavActions.run(service, NavButtons.Kind.Recents.code) }
                NavTouch.Out.EmptyTap -> { feedback(this, false); NavActions.openCall(service) }
                NavTouch.Out.EmptyDouble -> { feedback(this, false); NavActions.run(service, NavButtons.Kind.Lock.code) }
                NavTouch.Out.TwoFingers -> { feedback(this, true); NavActions.run(service, NavButtons.Kind.Screenshot.code) }
            }
        }

        // --- TalkBack: each button is a node of its own, with its name and, where it has one, its long press

        private fun name(c: Char): String = service.getString(NAMES[buttonKind(c)] ?: R.string.nav_btn_back)

        private val nodes = object : AccessibilityNodeProvider() {
            @Suppress("DEPRECATION")
            override fun createAccessibilityNodeInfo(virtualViewId: Int): AccessibilityNodeInfo? {
                val host = this@Bar
                if (virtualViewId == View.NO_ID) {
                    val info = AccessibilityNodeInfo.obtain(host)
                    host.onInitializeAccessibilityNodeInfo(info)
                    cfg.order.indices.forEach { info.addChild(host, it) }
                    taskCenters().indices.forEach { info.addChild(host, cfg.order.length + it) }
                    return info
                }
                val task = virtualViewId - cfg.order.length
                taskCenters().getOrNull(task)?.let { along ->
                    val info = AccessibilityNodeInfo.obtain(host, virtualViewId)
                    info.setParent(host)
                    info.className = "android.widget.Button"
                    info.contentDescription = tasks[task].label
                    info.packageName = service.packageName
                    info.isEnabled = true
                    info.isClickable = true
                    info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK)
                    val (cx, cy) = xy(along)
                    val half = thickness().toInt() / 2
                    val box = Rect(cx.toInt() - half, cy.toInt() - half, cx.toInt() + half, cy.toInt() + half)
                    info.setBoundsInParent(box)
                    val at = IntArray(2).also { getLocationOnScreen(it) }
                    box.offset(at[0], at[1])
                    info.setBoundsInScreen(box)
                    return info
                }
                val c = cfg.order.getOrNull(virtualViewId) ?: return null
                val info = AccessibilityNodeInfo.obtain(host, virtualViewId)
                info.setParent(host)
                info.className = "android.widget.Button"
                info.contentDescription = name(c)
                info.packageName = service.packageName
                info.isEnabled = true
                info.isClickable = true
                info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK)
                if (holdFor(c) != NavBarOpts.NOTHING) {
                    info.isLongClickable = true
                    info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_LONG_CLICK)
                }
                val (cx, cy) = xy(positions[c] ?: 0f)
                val half = (if (vertical) width else height) / 2
                val box = Rect((cx - half).toInt(), (cy - half).toInt(), (cx + half).toInt(), (cy + half).toInt())
                info.setBoundsInParent(box)
                val at = IntArray(2).also { getLocationOnScreen(it) }
                box.offset(at[0], at[1])
                info.setBoundsInScreen(box)
                return info
            }

            override fun performAction(virtualViewId: Int, action: Int, arguments: android.os.Bundle?): Boolean {
                if (virtualViewId >= cfg.order.length && action == AccessibilityNodeInfo.ACTION_CLICK) { openTask(virtualViewId - cfg.order.length); return true }
                val c = cfg.order.getOrNull(virtualViewId) ?: return false
                return when (action) {
                    AccessibilityNodeInfo.ACTION_CLICK -> { feedback(this@Bar, false); NavActions.run(service, c); true }
                    AccessibilityNodeInfo.ACTION_LONG_CLICK -> holdFor(c).takeIf { it != NavBarOpts.NOTHING }?.let { feedback(this@Bar, true); NavActions.run(service, it); true } ?: false
                    else -> false
                }
            }
        }

        override fun getAccessibilityNodeProvider(): AccessibilityNodeProvider = nodes
    }

    /** A running app of the bar of a tablet. */
    private class Task(val card: RecentTasks.Card, val label: String, val icon: android.graphics.drawable.Drawable)

    companion object {
        private const val TASKS = 8
        private const val TASKS_AFTER_MS = 700L
        private const val TASK_SHARE = 0.6f

        /**
         * How many pixels of the bottom of the screen the buttons cover now (0 when they are away). The screens of the launcher's own apps
         * keep clear of at least that much, because Android may report less than that for its hidden bar. Same process as the service.
         */
        @Volatile var coverPx = 0

        private const val MAX_ATTEMPTS = 5
        private const val LOST_MS = 2_000L
        private const val RETRY_MS = 600L
        private const val BLEED_DP = 8
        private const val REALIGN_MS = 150L
        private const val SETTLE_MS = 1_200L
        private const val SETTLE_TIMES = 2
        private const val SLIDE_MS = 220L
        private const val SLIDE_BUTTONS_MS = 220L
        private const val SIDE_BOTTOM = 0
        private const val SIDE_LEFT = 1
        private const val SIDE_RIGHT = 2
        private const val LOW_AMBER = 15
        private const val LOW_RED = 5
        private const val CALL_GREEN = 0xFF1B7F3B.toInt()
        private const val ACCENT_CONTRAST = 3.0
        private const val GLYPH_SHARE = 0.2f
        private const val CAR_GROWTH = 1.3f
        private const val PRESS_RADIUS = 1.55f
        private const val RING_RADIUS = 1.75f
        private const val RING_ALPHA = 0.8f
        private const val MARK_SIZE = 0.45f
        private const val DEAD_DP = 36
        private const val PEEK_DP = 48
        private const val PEEK_MS = 4_000L
        private const val DEBOUNCE_MS = 250L
        private const val DIM_AFTER_MS = 10_000L
        private const val DIM_MS = 600L
        private const val DIM_ALPHA = 0.55f

        /** What a long press between the buttons stands for in [Bar.holdFor]: not a button's character, so it cannot be mistaken for one. */
        private const val EMPTY_HOLD = '*'

        /** The arrow of back when the keyboard is up: it points down, as the key that lowers it. */
        private val CHEVRON_DOWN = listOf(NavGlyphs.Path(listOf(-0.8f to -0.3f, 0f to 0.5f, 0.8f to -0.3f)))

        /** The names of the buttons, for TalkBack and the settings. */
        val NAMES = mapOf(
            NavButtons.Kind.Back to R.string.nav_btn_back, NavButtons.Kind.Start to R.string.nav_btn_start, NavButtons.Kind.Search to R.string.nav_btn_search,
            NavButtons.Kind.Recents to R.string.nav_btn_recents, NavButtons.Kind.Notifications to R.string.nav_btn_notifications, NavButtons.Kind.ActionCenter to R.string.nav_btn_action_center, NavButtons.Kind.Lock to R.string.nav_btn_lock,
            NavButtons.Kind.Screenshot to R.string.nav_btn_screenshot, NavButtons.Kind.Voice to R.string.nav_btn_voice, NavButtons.Kind.PowerMenu to R.string.nav_btn_power,
            NavButtons.Kind.Settings to R.string.nav_btn_settings,
        )

        /** What Android's buttons take at the left and the right of the screen (both 0 when they are at the bottom, or the phone does not say). */
        fun sideInsets(context: Context): Pair<Int, Int> {
            if (android.os.Build.VERSION.SDK_INT < 30) return 0 to 0
            val bar = context.getSystemService(WindowManager::class.java).currentWindowMetrics.windowInsets
                .getInsetsIgnoringVisibility(android.view.WindowInsets.Type.navigationBars())
            return if (bar.bottom == 0) bar.left to bar.right else 0 to 0
        }
        private const val LOCK_CHECK_MS = 100L
        private const val LOOK_MS = 220L

        /** Whether the phone uses the three buttons (0), not the two-button bar (1) or the gestures (2). Where it is not told, the three buttons. */
        fun threeButtons(context: Context): Boolean =
            Settings.Secure.getInt(context.contentResolver, "navigation_mode", 0) == 0

        /**
         * The bar of the system is at a side of the screen (some phones put the three buttons there in landscape): ours would be drawn along
         * the bottom edge anyway and cover the app for nothing, so it stays away until the phone is upright again.
         */
        fun onSide(context: Context): Boolean = sideInsets(context).let { it.first > 0 || it.second > 0 }

        /** The height of the bar of the system, in pixels; 0 when the phone has none. */
        @SuppressLint("InternalInsetResource", "DiscouragedApi")
        fun barHeight(context: Context): Int {
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                // What the bar takes now, when it is there; what it would take (a little more on some phones) only when it is away.
                val insets = context.getSystemService(WindowManager::class.java).currentWindowMetrics.windowInsets
                val shown = insets.getInsets(android.view.WindowInsets.Type.navigationBars()).bottom
                val real = if (shown > 0) shown else insets.getInsetsIgnoringVisibility(android.view.WindowInsets.Type.navigationBars()).bottom
                if (real > 0) return real
            }
            // shortcut: Android 8 to 10 give an app no inset outside a window, so the internal resource is asked by name; upgrade when minSdk reaches 30.
            val id = context.resources.getIdentifier("navigation_bar_height", "dimen", "android")
            return if (id > 0) context.resources.getDimensionPixelSize(id) else 0
        }
    }
}
