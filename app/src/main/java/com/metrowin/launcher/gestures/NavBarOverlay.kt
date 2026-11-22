package com.metrowin.launcher.gestures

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
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import com.metrowin.launcher.MainActivity
import com.metrowin.launcher.data.LauncherSettings
import com.metrowin.launcher.data.NavBarStyle
import com.metrowin.launcher.data.NavButtons
import com.metrowin.launcher.notifications.overBars

/**
 * The three buttons of Windows Phone (back, the Windows logo, search) drawn over the navigation bar area.
 * Appears immediately when enabled and stays visible until disabled by the user; the logo held for [holdMs] opens the recent apps
 * without waiting for the finger to lift.
 */
internal class NavBarOverlay(private val service: AccessibilityService) {
    private var bar: Bar? = null
    private var holdMs = DEFAULT_HOLD_MS
    private var spacing = LauncherSettings.NAV_SPACING_DEFAULT
    private var order = NavButtons.DEFAULT
    private var style = NavBarStyle.Auto
    private var tint = true
    // The bar of Android is on screen (it goes away in a video or a game): ours is out of sight and takes no touch while it is not.
    private var systemBarShown = true
    private val blurListener = java.util.function.Consumer<Boolean> { handler.post { restyle() } }
    private var blurListening = false
    init {
        NavBarColor.onOwnChanged = { handler.post { restyle() } }
    }
    private var attempts = 0
    private val handler = Handler(Looper.getMainLooper())

    /** A game is in front: the buttons are slid away, and take no touch (see [GameBars]). */
    private var gameHidden = false

    // The lock screen of Android is up: the buttons are out of sight and take no touch, so a tap can never reach it through them (Back and Home sent
    // from here to the lock screen are what left the phone stuck until the screen was turned off and on).
    private var locked = false
    private var receiving = false
    private val lockCheck = Runnable { checkLock() }
    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            checkLock()
            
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

    /** Light, dark, the one of Android now: the colours of the bar and of its buttons. */
    private fun palette(style: NavBarStyle): Pair<Int, Int> {
        val night = when (style) {
            NavBarStyle.Dark -> true
            NavBarStyle.Light -> false
            else -> service.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        }
        return if (night) Color.BLACK to Color.WHITE else Color.rgb(230, 230, 230) to Color.rgb(32, 32, 32)
    }

    /**
     * Puts the colours on the bar that is up, at once (the phone went dark or light, the user chose another colour): no need to turn the service
     * off and on. In one of our own screens, with the tint on, they are the colour of its page; elsewhere the ones of [style].
     */
    fun restyle() {
        val view = bar ?: return
        val page = NavBarColor.own
        var (bg, ink) = if (tint && page != 0) page to NavBarColor.inkOn(page) else palette(style)
        // Transparent: a veil over a blur of what is behind the bar, in a window of its own under the buttons (the buttons of Android below are smeared out of sight).
        veil = ColorUtils.setAlphaComponent(bg, VEIL_ALPHA)
        syncStrip()
        // The strip carries the colour while it is up; if it cannot be (not blurring, broken), the bar is opaque as the others.
        view.look(if (strip.active) Color.TRANSPARENT else bg, ink, true)
    }

    @SuppressLint("NewApi")
    private fun blurOn() = !blurBroken && android.os.Build.VERSION.SDK_INT >= 31 && service.getSystemService(WindowManager::class.java).isCrossWindowBlurEnabled

    // The blurred window could not be made on this phone: the style is the colour of Android from then on.
    private var blurBroken = false

    private var veil = 0

