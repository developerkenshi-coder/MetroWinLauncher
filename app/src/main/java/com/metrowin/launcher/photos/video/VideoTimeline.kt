package com.metrowin.launcher.photos.video

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.metrowin.launcher.ui.theme.LocalAccent
import kotlin.math.roundToInt

/** What is picked on the timeline: nothing, a piece of the video, a text or a sound. */
sealed interface Selection {
    data object None : Selection
    data class Piece(val index: Int) : Selection
    data class Text(val id: Long) : Selection
    data class Sound(val id: Long) : Selection
}

private enum class LaneKind { Video, Voice, Ambient, Original, Sound, Text }

private class Lane(val kind: LaneKind, val height: Float)

private val VOICE = Color(0xFF60A917)
private val AMBIENT = Color(0xFF1BA1E2)
private val ORIGINAL = Color(0xFF647687)
private val SOUND = Color(0xFFF0A30A)
private val TEXT = Color(0xFFA200FF)

/**
 * The timeline of the editor: from the top the ruler, the **video** (a strip of small pictures, a block for each piece), the **voice** and the **ambient** sound (or the sound of the video as it is,
 * before it is split), the **sounds** added from the phone, and the **texts** at the bottom. The playhead is the line in the middle; a drag moves the time under it, a pinch zooms, a touch on a block
 * picks it. [thumbs] are small pictures spread evenly over the source.
 */
