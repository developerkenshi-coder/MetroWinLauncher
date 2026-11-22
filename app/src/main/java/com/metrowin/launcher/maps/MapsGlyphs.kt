package com.metrowin.launcher.maps

import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.size

/** The kinds of place that have a drawn sign (the rest keep the first letter of the name), and the three ways of travelling. */
private val GLYPHS = setOf("pharmacy", "fuel", "food", "atm", "parking", "home", "work", "car", "bike", "foot", "mic", "plus", "minus", "locate", "transit", "charge", "supermarket", "post", "hospital", "alert", "lock", "look", "data", "works", "strike", "breakdown", "cancel", "clock", "cafe", "hotel", "toilets", "camera", "arrow")

internal fun hasGlyph(kind: String) = kind in GLYPHS

/**
 * One sign, in thin lines with square ends like the rest of Metro: centered on ([cx], [cy]) and about 2 * [r] across, with the color of [paint].
 * The same drawing serves the markers (a bitmap) and the lists (a canvas of Compose).
 */
internal fun drawGlyph(c: Canvas, kind: String, cx: Float, cy: Float, r: Float, paint: Paint) {
    val w = r * 0.24f
    val line = Paint(paint).apply { style = Paint.Style.STROKE; strokeWidth = w; strokeCap = Paint.Cap.SQUARE; isAntiAlias = true }
    val fill = Paint(paint).apply { style = Paint.Style.FILL; isAntiAlias = true }
    when (kind) {
        "pharmacy" -> { c.drawRect(cx - w * 1.1f, cy - r, cx + w * 1.1f, cy + r, fill); c.drawRect(cx - r, cy - w * 1.1f, cx + r, cy + w * 1.1f, fill) }
        "fuel" -> {
            c.drawRect(cx - r * 0.7f, cy - r, cx + r * 0.2f, cy + r, line)
            c.drawLine(cx - r * 0.7f, cy - r * 0.45f, cx + r * 0.2f, cy - r * 0.45f, line)
            c.drawLine(cx + r * 0.2f, cy - r * 0.2f, cx + r * 0.75f, cy - r * 0.2f, line)
            c.drawLine(cx + r * 0.75f, cy - r * 0.2f, cx + r * 0.75f, cy + r * 0.55f, line)
        }
        "food" -> {
            c.drawLine(cx - r * 0.45f, cy - r, cx - r * 0.45f, cy + r, line)
            c.drawLine(cx - r * 0.85f, cy - r, cx - r * 0.85f, cy - r * 0.2f, line)
            c.drawLine(cx - r * 0.05f, cy - r, cx - r * 0.05f, cy - r * 0.2f, line)
            c.drawLine(cx + r * 0.55f, cy - r, cx + r * 0.55f, cy + r, line)
            c.drawLine(cx + r * 0.55f, cy - r, cx + r * 0.95f, cy - r * 0.3f, line)
        }
        "atm" -> {
            c.drawRect(cx - r, cy - r * 0.65f, cx + r, cy + r * 0.65f, line)
            c.drawLine(cx - r, cy - r * 0.2f, cx + r, cy - r * 0.2f, line)
            c.drawLine(cx - r * 0.6f, cy + r * 0.3f, cx - r * 0.1f, cy + r * 0.3f, line)
        }
        "parking" -> {
            c.drawLine(cx - r * 0.5f, cy - r, cx - r * 0.5f, cy + r, line)
            c.drawLine(cx - r * 0.5f, cy - r, cx + r * 0.3f, cy - r, line)
            c.drawLine(cx + r * 0.3f, cy - r, cx + r * 0.7f, cy - r * 0.55f, line)
            c.drawLine(cx + r * 0.7f, cy - r * 0.55f, cx + r * 0.7f, cy - r * 0.1f, line)
            c.drawLine(cx + r * 0.7f, cy - r * 0.1f, cx + r * 0.3f, cy + r * 0.25f, line)
            c.drawLine(cx + r * 0.3f, cy + r * 0.25f, cx - r * 0.5f, cy + r * 0.25f, line)
        }
        "home" -> {
            c.drawLine(cx - r, cy - r * 0.1f, cx, cy - r, line)
            c.drawLine(cx, cy - r, cx + r, cy - r * 0.1f, line)
            c.drawRect(cx - r * 0.65f, cy - r * 0.1f, cx + r * 0.65f, cy + r, line)
        }
        "work" -> {
            c.drawRect(cx - r, cy - r * 0.45f, cx + r, cy + r * 0.8f, line)
            c.drawRect(cx - r * 0.4f, cy - r * 0.95f, cx + r * 0.4f, cy - r * 0.45f, line)
            c.drawLine(cx - r, cy + r * 0.1f, cx + r, cy + r * 0.1f, line)
        }
        "car" -> {
            c.drawRect(cx - r, cy - r * 0.1f, cx + r, cy + r * 0.5f, line)
            c.drawLine(cx - r * 0.6f, cy - r * 0.1f, cx - r * 0.35f, cy - r * 0.7f, line)
            c.drawLine(cx - r * 0.35f, cy - r * 0.7f, cx + r * 0.35f, cy - r * 0.7f, line)
            c.drawLine(cx + r * 0.35f, cy - r * 0.7f, cx + r * 0.6f, cy - r * 0.1f, line)
            c.drawCircle(cx - r * 0.55f, cy + r * 0.6f, r * 0.2f, fill)
            c.drawCircle(cx + r * 0.55f, cy + r * 0.6f, r * 0.2f, fill)
        }
        "bike" -> {
            c.drawCircle(cx - r * 0.65f, cy + r * 0.35f, r * 0.4f, line)
            c.drawCircle(cx + r * 0.65f, cy + r * 0.35f, r * 0.4f, line)
            c.drawLine(cx - r * 0.65f, cy + r * 0.35f, cx - r * 0.05f, cy - r * 0.45f, line)
            c.drawLine(cx - r * 0.05f, cy - r * 0.45f, cx + r * 0.65f, cy + r * 0.35f, line)
            c.drawLine(cx - r * 0.25f, cy - r * 0.45f, cx + r * 0.2f, cy - r * 0.45f, line)
        }
        "transit" -> {
            c.drawRect(cx - r * 0.75f, cy - r, cx + r * 0.75f, cy + r * 0.6f, line)
            c.drawLine(cx - r * 0.75f, cy - r * 0.2f, cx + r * 0.75f, cy - r * 0.2f, line)
            c.drawCircle(cx - r * 0.35f, cy + r * 0.2f, r * 0.12f, fill)
            c.drawCircle(cx + r * 0.35f, cy + r * 0.2f, r * 0.12f, fill)
            c.drawLine(cx - r * 0.5f, cy + r * 0.6f, cx - r * 0.75f, cy + r, line)
            c.drawLine(cx + r * 0.5f, cy + r * 0.6f, cx + r * 0.75f, cy + r, line)
        }
        "charge" -> {
            c.drawRect(cx - r * 0.5f, cy - r * 0.2f, cx + r * 0.5f, cy + r * 0.6f, line)
            c.drawLine(cx - r * 0.25f, cy - r * 0.2f, cx - r * 0.25f, cy - r, line); c.drawLine(cx + r * 0.25f, cy - r * 0.2f, cx + r * 0.25f, cy - r, line)
            c.drawLine(cx, cy + r * 0.6f, cx, cy + r, line)
        }
        "supermarket" -> {
            c.drawLine(cx - r, cy - r * 0.8f, cx - r * 0.55f, cy - r * 0.8f, line); c.drawLine(cx - r * 0.55f, cy - r * 0.8f, cx - r * 0.25f, cy + r * 0.35f, line)
            c.drawLine(cx - r * 0.25f, cy + r * 0.35f, cx + r * 0.85f, cy + r * 0.35f, line); c.drawLine(cx - r * 0.45f, cy - r * 0.35f, cx + r * 0.95f, cy - r * 0.35f, line)
            c.drawLine(cx + r * 0.95f, cy - r * 0.35f, cx + r * 0.85f, cy + r * 0.35f, line)
            c.drawCircle(cx - r * 0.1f, cy + r * 0.8f, r * 0.15f, fill); c.drawCircle(cx + r * 0.7f, cy + r * 0.8f, r * 0.15f, fill)
        }
        "post" -> {
            c.drawRect(cx - r, cy - r * 0.65f, cx + r, cy + r * 0.65f, line)
            c.drawLine(cx - r, cy - r * 0.65f, cx, cy + r * 0.1f, line); c.drawLine(cx, cy + r * 0.1f, cx + r, cy - r * 0.65f, line)
        }
        "hospital" -> {
            c.drawRect(cx - r, cy - r, cx + r, cy + r, line)
            c.drawLine(cx - r * 0.45f, cy - r * 0.5f, cx - r * 0.45f, cy + r * 0.5f, line); c.drawLine(cx + r * 0.45f, cy - r * 0.5f, cx + r * 0.45f, cy + r * 0.5f, line)
            c.drawLine(cx - r * 0.45f, cy, cx + r * 0.45f, cy, line)
        }
        "cafe" -> {
            c.drawRect(cx - r * 0.75f, cy - r * 0.5f, cx + r * 0.35f, cy + r * 0.6f, line)
            c.drawLine(cx + r * 0.35f, cy - r * 0.2f, cx + r * 0.85f, cy - r * 0.2f, line); c.drawLine(cx + r * 0.85f, cy - r * 0.2f, cx + r * 0.85f, cy + r * 0.3f, line)
            c.drawLine(cx + r * 0.85f, cy + r * 0.3f, cx + r * 0.35f, cy + r * 0.3f, line); c.drawLine(cx - r, cy + r * 0.95f, cx + r * 0.6f, cy + r * 0.95f, line)
        }
        "hotel" -> {
            c.drawLine(cx - r, cy - r * 0.8f, cx - r, cy + r * 0.8f, line); c.drawLine(cx - r, cy + r * 0.3f, cx + r, cy + r * 0.3f, line)
            c.drawLine(cx + r, cy + r * 0.3f, cx + r, cy + r * 0.8f, line); c.drawRect(cx - r * 0.8f, cy - r * 0.2f, cx - r * 0.2f, cy + r * 0.1f, fill)
            c.drawLine(cx - r * 0.05f, cy - r * 0.1f, cx + r, cy - r * 0.1f, line); c.drawLine(cx + r, cy - r * 0.1f, cx + r, cy + r * 0.3f, line)
        }
        "toilets" -> {
            c.drawCircle(cx - r * 0.5f, cy - r * 0.7f, r * 0.2f, fill); c.drawLine(cx - r * 0.5f, cy - r * 0.35f, cx - r * 0.5f, cy + r * 0.9f, line)
            c.drawCircle(cx + r * 0.5f, cy - r * 0.7f, r * 0.2f, fill); c.drawLine(cx + r * 0.5f, cy - r * 0.4f, cx + r * 0.1f, cy + r * 0.9f, line)
            c.drawLine(cx + r * 0.5f, cy - r * 0.4f, cx + r * 0.9f, cy + r * 0.9f, line); c.drawLine(cx + r * 0.1f, cy + r * 0.9f, cx + r * 0.9f, cy + r * 0.9f, line)
        }
        "camera" -> {
            c.drawRect(cx - r, cy - r * 0.5f, cx + r, cy + r * 0.7f, line); c.drawCircle(cx, cy + r * 0.1f, r * 0.35f, line)
            c.drawLine(cx - r * 0.4f, cy - r * 0.5f, cx - r * 0.2f, cy - r * 0.85f, line); c.drawLine(cx - r * 0.2f, cy - r * 0.85f, cx + r * 0.2f, cy - r * 0.85f, line)
            c.drawLine(cx + r * 0.2f, cy - r * 0.85f, cx + r * 0.4f, cy - r * 0.5f, line)
        }
        "lock" -> {
            c.drawRect(cx - r * 0.75f, cy - r * 0.1f, cx + r * 0.75f, cy + r, line)
            c.drawLine(cx - r * 0.45f, cy - r * 0.1f, cx - r * 0.45f, cy - r * 0.55f, line); c.drawLine(cx + r * 0.45f, cy - r * 0.1f, cx + r * 0.45f, cy - r * 0.55f, line); c.drawLine(cx - r * 0.45f, cy - r * 0.9f, cx + r * 0.45f, cy - r * 0.9f, line)
            c.drawLine(cx - r * 0.45f, cy - r * 0.9f, cx - r * 0.45f, cy - r * 0.55f, line); c.drawLine(cx + r * 0.45f, cy - r * 0.9f, cx + r * 0.45f, cy - r * 0.55f, line)
        }
        "look" -> { c.drawRect(cx - r, cy - r, cx - r * 0.1f, cy - r * 0.1f, fill); c.drawRect(cx + r * 0.1f, cy - r, cx + r, cy - r * 0.1f, line); c.drawRect(cx - r, cy + r * 0.1f, cx - r * 0.1f, cy + r, line); c.drawRect(cx + r * 0.1f, cy + r * 0.1f, cx + r, cy + r, fill) }
        "data" -> { c.drawRect(cx - r, cy - r, cx + r, cy - r * 0.3f, line); c.drawRect(cx - r, cy - r * 0.15f, cx + r, cy + r * 0.55f, line); c.drawLine(cx - r * 0.5f, cy + r * 0.85f, cx + r * 0.5f, cy + r * 0.85f, line) }
        "alert" -> {
            c.drawLine(cx - r, cy + r * 0.85f, cx, cy - r, line); c.drawLine(cx, cy - r, cx + r, cy + r * 0.85f, line); c.drawLine(cx - r, cy + r * 0.85f, cx + r, cy + r * 0.85f, line)
            c.drawLine(cx, cy - r * 0.35f, cx, cy + r * 0.25f, line); c.drawRect(cx - w * 0.6f, cy + r * 0.5f, cx + w * 0.6f, cy + r * 0.7f, fill)
        }
        "works" -> {
            c.drawLine(cx - r, cy + r * 0.85f, cx, cy - r, line); c.drawLine(cx, cy - r, cx + r, cy + r * 0.85f, line); c.drawLine(cx - r, cy + r * 0.85f, cx + r, cy + r * 0.85f, line)
            c.drawLine(cx - r * 0.45f, cy + r * 0.1f, cx + r * 0.45f, cy + r * 0.1f, line); c.drawLine(cx - r * 0.7f, cy + r * 0.5f, cx + r * 0.7f, cy + r * 0.5f, line)
        }
        "strike" -> {
            c.drawLine(cx - r * 0.7f, cy - r, cx - r * 0.7f, cy + r, line)
            c.drawRect(cx - r * 0.7f, cy - r, cx + r * 0.9f, cy, fill)
        }
        "breakdown" -> {
            val p = android.graphics.Path().apply { moveTo(cx + r * 0.2f, cy - r); lineTo(cx - r * 0.6f, cy + r * 0.1f); lineTo(cx, cy + r * 0.1f); lineTo(cx - r * 0.2f, cy + r); lineTo(cx + r * 0.6f, cy - r * 0.2f); lineTo(cx, cy - r * 0.2f); close() }
            c.drawPath(p, fill)
        }
        "cancel" -> {
            c.drawRect(cx - r, cy - r, cx + r, cy + r, line)
            c.drawLine(cx - r * 0.55f, cy - r * 0.55f, cx + r * 0.55f, cy + r * 0.55f, line); c.drawLine(cx - r * 0.55f, cy + r * 0.55f, cx + r * 0.55f, cy - r * 0.55f, line)
        }
        "clock" -> {
            c.drawCircle(cx, cy, r, line); c.drawLine(cx, cy, cx, cy - r * 0.6f, line); c.drawLine(cx, cy, cx + r * 0.45f, cy + r * 0.2f, line)
        }
        "arrow" -> {
            // The point of an arrow, filled: the map follows (MG23).
            val p = android.graphics.Path().apply { moveTo(cx, cy - r); lineTo(cx + r * 0.8f, cy + r); lineTo(cx, cy + r * 0.45f); lineTo(cx - r * 0.8f, cy + r); close() }
            c.drawPath(p, fill)
        }
        "plus" -> { c.drawLine(cx - r, cy, cx + r, cy, line); c.drawLine(cx, cy - r, cx, cy + r, line) }
        "minus" -> c.drawLine(cx - r, cy, cx + r, cy, line)
        "locate" -> {
            c.drawCircle(cx, cy, r * 0.55f, line)
            c.drawCircle(cx, cy, r * 0.18f, fill)
            c.drawLine(cx, cy - r, cx, cy - r * 0.7f, line); c.drawLine(cx, cy + r * 0.7f, cx, cy + r, line)
            c.drawLine(cx - r, cy, cx - r * 0.7f, cy, line); c.drawLine(cx + r * 0.7f, cy, cx + r, cy, line)
        }
        "mic" -> {
            c.drawRect(cx - r * 0.3f, cy - r, cx + r * 0.3f, cy + r * 0.2f, line)
            c.drawArc(cx - r * 0.65f, cy - r * 0.45f, cx + r * 0.65f, cy + r * 0.55f, 0f, 180f, false, line)
            c.drawLine(cx, cy + r * 0.55f, cx, cy + r, line)
            c.drawLine(cx - r * 0.35f, cy + r, cx + r * 0.35f, cy + r, line)
        }
        "foot" -> {
            c.drawCircle(cx, cy - r * 0.75f, r * 0.2f, fill)
            c.drawLine(cx, cy - r * 0.4f, cx, cy + r * 0.2f, line)
            c.drawLine(cx - r * 0.45f, cy - r * 0.1f, cx + r * 0.45f, cy - r * 0.1f, line)
            c.drawLine(cx, cy + r * 0.2f, cx - r * 0.4f, cy + r, line)
            c.drawLine(cx, cy + r * 0.2f, cx + r * 0.4f, cy + r, line)
        }
    }
}

/** A sign for a list or a button: [kind] in [color], [size] across. Nothing is drawn for a kind with no sign. */
@Composable
internal fun Glyph(kind: String, size: Dp, color: Color) {
    val paint = remember(color) { Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color.toArgb() } }
    ComposeCanvas(Modifier.size(size)) {
        drawIntoCanvas { drawGlyph(it.nativeCanvas, kind, this.size.width / 2, this.size.height / 2, this.size.width * 0.36f, paint) }
    }
}