    /** The blurred strip is up when the style asks for it, the phone blurs windows, and the bar is in sight (the bar of Android is on screen, no lock screen, no game). */
    private fun syncStrip() {
        val view = bar
        val wanted = view != null && style == NavBarStyle.Transparent && blurOn() && systemBarShown && !locked && !gameHidden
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
            w.setBackgroundBlurRadius(BLUR_PX)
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
        val view = bar ?: return
        val params = view.layoutParams as? WindowManager.LayoutParams ?: return
        val away = view.height.toFloat().coerceAtLeast(1f)
        if (hidden) {
            view.animate().cancel()
            view.animate().translationY(away).alpha(0f).setDuration(SLIDE_MS).withEndAction { applyTouch(view, params) }.start()
        } else {
            applyTouch(view, params)
            view.animate().cancel()
            view.animate().translationY(0f).alpha(if (systemBarShown) 1f else 0f).setDuration(SLIDE_MS).start()
        }
    }

    private fun applyTouch(view: View, params: WindowManager.LayoutParams) {
        val flags = if (gameHidden || locked || !systemBarShown) params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE else params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        if (flags == params.flags) return
        params.flags = flags
        runCatching { service.getSystemService(WindowManager::class.java).updateViewLayout(view, params) }
    }

    private fun heightPx(): Int {
        val fallback = (48 * service.resources.displayMetrics.density).toInt()
        // The height of the bar of the system, not more: a taller one would cover the bottom of the apps (the tabs of Reddit, for one).
        val real = barHeight(service)
        // A little more than the bar below it, off the screen (see [bleedPx]), and not a pixel above it: the top edge is where the bar of the
        // system starts, so the bottom bars of the apps (Reddit's, for one) are not covered.
        return (if (real <= 0) fallback else real) + bleedPx()
    }

    private fun bleedPx() = (BLEED_DP * service.resources.displayMetrics.density).toInt()

    /** The width of the screen and a bleed at each side: the corners and the edges of the bar of Android are covered too. */
    private fun widthPx(): Int {
        val screen = if (android.os.Build.VERSION.SDK_INT >= 30) service.getSystemService(WindowManager::class.java).currentWindowMetrics.bounds.width() else service.resources.displayMetrics.widthPixels
        return screen + 2 * bleedPx()
    }

