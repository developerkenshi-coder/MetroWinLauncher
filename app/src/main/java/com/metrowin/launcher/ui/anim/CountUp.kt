package com.metrowin.launcher.ui.anim

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.metrowin.launcher.ui.theme.LocalReduceMotion
import kotlin.math.roundToInt

/**
 * A number that counts up from zero to [value] each time it comes on screen (and again when [value] changes), [delayMs] after it comes. With reduced
 * motion, or while the battery is spared, it is [value] at once.
 */
@Composable
fun rememberCountUp(value: Int, durationMs: Int = 800, delayMs: Int = 0): Int {
    val still = LocalReduceMotion.current || LocalPowerSaving.current
    val shown = remember(value) { Animatable(if (still) value.toFloat() else 0f) }
    LaunchedEffect(value, still) {
        if (!still) {
            kotlinx.coroutines.delay(delayMs.toLong())
            shown.animateTo(value.toFloat(), metroTween(durationMillis = durationMs))
        }
    }
    return shown.value.roundToInt()
}

/** A bar that grows from nothing to [fraction] (0 to 1) when it comes on screen, [delayMs] after it comes; with reduced motion it is there at once. */
@Composable
fun rememberGrow(fraction: Float, delayMs: Int = 0): Float {
    val still = LocalReduceMotion.current || LocalPowerSaving.current
    val grown = remember(fraction) { Animatable(if (still) fraction else 0f) }
    LaunchedEffect(fraction, still) {
        if (!still) {
            kotlinx.coroutines.delay(delayMs.toLong())
            grown.animateTo(fraction, metroTween(durationMillis = 600))
        }
    }
    return grown.value
}
