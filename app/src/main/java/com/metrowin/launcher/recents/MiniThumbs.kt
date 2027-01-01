package com.metrowin.launcher.recents

import android.app.Activity
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.view.PixelCopy

/**
 * The pictures of the mini apps taken by the launcher itself, for the cards of the recent apps when Shizuku is not there. Each mini app is an
 * activity of this package, so it can copy its own window as it goes to the background. **Privacy**: they are screens of personal data, so only
 * when the user turned it on ([RecentsOptions.miniThumbs]), six at most, in memory only (never a file), thrown away when the switch goes off, and
 * never for the apps in [RecentsOptions.miniNoThumb] (messages, mail, wallet and photos at first). A window that hides itself gives none.
 */
internal object MiniThumbs {
    private const val WIDTH = 360
    private val memory = LruCache<String, Bitmap>(6)

    /** Copies the window of [activity] (a mini app that is on its way to the background), when the user allows it for that app. */
    fun capture(activity: Activity) {
        val id = OpenMiniApps.idOf(activity.javaClass) ?: return
        if (!RecentsOptions.miniThumbs(activity) || id in RecentsOptions.miniNoThumb(activity) || activity.isFinishing) return
        val view = activity.window?.decorView ?: return
        if (view.width <= 0 || view.height <= 0) return
        val bitmap = Bitmap.createBitmap(WIDTH, (WIDTH * view.height.toFloat() / view.width).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        runCatching {
            PixelCopy.request(activity.window, bitmap, { result -> if (result == PixelCopy.SUCCESS) memory.put(id, bitmap) }, Handler(Looper.getMainLooper()))
        }
    }

    /** The pictures kept, by `mini:<id>` as the cards are keyed. */
    fun all(): Map<String, Bitmap> = memory.snapshot().mapKeys { "mini:${it.key}" }

    /** A mini app that ended has no picture left. */
    fun drop(id: String) { memory.remove(id) }

    fun clear() = memory.evictAll()
}
