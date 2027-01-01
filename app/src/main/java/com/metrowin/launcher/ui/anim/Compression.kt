package com.metrowin.launcher.ui.anim

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.OverscrollFactory
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Velocity
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.launch

/** The most the content is squashed, as a share of its size, and how much of the pull past the end turns into squash. */
private const val MAX_SQUASH = 0.1f
private const val SQUASH_PER_PULL = 0.25f
private const val RELEASE_MS = 350

/** The size of content pulled [pull] pixels past its end in a view [length] pixels long. */
internal fun squash(pull: Float, length: Float): Float =
    if (length <= 0f) 1f else 1f - (abs(pull) / length * SQUASH_PER_PULL).coerceAtMost(MAX_SQUASH)

/** How much of [delta] goes into taking back a [pull] already there, before anything scrolls. */
internal fun relax(pull: Float, delta: Float): Float =
    if (pull == 0f || delta == 0f || sign(delta) == sign(pull)) 0f else if (abs(delta) >= abs(pull)) -pull else delta

/**
 * What a list of Windows Phone does past its end: it does not stretch and it does not glow, it is squashed towards the far edge,
 * and settles back with the ease of the phone when the finger lets go.
 */
private class CompressionEffect : OverscrollEffect {
    private var pullX by mutableStateOf(0f)
    private var pullY by mutableStateOf(0f)

    override val isInProgress: Boolean get() = pullX != 0f || pullY != 0f

    override fun applyToScroll(delta: Offset, source: NestedScrollSource, performScroll: (Offset) -> Offset): Offset {
        val back = Offset(relax(pullX, delta.x), relax(pullY, delta.y))
        pullX += back.x
        pullY += back.y
        val rest = delta - back
        val used = performScroll(rest)
        // Only the finger squashes: a fling that reaches the end is handled with its speed.
        if (source == NestedScrollSource.UserInput) {
            pullX += rest.x - used.x
            pullY += rest.y - used.y
        }
        return back + used
    }

    override suspend fun applyToFling(velocity: Velocity, performFling: suspend (Velocity) -> Velocity) {
        val used = performFling(velocity)
        val left = velocity - used
        coroutineScopeLaunch(
            { settle(pullX, left.x) { pullX = it } },
            { settle(pullY, left.y) { pullY = it } },
        )
    }

    private suspend fun settle(from: Float, speed: Float, set: (Float) -> Unit) {
        if (from == 0f && speed == 0f) return
        // A fling that hits the end squashes a little on its own, then comes back.
        val start = if (from != 0f) from else speed * HIT_SECONDS
        Animatable(start).animateTo(0f, metroTween(durationMillis = RELEASE_MS, easing = Motion.ExpoOut)) { set(value) }
    }

    override val node: DelegatableNode = object : Modifier.Node(), LayoutModifierNode {
        override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
            val placeable = measurable.measure(constraints)
            return layout(placeable.width, placeable.height) {
                placeable.placeWithLayer(0, 0) {
                    val x = pullX
                    val y = pullY
                    scaleX = squash(x, size.width)
                    scaleY = squash(y, size.height)
                    // Pulled down at the top the content gathers at the top; pushed up at the bottom, at the bottom.
                    transformOrigin = TransformOrigin(if (x < 0f) 1f else 0f, if (y < 0f) 1f else 0f)
                }
            }
        }
    }

    private companion object {
        const val HIT_SECONDS = 0.02f
    }
}

private suspend fun coroutineScopeLaunch(vararg blocks: suspend () -> Unit) = kotlinx.coroutines.coroutineScope {
    blocks.forEach { block -> launch { block() } }
}

/** The squash for every list, page and pager under it. */
object CompressionFactory : OverscrollFactory {
    override fun createOverscrollEffect(): OverscrollEffect = CompressionEffect()
    override fun hashCode(): Int = 1
    override fun equals(other: Any?): Boolean = other === this
}