@Composable
internal fun VideoTimeline(
    project: VideoProject,
    playheadUs: Long,
    pxPerSec: Float,
    selected: Selection,
    thumbs: List<ImageBitmap?>,
    peaks: SoundSplitJob.Result?,
    hasSound: Boolean,
    onSeek: (Long) -> Unit,
    onZoom: (Float) -> Unit,
    onSelect: (Selection) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    val density = LocalDensity.current
    val soundRows = TimelineMath.rows(project.audios.map { it.startUs to it.endUs })
    val textRows = TimelineMath.rows(project.texts.map { it.startUs to it.startUs + it.durationUs })
    val lanes = buildList {
        add(Lane(LaneKind.Video, 48f))
        if (project.split) { add(Lane(LaneKind.Voice, 20f)); add(Lane(LaneKind.Ambient, 20f)) } else if (hasSound) add(Lane(LaneKind.Original, 20f))
        repeat((soundRows.maxOrNull() ?: -1) + 1) { add(Lane(LaneKind.Sound, 20f)) }
        repeat((textRows.maxOrNull() ?: -1) + 1) { add(Lane(LaneKind.Text, 20f)) }
    }
    val rulerDp = 18f
    val gapDp = 3f
    val totalDp = rulerDp + lanes.sumOf { it.height.toDouble() }.toFloat() + gapDp * lanes.size + 6f
    val currentProject by rememberUpdatedState(project)
    val playhead by rememberUpdatedState(playheadUs)
    val zoom by rememberUpdatedState(pxPerSec)

    Canvas(
        modifier.fillMaxWidth().height(totalDp.dp).padding(vertical = 2.dp).testTag("video:timeline")
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, factor, _ ->
                    if (factor != 1f) onZoom(factor) else onSeek(TimelineMath.dragged(playhead, pan.x, zoom, currentProject.durationUs))
                }
            }
            .pointerInput(lanes.size, soundRows, textRows) {
                detectTapGestures { at ->
                    val d = density.density
                    val center = size.width / 2f
                    val time = TimelineMath.timeAt(at.x, playhead, center, zoom)
                    val y = at.y / d - rulerDp
                    val lane = TimelineMath.laneAt(y, lanes.map { it.height }, gapDp)
                    val p = currentProject
                    val picked: Selection = when (lanes.getOrNull(lane)?.kind) {
                        LaneKind.Video, LaneKind.Voice, LaneKind.Ambient, LaneKind.Original -> if (time in 0..p.durationUs) Selection.Piece(p.locate(time).first) else Selection.None
                        LaneKind.Sound -> {
                            val row = lanes.take(lane).count { it.kind == LaneKind.Sound }
                            p.audios.withIndex().firstOrNull { (i, a) -> soundRows[i] == row && time in a.startUs..a.endUs }?.value?.let { Selection.Sound(it.id) } ?: Selection.None
                        }
                        LaneKind.Text -> {
                            val row = lanes.take(lane).count { it.kind == LaneKind.Text }
                            p.texts.withIndex().firstOrNull { (i, t) -> textRows[i] == row && time in t.startUs..(t.startUs + t.durationUs) }?.value?.let { Selection.Text(it.id) } ?: Selection.None
                        }
                        null -> Selection.None
                    }
                    onSelect(picked)
                }
            },
    ) {
        val d = density.density
        val center = size.width / 2f
        fun x(timeUs: Long) = TimelineMath.xOf(timeUs, playheadUs, center, pxPerSec)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = 11f * d; color = android.graphics.Color.WHITE }

        // The ruler.
        val step = TimelineMath.rulerStep(pxPerSec)
        val first = (TimelineMath.timeAt(0f, playheadUs, center, pxPerSec) / 1_000_000L / step).coerceAtLeast(0) * step
        var t = first
        while (x(t * 1_000_000L) < size.width && t * 1_000_000L <= project.durationUs + step * 1_000_000L) {
            val tx = x(t * 1_000_000L)
            if (t * 1_000_000L <= project.durationUs) {
                drawLine(Color.Gray, Offset(tx, (rulerDp - 5f) * d), Offset(tx, rulerDp * d), 1f * d)
                drawContext.canvas.nativeCanvas.drawText(TimelineMath.clock(t * 1_000_000L).substringBeforeLast('.'), tx + 3f * d, (rulerDp - 6f) * d, paint.apply { color = android.graphics.Color.GRAY })
            }
            t += step
        }
        paint.color = android.graphics.Color.WHITE

        // The lanes.
        var top = rulerDp
        for (lane in lanes) {
            val h = lane.height * d
            val y0 = top * d
            when (lane.kind) {
                LaneKind.Video -> drawVideo(project, thumbs, selected, accent, ::x, y0, h, pxPerSec, paint)
                LaneKind.Voice, LaneKind.Ambient -> {
                    val data = if (lane.kind == LaneKind.Voice) peaks?.peaksVoice else peaks?.peaksAmbient
                    val volume = { p: Piece -> if (lane.kind == LaneKind.Voice) p.voice else p.ambient }
                    drawSoundOfPieces(project, data, if (lane.kind == LaneKind.Voice) VOICE else AMBIENT, ::x, y0, h, pxPerSec, volume, selected, paint)
                }
                LaneKind.Original -> drawSoundOfPieces(project, null, ORIGINAL, ::x, y0, h, pxPerSec, { it.volume }, selected, paint)
                LaneKind.Sound -> {
                    val row = lanes.take(lanes.indexOf(lane)).count { it.kind == LaneKind.Sound }
                    project.audios.forEachIndexed { i, a -> if (soundRows[i] == row) drawBlock(x(a.startUs), x(a.endUs), y0, h, SOUND, a.name, selected == Selection.Sound(a.id), accent, paint) }
                }
                LaneKind.Text -> {
                    val row = lanes.take(lanes.indexOf(lane)).count { it.kind == LaneKind.Text }
                    project.texts.forEachIndexed { i, tx -> if (textRows[i] == row) drawBlock(x(tx.startUs), x(tx.startUs + tx.durationUs), y0, h, TEXT, tx.text, selected == Selection.Text(tx.id), accent, paint) }
                }
            }
            top += lane.height + gapDp
        }

        // The playhead.
        drawLine(Color.White, Offset(center, 0f), Offset(center, size.height), 2f * d)
        drawRect(Color.White, Offset(center - 5f * d, 0f), Size(10f * d, 5f * d))
    }
}

private fun DrawScope.drawBlock(x0: Float, x1: Float, y: Float, h: Float, color: Color, label: String, picked: Boolean, accent: Color, paint: android.graphics.Paint) {
    val l = maxOf(x0, -50f)
    val r = minOf(x1, size.width + 50f)
    if (r <= l) return
    drawRect(color.copy(alpha = if (picked) 1f else 0.75f), Offset(l, y), Size(r - l, h))
    if (picked) drawRect(accent, Offset(l, y), Size(r - l, h), style = Stroke(width = 2f * (paint.textSize / 11f)))
    clipRect(l, y, r, y + h) { drawContext.canvas.nativeCanvas.drawText(label, maxOf(l, 0f) + 4f, y + h * 0.72f, paint) }
}

