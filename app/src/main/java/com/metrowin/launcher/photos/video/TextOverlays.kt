package com.metrowin.launcher.photos.video

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.media3.common.OverlaySettings
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.StaticOverlaySettings

/**
 * One text of the timeline as an overlay: shown only from its start for its length (in the time of the finished video), at its place, as tall as it was asked relative to the picture
 * ([frameHeight] is the height of the picture the overlay goes on). The picture of the words is made once.
 */
@UnstableApi
class TimelineText(private val item: TextItem, frameHeight: Int) : BitmapOverlay() {
    private val shown: Bitmap = draw(item, frameHeight)
    private val hidden: Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
    private val settings: OverlaySettings = StaticOverlaySettings.Builder().setBackgroundFrameAnchor(item.x * 2f - 1f, 1f - item.y * 2f).setOverlayFrameAnchor(0f, 0f).build()
    private val none: OverlaySettings = StaticOverlaySettings.Builder().setAlphaScale(0f).build()

    private fun visible(timeUs: Long) = timeUs >= item.startUs && timeUs < item.startUs + item.durationUs

    override fun getBitmap(presentationTimeUs: Long): Bitmap = if (visible(presentationTimeUs)) shown else hidden

    override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings = if (visible(presentationTimeUs)) settings else none

    companion object {
        /** The words on a transparent picture with a dark edge so that they read on any video. */
        fun draw(item: TextItem, frameHeight: Int): Bitmap {
            val px = (item.size * frameHeight).coerceIn(12f, frameHeight.toFloat())
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = px; typeface = Typeface.DEFAULT_BOLD; color = item.color; setShadowLayer(px * 0.08f, 0f, 0f, Color.BLACK) }
            val pad = (px * 0.25f).toInt()
            val width = paint.measureText(item.text).toInt().coerceAtLeast(1) + pad * 2
            val height = (px * 1.4f).toInt() + pad
            return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { Canvas(it).drawText(item.text, pad.toFloat(), px + pad / 2f, paint) }
        }
    }
}
