package com.metrowin.launcher.notifications

import android.app.NotificationManager
import android.content.Context
import android.graphics.PixelFormat
import android.annotation.SuppressLint
import android.os.Build
import android.view.WindowInsets
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.metrowin.launcher.data.TabletCenter
import com.metrowin.launcher.data.TabletOptions
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.metrowin.launcher.data.IconLoader
import com.metrowin.launcher.data.LauncherSettings
import com.metrowin.launcher.data.ThemeStyle
import com.metrowin.launcher.model.AppItem
import com.metrowin.launcher.model.Launch
import com.metrowin.launcher.ui.actioncenter.BANNER_MS
import com.metrowin.launcher.ui.actioncenter.ToastBanner
import com.metrowin.launcher.ui.components.LocalIconLoader
import com.metrowin.launcher.ui.theme.AccentScope
import com.metrowin.launcher.ui.theme.AccessibilityPolicy
import com.metrowin.launcher.ui.theme.MetroAccents
import com.metrowin.launcher.ui.theme.MetroTheme
import com.metrowin.launcher.ui.theme.rememberDroidPalette
import com.metrowin.launcher.ui.theme.rememberIsDark

/**
 * When a notification gets the Metro banner over other apps. Only when the launcher is not on screen (then it has its own banner),
 * the screen is on and not locked, the user allowed drawing over other apps, the notification is one that makes a sound or a
 * pop-up (not a silent one) and Do Not Disturb lets it through.
 */
object OverlayRules {
    fun shows(
        settings: LauncherSettings,
        packageName: String,
        canDraw: Boolean,
        launcherOnScreen: Boolean,
        interactive: Boolean,
        locked: Boolean,
        importance: Int,
        passesDoNotDisturb: Boolean,
    ): Boolean =
        canDraw && !launcherOnScreen && interactive && !locked && passesDoNotDisturb &&
            importance >= NotificationManager.IMPORTANCE_DEFAULT &&
            NotificationControl.showsOverlay(packageName, settings)
}

/**
 * The banner of [ToastBanner] drawn in a window over the other apps. One at a time, the newest replaces the one up. It goes by
 * itself like the banner of the launcher; a second timer takes the window away if the animation never ends, so nothing stays on the screen.
 */
internal class OverlayBanner(context: Context, private val host: () -> Context? = { null }) {
    private val app = context.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    private val icons by lazy { IconLoader(app) }

    private var shown: Shown? = null
    private val hideLater = Runnable { hide() }

    private class Shown(val view: ComposeView, val owner: OverlayWindowOwner, val windows: WindowManager) {
        /** What the window holds: one banner on a phone, a stack on a tablet. */
        var entries by mutableStateOf(emptyList<NotificationEntry>())
    }

    private fun drop(key: String) {
        val current = shown ?: return
        current.entries = current.entries.filter { it.key != key }
        if (current.entries.isEmpty()) hide()
    }

    private fun added(entry: NotificationEntry, current: Shown, settings: LauncherSettings) {
        current.entries = TabletCenter.stack(current.entries, entry, NotificationEntry::key)
        NotifAlert.alert(app, entry.key, entry.postTime, entry.packageName, settings)
        handler.removeCallbacks(hideLater)
        handler.postDelayed(hideLater, BANNER_MS + SAFETY_MS)
    }

    /** False when the window could not be added (the banner is not on the screen). */
    fun show(entry: NotificationEntry, settings: LauncherSettings): Boolean {
        val tablet = TabletOptions.active(app)
        shown?.takeIf { tablet }?.let { added(entry, it, settings); return true }
        hide()
        val owner = OverlayWindowOwner()
        // A window of the accessibility service brings no "shown over other apps" notice; one of the app does.
        val service = host()
        val windows = (service ?: app).getSystemService(WindowManager::class.java)
        // The window is given no insets: it is told how much the status bar and the camera hole take at the top.
        val topInset = overlayTopInset(app, windows)
        val view = ComposeView(service ?: app)
        val current = Shown(view, owner, windows).also { it.entries = listOf(entry) }
        view.apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent {
                OverlayTheme(settings, icons) {
                    Column {
                        current.entries.forEachIndexed { index, one ->
                            key(one.key) {
                                val item = remember(one.packageName) { overlayAppItem(one.packageName) }
                                AccentScope(settings.accentPanel) { ToastBanner(
                                    entry = one, app = item, hideText = settings.liveHideText, topInset = if (index == 0) topInset else 0.dp,
                                    onOpen = { NotificationHub.open(app, one); handler.post { drop(one.key) } },
                                    onDismiss = { handler.post { drop(one.key) } },
                                ) }
                            }
                        }
                    }
                }
            }
        }
        // Not focusable and not modal: the touches outside the banner go on to the app below it.
        val params = WindowManager.LayoutParams(
            if (tablet) (TabletCenter.BANNER_DP * app.resources.displayMetrics.density).toInt() else WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (service != null) WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY else WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = if (tablet) Gravity.TOP or Gravity.END else Gravity.TOP }
        owner.resume()
        if (runCatching { windows.addView(view, params) }.isFailure) {
            owner.destroy()
            return false
        }
        NotifAlert.alert(app, entry.key, entry.postTime, entry.packageName, settings)
        shown = current
        handler.postDelayed(hideLater, BANNER_MS + SAFETY_MS)
        return true
    }

    fun hide() {
        handler.removeCallbacks(hideLater)
        val current = shown ?: return
        shown = null
        runCatching { current.windows.removeViewImmediate(current.view) }
        current.owner.destroy()
    }

    private companion object {
        /** Time past the banner's own that the window is taken away anyway. */
        const val SAFETY_MS = 1_500L
    }
}

