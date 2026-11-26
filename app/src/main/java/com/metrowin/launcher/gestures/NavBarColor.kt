package com.metrowin.launcher.gestures

import android.graphics.Color
import androidx.core.graphics.ColorUtils

/**
 * The colour of the page of the launcher's own screen in front (Start, a mini app), for the navigation bar that is "in tint" with it: put here by
 * the theme of the screen, exact, nothing read from anywhere else.
 */
internal object NavBarColor {
    /** The colour of the page, opaque; 0 until a screen of the launcher says it. */
    @Volatile
    var own = 0
        private set

    /** Called when [own] changes, so the bar takes the new colour while one of our screens is in front. */
    @Volatile
    var onOwnChanged: (() -> Unit)? = null

    /** The colour of the action bar on screen, 0 for none: the bar of Android under it takes this one, so no band of another colour shows between them. */
    @Volatile
    var actionBar = 0
        private set

    /** What the navigation bar takes: the action bar when there is one, else the page. */
    val effective get() = if (actionBar != 0) actionBar else own

    fun publishActionBar(color: Int) {
        if (actionBar == color) return
        actionBar = color
        onOwnChanged?.invoke()
    }

    private var stamp = 0
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())

    /** A screen of the launcher is in front with [color] as its page. */
    fun publishOwn(color: Int) {
        stamp++
        if (own == color) return
        own = color
        onOwnChanged?.invoke()
    }

    /**
     * A screen of the launcher left the front (another app came over, or the phone went to another screen of ours): the colour is let go a moment
     * later, unless another screen of ours said its own meanwhile, so the bar does not blink between two of our screens.
     */
    fun leave() {
        val mine = stamp
        handler.postDelayed({
            if (stamp == mine && own != 0) {
                own = 0
                onOwnChanged?.invoke()
            }
        }, LEAVE_MS)
    }

    private const val LEAVE_MS = 200L

    /** The colour of the buttons on [color]: dark on a light bar, white on a dark one. */
    fun inkOn(color: Int) = if (ColorUtils.calculateLuminance(color) > 0.5) Color.rgb(32, 32, 32) else Color.WHITE
}
