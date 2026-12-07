package com.metrowin.launcher.gestures

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.metrowin.launcher.data.MetroCatalog
import com.metrowin.launcher.data.RecentTasks
import com.metrowin.launcher.notifications.overBars
import kotlin.concurrent.thread

/**
 * The thin windows that sit over the navigation bar besides it: the strip of the last four apps (a swipe up from the bar), and the handle that
 * brings the buttons up with the gestures of Android. Plain views in windows of the service, with the colours of the bar ([colors]); nothing is read
 * from the screen.
 *
 * @param lift how many pixels over the bottom edge of the screen the bar of the buttons ends (the strips sit just over it).
 */
internal class NavStrips(
    private val service: AccessibilityService,
    private val lift: () -> Int,
    private val colors: () -> Pair<Int, Int>,
    private val onHandle: () -> Unit,
) {
    private val windows = service.getSystemService(WindowManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val density = service.resources.displayMetrics.density
    private var recents: LinearLayout? = null
    private var handle: View? = null
    private var visible = true
    private val hideRecents = Runnable { removeRecents() }

    private fun dp(v: Int) = (v * density).toInt()

    /** Whether the bar is in sight (not under a game, the lock screen or a bank): out of sight, the strip of the apps goes. */
    fun sync(inSight: Boolean) {
        visible = inSight
        if (!inSight) removeRecents()
    }

    // --- the last four apps

    /** The four apps used before this one, over the bar, for a few seconds: a touch on one opens it. Needs the usage access (without it nothing shows). */
    fun showRecents() {
        thread(name = "nav-strip") {
            val cards = RecentTasks.read(service, 5).filter { it.packageName != service.packageName || it.miniId != null }.take(4)
            main.post { if (cards.isNotEmpty() && visible) buildRecents(cards) }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildRecents(cards: List<RecentTasks.Card>) {
        removeRecents()
        val (bg, ink) = colors()
        val row = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setBackgroundColor(if (Color.alpha(bg) < 255) 0xE0000000.toInt() else bg)
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }
        val pm = service.packageManager
        cards.forEach { card ->
            val item = LinearLayout(service).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(dp(10), 0, dp(10), 0) }
            val icon: Drawable? = runCatching { pm.getApplicationIcon(card.packageName ?: service.packageName) }.getOrNull()
            item.addView(ImageView(service).apply { setImageDrawable(icon) }, LinearLayout.LayoutParams(dp(40), dp(40)))
            val stock = card.miniId?.let { id -> MetroCatalog.apps.firstOrNull { it.id == id } }
            val name = if (stock != null) service.getString(stock.label) else runCatching { pm.getApplicationLabel(pm.getApplicationInfo(card.packageName ?: "", 0)).toString() }.getOrDefault("")
            item.addView(TextView(service).apply { text = name; textSize = 10f; maxLines = 1; setTextColor(ink); gravity = Gravity.CENTER; maxWidth = dp(72); ellipsize = android.text.TextUtils.TruncateAt.END })
            item.setOnClickListener { RecentTasks.launch(service, card); removeRecents() }
            row.addView(item)
        }
        row.setOnTouchListener { _, e -> if (e.actionMasked == MotionEvent.ACTION_OUTSIDE) removeRecents(); false }
        recents = row
        place(row, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, lift(), touchable = true, outside = true)
        main.removeCallbacks(hideRecents)
        main.postDelayed(hideRecents, RECENTS_MS)
    }

    private fun removeRecents() {
        main.removeCallbacks(hideRecents)
        recents?.let { runCatching { windows.removeViewImmediate(it) } }
        recents = null
    }

    // --- the handle for the gestures of Android

    /** The handle just over the line of the gestures: a touch brings the buttons up (see [onHandle]). */
    fun showHandle(overGesture: Int) {
        if (handle != null) return
        val view = object : View(service) {
            private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            override fun onDraw(canvas: Canvas) {
                paint.color = colors().second
                paint.alpha = HANDLE_ALPHA
                canvas.drawRoundRect(width * 0.2f, height / 2f - dp(2), width * 0.8f, height / 2f + dp(2), dp(2).toFloat(), dp(2).toFloat(), paint)
            }
        }
        view.setOnClickListener { onHandle() }
        // A tap or a swipe up on it: the swipe leaves the small window, so it would never be a click.
        var downY = 0f
        var done = false
        view.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> { downY = e.rawY; done = false }
                android.view.MotionEvent.ACTION_MOVE -> if (!done && downY - e.rawY > dp(SWIPE_DP)) { done = true; onHandle() }
                android.view.MotionEvent.ACTION_UP -> if (!done && Math.abs(downY - e.rawY) < dp(SWIPE_DP)) v.performClick()
            }
            true
        }
        view.contentDescription = service.getString(com.metrowin.launcher.R.string.nav_tile)
        handle = view
        place(view, dp(HANDLE_W_DP), dp(HANDLE_H_DP), overGesture, touchable = true, gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
    }

    fun hideHandle() {
        handle?.let { runCatching { windows.removeViewImmediate(it) } }
        handle = null
    }

    fun hideAll() {
        removeRecents()
        hideHandle()
    }

    // --- windows

    private fun place(view: View, width: Int, height: Int, y: Int, touchable: Boolean, outside: Boolean = false, gravity: Int = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL) {
        val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or (if (touchable) 0 else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE) or (if (outside) WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH else 0)
        val params = WindowManager.LayoutParams(width, height, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, flags, PixelFormat.TRANSLUCENT).apply {
            this.gravity = gravity
            this.y = y
        }.overBars()
        if (view.parent != null) runCatching { windows.updateViewLayout(view, params) } else runCatching { windows.addView(view, params) }
    }

    private companion object {
        const val RECENTS_MS = 5_000L
        const val HANDLE_W_DP = 120
        const val HANDLE_H_DP = 24
        const val SWIPE_DP = 24
        const val HANDLE_ALPHA = 160
    }
}