private fun DrawScope.drawVideo(project: VideoProject, thumbs: List<ImageBitmap?>, selected: Selection, accent: Color, x: (Long) -> Float, y: Float, h: Float, pxPerSec: Float, paint: android.graphics.Paint) {
    var at = 0L
    val d = paint.textSize / 11f
    for ((i, p) in project.pieces.withIndex()) {
        val x0 = x(at)
        val x1 = x(at + p.durationUs)
        at += p.durationUs
        if (x1 < 0f || x0 > size.width) continue
        val l = maxOf(x0, 0f)
        val r = minOf(x1, size.width)
        drawRect(Color(0xFF222222), Offset(x0, y), Size(x1 - x0, h))
        val first = thumbs.firstOrNull { it != null }
        if (first != null) {
            val tileW = (first.width.toFloat() / first.height * h).coerceAtLeast(8f)
            clipRect(l, y, r, y + h) {
                var tx = x0
                while (tx < r) {
                    if (tx + tileW > l) {
                        // The source moment at the middle of this tile, and the picture that covers it.
                        val timelineUs = ((tx + tileW / 2f - x0) / pxPerSec * 1_000_000f)
                        val source = p.startUs + timelineUs * p.speed
                        val k = ((source / project.sourceUs) * thumbs.size).toInt().coerceIn(0, thumbs.lastIndex)
                        thumbs[k]?.let { drawImage(it, dstOffset = IntOffset(tx.roundToInt(), y.roundToInt()), dstSize = IntSize(tileW.roundToInt(), h.roundToInt())) }
                    }
                    tx += tileW
                }
            }
        }
        val picked = selected == Selection.Piece(i)
        drawRect(if (picked) accent else Color.Black, Offset(x0, y), Size(x1 - x0, h), style = Stroke(width = (if (picked) 3f else 1.5f) * d))
        if (p.speed != 1f) clipRect(l, y, r, y + h) { drawContext.canvas.nativeCanvas.drawText("%.2g×".format(p.speed), l + 4f * d, y + 14f * d, paint) }
    }
}

private fun DrawScope.drawSoundOfPieces(
    project: VideoProject, data: ByteArray?, color: Color, x: (Long) -> Float, y: Float, h: Float, pxPerSec: Float, volume: (Piece) -> Float, selected: Selection, paint: android.graphics.Paint,
) {
    var at = 0L
    val d = paint.textSize / 11f
    for ((i, p) in project.pieces.withIndex()) {
        val x0 = x(at)
        val x1 = x(at + p.durationUs)
        at += p.durationUs
        if (x1 < 0f || x0 > size.width) continue
        val l = maxOf(x0, 0f)
        val r = minOf(x1, size.width)
        drawRect(color.copy(alpha = if (selected == Selection.Piece(i)) 0.35f else 0.2f), Offset(x0, y), Size(x1 - x0, h))
        val v = volume(p).coerceIn(0f, 2f)
        clipRect(l, y, r, y + h) {
            if (data != null) {
                var px = l
                while (px < r) {
                    val source = p.startUs + ((px - x0) / pxPerSec * 1_000_000f) * p.speed
                    val k = (source / (Peaks.WINDOW_MS * 1000f)).toInt()
                    val peak = (Peaks.max(data, k, k + 1 + (p.speed * 1_000_000f / pxPerSec / (Peaks.WINDOW_MS * 1000f) * 2f).toInt())) * minOf(v, 1.5f) / 1.5f
                    val bar = (peak * h).coerceIn(1f, h)
                    drawLine(color, Offset(px, y + (h - bar) / 2f), Offset(px, y + (h + bar) / 2f), 2f * d)
                    px += 2f * d
                }
            } else {
                // Before the split there is no picture of the sound: a bar as high as the volume.
                drawRect(color.copy(alpha = 0.6f), Offset(x0, y + h * (1f - minOf(v, 1.5f) / 1.5f)), Size(x1 - x0, h * minOf(v, 1.5f) / 1.5f))
            }
            drawContext.canvas.nativeCanvas.drawText("${(v * 100).roundToInt()}%", l + 4f * d, y + h * 0.75f, paint)
        }
    }
}