    fun show(holdMs: Int = DEFAULT_HOLD_MS, spacing: Int = LauncherSettings.NAV_SPACING_DEFAULT, style: NavBarStyle = NavBarStyle.Auto, tint: Boolean = true, order: String = NavButtons.DEFAULT) {
        val windows = service.getSystemService(WindowManager::class.java)
        this.style = style
        this.tint = tint
        bar?.let { view ->
            if (this.holdMs != holdMs || this.spacing != spacing || this.order != order) {
                hide()
            } else {
                // Shown already: only the size can have changed (the phone turned, the bar of the system changed).
                view.visibility = View.VISIBLE
                val params = view.layoutParams as? WindowManager.LayoutParams
                val height = heightPx()
                val width = widthPx()
                if (params != null && (params.height != height || params.width != width)) {
                    params.height = height
                    params.width = width
                    runCatching { windows.updateViewLayout(view, params) }
                    syncStrip()
                }
                coverPx = height - bleedPx()
                restyle()
                return
            }
        }
        this.holdMs = holdMs
        this.spacing = spacing
        this.order = order
        val (bg0, ink0) = palette(style)
        val view = Bar(service, holdMs, spacing, order, bg0, ink0) { visible -> bar?.let { setShown(it, visible) } }
        val params = WindowManager.LayoutParams(
            widthPx(), heightPx(), WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            // Pushed down by the bleed, so the part of it below the bar of Android is off the screen (the flags above allow that).
            y = -bleedPx()
        }.overBars()
        if (runCatching { windows.addView(view, params) }.isSuccess) {
            bar = view
            coverPx = heightPx() - bleedPx()
            attempts = 0
            view.visibility = View.VISIBLE
            restyle()
            if (android.os.Build.VERSION.SDK_INT >= 31 && !blurListening) {
                blurListening = true
                windows.addCrossWindowBlurEnabledListener(service.mainExecutor, blurListener)
            }
            if (!receiving) {
                ContextCompat.registerReceiver(
                    service, screen,
                    IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_USER_PRESENT) },
                    ContextCompat.RECEIVER_NOT_EXPORTED,
                )
                receiving = true
            }
            checkLock()
            // Created while a game is in front: it never shows.
            if (gameHidden) { view.alpha = 0f; params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE; runCatching { windows.updateViewLayout(view, params) } }
        } else if (attempts < MAX_ATTEMPTS) {
            // Right after the service connects Android may not take the window yet: it is tried again a moment later.
            attempts++
            handler.postDelayed({ if (bar == null) show(holdMs, spacing, style, tint, order) }, RETRY_MS * attempts)
        }
    }

    /**
     * The bar of the system goes away in a video or a game that takes the whole screen, and comes back with a swipe from the edge: ours
     * follows, as a sliver that takes no touch while it is away.
     */
    private fun setShown(view: View, visible: Boolean) {
        if (systemBarShown == visible) return
        systemBarShown = visible
        coverPx = if (visible) heightPx() - bleedPx() else 0
        // At full size all the time, only out of sight (alpha) and out of reach (no touch) while the bar of Android is away: when it comes back with a
        // swipe it is covered in the very frame it appears, not after a window had to grow.
        view.alpha = if (visible && !gameHidden) 1f else 0f
        (view.layoutParams as? WindowManager.LayoutParams)?.let { applyTouch(view, it) }
        syncStrip()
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
        systemBarShown = true
        strip.hide()
        handler.removeCallbacksAndMessages(null)
        if (receiving) runCatching { service.unregisterReceiver(screen) }
        receiving = false
        coverPx = 0
        val view = bar ?: return
        bar = null
        runCatching { service.getSystemService(WindowManager::class.java).removeViewImmediate(view) }
    }

    @SuppressLint("ClickableViewAccessibility", "ViewConstructor")
    private class Bar(
        private val service: AccessibilityService,
        private val holdMs: Int,
        private val spacing: Int,
        private val order: String,
        private var bg: Int,
        private var ink: Int,
        private val onSystemBar: (Boolean) -> Unit,
    ) : View(service) {
        private val density = resources.displayMetrics.density
        private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            style = Paint.Style.STROKE
            strokeWidth = 2.2f * density
            strokeCap = Paint.Cap.SQUARE
        }
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink }
        private val slop = ViewConfiguration.get(service).scaledTouchSlop
        private val arrowHead = Path()
        private var downX = 0f
        private var downY = 0f
        private var heldOpen = false
        private val handler = Handler(Looper.getMainLooper())
        private val openRecents = Runnable {
            heldOpen = true
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS)
        }

        // The bar goes away only after it was seen to be there: if the phone never says so, ours is never taken away.
        private var seenSystemBar = false

        init {
            visibility = VISIBLE
            setBackgroundColor(bg)
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                setOnApplyWindowInsetsListener { view, insets ->
                    val shown = insets.isVisible(android.view.WindowInsets.Type.navigationBars())
                    if (shown) seenSystemBar = true
                    if (shown || seenSystemBar) onSystemBar(shown)
                    view.onApplyWindowInsets(insets)
                }
            }
        }

        private var shiftX = 0f
        private var shiftY = 0f
        private var fade: ValueAnimator? = null

        /** The colours of the bar and of the buttons, now or in a short fade. */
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
            line.color = newInk
            fill.color = newInk
            invalidate()
        }

        fun shift(dx: Float, dy: Float) {
            shiftX = dx
            shiftY = dy
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            canvas.translate(shiftX, shiftY)
            val centers = NavButtons.centers(width.toFloat(), spacing)
            val cy = height / 2f
            val s = height * 0.2f
            val gap = 0.28f * s
            val pane = s - gap / 2
            for (place in 0..2) {
                val cx = centers[place]
                when (order[place]) {
                    // back: an arrow to the left
                    '0' -> {
                        canvas.drawLine(cx + s, cy, cx - s, cy, line)
                        val head = arrowHead.apply {
                            rewind()
                            moveTo(cx - s + 0.75f * s, cy - 0.75f * s)
                            lineTo(cx - s, cy)
                            lineTo(cx - s + 0.75f * s, cy + 0.75f * s)
                        }
                        canvas.drawPath(head, line)
                    }
                    // home: the four panes of the Windows logo
                    '1' -> for (row in 0..1) for (col in 0..1) {
                        val left = cx - s + col * (pane + gap)
                        val top = cy - s + row * (pane + gap)
                        canvas.drawRect(left, top, left + pane, top + pane, fill)
                    }
                    // search: a lens and its handle
                    else -> {
                        canvas.drawCircle(cx - 0.25f * s, cy - 0.25f * s, 0.8f * s, line)
                        canvas.drawLine(cx + 0.35f * s, cy + 0.35f * s, cx + s, cy + s, line)
                    }
                }
            }
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downY = event.y
                    heldOpen = false
                    // The logo held for the set time opens the recent apps by itself, without waiting for the finger to lift.
                    if (button(downX) == 1) handler.postDelayed(openRecents, holdMs.toLong())
                }
                MotionEvent.ACTION_MOVE -> {
                    if (kotlin.math.abs(event.x - downX) > slop || kotlin.math.abs(event.y - downY) > slop) handler.removeCallbacks(openRecents)
                }
                MotionEvent.ACTION_CANCEL -> handler.removeCallbacks(openRecents)
                MotionEvent.ACTION_UP -> {
                    handler.removeCallbacks(openRecents)
                    val moved = kotlin.math.abs(event.x - downX) > slop || kotlin.math.abs(event.y - downY) > slop
                    if (!moved && !heldOpen) press(button(downX))
                }
            }
            return true
        }

        /** The button (0 back, 1 the logo, 2 search) in the place the touch is nearest to. */
        private fun button(x: Float) = order[NavButtons.nearest(x, width.toFloat(), spacing)] - '0'

        private fun press(button: Int) {
            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            when (button) {
                0 -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                1 -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
                else -> runCatching {
                    service.startActivity(
                        android.content.Intent(service, MainActivity::class.java).putExtra(MainActivity.EXTRA_SEARCH, true)
                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    )
                }
            }
        }
    }

    companion object {
        /**
         * How many pixels of the bottom of the screen the buttons cover now (0 when they are away). The screens of the launcher's own apps
         * keep clear of at least that much, because Android may report less than that for its hidden bar. Same process as the service.
         */
        @Volatile var coverPx = 0

        const val DEFAULT_HOLD_MS = 500
        private const val MAX_ATTEMPTS = 5
        private const val RETRY_MS = 600L
        private const val BLEED_DP = 8
        private const val VEIL_ALPHA = 0xB8
        private const val BLUR_PX = 100
        private const val SLIDE_MS = 220L
        private const val LOCK_CHECK_MS = 100L
        private const val LOOK_MS = 220L

        /** Whether the phone uses the three buttons (0), not the two-button bar (1) or the gestures (2). Where it is not told, the three buttons. */
        fun threeButtons(context: Context): Boolean =
            Settings.Secure.getInt(context.contentResolver, "navigation_mode", 0) == 0

        /**
         * The bar of the system is at a side of the screen (some phones put the three buttons there in landscape): ours would be drawn along
         * the bottom edge anyway and cover the app for nothing, so it stays away until the phone is upright again.
         */
        fun onSide(context: Context): Boolean {
            if (android.os.Build.VERSION.SDK_INT < 30) return false
            val bar = context.getSystemService(WindowManager::class.java).currentWindowMetrics.windowInsets
                .getInsetsIgnoringVisibility(android.view.WindowInsets.Type.navigationBars())
            return bar.bottom == 0 && (bar.left > 0 || bar.right > 0)
        }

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
