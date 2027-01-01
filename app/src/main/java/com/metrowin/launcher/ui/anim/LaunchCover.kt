package com.metrowin.launcher.ui.anim

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.metrowin.launcher.data.IconLoader
import com.metrowin.launcher.data.LauncherSettings
import com.metrowin.launcher.gestures.LockAccessibilityService
import com.metrowin.launcher.model.AppItem
import com.metrowin.launcher.notifications.OverlayTheme
import com.metrowin.launcher.notifications.OverlayWindowOwner

/**
 * The splash screen kept over an app that is already starting, so it loads behind its own icon. A window over everything when the
 * accessibility service or "draw over apps" allows it, otherwise a see-through activity of the launcher on top of the app.
 */
object LaunchCover {
    private val handler = Handler(Looper.getMainLooper())
    private var remove: (() -> Unit)? = null
    private val timeUp = Runnable { dismiss() }

    /** Shows the cover for [ms]; call it before the app is started. False when only [showActivity] can do it (after the start). */
    fun showWindow(context: Context, item: AppItem, settings: LauncherSettings, icons: IconLoader, ms: Int): Boolean {
        dismiss()
        val service = LockAccessibilityService.host()
        val host = service ?: context.applicationContext.takeIf { Settings.canDrawOverlays(it) } ?: return false
        val windows = host.getSystemService(WindowManager::class.java)
        val owner = OverlayWindowOwner()
        val view = ComposeView(host).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent { Face(item, settings, icons) }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            if (service != null) WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY else WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            // It takes no focus and no key, so Home and Back go on working under it.
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        )
        owner.resume()
        if (runCatching { windows.addView(view, params) }.isFailure) {
            owner.destroy()
            return false
        }
        remove = {
            runCatching { windows.removeViewImmediate(view) }
            owner.destroy()
        }
        handler.postDelayed(timeUp, ms.toLong())
        return true
    }

    fun showActivity(context: Context, item: AppItem, settings: LauncherSettings, icons: IconLoader, ms: Int) {
        dismiss()
        LaunchCoverActivity.face = { Face(item, settings, icons) }
        runCatching {
            context.startActivity(Intent(context, LaunchCoverActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION))
        }
        handler.postDelayed(timeUp, ms.toLong())
    }

    fun dismiss() {
        handler.removeCallbacks(timeUp)
        remove?.invoke()
        remove = null
        LaunchCoverActivity.face = null
        LaunchCoverActivity.shown?.finish()
    }

    @Composable
    private fun Face(item: AppItem, settings: LauncherSettings, icons: IconLoader) = OverlayTheme(settings, icons) { LaunchSplash(item) }
}

/** The cover of [LaunchCover] where no window over other apps is allowed: it goes away and the app under it is the one left. */
class LaunchCoverActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val content = face ?: return finish()
        shown = this
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        setContent { content() }
    }

    override fun onStop() {
        super.onStop()
        finish()
    }

    override fun finish() {
        super.finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    override fun onDestroy() {
        if (shown === this) shown = null
        super.onDestroy()
    }

    companion object {
        var face: (@Composable () -> Unit)? = null
        var shown: Activity? = null
    }
}
