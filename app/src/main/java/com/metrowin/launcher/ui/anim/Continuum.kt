package com.metrowin.launcher.ui.anim

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import com.metrowin.launcher.ui.theme.LocalReduceMotion
import com.metrowin.launcher.ui.theme.LocalStyle

/** The Continuum of Windows Phone: the title of the page that opens flies there from the row that was touched. */
internal object Continuum {
    private var from: Offset? = null
    private var at = 0L

    fun mark(position: Offset, now: Long) {
        from = position
        at = now
    }

    /** The row touched, once, and only if it was touched just now. */
    fun take(now: Long): Offset? = from?.takeIf { now - at in 0..FRESH_MS }.also { from = null; if (it != null) row = it }

    /** The row the open page came from, and where its title was when the page was left. */
    private var row: Offset? = null
    private var title: Offset? = null
    private var leftAt = 0L

    /** Counts the pages left: the rows on screen look whether the title is coming back to them. */
    var left by androidx.compose.runtime.mutableIntStateOf(0)
        private set

    fun leave(titleAt: Offset, now: Long) {
        title = titleAt
        leftAt = now
        left++
    }

    /** Where the title flies back from, for the row at [at] that opened it; once. */
    fun comeBack(at: Offset, now: Long): Offset? {
        val from = title?.takeIf { now - leftAt in 0..FRESH_MS } ?: return null
        if (row?.let { (it - at).getDistance() < 1f } != true) return null
        row = null
        title = null
        return from
    }

    private const val FRESH_MS = 1_000L
}

/** Remembers where this row is when it is touched; the touch itself is left to the row. */
fun Modifier.continuumFrom(): Modifier = composed {
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    // The way back: the title of the page that was left flies home to this row.
    val away = remember { Animatable(0f) }
    var flight by remember { mutableStateOf(Offset.Zero) }
    val moves = LocalStyle.current.isClassic && !LocalReduceMotion.current
    LaunchedEffect(Continuum.left) {
        if (!moves || Continuum.left == 0) return@LaunchedEffect
        androidx.compose.runtime.withFrameNanos { }
        val at = place[0]?.takeIf { it.isAttached }?.positionInWindow() ?: return@LaunchedEffect
        val from = Continuum.comeBack(at, SystemClock.uptimeMillis()) ?: return@LaunchedEffect
        flight = from - at
        away.snapTo(1f)
        away.animateTo(0f, metroTween(durationMillis = 350, easing = Motion.ExpoOut))
    }
    onGloballyPositioned { place[0] = it }.graphicsLayer {
        translationX = flight.x * away.value
        translationY = flight.y * away.value
    }.pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            place[0]?.takeIf { it.isAttached }?.let { Continuum.mark(it.positionInWindow(), SystemClock.uptimeMillis()) }
        }
    }
}

/** A page title that comes from the row touched to open the page (Classic only, not with reduced motion). */
@Composable
fun Modifier.continuumTo(): Modifier {
    if (!LocalStyle.current.isClassic || LocalReduceMotion.current) return this
    val from = remember { Continuum.take(SystemClock.uptimeMillis()) } ?: return this
    val away = remember { Animatable(1f) }
    var here by remember { mutableStateOf<Offset?>(null) }
    LaunchedEffect(Unit) { away.animateTo(0f, metroTween(durationMillis = 350, easing = Motion.ExpoOut)) }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { here?.let { Continuum.leave(it, SystemClock.uptimeMillis()) } } }
    // The place is read above the layer, so the flight does not move what is measured.
    return onGloballyPositioned { if (here == null) here = it.positionInWindow() }.graphicsLayer {
        val at = here
        if (at == null) {
            alpha = 0f
        } else {
            translationX = (from.x - at.x) * away.value
            translationY = (from.y - at.y) * away.value
        }
    }
}
