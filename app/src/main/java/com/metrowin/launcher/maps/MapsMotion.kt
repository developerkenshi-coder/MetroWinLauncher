package com.metrowin.launcher.maps

import com.metrowin.launcher.ui.anim.metroTween
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import com.metrowin.launcher.ui.anim.Motion

/**
 * The time and the curve of every move of Maps, in one place (MG92): the curve of Windows Phone (fast start, long soft stop) and 200 to 350 ms. With "reduce animations" nothing moves:
 * [spec] is a jump, the transitions are empty.
 */
internal object MapsMotion {
    const val FAST = 200
    const val BASE = 250
    const val SLOW = 350
    val ease = Motion.Decelerate

    fun <T> spec(reduced: Boolean, ms: Int = BASE): AnimationSpec<T> = if (reduced) snap() else metroTween(ms, easing = ease)

    fun open(reduced: Boolean): EnterTransition = if (reduced) EnterTransition.None else expandVertically(metroTween(BASE, easing = ease)) + fadeIn(metroTween(FAST, easing = ease))
    fun close(reduced: Boolean): ExitTransition = if (reduced) ExitTransition.None else shrinkVertically(metroTween(FAST, easing = ease)) + fadeOut(metroTween(FAST, easing = ease))
}
