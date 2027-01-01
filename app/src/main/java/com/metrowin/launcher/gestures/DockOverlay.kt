package com.metrowin.launcher.gestures

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import com.metrowin.launcher.R
import com.metrowin.launcher.data.Dock
import com.metrowin.launcher.data.DockEntry
import com.metrowin.launcher.data.SettingsStore
import com.metrowin.launcher.data.TabletApps
import com.metrowin.launcher.data.TileStore
import com.metrowin.launcher.data.TabletOptions

/** Opening apps of the dock from anywhere: by component, one or two side by side. */
object DockLaunch {
    /** The component of an app id of the owner's profile ("app:package/class"); null for the rest (work apps, mini apps, shortcuts). */
    fun component(id: String): ComponentName? =
        if (!id.startsWith("app:") || '@' in id) null else ComponentName.unflattenFromString(id.removePrefix("app:"))

    private fun intent(component: ComponentName) = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        .setComponent(component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun open(context: Context, component: ComponentName) = runCatching { context.startActivity(intent(component)) }.isSuccess

    /**
     * Two apps side by side. shortcut: with the accessibility service the split screen is asked for after the first app is up; without it
     * only the "adjacent" flag of Android 12L and later is left, which some devices ignore.
     */
    fun pair(context: Context, first: ComponentName, second: ComponentName): Boolean {
        val host = LockAccessibilityService.host()
        val from = host ?: context
        if (!open(from, first)) return false
        Handler(Looper.getMainLooper()).postDelayed({
            (host as? AccessibilityService)?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN)
            Handler(Looper.getMainLooper()).postDelayed({
                runCatching { from.startActivity(intent(second).addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)) }
            }, if (host != null) SPLIT_MS else 0L)
        }, OPEN_MS)
        return true
    }

    private const val OPEN_MS = 600L
    private const val SPLIT_MS = 600L
}

/** The dock over the other apps: a thin handle on the right edge, and the apps of the dock when it is touched. */
internal class DockOverlay(private val service: AccessibilityService) {
    private var view: View? = null
    /** The handle of the switcher, on the left edge: the apps used last. */
    private var left: View? = null

    /** Shown when the user asked for it (tablet, dock on, floating on; tablet, switcher on), taken away otherwise. */
    fun sync() {
        hide()
        Dock.load(service)
        TabletApps.load(service)
        if (!TabletOptions.active(service)) return
        if (Dock.on && Dock.floating) view = add(handle(R.string.tablet_dock) { open() }, dp(HANDLE_WIDTH), dp(HANDLE_HEIGHT), Gravity.END)
        if (TabletApps.switcher) left = add(handle(R.string.tablet_switcher) { openRecents() }, dp(HANDLE_WIDTH), dp(HANDLE_HEIGHT), Gravity.START)
    }

    fun hide() {
        remove(view)
        remove(left)
        view = null
        left = null
    }

    private fun remove(v: View?) {
        v?.let { runCatching { service.getSystemService(WindowManager::class.java).removeViewImmediate(it) } }
    }

    private fun add(content: View, width: Int, height: Int, side: Int): View? {
        val params = WindowManager.LayoutParams(
            width, height, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = side or Gravity.CENTER_VERTICAL }
        return content.takeIf { runCatching { service.getSystemService(WindowManager::class.java).addView(content, params) }.isSuccess }
    }

    private fun handle(description: Int, onTouch: () -> Unit) = View(service).apply {
        background = box(0x99888888.toInt())
        contentDescription = service.getString(description)
        setOnClickListener { onTouch() }
        // A swipe in from the edge opens it too.
        var down = 0f
        setOnTouchListener { v, e ->
            if (e.action == android.view.MotionEvent.ACTION_DOWN) down = e.rawX
            (e.action == android.view.MotionEvent.ACTION_UP && kotlin.math.abs(e.rawX - down) > dp(HANDLE_WIDTH)).also { if (it) v.performClick() }
        }
    }

    private fun openRecents() {
        // A locked app is not offered here: this list would open it without the screen lock.
        val locked = SettingsStore.of(service).load().lockedApps
        val apps = TileStore(service).recentApps.filter { it !in locked }.mapNotNull(DockLaunch::component)
        panel(apps.map { listOf(it) }, Gravity.START)
    }

    private fun open() {
        // shortcut: a folder here opens its first app only, a submenu when someone asks.
        panel(Dock.entries.map { entry -> entry.ids.mapNotNull(DockLaunch::component).let { if (entry is DockEntry.Pair) it else it.take(1) } }, Gravity.END)
    }

    /** The icons of [entries] down one edge; an entry of two apps opens them side by side. */
    private fun panel(entries: List<List<ComponentName>>, side: Int) {
        hide()
        val column = LinearLayout(service).apply { orientation = LinearLayout.VERTICAL }
        entries.forEach { components ->
            val first = components.firstOrNull() ?: return@forEach
            val icon = runCatching { service.packageManager.getActivityIcon(first) }.getOrNull() ?: return@forEach
            column.addView(
                ImageView(service).apply {
                    setImageDrawable(icon)
                    setPadding(dp(8), dp(8), dp(8), dp(8))
                    contentDescription = runCatching { service.packageManager.getActivityInfo(first, 0).loadLabel(service.packageManager) }.getOrNull()
                    setOnClickListener {
                        if (components.size == 2) DockLaunch.pair(service, first, components[1]) else DockLaunch.open(service, first)
                        sync()
                    }
                },
                LinearLayout.LayoutParams(dp(ICON), dp(ICON)),
            )
        }
        val scroll = ScrollView(service).apply {
            background = box(0xE6222222.toInt())
            addView(column)
            // A touch anywhere else closes it.
            setOnTouchListener { _, event -> (event.action == android.view.MotionEvent.ACTION_OUTSIDE).also { if (it) sync() } }
        }
        view = add(scroll, WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, side)
    }

    private fun box(color: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(6).toFloat()
    }

    private fun dp(value: Int) = (value * service.resources.displayMetrics.density).toInt()

    private companion object {
        const val HANDLE_WIDTH = 10
        const val HANDLE_HEIGHT = 96
        const val ICON = 64
    }
}
