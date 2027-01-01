package com.metrowin.launcher.photos

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.metrowin.launcher.ui.theme.LocalMetroColors

/** The signs of the Photo hub, drawn as paths (no emoji, no font that may lack them); they take the colour of the text. */
enum class PhotoIcon { Share, Trash, Info, Heart, HeartFilled, Check, Select, Play, Wallpaper, Compare, Zoom, Search, Options, Add, Album, Lock, Restore, Folder, Import, Remove, Collage, Scan, Clock, Cut, Speed, Volume, CropTool, Sliders, Note, TextT, Export, Undo, Redo, Copy, Pause, Curve, Drop, Palette, Detail, Tonal, Vignette, Looks, Mono, Grain, Lens, Pin, Brush, Heal, Perspective, Frame, Double, Portrait, Gradient, Denoise, LensFix, Hdr }

@Composable
fun PhotoIconView(icon: PhotoIcon, modifier: Modifier = Modifier, size: Dp = 22.dp, color: Color = LocalMetroColors.current.foreground) {
    Canvas(modifier.size(size)) { drawIcon(icon, color) }
}

private fun DrawScope.drawIcon(icon: PhotoIcon, color: Color) {
    val u = size.minDimension / 24f
    val line = Stroke(width = 2f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
    fun p(x: Float, y: Float) = Offset(x * u, y * u)
    fun path(build: Path.() -> Unit) = Path().apply(build)
    when (icon) {
        PhotoIcon.Share -> {
            drawCircle(color, 2.6f * u, p(18f, 5f)); drawCircle(color, 2.6f * u, p(6f, 12f)); drawCircle(color, 2.6f * u, p(18f, 19f))
            drawLine(color, p(8.2f, 10.8f), p(15.8f, 6.2f), 2f * u, StrokeCap.Round); drawLine(color, p(8.2f, 13.2f), p(15.8f, 17.8f), 2f * u, StrokeCap.Round)
        }
        PhotoIcon.Trash -> {
            drawLine(color, p(4f, 6.5f), p(20f, 6.5f), 2f * u, StrokeCap.Round)
            drawPath(path { moveTo(9f, 6.5f); lineTo(9f, 4f); lineTo(15f, 4f); lineTo(15f, 6.5f) }, color, style = line)
            drawPath(path { moveTo(6f, 6.5f); lineTo(7f, 20f); lineTo(17f, 20f); lineTo(18f, 6.5f) }, color, style = line)
            drawLine(color, p(10f, 10f), p(10f, 16.5f), 2f * u, StrokeCap.Round); drawLine(color, p(14f, 10f), p(14f, 16.5f), 2f * u, StrokeCap.Round)
        }
        PhotoIcon.Info -> {
            drawCircle(color, 10f * u, p(12f, 12f), style = line)
            drawLine(color, p(12f, 11f), p(12f, 17f), 2f * u, StrokeCap.Round); drawCircle(color, 1.3f * u, p(12f, 7.4f))
        }
        PhotoIcon.Heart, PhotoIcon.HeartFilled -> {
            val heart = path {
                moveTo(12f * u, 20.5f * u)
                cubicTo(3f * u, 14f * u, 2.5f * u, 8f * u, 6.5f * u, 5.5f * u)
                cubicTo(9f * u, 4f * u, 11.5f * u, 5.5f * u, 12f * u, 7.5f * u)
                cubicTo(12.5f * u, 5.5f * u, 15f * u, 4f * u, 17.5f * u, 5.5f * u)
                cubicTo(21.5f * u, 8f * u, 21f * u, 14f * u, 12f * u, 20.5f * u)
                close()
            }
            if (icon == PhotoIcon.HeartFilled) drawPath(heart, color, style = Fill) else drawPath(heart, color, style = line)
        }
        PhotoIcon.Check -> drawPath(path { moveTo(4.5f * u, 12.5f * u); lineTo(9.5f * u, 17.5f * u); lineTo(19.5f * u, 6.5f * u) }, color, style = Stroke(2.6f * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
        PhotoIcon.Select -> {
            drawRect(color, p(3.5f, 3.5f), Size(17f * u, 17f * u), style = line)
            drawPath(path { moveTo(8f * u, 12.5f * u); lineTo(11f * u, 15.5f * u); lineTo(16.5f * u, 9f * u) }, color, style = line)
        }
        PhotoIcon.Play -> drawPath(path { moveTo(8f * u, 5f * u); lineTo(19f * u, 12f * u); lineTo(8f * u, 19f * u); close() }, color, style = Fill)
        PhotoIcon.Wallpaper -> {
            drawRect(color, p(6f, 2.5f), Size(12f * u, 19f * u), style = line)
            drawPath(path { moveTo(6f * u, 16f * u); lineTo(11f * u, 11f * u); lineTo(14f * u, 14f * u); lineTo(15.5f * u, 12.5f * u); lineTo(18f * u, 15f * u) }, color, style = line)
        }
        PhotoIcon.Compare -> {
            drawRect(color, p(2.5f, 5f), Size(8f * u, 14f * u), style = line); drawRect(color, p(13.5f, 5f), Size(8f * u, 14f * u), style = line)
        }
        PhotoIcon.Collage -> {
            drawRect(color, p(3f, 3f), Size(8f * u, 18f * u), style = line); drawRect(color, p(13f, 3f), Size(8f * u, 8f * u), style = line); drawRect(color, p(13f, 13f), Size(8f * u, 8f * u), style = line)
        }
        PhotoIcon.Scan -> {
            drawPath(path { moveTo(3f * u, 8f * u); lineTo(3f * u, 3f * u); lineTo(8f * u, 3f * u) }, color, style = line); drawPath(path { moveTo(16f * u, 3f * u); lineTo(21f * u, 3f * u); lineTo(21f * u, 8f * u) }, color, style = line)
            drawPath(path { moveTo(21f * u, 16f * u); lineTo(21f * u, 21f * u); lineTo(16f * u, 21f * u) }, color, style = line); drawPath(path { moveTo(8f * u, 21f * u); lineTo(3f * u, 21f * u); lineTo(3f * u, 16f * u) }, color, style = line)
            drawLine(color, p(8f, 12f), p(16f, 12f), 2f * u, StrokeCap.Round)
        }
        PhotoIcon.Clock -> {
            drawCircle(color, 9f * u, p(12f, 12f), style = line)
            drawPath(path { moveTo(12f * u, 7f * u); lineTo(12f * u, 12f * u); lineTo(16f * u, 14f * u) }, color, style = line)
        }
        PhotoIcon.Cut -> {
            // Scissors: two blades crossing, two rings.
            drawLine(color, p(8.5f, 14.5f), p(19f, 3.5f), 2f * u, StrokeCap.Round); drawLine(color, p(15.5f, 14.5f), p(5f, 3.5f), 2f * u, StrokeCap.Round)
            drawCircle(color, 3f * u, p(7f, 17.5f), style = line); drawCircle(color, 3f * u, p(17f, 17.5f), style = line)
        }
        PhotoIcon.Speed -> {
            drawPath(path { moveTo(3f * u, 18f * u); cubicTo(3f * u, 9f * u, 9f * u, 4f * u, 12f * u, 4f * u); cubicTo(15f * u, 4f * u, 21f * u, 9f * u, 21f * u, 18f * u) }, color, style = line)
            drawLine(color, p(12f, 17f), p(16.5f, 9f), 2f * u, StrokeCap.Round)
        }
        PhotoIcon.Volume -> {
            drawPath(path { moveTo(4f * u, 9.5f * u); lineTo(8f * u, 9.5f * u); lineTo(13f * u, 5f * u); lineTo(13f * u, 19f * u); lineTo(8f * u, 14.5f * u); lineTo(4f * u, 14.5f * u); close() }, color, style = line)
            drawPath(path { moveTo(16f * u, 9f * u); cubicTo(18f * u, 11f * u, 18f * u, 13f * u, 16f * u, 15f * u) }, color, style = line)
            drawPath(path { moveTo(18.5f * u, 6.5f * u); cubicTo(22f * u, 10f * u, 22f * u, 14f * u, 18.5f * u, 17.5f * u) }, color, style = line)
        }
        PhotoIcon.CropTool -> {
            drawPath(path { moveTo(7f * u, 2.5f * u); lineTo(7f * u, 17f * u); lineTo(21.5f * u, 17f * u) }, color, style = line)
            drawPath(path { moveTo(2.5f * u, 7f * u); lineTo(17f * u, 7f * u); lineTo(17f * u, 21.5f * u) }, color, style = line)
        }
        PhotoIcon.Sliders -> {
            drawLine(color, p(4f, 7f), p(20f, 7f), 2f * u, StrokeCap.Round); drawLine(color, p(4f, 12f), p(20f, 12f), 2f * u, StrokeCap.Round); drawLine(color, p(4f, 17f), p(20f, 17f), 2f * u, StrokeCap.Round)
            drawCircle(color, 2.4f * u, p(9f, 7f)); drawCircle(color, 2.4f * u, p(15f, 12f)); drawCircle(color, 2.4f * u, p(8f, 17f))
        }
        PhotoIcon.Curve -> {
            drawPath(path { moveTo(3f * u, 21f * u); cubicTo(9f * u, 20f * u, 8f * u, 4f * u, 21f * u, 3f * u) }, color, style = line)
            drawCircle(color, 2f * u, p(6.5f, 19f)); drawCircle(color, 2f * u, p(17.5f, 5f))
        }
        PhotoIcon.Drop -> drawPath(path { moveTo(12f * u, 3f * u); cubicTo(12f * u, 3f * u, 5f * u, 11f * u, 5f * u, 15f * u); cubicTo(5f * u, 19f * u, 8.5f * u, 21f * u, 12f * u, 21f * u); cubicTo(15.5f * u, 21f * u, 19f * u, 19f * u, 19f * u, 15f * u); cubicTo(19f * u, 11f * u, 12f * u, 3f * u, 12f * u, 3f * u); close() }, color, style = line)
        PhotoIcon.Palette -> {
            drawCircle(color, 3.4f * u, p(8.5f, 9f), style = line); drawCircle(color, 3.4f * u, p(15.5f, 9f), style = line); drawCircle(color, 3.4f * u, p(12f, 15f), style = line)
        }
        PhotoIcon.Detail -> drawPath(path { moveTo(12f * u, 3.5f * u); lineTo(21f * u, 20f * u); lineTo(3f * u, 20f * u); close(); moveTo(12f * u, 10f * u); lineTo(12f * u, 20f * u) }, color, style = line)
        PhotoIcon.Tonal -> {
            drawCircle(color, 9f * u, p(12f, 12f), style = line)
            drawPath(path { moveTo(12f * u, 3f * u); arcTo(androidx.compose.ui.geometry.Rect(3f * u, 3f * u, 21f * u, 21f * u), -90f, 180f, false); close() }, color, style = Fill)
        }
        PhotoIcon.Vignette -> {
            drawRect(color, p(3f, 4f), androidx.compose.ui.geometry.Size(18f * u, 16f * u), style = line)
            drawOval(color, p(7f, 8f), androidx.compose.ui.geometry.Size(10f * u, 8f * u), style = line)
        }
        PhotoIcon.Looks -> {
            drawRect(color, p(3.5f, 3.5f), Size(7f * u, 7f * u), style = line); drawRect(color, p(13.5f, 3.5f), Size(7f * u, 7f * u), style = line)
            drawRect(color, p(3.5f, 13.5f), Size(7f * u, 7f * u), style = line); drawRect(color, p(13.5f, 13.5f), Size(7f * u, 7f * u), style = Fill)
        }
        PhotoIcon.Mono -> {
            drawRect(color, p(3.5f, 3.5f), Size(17f * u, 17f * u), style = line)
            drawPath(path { moveTo(3.5f * u, 20.5f * u); lineTo(20.5f * u, 3.5f * u); lineTo(20.5f * u, 20.5f * u); close() }, color, style = Fill)
        }
        PhotoIcon.Grain -> {
            for ((x, y) in listOf(6f to 6f, 12f to 5f, 18f to 7f, 8f to 12f, 15f to 12f, 5f to 18f, 11f to 18f, 18f to 17f)) drawCircle(color, 1.5f * u, p(x, y))
        }
        PhotoIcon.Lens -> {
            drawCircle(color, 9.5f * u, p(12f, 12f), style = line); drawCircle(color, 5f * u, p(12f, 12f), style = line); drawCircle(color, 1.4f * u, p(12f, 12f))
        }
        PhotoIcon.Perspective -> {
            drawPath(path { moveTo(7f * u, 4f * u); lineTo(17f * u, 4f * u); lineTo(21f * u, 20f * u); lineTo(3f * u, 20f * u); close() }, color, style = line)
        }
        PhotoIcon.Frame -> {
            drawRect(color, p(3f, 3f), Size(18f * u, 18f * u), style = line); drawRect(color, p(7f, 7f), Size(10f * u, 10f * u), style = line)
        }
        PhotoIcon.Double -> {
            drawCircle(color, 6.5f * u, p(9f, 12f), style = line); drawCircle(color, 6.5f * u, p(15f, 12f), style = line)
        }
        PhotoIcon.Portrait -> {
            drawCircle(color, 4f * u, p(12f, 8f), style = line)
            drawPath(path { moveTo(4f * u, 21f * u); cubicTo(4f * u, 14f * u, 20f * u, 14f * u, 20f * u, 21f * u) }, color, style = line)
        }
        PhotoIcon.Gradient -> {
            drawRect(color, p(3.5f, 3.5f), Size(17f * u, 17f * u), style = line)
            drawPath(path { moveTo(3.5f * u, 20.5f * u); lineTo(20.5f * u, 3.5f * u); lineTo(20.5f * u, 20.5f * u); close() }, color.copy(alpha = 0.45f), style = Fill)
        }
        PhotoIcon.Denoise -> {
            for ((x, y) in listOf(6f to 7f, 12f to 5f, 18f to 8f, 7f to 14f, 16f to 15f, 11f to 19f)) drawCircle(color, 1.4f * u, p(x, y))
            drawLine(color, p(3f, 21f), p(21f, 3f), 2f * u, StrokeCap.Round)
        }
        PhotoIcon.LensFix -> {
            drawPath(path {
                moveTo(5f * u, 6f * u); cubicTo(9f * u, 3f * u, 15f * u, 3f * u, 19f * u, 6f * u); cubicTo(22f * u, 10f * u, 22f * u, 14f * u, 19f * u, 18f * u)
                cubicTo(15f * u, 21f * u, 9f * u, 21f * u, 5f * u, 18f * u); cubicTo(2f * u, 14f * u, 2f * u, 10f * u, 5f * u, 6f * u); close()
            }, color, style = line)
        }
        PhotoIcon.Hdr -> {
            drawCircle(color, 9f * u, p(12f, 12f), style = line)
            drawPath(path { moveTo(12f * u, 3f * u); cubicTo(7f * u, 3f * u, 3f * u, 7f * u, 3f * u, 12f * u); cubicTo(3f * u, 17f * u, 7f * u, 21f * u, 12f * u, 21f * u); close() }, color, style = Fill)
        }
        PhotoIcon.Pin -> {
            drawCircle(color, 9f * u, p(12f, 12f), style = line)
            drawLine(color, p(12f, 7.5f), p(12f, 16.5f), 2f * u, StrokeCap.Round); drawLine(color, p(7.5f, 12f), p(16.5f, 12f), 2f * u, StrokeCap.Round)
        }
        PhotoIcon.Brush -> {
            drawLine(color, p(20f, 4f), p(11f, 13f), 3f * u, StrokeCap.Round)
            drawPath(path { moveTo(10f * u, 13f * u); cubicTo(6f * u, 12f * u, 4f * u, 16f * u, 4f * u, 20f * u); cubicTo(9f * u, 20f * u, 13f * u, 18f * u, 12f * u, 14f * u) }, color, style = Fill)
        }
        PhotoIcon.Heal -> {
            drawRect(color, p(2f, 8.5f), Size(20f * u, 7f * u), style = line)
            drawCircle(color, 1f * u, p(9f, 12f)); drawCircle(color, 1f * u, p(12f, 12f)); drawCircle(color, 1f * u, p(15f, 12f))
        }
        PhotoIcon.Note -> {
            drawLine(color, p(9f, 17.5f), p(9f, 5f), 2f * u, StrokeCap.Round); drawLine(color, p(9f, 5f), p(19f, 3.5f), 2f * u, StrokeCap.Round); drawLine(color, p(19f, 3.5f), p(19f, 15f), 2f * u, StrokeCap.Round)
            drawCircle(color, 3f * u, p(6.5f, 18f)); drawCircle(color, 3f * u, p(16.5f, 16f))
        }
        PhotoIcon.TextT -> {
            drawLine(color, p(5f, 6f), p(19f, 6f), 2.2f * u, StrokeCap.Round); drawLine(color, p(12f, 6f), p(12f, 19f), 2.2f * u, StrokeCap.Round)
        }
        PhotoIcon.Export -> {
            drawLine(color, p(12f, 15f), p(12f, 3.5f), 2f * u, StrokeCap.Round)
            drawPath(path { moveTo(7f * u, 8f * u); lineTo(12f * u, 3f * u); lineTo(17f * u, 8f * u) }, color, style = line)
            drawPath(path { moveTo(4f * u, 14f * u); lineTo(4f * u, 20f * u); lineTo(20f * u, 20f * u); lineTo(20f * u, 14f * u) }, color, style = line)
        }
        PhotoIcon.Undo -> {
            drawPath(path { moveTo(9f * u, 6f * u); lineTo(4f * u, 11f * u); lineTo(9f * u, 16f * u) }, color, style = line)
            drawPath(path { moveTo(4.5f * u, 11f * u); lineTo(14f * u, 11f * u); cubicTo(18f * u, 11f * u, 20f * u, 14f * u, 20f * u, 18f * u) }, color, style = line)
        }
        PhotoIcon.Redo -> {
            drawPath(path { moveTo(15f * u, 6f * u); lineTo(20f * u, 11f * u); lineTo(15f * u, 16f * u) }, color, style = line)
            drawPath(path { moveTo(19.5f * u, 11f * u); lineTo(10f * u, 11f * u); cubicTo(6f * u, 11f * u, 4f * u, 14f * u, 4f * u, 18f * u) }, color, style = line)
        }
        PhotoIcon.Copy -> {
            drawRect(color, p(8f, 8f), Size(12f * u, 12f * u), style = line)
            drawPath(path { moveTo(16f * u, 8f * u); lineTo(16f * u, 4f * u); lineTo(4f * u, 4f * u); lineTo(4f * u, 16f * u); lineTo(8f * u, 16f * u) }, color, style = line)
        }
        PhotoIcon.Pause -> {
            drawRect(color, p(6f, 4.5f), Size(4.2f * u, 15f * u)); drawRect(color, p(13.8f, 4.5f), Size(4.2f * u, 15f * u))
        }
        PhotoIcon.Zoom -> {
            drawCircle(color, 6.5f * u, p(10f, 10f), style = line); drawLine(color, p(15f, 15f), p(21f, 21f), 2f * u, StrokeCap.Round)
            drawLine(color, p(7.3f, 10f), p(12.7f, 10f), 2f * u, StrokeCap.Round); drawLine(color, p(10f, 7.3f), p(10f, 12.7f), 2f * u, StrokeCap.Round)
        }
        PhotoIcon.Search -> {
            drawCircle(color, 6.5f * u, p(10f, 10f), style = line); drawLine(color, p(15f, 15f), p(21f, 21f), 2f * u, StrokeCap.Round)
        }
        PhotoIcon.Options -> listOf(5f, 12f, 19f).forEach { drawCircle(color, 1.8f * u, p(it, 12f)) }
        PhotoIcon.Add -> { drawLine(color, p(12f, 4.5f), p(12f, 19.5f), 2.2f * u, StrokeCap.Round); drawLine(color, p(4.5f, 12f), p(19.5f, 12f), 2.2f * u, StrokeCap.Round) }
        PhotoIcon.Album -> {
            drawRect(color, p(6f, 3.5f), Size(14.5f * u, 14.5f * u), style = line)
            drawPath(path { moveTo(3.5f * u, 7f * u); lineTo(3.5f * u, 20.5f * u); lineTo(17f * u, 20.5f * u) }, color, style = line)
        }
        PhotoIcon.Lock -> {
            drawRect(color, p(5f, 10.5f), Size(14f * u, 10f * u), style = line)
            drawPath(path { moveTo(8f * u, 10.5f * u); lineTo(8f * u, 7.5f * u); cubicTo(8f * u, 2.5f * u, 16f * u, 2.5f * u, 16f * u, 7.5f * u); lineTo(16f * u, 10.5f * u) }, color, style = line)
            drawCircle(color, 1.4f * u, p(12f, 15.5f))
        }
        PhotoIcon.Restore -> {
            drawPath(path { moveTo(5f * u, 12f * u); cubicTo(5f * u, 7f * u, 9f * u, 4.5f * u, 13f * u, 5f * u); cubicTo(17.5f * u, 5.5f * u, 20f * u, 9.5f * u, 19f * u, 13.5f * u); cubicTo(18f * u, 17.5f * u, 14f * u, 19.5f * u, 10f * u, 18.5f * u) }, color, style = line)
            drawPath(path { moveTo(1.5f * u, 9f * u); lineTo(5f * u, 12.5f * u); lineTo(8.5f * u, 9f * u) }, color, style = line)
        }
        PhotoIcon.Remove -> drawLine(color, p(4.5f, 12f), p(19.5f, 12f), 2.2f * u, StrokeCap.Round)
        PhotoIcon.Folder -> drawPath(path { moveTo(3f * u, 6f * u); lineTo(10f * u, 6f * u); lineTo(12f * u, 8.5f * u); lineTo(21f * u, 8.5f * u); lineTo(21f * u, 19f * u); lineTo(3f * u, 19f * u); close() }, color, style = line)
        PhotoIcon.Import -> {
            drawLine(color, p(12f, 3.5f), p(12f, 15f), 2f * u, StrokeCap.Round)
            drawPath(path { moveTo(7f * u, 10.5f * u); lineTo(12f * u, 15.5f * u); lineTo(17f * u, 10.5f * u) }, color, style = line)
            drawPath(path { moveTo(4f * u, 16f * u); lineTo(4f * u, 20f * u); lineTo(20f * u, 20f * u); lineTo(20f * u, 16f * u) }, color, style = line)
        }
    }
}

/** The picture of an empty hub: a frame with a hill and a sun, in the colour [color]. */
@Composable
fun PhotoIllustration(modifier: Modifier = Modifier, color: Color) {
    Canvas(modifier) {
        val u = size.minDimension / 100f
        val line = Stroke(width = 4f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawRect(color, Offset(10f * u, 18f * u), Size(80f * u, 64f * u), style = line)
        drawCircle(color, 7f * u, Offset(32f * u, 38f * u), style = line)
        drawPath(Path().apply { moveTo(10f * u, 74f * u); lineTo(38f * u, 52f * u); lineTo(55f * u, 66f * u); lineTo(68f * u, 56f * u); lineTo(90f * u, 74f * u) }, color, style = line)
    }
}