// shortcut: before Android 11 the size of the bar can only be asked by the name of the resource; upgrade when minSdk reaches 30.
@SuppressLint("DiscouragedApi", "InternalInsetResource")
internal fun overlayTopInset(app: Context, windows: WindowManager): Dp {
    val px = if (Build.VERSION.SDK_INT >= 30) {
        windows.maximumWindowMetrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout()).top
    } else {
        app.resources.getIdentifier("status_bar_height", "dimen", "android").takeIf { it > 0 }?.let(app.resources::getDimensionPixelSize) ?: 0
    }
    return (px / app.resources.displayMetrics.density).dp
}

/** The look of the launcher, as LauncherApp builds it (without the accent from the photo, which needs the picture), for a window of the service. */
@Composable
internal fun OverlayTheme(settings: LauncherSettings, icons: IconLoader, accentOverride: Color? = null, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val accent = accentOverride ?: if (settings.customAccent != 0) Color(settings.customAccent) else MetroAccents[settings.accentIndex.coerceIn(MetroAccents.indices)]
    val droid = if (settings.themeStyle == ThemeStyle.Droid) rememberDroidPalette(settings.dynamicColor, accent) else null
    MetroTheme(
        accent = accent, dark = rememberIsDark(settings),
        reduceMotion = AccessibilityPolicy.reduceMotion(settings.reduceMotion, AccessibilityPolicy.systemAnimatorScale(context)),
        highContrast = settings.highContrast, style = settings.themeStyle, droid = droid, oled = settings.oledMode,
        textScale = settings.textScale / 100f, boldText = settings.boldText, systemFont = settings.systemFont, appFont = settings.appFont, fontRevision = settings.fontRevision,
        tilt = settings.tiltStrength / 100f, speed = settings.animationSpeed / 100f,
        pagePadding = settings.pagePadding, actionBar = settings.actionBar, hubHeadings = settings.hubHeadings, panoramaTitles = settings.panoramaTitles,
    ) {
        CompositionLocalProvider(LocalIconLoader provides icons, content = content)
    }
}

/** The entry of an app that has only its package: enough for the icon of the app next to a notification. */
internal fun overlayAppItem(packageName: String) =
    AppItem(id = "overlay:$packageName", label = "", launch = Launch.Link(""), packageName = packageName, pinOnly = true)

/** Puts the window where it says, over the bars of the screen, instead of inside them (the default of a window that is not an activity's). */
internal fun WindowManager.LayoutParams.overBars() = apply {
    if (Build.VERSION.SDK_INT >= 30) {
        fitInsetsTypes = 0
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
    } else if (Build.VERSION.SDK_INT >= 28) {
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
    }
}

/** What Compose needs of a window that is not an activity: a lifecycle, and a place to save state. */
internal class OverlayWindowOwner : LifecycleOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry

    init {
        saved.performAttach()
        saved.performRestore(null)
        registry.currentState = Lifecycle.State.CREATED
    }

    fun resume() {
        registry.currentState = Lifecycle.State.RESUMED
    }

    /** Below STARTED: what the window runs with `repeatOnLifecycle(STARTED)` stops, the window stays. */
    fun pause() {
        registry.currentState = Lifecycle.State.CREATED
    }

    fun destroy() {
        registry.currentState = Lifecycle.State.DESTROYED
    }
}
