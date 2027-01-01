package com.metrowin.launcher.ui.anim

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.metrowin.launcher.model.Glyph
import com.metrowin.launcher.ui.components.GlyphIcon
import com.metrowin.launcher.ui.theme.LocalReduceMotion

/** What the paper plane of the MetroGram tile does. */
enum class Flight {
    /** A new message: it glides in from the left and settles. */
    Arrive,

    /** Everything read: it takes off to the right. */
    Leave,

    /** Just installed: it comes down from the top onto the tile. */
    Land,
}

/** Decides the flights from what the tile showed last, kept while the process lives so that coming back does not replay one. */
object PlaneLog {
    private var count = -1
    private var words = ""

    /** MetroGram was just installed: the next look at the tile lands the plane. */
    @Volatile var landing = false

    fun next(newCount: Int, newWords: String): Flight? {
        val flight = when {
            landing -> Flight.Land
            count < 0 -> null
            newCount == 0 && count > 0 -> Flight.Leave
            newCount > count || (newCount > 0 && newWords != words && newWords.isNotEmpty()) -> Flight.Arrive
            else -> null
        }
        landing = false
        count = newCount
        words = newWords
        return flight
    }

    fun reset() {
        count = -1
        words = ""
        landing = false
    }
}

/** One flight over the MetroGram tile when its number or words change; nothing moves otherwise, and nothing with animations reduced. */
@Composable
fun PaperPlane(count: Int, words: String, modifier: Modifier = Modifier) {
    val reduced = LocalReduceMotion.current
    val t = remember { Animatable(1f) }
    val flight = remember { androidx.compose.runtime.mutableStateOf<Flight?>(null) }
    LaunchedEffect(count, words) {
        val next = PlaneLog.next(count, words) ?: return@LaunchedEffect
        if (reduced) return@LaunchedEffect
        flight.value = next
        t.snapTo(0f)
        t.animateTo(1f, tween(FLIGHT_MS, easing = Motion.Decelerate))
        flight.value = null
    }
    val now = flight.value ?: return
    BoxWithConstraints(modifier.testTag("mg:plane"), contentAlignment = Alignment.Center) {
        val w = maxWidth
        val h = maxHeight
        val size = minOf(w, h) * 0.34f
        val away = 1f - t.value
        val (x, y) = when (now) {
            Flight.Arrive -> -w * 0.75f * away to h * 0.35f * away
            Flight.Leave -> w * 0.85f * t.value to -h * 0.75f * t.value
            Flight.Land -> w * 0.2f * away to -h * 0.8f * away
        }
        GlyphIcon(
            Glyph.MetroGram, size,
            Modifier.offset(x, y).graphicsLayer {
                rotationZ = when (now) { Flight.Arrive -> -18f * (1f - t.value); Flight.Leave -> -10f; Flight.Land -> 25f * (1f - t.value) }
                // It fades where the flight ends, so the face of the tile stays readable.
                alpha = if (t.value > 0.8f) (1f - t.value) * 5f else 1f
            },
            androidx.compose.ui.graphics.Color.White,
        )
    }
}

private const val FLIGHT_MS = 1100
